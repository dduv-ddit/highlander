# Plan: Optimize `_variant_samples` migration (chunking strategy)

## Context

Migration script: `Version_Development.java` (`makeUpdate()`), part of the Highlander DB
patcher. It populates new normalized tables (`_variants`, `_variant_genes`,
`_variant_samples`, `_variant_genes_samples`) from legacy per-analysis tables
(`_static_annotations`, `_sample_annotations`, `_user_annotations_evaluations`, etc.).

`_variant_genes` migration (chunked by `pos`, with `DISTINCT`, `INSERT IGNORE`) worked
fine and completed in reasonable time.

`_variant_samples` migration is far too slow to complete:
- With chunks of 2,000,000 (by `pos`): each chunk took very long, transfer would have
  taken multiple days and stopped, likely due to a timeout.
- Switched to chunks of 100,000 by `pos`, removed `DISTINCT` (justified: `_sample_annotations`
  is already essentially a variant-sample association table; duplicates only occur for
  variants overlapping multiple genes, which is proportionally rare and can be safely
  handled by `INSERT IGNORE`): improved, but still ~30s per chunk of 100K.
- `exomes_hg38_sample_annotations` alone contains 590,405,365 records. At this rate,
  completing this table takes days, and there are other equally large tables
  (e.g. `genomes_hg38_sample_annotations`) still to process.
- Tried chunking on `variant_sample_id` (PK of `_sample_annotations`) instead of `pos`,
  reasoning: since duplicates are now rare, `pos` no longer provides its previous grouping
  benefit, and chunking by PK guarantees a fixed chunk size of at most 100K rows (whereas
  chunking by `pos` multiplies by number of chromosomes and number of samples, producing
  unpredictably large chunks). This did not meaningfully improve performance either.

## Target table schema (current, from `SqlGenerator.java`)

`all_<reference>_variant_samples`:
```sql
`variant_project_id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
`variant_id`         BIGINT UNSIGNED NOT NULL,
`project_id`         INT UNSIGNED NOT NULL,
PRIMARY KEY (variant_project_id, variant_id),   -- Must include partition column
UNIQUE KEY uq_variant_sample (variant_id, project_id),
KEY fk_sample (project_id)
ENGINE=InnoDB
PARTITION BY HASH (variant_id)
PARTITIONS 64;
```

## Legacy source table schema (example, `exomes_hg38_sample_annotations`)

```sql
CREATE TABLE `exomes_hg38_sample_annotations` (
  `variant_sample_id` bigint unsigned NOT NULL AUTO_INCREMENT,
  `chr` varchar(50) NOT NULL,
  `pos` int NOT NULL,
  `length` int NOT NULL,
  `reference` varchar(300) NOT NULL,
  `alternative` varchar(500) NOT NULL,
  `gene_symbol` varchar(50) NOT NULL DEFAULT '',
  `project_id` int unsigned NOT NULL,
  ... (many annotation columns) ...
  PRIMARY KEY (`variant_sample_id`),
  UNIQUE KEY `private_variant` (`pos`,`gene_symbol`,`project_id`,`alternative`,`reference`,`chr`,`length`),
  KEY `variant` (`pos`,`chr`,`alternative`,`reference`,`length`,`gene_symbol`),
  KEY `project` (`project_id`),
  KEY `gene_symbol` (`gene_symbol`(25))
) ENGINE=InnoDB AUTO_INCREMENT=825484229 DEFAULT CHARSET=latin1;
```
- 590,405,365 rows for `exomes_hg38_sample_annotations` alone.
- Similar or larger volumes expected for `genomes_hg38_sample_annotations` and other
  analyses sharing references.

## Root cause analysis

The bottleneck is **not** `DISTINCT`, nor chunk size per se, but the **write pattern**
against the partitioned target table with a real `UNIQUE KEY`:

- `all_<ref>_variant_samples` is `PARTITION BY HASH(variant_id) PARTITIONS 64` with a
  `UNIQUE KEY (variant_id, project_id)`. InnoDB's *change buffering* optimization (which
  normally allows deferred, batched updates to secondary index pages) does **not** apply
  to unique key checks ? each insertion requires an immediate read of the actual index
  page to verify uniqueness, defeating buffering benefits.
- When chunking the source by `variant_sample_id` (i.e. import/insertion order of
  samples), the `variant_id` values touched within a single chunk are **scattered
  essentially randomly** across the whole genome (different samples, different
  chromosomes, different positions). This causes effectively random access across the
  64 hash partitions for every single row inserted ? poor cache locality, high I/O per
  row, and this cost is roughly constant regardless of chunk size (hence why moving from
  2M to 100K chunks, or from `pos` to `variant_sample_id`, did not meaningfully change
  the per-row throughput).
- By contrast, `_variant_genes` was fast because the target key space `(variant_id,
  gene_id)` is bounded by the number of genes (~20-30k) ? the resulting table is small
  enough to largely fit in buffer pool cache, so partition/page access remains efficient
  even with scattered `variant_id` values.
- Chunking the *source* by `pos` (as done for `_variant_genes`) would help **write
  locality on the target** here too, because `variant_id` values correlate with genomic
  position (variants are inserted into `_variants` in roughly `pos` order per
  chromosome), and `variant_id MOD 64` therefore produces a quasi-sequential access
  pattern per partition over a contiguous `pos` range ? much better for the partitioned
  unique index than a `variant_sample_id`-ordered chunk which draws `variant_id` values
  uniformly at random from the entire range.

## Proposed solution (two-phase approach)

**Phase 1 ? Fast bulk transfer into an unconstrained staging table**
- Insert into a staging table `all_<ref>_variant_samples_nonpart`: same columns
  (`variant_id`, `project_id`), but **no unique constraint**, **no partitioning**.
- Chunk by `variant_sample_id` (source PK) ? safe, predictable chunk sizes, no need for
  write locality since there's no unique constraint to check on the target.
- This phase is I/O-cheap: pure sequential append, no index page random access on write
  (aside from the join reads on `_variants`/`_alleles`/`_chromosomes`, which are already
  confirmed to be index-covering via prior `EXPLAIN` analysis).

**Phase 2 ? Deduplicated, partition-friendly migration to the final table**
- Once staging is fully loaded, run `INSERT IGNORE INTO all_<ref>_variant_samples (...)
  SELECT DISTINCT variant_id, project_id FROM all_<ref>_variant_samples_nonpart WHERE
  variant_id BETWEEN ... AND ... `.
- Chunk this phase by **`variant_id`** (not `pos`, not `variant_sample_id`) ? since the
  staging table's rows are keyed only by `variant_id`/`project_id`, and we specifically
  want write locality against the `HASH(variant_id)` partitioned target, chunking
  directly on contiguous `variant_id` ranges maximizes cache-friendly, quasi-sequential
  access to each of the 64 partitions.
- Add an index on `variant_id` in the staging table before this phase (if not already
  implicitly ordered) to make the range chunking efficient on read.
- `DISTINCT` here is cheap and useful (small working set per chunk, catches duplicates
  from multi-gene overlaps as well as duplicates that may arise from multiple `analysis`
  entries sharing the same `Reference`).

## Staging table schema (`all_<ref>_variant_samples_nonpart`)

The staging table must NOT use `variant_id` as (or as part of) its clustered primary
key, and must NOT have any secondary index while Phase 1 bulk-inserts are running:

- If `variant_id` were part of the PK (clustered index), Phase 1 inserts (ordered by
  `variant_sample_id`, hence scattering `variant_id` essentially randomly) would cause
  random-order writes into the clustered index ? reintroducing the exact problem we are
  trying to avoid.
- If a secondary index on `variant_id` existed during Phase 1 insertion, every inserted
  row would trigger a (change-buffered, but still non-negligible at ~590M rows) B-tree
  update for that index.

Solution: use a simple auto-increment surrogate PK for Phase 1 (pure sequential
append), and add the secondary index needed for Phase 2 only AFTER Phase 1 completes,
so InnoDB can build it via a single bulk sorted index build instead of incremental
per-row maintenance.

```sql
-- Step 1: create staging table, no secondary index besides the surrogate PK
DROP TABLE IF EXISTS `all_<ref>_variant_samples_nonpart`;
CREATE TABLE `all_<ref>_variant_samples_nonpart` (
  `staging_id`  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `variant_id`  BIGINT UNSIGNED NOT NULL,
  `project_id`  INT UNSIGNED NOT NULL,
  PRIMARY KEY (`staging_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 ROW_FORMAT=DYNAMIC;

-- Step 2 (run once, after ALL Phase 1 chunks for this analysis have been inserted):
ALTER TABLE `all_<ref>_variant_samples_nonpart`
  ADD INDEX idx_variant_project (`variant_id`, `project_id`);
```

`idx_variant_project (variant_id, project_id)` serves two purposes for Phase 2:
- Enables an efficient range scan for chunking (`WHERE variant_id BETWEEN start AND end`).
- Is a covering index for `SELECT DISTINCT variant_id, project_id FROM ... WHERE
  variant_id BETWEEN ...`, so Phase 2 reads only index leaf pages (no clustered row
  lookups), and duplicate `(variant_id, project_id)` pairs appear adjacent in scan
  order, helping the optimizer minimize/avoid extra temp-table work for the `DISTINCT`.

Cleanup: `DROP TABLE all_<ref>_variant_samples_nonpart;` once Phase 2 is validated for
that analysis/reference (or keep temporarily as an audit trail if desired).

## Points to verify / follow up before implementing

1. Confirm behavior with `EXPLAIN` on both the Phase 1 join query and the Phase 2
   `INSERT ... SELECT DISTINCT` query, to ensure no unexpected full scans appear.
2. **RESOLVED**: The staging table is created once per `Reference` (not per `analysis`,
   not per run), and is filled by iterating over ALL `AnalysisFull` sharing that
   reference before the single index build + single Phase 2 transfer. This is the
   correct design:
   - The final `_variant_samples` target is itself per-reference, so the staging must
     merge all analyses sharing that reference before deduplication — doing it per
     analysis would require rebuilding the staging index and re-running Phase 2 once per
     analysis for no benefit.
   - Cross-analysis duplicates (e.g. same `project_id` sequenced via both exome and
     genome pipelines, or a variant reported by multiple analyses) are handled
     transparently by the same `DISTINCT` + covering index mechanism as intra-analysis
     duplicates (gene-overlap rows) — no special handling needed regardless of a
     duplicate's origin.
   - A higher duplicate ratio across analyses is actually beneficial for Phase 2
     performance: fewer distinct `(variant_id, project_id)` pairs need to go through the
     costly unique-key check against the HASH-partitioned target table.
   - Only real consideration: temporary disk usage while staging accumulates rows from
     all analyses of a reference (e.g. GRCh38: exomes + genomes + panels + rnaseq). Rows
     are narrow (~20-24 bytes each) so this remains manageable even at hundreds of
     millions to ~1 billion rows, but available disk space should be checked before
     running on large references.
   - `INSERT IGNORE` used to populate the staging table is actually a no-op (no unique
     constraint exists there to violate) — simplified to plain `INSERT` for clarity.
3. Tune `innodb_flush_log_at_trx_commit` (temporarily relaxed, e.g. `2`) for the duration
   of the migration, restoring the safe value afterwards ? already validated as
   impactful in a previous step of this migration (for `_variants`/`genomes_somatic`).
4. Ensure idempotency / safe restart: since `INSERT IGNORE` is used throughout, a crash
   mid-migration should be recoverable by simply re-running the affected phase from the
   beginning (or from a tracked `start` offset), without producing duplicate or corrupt
   data.
5. Decide final size for Phase 1 chunk (on `variant_sample_id`) and Phase 2 chunk (on
   `variant_id`) empirically, based on observed timing with the two-phase approach.
6. Apply the same two-phase pattern to any other large tables exhibiting the same
   partitioned-unique-key + scattered-key-order problem (e.g. other `_sample_annotations`
   derived tables for `genomes_hg38`, `panels_hg38`, etc.), reusing the staging table
   naming convention `_nonpart`.
7. After Phase 2 completes and is verified, drop/truncate the staging table
   (`all_<ref>_variant_samples_nonpart`) to reclaim space, unless it is intentionally
   kept as an audit trail of the raw migrated associations.

## Current code state (as of this plan)

The current `Version_Development.java` selection already reflects a **partial** version
of Phase 1: it inserts into `all_<ref>_variant_samples_nonpart` (not the final
partitioned table), chunked by `variant_sample_id`, without `DISTINCT` ? consistent with
Phase 1 above. Phase 2 (the `variant_id`-chunked, `DISTINCT`, `INSERT IGNORE` transfer
from `_nonpart` into the real partitioned `all_<ref>_variant_samples` table) still needs
to be implemented.
