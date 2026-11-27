/*****************************************************************************************
*
* Highlander - Copyright (C) <2012-2020> <Université catholique de Louvain (UCLouvain)>
* 	
* List of the contributors to the development of Highlander: see LICENSE file.
* Description and complete License: see LICENSE file.
* 	
* This program (Highlander) is free software: 
* you can redistribute it and/or modify it under the terms of the 
* GNU General Public License as published by the Free Software Foundation, 
* either version 3 of the License, or (at your option) any later version.
* 
* This program is distributed in the hope that it will be useful,
* but WITHOUT ANY WARRANTY; without even the implied warranty of
* MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
* GNU General Public License for more details.
* 
* You should have received a copy of the GNU General Public License
* along with this program (see COPYING file).  If not, 
* see <http://www.gnu.org/licenses/>.
* 
*****************************************************************************************/

package be.uclouvain.ngs.highlander.database;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.datatype.AnalysisFull;
import be.uclouvain.ngs.highlander.datatype.Reference;

/**
* @author Raphael Helaers
*/


public class Table {

	public enum Level {GENERAL, REFERENCE, ANALYSIS}

	public enum Join {INNER, LEFT, RIGHT, FULL}
	
	public enum AnnotationCategory {STATIC,GENE,CUSTOM,CUSTOM_REFERENCE,CUSTOM_SAMPLE,SAMPLE}
	
	/**
	 * Suffix order is important, as it defines the order of joins in queries (from last to first)
	 * 
	 * NOTE: _variant_genes_samples is a sparse bridge table (only rows with a user evaluation exist, a very small subset of _variant_samples and _variant_genes). 
	 * It must NEVER be used as a generic join node !
	 * It is handled as a special case in Table.from() via joinVariantGenesSamples()/joinUserAnnotationsEvaluations(), always appended last.
	 * The dependencies declared here are unused by the generic algorithm, they only document the physical FK columns for reference.
	 *
	 */
	public enum Suffix {
		main(Level.GENERAL, null, null, Join.INNER, false, new Suffix[] {}),
		references(Level.GENERAL, null, null, Join.INNER, false, new Suffix[] {}),
		analyses(Level.GENERAL, "analysis", null, Join.INNER, false, new Suffix[] {}),
		field_categories(Level.GENERAL, "category", null, Join.INNER, false, new Suffix[] {}),
		field_sizes(Level.GENERAL, null, null, Join.INNER, false, new Suffix[] {}),
		fields(Level.GENERAL, "field", null, Join.INNER, false, new Suffix[] {}),
		fields_analyses(Level.GENERAL, "field", "analysis", Join.LEFT, true, new Suffix[] {fields}),
		fields_tags(Level.GENERAL, "field", "tag", Join.LEFT, true, new Suffix[] {fields}),
		external_links(Level.GENERAL, null, null, Join.LEFT, false, new Suffix[] {}),
		reports(Level.GENERAL, null, null, Join.INNER, false, new Suffix[] {}),
		settings(Level.GENERAL, null, null, Join.INNER, false, new Suffix[] {}),
		populations(Level.GENERAL, "population_id", null, Join.LEFT, false, new Suffix[] {}),
		pathologies(Level.GENERAL, "pathology_id", null, Join.INNER, false, new Suffix[] {}),
		projects(Level.GENERAL, "project_id", null, Join.INNER, false, new Suffix[] {populations, pathologies}),
		projects_info(Level.GENERAL, "project_id", null, Join.INNER, true, new Suffix[] {projects}),
		projects_analyses(Level.GENERAL, "project_id", "analysis", Join.LEFT, true, new Suffix[] {projects}),
		projects_users(Level.GENERAL, "project_id", "username", Join.LEFT, true, new Suffix[] {projects}),
		users(Level.GENERAL, "username", null, Join.INNER, false, new Suffix[] {}),
		users_data(Level.GENERAL, null, null, Join.LEFT, false, new Suffix[] {}),
		user_annotations_samples(Level.GENERAL, "project_id", "username", Join.LEFT, true, new Suffix[] {}),
		_chromosomes(Level.REFERENCE, "chr_id", null, Join.INNER, false, new Suffix[] {}),
		_alleles(Level.REFERENCE, "allele_id", null, Join.INNER, false, new Suffix[] {}),
		_variants(Level.REFERENCE, "variant_id", null, Join.INNER, false, new Suffix[] {_chromosomes}),
		_genes(Level.REFERENCE, "gene_id", null, Join.LEFT, false, new Suffix[] {}),
		_variant_genes(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, false, new Suffix[] {_variants,_genes}),
		_variant_samples(Level.REFERENCE, "variant_project_id", null, Join.INNER, false, new Suffix[] {_variants,projects}),
		_variant_genes_samples(Level.REFERENCE, "variant_gene_project_id", null, Join.LEFT, false, new Suffix[] {_variants,_genes,projects}),
		_static_annotations_ids(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_static_annotations_clinvar(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_static_annotations_conservation(Level.REFERENCE, "variant_id", null, Join.INNER, true, new Suffix[] {_variants}),
		_static_annotations_gnomadg(Level.REFERENCE, "variant_id", null, Join.INNER, true, new Suffix[] {_variants}),
		_static_annotations_gnomade(Level.REFERENCE, "variant_id", null, Join.INNER, true, new Suffix[] {_variants}),
		_static_annotations_freq(Level.REFERENCE, "variant_id", null, Join.INNER, true, new Suffix[] {_variants}),
		_static_annotations_preds(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_static_annotations_scores(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_static_annotations_splicing(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_static_annotations_strings(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_static_annotations_texts(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_static_annotations_topo(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_gene_annotations_others(Level.REFERENCE, "gene_id", null, Join.LEFT, true, new Suffix[] {_genes}),
		_gene_annotations_scores(Level.REFERENCE, "gene_id", null, Join.LEFT, true, new Suffix[] {_genes}),
		_gene_annotations_expression(Level.REFERENCE, "gene_id", null, Join.LEFT, true, new Suffix[] {_genes}),
		_gene_annotations_texts(Level.REFERENCE, "gene_id", null, Join.LEFT, true, new Suffix[] {_genes}),
		_user_annotations_variants(Level.REFERENCE, "variant_gene_id", "username", Join.LEFT, true, new Suffix[] {_variant_genes}),
		_user_annotations_genes(Level.REFERENCE, "gene_id", "username", Join.LEFT, true, new Suffix[] {_genes}),
		_custom_annotations_vargenes(Level.REFERENCE, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_sample_annotations(Level.ANALYSIS, "variant_project_id", null, Join.INNER, true, new Suffix[] {_variant_samples}),
		_custom_annotations_varsamples(Level.ANALYSIS, "variant_project_id", null, Join.INNER, true, new Suffix[] {_variant_samples}),
		_allele_frequencies(Level.ANALYSIS, "variant_id", null, Join.INNER, true, new Suffix[] {_variants}),
		_allele_frequencies_per_pathology(Level.ANALYSIS, "variant_id", "pathology_id", Join.INNER, true, new Suffix[] {_variants, pathologies}),
		_user_annotations_evaluations(Level.ANALYSIS, "variant_gene_project_id", null, Join.LEFT, true, new Suffix[] {_variant_genes_samples}),
		_user_annotations_num_evaluations(Level.ANALYSIS, "variant_gene_id", null, Join.LEFT, true, new Suffix[] {_variant_genes}),
		_user_annotations_evaluations_archives(Level.ANALYSIS, null, null, Join.LEFT, false, new Suffix[] {}),
		_coverage_regions(Level.ANALYSIS, "region_id", null, Join.INNER, false, new Suffix[] {}),
		_coverage(Level.ANALYSIS, "region_id", "project_id", Join.LEFT, true, new Suffix[] {_coverage_regions,projects}),
		_possible_values(Level.ANALYSIS, null, null, Join.INNER, false, new Suffix[] {}),
		;
		private Level level;
		private String primaryKey;
		private String primaryKeyComposite;
		private Join join;
		private boolean isPrimaryKeyForeign;
		private Suffix[] otherSuffixToIncludeInJoin;
		Suffix(Level level, String primaryKey, String primaryKeyComposite, Join join, boolean isPrimaryKeyForeign, Suffix[] otherSuffixToIncludeInJoin) {
			this.level = level;
			this.primaryKey = primaryKey;
			this.primaryKeyComposite = primaryKeyComposite;
			this.join = join;
			this.isPrimaryKeyForeign = isPrimaryKeyForeign;
			this.otherSuffixToIncludeInJoin = otherSuffixToIncludeInJoin;
		}
		public Level getLevel() {
			return level;
		}
		public String getPrimaryKey() {
			return primaryKey;
		}
		public Field getPrimaryKeyField() {
			//As Fields are initialized lazily (Highlander.initialize()), we cannot use Field objects in this enum (would be null at initialization time and forever then). 
			if (primaryKey == null) return null;
			else return Field.getField(primaryKey);
		}
		public String getPrimaryKeyComposite() {
			return primaryKeyComposite;
		}
		public Field getPrimaryKeyCompositeField() {
			//As Fields are initialized lazily (Highlander.initialize()), we cannot use Field objects in this enum (would be null at initialization time and forever then). 
			if (primaryKeyComposite == null) return null;
			else return Field.getField(primaryKeyComposite);
		}
		public Join getJoin() {
			return join;
		}
		public String getJoinString() {
			return join + " JOIN";
		}
		public boolean isPrimaryKeyForeign() {
			return isPrimaryKeyForeign;
		}
		//TreeSet allows to have a sorted set of suffixes (enum definition order), which is useful for consistent join order in queries
		public Set<Suffix> getOtherSuffixToIncludeInJoin() {
			return new TreeSet<>(Arrays.asList(otherSuffixToIncludeInJoin));
		}
		public Set<Suffix> getAllSuffixesToIncludeInJoin() {
			Set<Suffix> allSuffixes = new TreeSet<>(getOtherSuffixToIncludeInJoin());
			allSuffixes.add(this);
			return allSuffixes;
		}
		public static Stream<Suffix> getAnnotations(AnnotationCategory category){
			return switch (category) {
			case CUSTOM -> Stream.of(
					_custom_annotations_vargenes, 
					_custom_annotations_varsamples
					);
			case CUSTOM_REFERENCE -> Stream.of(
					_custom_annotations_vargenes
					);
			case CUSTOM_SAMPLE -> Stream.of(
					_custom_annotations_varsamples
					);
			case SAMPLE -> Stream.of(
					_sample_annotations 
					);
			case GENE -> Stream.of(
					_gene_annotations_others, 
					_gene_annotations_scores, 
					_gene_annotations_expression, 
					_gene_annotations_texts
					);
			case STATIC -> Stream.of(
					_static_annotations_ids, 
					_static_annotations_clinvar, 
					_static_annotations_conservation, 
					_static_annotations_gnomadg, 
					_static_annotations_gnomade, 
					_static_annotations_freq, 
					_static_annotations_preds, 
					_static_annotations_scores, 
					_static_annotations_splicing, 
					_static_annotations_strings, 
					_static_annotations_texts, 
					_static_annotations_topo
					);
			default -> Stream.empty();
			};
		}
		public static Stream<Suffix> getSampleImportationAnnotations(){
			return Stream.concat(Stream.concat(getAnnotations(AnnotationCategory.SAMPLE),getAnnotations(AnnotationCategory.STATIC)), getAnnotations(AnnotationCategory.CUSTOM));
		}
		public static Stream<Suffix> getSampleImportationAll(){
			return Stream.concat(getSampleImportationAnnotations(), Stream.of(
					_alleles,
					_variants,
					_variant_genes,
					_variant_samples));
		}
		public static Stream<Suffix> getReferenceImportationAll(AnnotationCategory category){
			return Stream.concat(getAnnotations(category), Stream.of(
					_alleles,
					_variants,
					_variant_genes));
		}
		public boolean isCustomTable() {
			return this == _custom_annotations_vargenes || this == _custom_annotations_varsamples;
		}
	}
	
	public static String get(Suffix suffix, AnalysisFull analysis) {
		return switch (suffix.getLevel()) {
		case GENERAL ->	suffix.toString();
		case REFERENCE -> "all_"+analysis.getReference().getName()+suffix.toString();	
		case ANALYSIS -> analysis.toString() + suffix.toString();
		default -> null;
		};
	}
	
	public static String get(Suffix suffix, Reference reference) throws Exception {
		return switch (suffix.getLevel()) {
		case GENERAL ->	suffix.toString();
		case REFERENCE -> "all_"+reference.getName()+suffix.toString();	
		case ANALYSIS -> throw new Exception("This method is only for general and reference tables. For analysis specific tables, please use the corresponding method.");
		default -> null;
		};
	}
	
	public static String get(Suffix suffix) throws Exception {
		return switch (suffix.getLevel()) {
		case GENERAL ->	suffix.toString();
		case REFERENCE, ANALYSIS -> throw new Exception("This method is only for general tables. For reference and analysis specific tables, please use the corresponding method.");
		default -> null;
		};
	}
	
	public static String quoted(Suffix suffix, AnalysisFull analysis) {
		return "`"+get(suffix, analysis)+"`";
	}
	
	public static String quoted(Suffix suffix, Reference reference) throws Exception {
		return "`"+get(suffix, reference)+"`";
	}
	
	public static String quoted(Suffix suffix) throws Exception {
		return "`"+get(suffix)+"`";
	}
	
	public static String selectFrom(Stream<Field> selectFields, Stream<Field> whereFields, AnalysisFull analysis) throws Exception {
		return selectFrom(selectFields.toList(), whereFields.toList(), analysis);
	}
	
	public static String selectFrom(Stream<Field> selectFields, Stream<Field> whereFields, AnalysisFull analysis, Stream<Suffix> mandatorySuffixesToInclude) throws Exception {
		return selectFrom(selectFields.toList(), whereFields.toList(), analysis, mandatorySuffixesToInclude);
	}
	
	public static String selectFrom(Stream<Field> selectFields, AnalysisFull analysis) throws Exception {
		return selectFrom(selectFields.toList(), null, analysis);
	}
	
	public static String selectFrom(List<Field> selectFields, AnalysisFull analysis) throws Exception {
		return selectFrom(selectFields, null, analysis);
	}
	
	public static String selectFrom(List<Field> selectFields, List<Field> whereFields, AnalysisFull analysis) throws Exception {		
		return selectFrom(selectFields, whereFields, analysis, Stream.empty());
	}
	
	public static String selectFrom(List<Field> selectFields, List<Field> whereFields, AnalysisFull analysis, Stream<Suffix> mandatorySuffixesToInclude) throws Exception {		
		List<Field> allFields;
		if (whereFields == null || whereFields.isEmpty()) {
			allFields = selectFields;
		}else {
			Set<Field> setAllFields = new TreeSet<>(selectFields);
			setAllFields.addAll(whereFields);
			allFields = new ArrayList<>(setAllFields);			
		}
		return select(selectFields, analysis, hasTableWithJoinON(allFields)) + from(allFields, analysis, mandatorySuffixesToInclude);
	}
	
	public static String select(List<Field> fields, AnalysisFull analysis, boolean includeTableWithJoinON) throws Exception {
		if (fields.isEmpty()) throw new Exception("No field provided for getSelect method");
		
		StringBuilder query = new StringBuilder();
		for (Field field : fields){
			if (query.isEmpty()) {
				query.append("SELECT "+field.getQuerySelectName(analysis, includeTableWithJoinON));
			}else {
				query.append(", "+field.getQuerySelectName(analysis, includeTableWithJoinON));
			}
		}
		query.append(" ");
		return query.toString();
	}
	
	public static boolean hasTableWithJoinON(List<Field> selectFields, List<Field> whereFields) {
		List<Field> allFields;
		if (whereFields == null || whereFields.isEmpty()) {
			allFields = selectFields;
		}else {
			Set<Field> setAllFields = new TreeSet<>(selectFields);
			setAllFields.addAll(whereFields);
			allFields = new ArrayList<>(setAllFields);			
		}
		return hasTableWithJoinON(allFields);
	}
	
	public static boolean hasTableWithJoinON(List<Field> fields) {
		boolean includeTableWithJoinON = false;
		for (Field field : fields){
			if (field.equals(Field.reference) ||
					field.equals(Field.alternative) ||
					field.getTableSuffix() == Suffix._user_annotations_variants || 
					field.getTableSuffix() == Suffix._user_annotations_genes || 
					field.getTableSuffix() == Suffix.user_annotations_samples) {
				includeTableWithJoinON = true;
			}
		}
		return includeTableWithJoinON;
	}
	
	public static String from(Stream<Field> fields, AnalysisFull analysis, Stream<Suffix> mandatorySuffixesToInclude) throws Exception {
		return from(fields.toList(), analysis, mandatorySuffixesToInclude);
	}
	
	public static String from(Stream<Field> fields, AnalysisFull analysis) throws Exception {
		return from(fields.toList(), analysis, Stream.empty());
	}
	
	public static String from(List<Field> selectFields, Stream<Field> whereFields, AnalysisFull analysis, Stream<Suffix> mandatorySuffixesToInclude) throws Exception {
		Set<Field> fields = new TreeSet<>(selectFields);
		fields.addAll(whereFields.toList());
		return from(new ArrayList<Field>(fields), analysis, mandatorySuffixesToInclude);
	}
	
	public static String from(List<Field> selectFields, Stream<Field> whereFields, AnalysisFull analysis) throws Exception {
		Set<Field> fields = new TreeSet<>(selectFields);
		fields.addAll(whereFields.toList());
		return from(new ArrayList<Field>(fields), analysis, Stream.empty());
	}
	
	public static String from(List<Field> fields, AnalysisFull analysis, Stream<Suffix> mandatorySuffixesToInclude) throws Exception {
		return from(null, fields, analysis, mandatorySuffixesToInclude);
	}
	
	public static String from(List<Field> fields, AnalysisFull analysis) throws Exception {
		return from(null, fields, analysis, Stream.empty());
	}
	
	public static String from(Suffix suffix, List<Field> fields, AnalysisFull analysis) throws Exception {
		return from(suffix, fields, analysis, Stream.empty());
	}
			
	/**
	 * Generate a SQL FROM clause based on the provided fields and analysis.
	 * 
	 * NB: avoid using this method with _variant_genes_samples suffix, as it is a sparse bridge table (only rows with a user evaluation exist, a very small subset of _variant_samples and _variant_genes).
	 * In that case, construct the query manually. 
	 * User queries are managed, so filling main table columns from _user_annotations_evaluations works.
	 * 
	 * @param suffix
	 * @param fields
	 * @param analysis
	 * @param mandatorySuffixesToInclude
	 * @return
	 * @throws Exception
	 */
	public static String from(Suffix suffix, List<Field> fields, AnalysisFull analysis, Stream<Suffix> mandatorySuffixesToInclude) throws Exception {
		if (fields.isEmpty()) throw new Exception("No field provided for getFrom method");
		
		//TreeSet allows to have a sorted set of suffixes (enum definition order), which is useful for consistent join order in queries
		TreeSet<Suffix> suffixesToInclude = new TreeSet<Suffix>(mandatorySuffixesToInclude.collect(Collectors.toSet()));
		if (suffix != null) suffixesToInclude.addAll(suffix.getAllSuffixesToIncludeInJoin());
		
		boolean includeReferenceAllele = false;
		boolean includeAlternativeAllele = false;
		
		boolean includeUserVariantsPublic = false;
		boolean includeUserVariantsPrivate = false;
		boolean includeUserGenesPublic = false;
		boolean includeUserGenesPrivate = false;
		boolean includeUserSamplesPublic = false;
		boolean includeUserSamplesPrivate = false;
		boolean includeVariant_genes_samples = false;
		boolean includeUserEvaluations = false;

		// If only evaluation tables are requested, no bridge to variants/genes/projects is needed: plain join on variant_gene_project_id.
		// Evaluation tables, optionally combined with project-level tables: no bridge mode needed, _variant_genes_samples is the join root.
		Set<Suffix> evaluationScope = Set.of(Suffix._variant_genes_samples, Suffix._user_annotations_evaluations, Suffix.projects, Suffix.populations, Suffix.pathologies);
		boolean onlyEvaluationTables = fields.stream().allMatch(f -> (f == Field.variant_gene_id || f == Field.variant_project_id) || evaluationScope.contains(f.getTableSuffix()))
				&& fields.stream().anyMatch(f -> f.getTableSuffix() == Suffix._variant_genes_samples || f.getTableSuffix() == Suffix._user_annotations_evaluations);
		
		for (Field field : fields){
			if (onlyEvaluationTables && (field == Field.variant_gene_id || field == Field.variant_project_id)) continue;
			if (field.equals(Field.reference)) {
				includeReferenceAllele = true;
			}else if (field.equals(Field.alternative)) {
				includeAlternativeAllele = true;
			}else if (field.getTableSuffix() == Suffix._user_annotations_variants){
				if (field.equals(Field.variant_comments_public)) {
					includeUserVariantsPublic = true;
				}else {
					includeUserVariantsPrivate = true;
				}
		    suffixesToInclude.addAll(Suffix._variant_genes.getAllSuffixesToIncludeInJoin());
			}else if (field.getTableSuffix() == Suffix._user_annotations_genes){
				if (field.equals(Field.gene_comments_public)) {
					includeUserGenesPublic = true;
				}else {
					includeUserGenesPrivate = true;
				}
		    suffixesToInclude.addAll(Suffix._genes.getAllSuffixesToIncludeInJoin());
			}else if (field.getTableSuffix() == Suffix.user_annotations_samples){
				if (field.equals(Field.sample_comments_public)) {
					includeUserSamplesPublic = true;
				}else {
					includeUserSamplesPrivate = true;
				}
		    suffixesToInclude.addAll(Suffix.projects.getAllSuffixesToIncludeInJoin());
			}else if (!onlyEvaluationTables && field.getTableSuffix() == Suffix._variant_genes_samples){
				includeVariant_genes_samples = true;
				suffixesToInclude.addAll(Suffix._variants.getAllSuffixesToIncludeInJoin());
				suffixesToInclude.addAll(Suffix._genes.getAllSuffixesToIncludeInJoin());
				suffixesToInclude.addAll(Suffix.projects.getAllSuffixesToIncludeInJoin());
			}else if (!onlyEvaluationTables && field.getTableSuffix() == Suffix._user_annotations_evaluations){
				includeVariant_genes_samples = true;
				includeUserEvaluations = true;
				suffixesToInclude.addAll(Suffix._variants.getAllSuffixesToIncludeInJoin());
				suffixesToInclude.addAll(Suffix._genes.getAllSuffixesToIncludeInJoin());
				suffixesToInclude.addAll(Suffix.projects.getAllSuffixesToIncludeInJoin());
			}else {
				if (field.getTableSuffix() == null) throw new Exception("Field "+field.getName()+" has no table suffix defined");
				suffixesToInclude.addAll(field.getTableSuffix().getAllSuffixesToIncludeInJoin());
			}
		}
		
		if (fields.contains(Field.variant_id) && fields.contains(Field.gene_id) && !includeVariant_genes_samples) {
			suffixesToInclude.addAll(Suffix._variant_genes.getAllSuffixesToIncludeInJoin());
		}
		if (fields.contains(Field.variant_id) && fields.contains(Field.project_id) && !includeVariant_genes_samples) {
			suffixesToInclude.addAll(Suffix._variant_samples.getAllSuffixesToIncludeInJoin());
		}

		//Build "must precede" edges (s -> dep means s must be joined before dep).
		//Special case: when a suffix's declared dependency was merged into _variant_genes_samples,
		//the merge target must come BEFORE its (former) dependents instead of after: it is the only
		//table physically carrying both surrogate key columns needed to bridge the two branches,
		//since the dependents don't share any column with each other.
		Map<Suffix, Set<Suffix>> mustPrecede = new HashMap<>();
		Map<Suffix, Integer> inDegree = new HashMap<>();
		for (Suffix s : suffixesToInclude) {
			mustPrecede.put(s, new HashSet<>());
			inDegree.put(s, 0);
		}
		for (Suffix s : suffixesToInclude) {
			for (Suffix dep : s.getOtherSuffixToIncludeInJoin()) {
				if (!suffixesToInclude.contains(dep) || dep == s) continue;
				// If s's primary key is itself borrowed from dep (isPrimaryKeyForeign), dep must be
				// joined first to make that key available. Otherwise (s carries its own FK column
				// referencing dep locally), s must be joined first and dep attaches via that column.
				Suffix before = s.isPrimaryKeyForeign() ? dep : s;
				Suffix after = s.isPrimaryKeyForeign() ? s : dep;
				if (mustPrecede.get(before).add(after)) {
					inDegree.put(after, inDegree.get(after) + 1);
				}
			}
		}


		// Virtual bridge edges: the _variant_genes_samples/_user_annotations_evaluations join
		// physically bridges _variants, _genes and projects, even though these suffixes
		// don't declare each other as dependencies. Register that so the topological sort
		// and the connectivity sanity check both see the link.
		if (includeVariant_genes_samples) {
			addBridgeEdge(mustPrecede, inDegree, suffixesToInclude, Suffix._variants, Suffix._genes);
			addBridgeEdge(mustPrecede, inDegree, suffixesToInclude, Suffix._genes, Suffix.projects);
		}

		//Kahn's topological sort: a suffix is placed once all suffixes that must precede it are already placed
		List<Suffix> ordered = new ArrayList<>();
		TreeSet<Suffix> available = new TreeSet<>();
		for (Suffix s : suffixesToInclude) if (inDegree.get(s) == 0) available.add(s);
		while (!available.isEmpty()) {
			Suffix next = available.pollFirst(); //ordinal order as tie-break
			ordered.add(next);
			for (Suffix after : mustPrecede.get(next)) {
				int updated = inDegree.get(after) - 1;
				inDegree.put(after, updated);
				if (updated == 0) available.add(after);
			}
		}
		if (ordered.size() != suffixesToInclude.size()) {
			throw new Exception("Circular or unresolved dependency detected while ordering tables to join: " + suffixesToInclude);
		}

		//Sanity check -- will throw an exception if the Suffix enum is missing a dependency declaration for a table that is actually needed to join the requested tables.
		//Detect disconnected suffixes: if a suffix has no edge (as source or target) to any other suffix
		//in the set beyond itself, either its FK dependency is missing in the enum, or two genuinely
		//unrelated tables were both requested without a common bridge — both cases must fail loudly.		
		if (suffixesToInclude.size() > 1) {
			Set<Suffix> connected = new HashSet<>();
			Deque<Suffix> toVisit = new ArrayDeque<>();
			toVisit.add(ordered.get(0));
			connected.add(ordered.get(0));
			Map<Suffix, Set<Suffix>> undirected = new HashMap<>();
			for (Suffix s : suffixesToInclude) undirected.put(s, new HashSet<>());
			for (Map.Entry<Suffix, Set<Suffix>> e : mustPrecede.entrySet()) {
				for (Suffix after : e.getValue()) {
					undirected.get(e.getKey()).add(after);
					undirected.get(after).add(e.getKey());
				}
			}
			while (!toVisit.isEmpty()) {
				Suffix s = toVisit.poll();
				for (Suffix n : undirected.get(s)) {
					if (connected.add(n)) toVisit.add(n);
				}
			}
			if (!connected.containsAll(suffixesToInclude)) {
				Set<Suffix> missing = new TreeSet<>(suffixesToInclude);
				missing.removeAll(connected);
				throw new Exception("No join path found for tables: " + missing + ". Check for a missing dependency declaration in Suffix enum (e.g. a foreign key not listed in otherSuffixToIncludeInJoin).");
			}
		}

		//Determine, for each suffix in join order, which column to use in USING(): its own primary key if already
		//available from previously joined tables, otherwise one of its declared dependencies' primary keys that is
		//already available (guaranteed to exist as a FK column in this suffix's table too, by naming convention).
		//This is necessary because "junction" tables (isPrimaryKeyForeign()==false, e.g. _variant_genes, _variant_samples)
		//generate a brand new surrogate key not shared with any other table; when two such tables are requested together,
		//only one can be the root of the FROM clause, and the other must be attached via a column it shares with what's
		//already joined (typically variant_id or project_id) rather than via its own unavailable surrogate key.
		Set<String> availableColumns = new HashSet<>();
		StringBuilder query = new StringBuilder();
		for (Suffix s : ordered) {
			if (query.isEmpty()) {
				query.append(" "+from(s, analysis));
			}else {
				String joinKey = null;
				if (s.getPrimaryKey() != null && availableColumns.contains(s.getPrimaryKey())) {
					joinKey = s.getPrimaryKey();
				}else {
					for (Suffix dep : s.getOtherSuffixToIncludeInJoin()) {
						if (dep.getPrimaryKey() != null && availableColumns.contains(dep.getPrimaryKey())) {
							joinKey = dep.getPrimaryKey();
							break;
						}
					}
				}
				if (joinKey == null) {
					throw new Exception("Cannot find a common column to join table "+s+": neither its own primary key nor any of its dependencies' primary keys are available yet among "+availableColumns+". Check for a missing dependency declaration in Suffix enum.");
				}
				query.append(join(s, analysis, joinKey));
			}
			if (s.getPrimaryKey() != null) availableColumns.add(s.getPrimaryKey());
			for (Suffix dep : s.getOtherSuffixToIncludeInJoin()) {
				if (dep.getPrimaryKey() != null) availableColumns.add(dep.getPrimaryKey());
			}
		}

		if (includeReferenceAllele) query.append(joinReferenceAllele(analysis.getReference()));
		if (includeAlternativeAllele) query.append(joinAlternativeAllele(analysis.getReference()));
		if (includeUserVariantsPrivate) query.append(joinUserAnnotationsVariantsPrivate(analysis));		
		if (includeUserVariantsPublic) query.append(joinUserAnnotationsVariantsPublic(analysis));		
		if (includeUserGenesPrivate) query.append(joinUserAnnotationsGenesPrivate(analysis));		
		if (includeUserGenesPublic) query.append(joinUserAnnotationsGenesPublic(analysis));		
		if (includeUserSamplesPrivate) query.append(joinUserAnnotationsSamplesPrivate());		
		if (includeUserSamplesPublic) query.append(joinUserAnnotationsSamplesPublic());		
		if (includeVariant_genes_samples) query.append(joinVariantGenesSamples(analysis));
		if (includeUserEvaluations) query.append(joinUserAnnotationsEvaluations(analysis));
		
		query.append(" ");
		
		return query.toString();
	}

	private static void addBridgeEdge(Map<Suffix, Set<Suffix>> mustPrecede, Map<Suffix, Integer> inDegree,
			Set<Suffix> suffixesToInclude, Suffix from, Suffix to) {
		if (!suffixesToInclude.contains(from) || !suffixesToInclude.contains(to) || from == to) return;
		if (mustPrecede.get(from).add(to)) {
			inDegree.put(to, inDegree.get(to) + 1);
		}
	}

	public static String from(Suffix suffix, AnalysisFull analysis) {
		return "FROM "+quoted(suffix, analysis) + " ";
	}

	public static String from(Suffix suffix) throws Exception {
		return "FROM "+quoted(suffix)+" ";
	}
	
	public static String deleteFrom(Suffix tableToDeleteFrom, Stream<Field> whereFields, AnalysisFull analysis) throws Exception {
		return deleteFrom(tableToDeleteFrom, whereFields.toList(), analysis);
	}
	
	public static String deleteFrom(Suffix tableToDeleteFrom) throws Exception {
		return deleteFrom(tableToDeleteFrom, null);
	}
	
	public static String deleteFrom(Suffix tableToDeleteFrom, AnalysisFull analysis) throws Exception {
		StringBuilder query = new StringBuilder();
		query.append("DELETE "+from(tableToDeleteFrom, analysis));
		
		return query.toString();
	}
	
	public static String deleteFrom(Suffix tableToDeleteFrom, List<Field> whereFields, AnalysisFull analysis) throws Exception {
		if (whereFields.isEmpty()) throw new Exception("No field provided for deleteFrom method");
		
		StringBuilder query = new StringBuilder();
		query.append("DELETE "+quoted(tableToDeleteFrom, analysis));
		query.append(from(tableToDeleteFrom, whereFields, analysis));
		
		return query.toString();
	}

	public static String join(Suffix suffix, AnalysisFull analysis) {
		return suffix.getJoinString() + " "+quoted(suffix, analysis)+" USING (`"+suffix.getPrimaryKey()+"`) ";
	}
	
	public static String join(Suffix suffix, AnalysisFull analysis, boolean joinOnCompositeKey) {
		return suffix.getJoinString() + " "+quoted(suffix, analysis)+" USING (`"+suffix.getPrimaryKey()+"`"+(joinOnCompositeKey?",`"+suffix.getPrimaryKeyComposite()+"`":"")+") ";
	}
	
	public static String join(Suffix suffix) throws Exception {
		return suffix.getJoinString() + " "+quoted(suffix)+" USING (`"+suffix.getPrimaryKey()+"`) ";
	}
	
	public static String join(Suffix suffix, String alias) throws Exception {
		return suffix.getJoinString() + " "+quoted(suffix)+" as "+alias+" USING (`"+suffix.getPrimaryKey()+"`) ";
	}
	
	public static String join(Suffix suffix, boolean joinOnCompositeKey) throws Exception {
		return suffix.getJoinString() + " "+quoted(suffix)+" USING (`"+suffix.getPrimaryKey()+"`"+(joinOnCompositeKey?",`"+suffix.getPrimaryKeyComposite()+"`":"")+") ";
	}
	
	public static String join(Suffix suffix, AnalysisFull analysis, String usingColumn) {
    return suffix.getJoinString() + " "+quoted(suffix, analysis)+" USING (`"+usingColumn+"`) ";
	}

	// Specific methods for reference and alternative fields, which are virtual fields
	
	public static String joinReferenceAllele(Reference reference) throws Exception {
		return "JOIN "+Table.quoted(Suffix._alleles, reference)+" as ref "
				+ "ON `"+Field.ref_allele_id+"` = ref.`"+Field.allele_id+"` ";		
	}
	
	public static String joinAlternativeAllele(Reference reference) throws Exception {
		return "JOIN "+Table.quoted(Suffix._alleles, reference)+" as alt "
				+ "ON `"+Field.alt_allele_id+"` = alt.`"+Field.allele_id+"` ";		
	}
	
	// Specific methods for User Annotations (depending if data is private or public)
	
	public static String fromUserAnnotationsSamplesPrivate() throws Exception {
		return quoted(Suffix.user_annotations_samples)+" ";
	}
	
	public static String joinUserAnnotationsSamplesPrivate() throws Exception {
		return "LEFT JOIN "+quoted(Suffix.user_annotations_samples)+" "
				+ "ON "+quoted(Suffix.projects)+".`"+Suffix.projects.getPrimaryKey()+"` = "+quoted(Suffix.user_annotations_samples)+".`"+Suffix.user_annotations_samples.getPrimaryKey()+"` "
				+ "AND "+quoted(Suffix.user_annotations_samples)+".`"+Suffix.user_annotations_samples.getPrimaryKeyComposite()+"` = '"+Highlander.getLoggedUser().getUsername()+"' ";
	}
	
	public static String fromUserAnnotationsSamplesPublic() throws Exception {
		return quoted(Suffix.user_annotations_samples)+" AS `"+get(Suffix.user_annotations_samples)+"_public` ";
	}

	public static String joinUserAnnotationsSamplesPublic() throws Exception {
		return "LEFT JOIN "+quoted(Suffix.user_annotations_samples)+" AS `"+get(Suffix.user_annotations_samples)+"_public` "
				+ "ON "+quoted(Suffix.projects)+".`"+Suffix.projects.getPrimaryKey()+"` = "+get(Suffix.user_annotations_samples)+"_public.`"+Suffix.user_annotations_samples.getPrimaryKey()+"` "
				+ "AND "+get(Suffix.user_annotations_samples)+"_public.`"+Suffix.user_annotations_samples.getPrimaryKeyComposite()+"` = 'PUBLIC' ";
	}

	public static String fromUserAnnotationsVariantsPrivate(AnalysisFull analysis) {
		return quoted(Suffix._user_annotations_variants, analysis)+" ";
	}
	
	public static String joinUserAnnotationsVariantsPrivate(AnalysisFull analysis) {
		return "LEFT JOIN "+quoted(Suffix._user_annotations_variants, analysis) + " "
				+ "ON "+quoted(Suffix._variant_genes, analysis)+".`"+Suffix._variant_genes.getPrimaryKey()+"` = "+quoted(Suffix._user_annotations_variants, analysis)+".`"+Suffix._user_annotations_variants.getPrimaryKey()+"` "
				+ "AND "+quoted(Suffix._user_annotations_variants, analysis)+".`"+Suffix._user_annotations_variants.getPrimaryKeyComposite()+"` = '"+Highlander.getLoggedUser().getUsername()+"' ";
	}

	public static String fromUserAnnotationsVariantsPublic(AnalysisFull analysis) {
		return quoted(Suffix._user_annotations_variants, analysis)+" AS `"+get(Suffix._user_annotations_variants, analysis)+"_public` ";
	}
	
	public static String joinUserAnnotationsVariantsPublic(AnalysisFull analysis) {
		return "LEFT JOIN "+quoted(Suffix._user_annotations_variants, analysis)+" AS `"+get(Suffix._user_annotations_variants, analysis)+"_public` "
				+ "ON "+quoted(Suffix._variant_genes, analysis)+".`"+Suffix._variant_genes.getPrimaryKey()+"` = `"+get(Suffix._user_annotations_variants, analysis)+"_public`.`"+Suffix._user_annotations_variants.getPrimaryKey()+"` "
				+ "AND `"+get(Suffix._user_annotations_variants, analysis)+"_public`.`"+Suffix._user_annotations_variants.getPrimaryKeyComposite()+"` = 'PUBLIC' ";
	}

	public static String fromUserAnnotationsGenesPrivate(AnalysisFull analysis) {
		return quoted(Suffix._user_annotations_genes, analysis)+" ";
	}
	
	public static String joinUserAnnotationsGenesPrivate(AnalysisFull analysis) {
		return "LEFT JOIN "+quoted(Suffix._user_annotations_genes, analysis)+" "
				+ "ON "+quoted(Suffix._genes, analysis)+".`"+Suffix._genes.getPrimaryKey()+"` = "+quoted(Suffix._user_annotations_genes, analysis)+".`"+Suffix._user_annotations_genes.getPrimaryKey()+"` "
				+ "AND "+quoted(Suffix._user_annotations_genes, analysis)+".`"+Suffix._user_annotations_genes.getPrimaryKeyComposite()+"` = '"+Highlander.getLoggedUser().getUsername()+"' ";
	}

	public static String fromUserAnnotationsGenesPublic(AnalysisFull analysis) {
		return quoted(Suffix._user_annotations_genes, analysis)+" AS `"+get(Suffix._user_annotations_genes, analysis)+"_public` ";
	}

	public static String joinUserAnnotationsGenesPublic(AnalysisFull analysis) {
		return "LEFT JOIN "+quoted(Suffix._user_annotations_genes, analysis)+" AS `"+get(Suffix._user_annotations_genes, analysis)+"_public` " 
				+ "ON "+quoted(Suffix._genes, analysis)+".`"+Suffix._genes.getPrimaryKey()+"` = `"+get(Suffix._user_annotations_genes, analysis)+"_public`.`"+Suffix._user_annotations_genes.getPrimaryKey()+"` "
				+ "AND `"+get(Suffix._user_annotations_genes, analysis)+"_public`.`"+Suffix._user_annotations_genes.getPrimaryKeyComposite()+"` = 'PUBLIC' ";
	}

	public static String joinVariantGenesSamples(AnalysisFull analysis) {
		return "LEFT JOIN "+quoted(Suffix._variant_genes_samples, analysis)+" "
				+ "ON "+quoted(Suffix._variants, analysis)+".`"+Suffix._variants.getPrimaryKey()+"` = "+quoted(Suffix._variant_genes_samples, analysis)+".`"+Field.variant_id+"` "
				+ "AND "+quoted(Suffix._genes, analysis)+".`"+Suffix._genes.getPrimaryKey()+"` = "+quoted(Suffix._variant_genes_samples, analysis)+".`"+Field.gene_id+"` "
				+ "AND "+quoted(Suffix.projects, analysis)+".`"+Suffix.projects.getPrimaryKey()+"` = "+quoted(Suffix._variant_genes_samples, analysis)+".`"+Field.project_id+"` ";
	}

	public static String joinUserAnnotationsEvaluations(AnalysisFull analysis) {
		return "LEFT JOIN "+quoted(Suffix._user_annotations_evaluations, analysis)+" USING (`"+Suffix._user_annotations_evaluations.getPrimaryKey()+"`) ";
	}

}
