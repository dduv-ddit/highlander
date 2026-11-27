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

package be.uclouvain.ngs.highlander.administration.dbpatcher;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.Tools;
import be.uclouvain.ngs.highlander.database.Category;
import be.uclouvain.ngs.highlander.database.DBUtils;
import be.uclouvain.ngs.highlander.database.Field;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase.Schema;
import be.uclouvain.ngs.highlander.database.Results;
import be.uclouvain.ngs.highlander.database.SqlGenerator;
import be.uclouvain.ngs.highlander.database.Table;
import be.uclouvain.ngs.highlander.database.Table.Suffix;
import be.uclouvain.ngs.highlander.datatype.AnalysisFull;
import be.uclouvain.ngs.highlander.datatype.AnalysisFull.VariantCaller;
import be.uclouvain.ngs.highlander.datatype.Reference;

/**
* @author Raphael Helaers
*/

public class Version_18 extends Version {

	public Version_18() {
		super("18");
	}

	//Check if an ALTER TABLE is currently running server-side on the given table
	private boolean isAlterRunning(String table) throws Exception {
		try (Results res = DB.select(Schema.HIGHLANDER, 
				"SELECT COUNT(*) FROM information_schema.PROCESSLIST "
						+ "WHERE INFO LIKE 'ALTER TABLE `"+table+"%' OR INFO LIKE 'ALTER TABLE "+table+"%'")) {
			if (res.next()) {
				return res.getInt(1) > 0;
			}
		}
		return false;
	}

	private boolean indexExists(String table, String indexName) throws Exception {
		try (Results res = DB.select(Schema.HIGHLANDER, "SHOW INDEX FROM `"+table+"` WHERE Key_name = '"+indexName+"'")) {
			return res.next();
		}
	}

	/** 
	 * This method will attempt to add an index to a table, but if the index already exists, it will skip the operation. 
	 * If an ALTER TABLE is currently running server-side, it will wait for it to finish before checking again.
	 * 
	 * This method is necessary because of the 2h timeout of `net.ipv4.tcp_keepalive_time` of Linux.
	 * As adding an index to e.g. all_GRCh38_variant_samples takes more than 2h, the connection will be closed by the server hosting MyQSL and the client will throw an exception.
	 * 
	 * @param table
	 * @param indexName
	 * @param columns
	 * @throws Exception
	 */
	private void addIndexIfMissing(String table, String indexName, String columns) throws Exception {
		DateFormat df = new SimpleDateFormat("dd-MM-yyyy - HH:mm:ss");
		if (indexExists(table, indexName)) {
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Index `"+indexName+"` already exists on `"+table+"`, skipping ]---");
			return;
		}
		try {
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `"+table+"` ADD INDEX "+indexName+" ("+columns+")");
		} catch (Exception e) {
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Exception during ADD INDEX on `"+table+"`, checking server-side state before deciding... ]---");
			// Poll: either an ALTER is still running (wait for it), or it already finished (check index), or it truly failed
			while (isAlterRunning(table)) {
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ An ALTER TABLE is still running server-side on `"+table+"`, waiting 30s before re-checking ]---");
				Thread.sleep(30_000);
			}
			if (indexExists(table, indexName)) {
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Index `"+indexName+"` confirmed present on `"+table+"` after waiting, continuing ]---");
			} else {
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Index `"+indexName+"` still missing and no ALTER running, retrying the ADD INDEX ]---");
				addIndexIfMissing(table, indexName, columns); // safe retry, no ALTER in flight anymore
			}
		}
	}

	@Override
	protected void makeUpdate() throws Exception {

		updateAndPrint(Schema.HIGHLANDER, "SET SESSION sql_log_bin=0");
		DateFormat df = new SimpleDateFormat("dd-MM-yyyy - HH:mm:ss");
		long CHUNK_SIZE = 1_000_000L; 

		//Modify projects table
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Rename projects to projects_info ]---");
		updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `projects` RENAME TO `projects_info`");
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Create projects table ]---");
		for (String query : SqlGenerator.split(SqlGenerator.createProjects())) {
			updateAndPrint(Schema.HIGHLANDER, query);
		}
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Copy data from projects_info to projects ]---");
		updateAndPrint(Schema.HIGHLANDER, "INSERT INTO `projects` (`project_id`, `sample`, `pathology_id`, `population_id`) SELECT `project_id`, `sample`, `pathology_id`, `population_id` FROM `projects_info`");
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Remove columns and indexes from projects_info ]---");
		updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `projects_info` DROP COLUMN `sample`, DROP COLUMN `pathology_id`, DROP COLUMN `population_id`");
		
		//Delete rows with orphan project_id from tables that will be kept
		CHUNK_SIZE = 500_000L;
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Delete rows with orphan project_id ]---");
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			for (String suffix : new String[] {"_user_annotations_evaluations", "_user_annotations_samples", "_custom_annotations", "_sample_annotations"}) {
				String table = analysis+suffix;
				// Identify orphan project_ids via anti-join (index-only scan on projects.project_id, index range scan on table)
				List<Long> orphanIds = new ArrayList<>();
				try (Results res = DB.select(Schema.HIGHLANDER,
						"SELECT DISTINCT t.project_id FROM `"+table+"` t "
								+ "LEFT JOIN `projects` p ON t.project_id = p.project_id "
								+ "WHERE p.project_id IS NULL")) {
					while (res.next()) {
						orphanIds.add(res.getLong(1));
					}
				}
				if (orphanIds.isEmpty()) {
					toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ No orphan project_id in `"+table+"`, skipping ]---");
					continue;
				}
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ "+orphanIds.size()+" orphan project_id found in `"+table+"` ]---");

				// Build the IN-list once (reused across chunks)
				StringBuilder inList = new StringBuilder();
				for (long id : orphanIds) {
					if (inList.length() > 0) inList.append(",");
					inList.append(id);
				}
				String orphanClause = "`project_id` IN ("+inList+")";

				// Delete in bounded chunks to keep transactions/undo log small, loop until nothing left to delete
				long totalDeleted = 0, deleted;
				long chunkCount = 0;
				do {
					chunkCount++;
					deleted = updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `"+table+"` WHERE "+orphanClause+" LIMIT "+CHUNK_SIZE);
					totalDeleted += deleted;
					toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ `"+table+"` chunk "+chunkCount+", "+Tools.doubleToString(deleted, 0, false, true)+" rows deleted (total "+Tools.doubleToString(totalDeleted, 0, false, true)+") ]---");
				} while (deleted == CHUNK_SIZE);

				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Done cleaning `"+table+"`, "+Tools.doubleToString(totalDeleted, 0, false, true)+" rows removed in total ]---");

			}
		}
		
		//Modify fields table
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Add columns to fields table ]---");
		updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `fields` ADD COLUMN `per_variant` tinyint(1) NOT NULL DEFAULT '0' COMMENT 'If true, this field is variant dependent (i.e. one value per variant).' AFTER `sql_datatype`");
		updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `fields` ADD COLUMN `per_gene` tinyint(1) NOT NULL DEFAULT '0' COMMENT 'If true, this field is gene dependent (i.e. one value per gene).' AFTER `per_variant`");
		updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `fields` ADD COLUMN `per_sample` tinyint(1) NOT NULL DEFAULT '0' COMMENT 'If true, this field is sample dependent (i.e. one value per sample).' AFTER `per_gene`");
		updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `fields` CHANGE COLUMN `sql_datatype` `sql_datatype` varchar(1200) NOT NULL COMMENT 'SQL datatype of field, use mainly for generating SQL of custom annotations'");
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Replace all fields and tags ]---");
		updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `fields`");
		updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `fields_tags`");
		for (String query : SqlGenerator.split(SqlGenerator.fillFields())) {
			updateAndPrint(Schema.HIGHLANDER, query);
		}
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Replace all field categories ]---");
		updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `field_categories`");
		for (String query : SqlGenerator.split(SqlGenerator.fillFieldCategories())) {
			updateAndPrint(Schema.HIGHLANDER, query);
		}

		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Delete all field analyses links ]---");
		updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `fields_analyses`");
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Recreate all field analyses links ]---");
		Category.fetchAvailableCategories(DB);
		Field.fetchAvailableFields(DB);
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()) {
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Linking fields to "+analysis+" ]---");
			List<Field> fieldsToInsert = new ArrayList<>();
			for(Field field : Field.getAvailableFields(false)) {
					boolean insert = false;
					if (field.getTableSuffix() == Suffix._custom_annotations_vargenes || field.getTableSuffix() == Suffix._custom_annotations_varsamples) {
						if (field.getSource().startsWith("AnnotSV") || field.getSource().startsWith("ExomeDepth")) {
							insert = (analysis.getVariantCaller() == VariantCaller.SV);
						}else if (field.getSource().startsWith("Mutect")) {
							insert = (analysis.getVariantCaller() == VariantCaller.MUTECT);
						}else if (field.getSource().startsWith("Highlander")) {
							insert = (analysis.getVariantCaller() == VariantCaller.TORRENT);
						}
					}else{
						if (field.getSource().startsWith("Ensembl") || field.getSource().startsWith("VEP")) {
							insert = (analysis.getVariantCaller() != VariantCaller.SV);
						}else if (field.getSource().startsWith("GATK")) {
							insert = (analysis.getVariantCaller() == VariantCaller.GATK);
						}else if (field.getSource().startsWith("Highlander") || field.getSource().startsWith("VCF")) {
							insert = true;
						}else {
							insert = (analysis.getVariantCaller() != VariantCaller.SV && analysis.getReference().getSpecies().equalsIgnoreCase("homo_sapiens"));
						}
						
					}
					if (insert) fieldsToInsert.add(field);
			}
			//Insert all fields from fieldsToInsert in one INSERT statement
			StringBuilder sb = new StringBuilder();
			sb.append("INSERT INTO `fields_analyses` VALUES ");
			for (Field field : fieldsToInsert) {
				sb.append("('").append(field).append("','").append(analysis).append("'),");
			}
			if (sb.length() > 0) {
				sb.setLength(sb.length() - 1); // Remove the trailing comma
				updateAndPrint(Schema.HIGHLANDER, sb.toString());
			}
		}
		Field.fetchAvailableFields(DB);

		//Remove unused references to avoid creating annotation tables for them
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Remove unused references ]---");
		updateAndPrint(Schema.HIGHLANDER, "DELETE r FROM `references` r LEFT JOIN `analyses` a USING(`reference`) WHERE a.`reference` IS NULL");

		
		//Create new main annotation tables linked to the samples
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Create new main annotation tables linked to the samples ]---");
		for (String query : SqlGenerator.split(SqlGenerator.createUserAnnotationsSamples())) {
			updateAndPrint(Schema.HIGHLANDER, query);
		}

		//Create new main annotation tables linked to the reference
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Create new main annotation tables linked to the reference ]---");
		for (Reference reference : Reference.getAvailableReferences()) {
			for (String query : SqlGenerator.split(SqlGenerator.createChromosomes(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createAlleles(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createVariants(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createGenes(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createVariantGenes(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createVariantSamples(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createVariantGenesSamples(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsIds(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsClinvar(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsConservation(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsGnomadg(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsGnomade(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsFreq(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsPreds(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsScores(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsSplicing(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsStrings(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsTexts(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createStaticAnnotationsTopo(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createGeneAnnotationsOthers(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createGeneAnnotationsScores(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createGeneAnnotationsExpression(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createGeneAnnotationsTexts(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createUserAnnotationsVariants(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			for (String query : SqlGenerator.split(SqlGenerator.createUserAnnotationsGenes(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			//Switch to last Ensembl version
			if (reference.getSpecies().equalsIgnoreCase("homo_sapiens") && reference.getGenomeVersion() == 38) {
				int maxEnsemblVersion = reference.getEnsemblVersion();
				String ensemblSchema = null;
				try (Results res = DB.select(Schema.HIGHLANDER, "SHOW DATABASES")) {
					while(res.next()){
						String db = res.getString(1);
						if (db.startsWith("homo_sapiens") && db.endsWith("38")) {
							String[] parse = db.split("_");
							int thisEnsemblVersion = -1;
							try {
								thisEnsemblVersion = Integer.parseInt(parse[parse.length-2]);
							}catch(NumberFormatException ex) {
								ex.printStackTrace();
							}
							if (thisEnsemblVersion > maxEnsemblVersion) {
								maxEnsemblVersion = thisEnsemblVersion;
								ensemblSchema = db;
							}
						}
					}
				}
				if (maxEnsemblVersion > reference.getEnsemblVersion()) {
					toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Switch to "+ensemblSchema+" for reference "+reference.getName()+" ]---");
					reference.updateSchema(Schema.ENSEMBL, ensemblSchema);
				}
			}
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate annotations for reference "+reference.getName()+" ]---");
			reference.setAlleles();
			reference.setChromosomes();
			reference.setGenes();
			reference.setEnsemblAnnotations();
		}
		
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Create user annotations evaluations archives tables ]---");
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			for (String query : SqlGenerator.split(SqlGenerator.createUserAnnotationsEvaluationsArchives(analysis))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
		}

		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Finding gene_symbol changes / deletions due to new Ensembl version ]---");
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			Set<String> missingGeneSymbols = new HashSet<>();
			for (String suffix : new String[]{"_user_annotations_evaluations", "_user_annotations_genes", "_user_annotations_variants"}) {
				try (Results res = DB.select(Schema.HIGHLANDER, 
						"SELECT DISTINCT(gene_symbol) FROM `"+analysis+suffix+"` old WHERE NOT EXISTS (SELECT 1 FROM "+Table.quoted(Suffix._genes, analysis)+" g WHERE g.gene_symbol = old.gene_symbol)")){
					while (res.next()) {
						missingGeneSymbols.add(res.getString(1));
					}
				}
			}

			// Build ensg -> newGeneSymbol map for ALL missing symbols in ONE query (instead of N queries)
			Map<String, String> oldToNew = new HashMap<>();
			Set<String> toDelete = new HashSet<>();
			// Resolve Ensembl gene id for every missing symbol 
			Map<String, String> symbolToEnsg = new HashMap<>();
			int countEnsgResolved = 0;
			for (String missingGeneSymbol : missingGeneSymbols) {
				String ensg = DBUtils.getEnsemblGene(analysis.getReference(), missingGeneSymbol);
				if (ensg != null) symbolToEnsg.put(missingGeneSymbol, ensg);
				countEnsgResolved++;
				if (countEnsgResolved % 100 == 0) {
					toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Resolved Ensembl gene id for "+countEnsgResolved+" of "+missingGeneSymbols.size()+" missing gene_symbols in "+analysis+" ]---");
				}
			}
			// Resolve ALL new gene_symbols for the collected ensg values in ONE query
			if (!symbolToEnsg.isEmpty()) {
				String ensgList = symbolToEnsg.values().stream().distinct()
						.map(e -> "'" + e + "'").collect(Collectors.joining(","));
				Map<String, String> ensgToNewSymbol = new HashMap<>();
				try (Results res = DB.select(Schema.HIGHLANDER,
						"SELECT gene_ensembl, gene_symbol FROM "+Table.quoted(Suffix._genes, analysis)+" WHERE gene_ensembl IN (" + ensgList + ")")) {
					while (res.next()) ensgToNewSymbol.put(res.getString(1), res.getString(2));
				}
				for (String oldSymbol : missingGeneSymbols) {
					String ensg = symbolToEnsg.get(oldSymbol);
					String newSymbol = (ensg != null) ? ensgToNewSymbol.get(ensg) : null;
					if (newSymbol != null) oldToNew.put(oldSymbol, newSymbol);
					else toDelete.add(oldSymbol);
				}
			}

			int countReplaced = oldToNew.size(), countDeleted = toDelete.size();

			if (!oldToNew.isEmpty()) {
				String inList = oldToNew.keySet().stream().map(s -> "'" + s + "'").collect(Collectors.joining(","));
				String caseExpr = oldToNew.entrySet().stream()
						.map(e -> "WHEN '" + e.getKey() + "' THEN '" + e.getValue() + "'")
						.collect(Collectors.joining(" "));
				for (String suffix : new String[]{"_user_annotations_evaluations", "_user_annotations_genes", "_user_annotations_variants"}) {
					updateAndPrint(Schema.HIGHLANDER,
							"UPDATE `" + analysis+suffix + "` SET gene_symbol = CASE gene_symbol " + caseExpr + " END "
									+ "WHERE gene_symbol IN (" + inList + ")");
				}
			}

			if (!toDelete.isEmpty()) {
				String inList = toDelete.stream().map(s -> "'" + s + "'").collect(Collectors.joining(","));
				Highlander.getDB().insert(Schema.HIGHLANDER,
						"INSERT INTO " + Table.quoted(Suffix._user_annotations_evaluations_archives, analysis) + " "
								+ "(`chr`,`pos`,`length`,`reference`,`alternative`,`gene_symbol`,`sample`,"
								+ "`evaluation`,`evaluation_username`,`evaluation_date`,`check_insilico`,`check_insilico_username`,`check_insilico_date`,"
								+ "`reporting`,`reporting_username`,`reporting_date`,`check_validated_variant`,`check_validated_variant_username`,`check_validated_variant_date`,"
								+ "`check_somatic_variant`,`check_somatic_variant_username`,`check_somatic_variant_date`,"
								+ "`check_segregation`,`check_segregation_username`,`check_segregation_date`,`evaluation_comments`,`evaluation_comments_username`,`evaluation_comments_date`,"
								+ "`history`,`archive_date`) "
								+ "SELECT `chr`,`pos`,`length`,`reference`,`alternative`,`gene_symbol`,p.`sample`,"
								+ "`evaluation`,`evaluation_username`,`evaluation_date`,`check_insilico`,`check_insilico_username`,`check_insilico_date`,"
								+ "`reporting`,`reporting_username`,`reporting_date`,`check_validated_variant`,`check_validated_variant_username`,`check_validated_variant_date`,"
								+ "`check_somatic_variant`,`check_somatic_variant_username`,`check_somatic_variant_date`,"
								+ "`check_segregation`,`check_segregation_username`,`check_segregation_date`,`evaluation_comments`,`evaluation_comments_username`,`evaluation_comments_date`,"
								+ "`history`, NOW() "
								+ "FROM " + Table.quoted(Suffix._user_annotations_evaluations, analysis) + " uae "
								+ "JOIN " + Table.quoted(Suffix.projects) + " p ON p.project_id = uae.project_id "
								+ "WHERE uae.gene_symbol IN (" + inList + ")"
						);
				for (String suffix : new String[]{"_user_annotations_evaluations", "_user_annotations_genes", "_user_annotations_variants"}) {
					updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `" + analysis+suffix + "` WHERE gene_symbol IN (" + inList + ")");
				}
			}

			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Finished renaming missing gene_symbols in " + analysis + " user annotations tables: " + countReplaced + " replaced, " + countDeleted + " deleted (evaluations archived in _user_annotations_evaluations_archives table) ]---");
		}

		//Fill Alleles tables
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			for (String oldTable : new String[] {"_static_annotations","_user_annotations_variants","_user_annotations_evaluations"}) {
				String sourceTable = analysis+oldTable;
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate "+Table.quoted(Suffix._alleles, analysis.getReference())+" with reference alleles from "+sourceTable+" ]---");
				updateAndPrint(Schema.HIGHLANDER, 
						"INSERT IGNORE INTO "+Table.quoted(Suffix._alleles, analysis.getReference())+" "
								+ "(`sequence`) "
								+ "SELECT DISTINCT(`reference`) "
								+ "FROM `"+sourceTable+"` "
								+ "WHERE `reference` NOT IN ('A','T','G','C','N','<INS>','<DEL>','<DUP>','<DIP>') "
						);			
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate "+Table.quoted(Suffix._alleles, analysis.getReference())+" with alternative alleles from "+sourceTable+" ]---");
				updateAndPrint(Schema.HIGHLANDER, 
						"INSERT IGNORE INTO "+Table.quoted(Suffix._alleles, analysis.getReference())+" "
								+ "(`sequence`) "
								+ "SELECT DISTINCT(`alternative`) "
								+ "FROM `"+sourceTable+"` "
								+ "WHERE `alternative` NOT IN ('A','T','G','C','N','<INS>','<DEL>','<DUP>','<DIP>') "
						);			
			}
		}
		
		//Fill Variants tables
		CHUNK_SIZE = 2_000_000L; 
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			for (String oldTable : new String[] {"_static_annotations","_user_annotations_variants","_user_annotations_evaluations"}) {
				String sourceTable = analysis+oldTable;
				long minPos = 0, maxPos = -1, chunkNum = 0;
				try (Results res = DB.select(Schema.HIGHLANDER, "SELECT MIN(`pos`), MAX(`pos`) FROM `"+sourceTable+"`")) {
					if (res.next()) {
						minPos = res.getLong(1);
						maxPos = res.getLong(2);
						chunkNum = (maxPos - minPos) / CHUNK_SIZE + 1;
					}
				}
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate "+Table.quoted(Suffix._variants, analysis.getReference())+" with variants from "+sourceTable+" (pos "+Tools.doubleToString(minPos, 0, false, true)+" -> "+Tools.doubleToString(maxPos, 0, false, true)+", chunks of "+Tools.doubleToString(CHUNK_SIZE, 0, false, true)+" bp) ]---");

				long chunkCount = 0;
				for (long start = minPos; start <= maxPos; start += CHUNK_SIZE) {
					chunkCount++;
					long end = Math.min(start + CHUNK_SIZE - 1, maxPos);
					toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ `"+sourceTable+"` chunk "+chunkCount+" of "+chunkNum+" (pos "+Tools.doubleToString(start, 0, false, true)+" -> "+Tools.doubleToString(end, 0, false, true)+") ]---");
					updateAndPrint(Schema.HIGHLANDER, 
							"INSERT IGNORE INTO "+Table.quoted(Suffix._variants, analysis.getReference())+" "
									+ "(`chr_id`, `pos`, `length`, `ref_allele_id`, `alt_allele_id`) "
									+ "SELECT DISTINCT `chr_id`, `pos`, `length`, `ref`.`allele_id`, `alt`.`allele_id` "
									+ "FROM `"+sourceTable+"` as `old` "
									+ "JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" ON `old`.`chr` = "+Table.quoted(Suffix._chromosomes, analysis.getReference())+".`chr` "
									+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS `ref` ON MD5(`old`.`reference`) = `ref`.`sequence_md5` "
									+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS `alt` ON MD5(`old`.`alternative`) = `alt`.`sequence_md5` "
									+ "WHERE `old`.`pos` BETWEEN "+start+" AND "+end+" "
							);		
				}	
			}
		}

		//Fill _variant_genes tables
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			for (String oldTable : new String[] {"_static_annotations","_user_annotations_variants","_user_annotations_evaluations"}) {
				String sourceTable = analysis+oldTable;
				long minPos = 0, maxPos = -1, chunkNum = 0;
				try (Results res = DB.select(Schema.HIGHLANDER, "SELECT MIN(`pos`), MAX(`pos`) FROM `"+sourceTable+"`")) {
					if (res.next()) {
						minPos = res.getLong(1);
						maxPos = res.getLong(2);
						chunkNum = (maxPos - minPos) / CHUNK_SIZE + 1;
					}
				}
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate "+Table.quoted(Suffix._variant_genes, analysis.getReference())+" with variants from "+sourceTable+" (pos "+Tools.doubleToString(minPos, 0, false, true)+" -> "+Tools.doubleToString(maxPos, 0, false, true)+") ]---");
				long chunkCount = 0;
				for (long start = minPos; start <= maxPos; start += CHUNK_SIZE) {
					chunkCount++;
					long end = Math.min(start + CHUNK_SIZE - 1, maxPos);
					toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ `"+sourceTable+"` chunk "+chunkCount+" of "+chunkNum+" (pos "+Tools.doubleToString(start, 0, false, true)+" -> "+Tools.doubleToString(end, 0, false, true)+") ]---");
					updateAndPrint(Schema.HIGHLANDER, 
							"INSERT IGNORE INTO "+Table.quoted(Suffix._variant_genes, analysis.getReference())+" "
									+ "(`variant_id`, `gene_id`) "
									+ "SELECT DISTINCT `var`.`variant_id`, `genes`.`gene_id` "
									+ "FROM `"+sourceTable+"` as `old` "
									+ "JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" AS `chrom` ON `old`.`chr` = `chrom`.`chr` "
									+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS `ref` ON MD5(`old`.`reference`) = `ref`.`sequence_md5` "
									+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS `alt` ON MD5(`old`.`alternative`) = `alt`.`sequence_md5` "
									+ "JOIN "+Table.quoted(Suffix._variants, analysis.getReference())+" AS `var` "
									+ "ON `chrom`.`chr_id` = `var`.`chr_id` "
									+ "AND `old`.`pos` = `var`.`pos` "
									+ "AND `old`.`length` = `var`.`length` "
									+ "AND `ref`.`allele_id` = `var`.`ref_allele_id` "
									+ "AND `alt`.`allele_id` = `var`.`alt_allele_id` "
									+ "JOIN "+Table.quoted(Suffix._genes, analysis.getReference())+" AS `genes` USING(`gene_symbol`) "
									+ "WHERE `old`.`pos` BETWEEN "+start+" AND "+end+" "
							);
				}
			}
		}

		//Create intermediate staging table for performances
		for (Reference reference : Reference.getAvailableReferences()){
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Create staging table `all_"+reference.getName()+"_variant_samples_nonpart` ]---");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `all_"+reference.getName()+"_variant_samples_nonpart`");
			updateAndPrint(Schema.HIGHLANDER, 
			"""
			CREATE TABLE `all_""" + reference.getName() + "_variant_samples_nonpart` (" + """
			`staging_id`  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
			`variant_id`  BIGINT UNSIGNED NOT NULL,
			`project_id`  INT UNSIGNED NOT NULL,
			PRIMARY KEY (`staging_id`)
			) ENGINE=InnoDB DEFAULT CHARSET=latin1 ROW_FORMAT=DYNAMIC;
			""");
		}
		
		//Populate staging table
		CHUNK_SIZE = 1_000_000L;
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			for (String oldTable : new String[] {"_sample_annotations","_user_annotations_evaluations"}) {
				String sourceTable = analysis+oldTable;
				String sourceId = switch(oldTable) {
					case "_sample_annotations" -> "variant_sample_id";
					case "_user_annotations_evaluations" -> "id";
					default -> throw new IllegalArgumentException("Unknown old table: " + oldTable);
				};
				long minPos = 0, maxPos = -1, chunkNum = 0;
				try (Results res = DB.select(Schema.HIGHLANDER, "SELECT MIN(`"+sourceId+"`), MAX(`"+sourceId+"`) FROM `"+sourceTable+"`")) {
					if (res.next()) {
						minPos = res.getLong(1);
						maxPos = res.getLong(2);
						chunkNum = (maxPos - minPos) / CHUNK_SIZE + 1;
					}
				}
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate `all_"+analysis.getReference()+"_variant_samples_nonpart` with variants from "+sourceTable+" ("+sourceId+" "+Tools.doubleToString(minPos, 0, false, true)+" -> "+Tools.doubleToString(maxPos, 0, false, true)+") ]---");
				long chunkCount = 0;
				for (long start = minPos; start <= maxPos; start += CHUNK_SIZE) {
					chunkCount++;
					long end = Math.min(start + CHUNK_SIZE - 1, maxPos);
					toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ `"+sourceTable+"` chunk "+chunkCount+" of "+chunkNum+" (pos "+Tools.doubleToString(start, 0, false, true)+" -> "+Tools.doubleToString(end, 0, false, true)+") ]---");
					updateAndPrint(Schema.HIGHLANDER, 
							"INSERT INTO `all_"+analysis.getReference()+"_variant_samples_nonpart` "
									+ "(`variant_id`, `project_id`) "
									+ "SELECT `var`.`variant_id`, `old`.`project_id` "
									+ "FROM `"+sourceTable+"` as `old` "
									+ "JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" AS `chrom` ON `old`.`chr` = `chrom`.`chr` "
									+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS `ref` ON MD5(`old`.`reference`) = `ref`.`sequence_md5` "
									+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS `alt` ON MD5(`old`.`alternative`) = `alt`.`sequence_md5` "
									+ "JOIN "+Table.quoted(Suffix._variants, analysis.getReference())+" AS `var` "
									+ "ON `chrom`.`chr_id` = `var`.`chr_id` "
									+ "AND `old`.`pos` = `var`.`pos` "
									+ "AND `old`.`length` = `var`.`length` "
									+ "AND `ref`.`allele_id` = `var`.`ref_allele_id` "
									+ "AND `alt`.`allele_id` = `var`.`alt_allele_id` "
									+ "WHERE `old`.`"+sourceId+"` BETWEEN "+start+" AND "+end+" "
							);
				}
			}
		}

		//Index staging tables for performances
		for (Reference reference : Reference.getAvailableReferences()){
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Index staging table `all_"+reference.getName()+"_variant_samples_nonpart` ]---");
			addIndexIfMissing("all_"+reference.getName()+"_variant_samples_nonpart", "idx_variant_project", "`variant_id`, `project_id`");
		}

		//Fill _variant_samples tables
		CHUNK_SIZE = 100_000L;
		for (Reference reference : Reference.getAvailableReferences()){
			String sourceTable = "all_"+reference.getName()+"_variant_samples_nonpart";
			long minPos = 0, maxPos = -1, chunkNum = 0;
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT MIN(`variant_id`), MAX(`variant_id`) FROM `"+sourceTable+"`")) {
				if (res.next()) {
					minPos = res.getLong(1);
					maxPos = res.getLong(2);
					chunkNum = (maxPos - minPos) / CHUNK_SIZE + 1;
				}
			}
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate "+Table.quoted(Suffix._variant_samples, reference)+" with variants from "+sourceTable+" (variant_id "+Tools.doubleToString(minPos, 0, false, true)+" -> "+Tools.doubleToString(maxPos, 0, false, true)+") ]---");
			long chunkCount = 0;
			for (long start = minPos; start <= maxPos; start += CHUNK_SIZE) {
				chunkCount++;
				long end = Math.min(start + CHUNK_SIZE - 1, maxPos);
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ `"+sourceTable+"` chunk "+chunkCount+" of "+chunkNum+" (pos "+Tools.doubleToString(start, 0, false, true)+" -> "+Tools.doubleToString(end, 0, false, true)+") ]---");
				updateAndPrint(Schema.HIGHLANDER, 
						"INSERT IGNORE INTO "+Table.quoted(Suffix._variant_samples, reference)+" "
								+ "(`variant_id`, `project_id`) "
								+ "SELECT DISTINCT variant_id, project_id "
								+ "FROM `"+sourceTable+"` "
								+ "WHERE variant_id BETWEEN "+start+" AND "+end+" "
						);
			}
		}

		//Drop staging tables
		for (Reference reference : Reference.getAvailableReferences()){
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Drop staging table `all_"+reference.getName()+"_variant_samples_nonpart` ]---");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE `all_"+reference.getName()+"_variant_samples_nonpart`");
		}

		//Fill _variant_genes_samples tables
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			for (String oldTable : new String[] {"_user_annotations_evaluations"}) {
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate "+Table.quoted(Suffix._variant_genes_samples, analysis.getReference())+" with variants from "+analysis+oldTable+" ]---");
				updateAndPrint(Schema.HIGHLANDER,
						"INSERT IGNORE INTO "+Table.quoted(Suffix._variant_genes_samples, analysis.getReference())+" "
								+ "(`variant_gene_id`, `variant_project_id`, `variant_id`, `gene_id`, `project_id`) "
								+ "SELECT `vg`.`variant_gene_id`, `vs`.`variant_project_id`, `var`.`variant_id`, `genes`.`gene_id`, `old`.`project_id` "
								+ "FROM `"+analysis+oldTable+"` as `old` "
								+ "JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" AS `chrom` ON `old`.`chr` = `chrom`.`chr` "
								+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS `ref` ON MD5(`old`.`reference`) = `ref`.`sequence_md5` "
								+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS `alt` ON MD5(`old`.`alternative`) = `alt`.`sequence_md5` "
								+ "JOIN "+Table.quoted(Suffix._variants, analysis.getReference())+" AS `var` "
										+ "ON `chrom`.`chr_id` = `var`.`chr_id` "
										+ "AND `old`.`pos` = `var`.`pos` "
										+ "AND `old`.`length` = `var`.`length` "
										+ "AND `ref`.`allele_id` = `var`.`ref_allele_id` "
										+ "AND `alt`.`allele_id` = `var`.`alt_allele_id` "
								+ "JOIN "+Table.quoted(Suffix._genes, analysis.getReference())+" AS `genes` USING(`gene_symbol`) "
								+ "JOIN "+Table.quoted(Suffix._variant_genes, analysis.getReference())+" AS `vg` "
										+ "ON `var`.`variant_id` = `vg`.`variant_id` "
										+ "AND `genes`.`gene_id` = `vg`.`gene_id` "
								+ "JOIN "+Table.quoted(Suffix._variant_samples, analysis.getReference())+" AS `vs` "
										+ "ON `var`.`variant_id` = `vs`.`variant_id` "
										+ "AND `old`.`project_id` = `vs`.`project_id` "
						);
			}
		}

		//Modify main annotation tables linked to the analysis
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			//Allele frequencies
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Dropping "+Table.quoted(Suffix._allele_frequencies, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS "+Table.quoted(Suffix._allele_frequencies, analysis)+"");
			for (String query : SqlGenerator.split(SqlGenerator.createAlleleFrequencies(analysis))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			
			//Allele frequencies per pathology
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Dropping "+Table.quoted(Suffix._allele_frequencies_per_pathology, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS "+Table.quoted(Suffix._allele_frequencies_per_pathology, analysis)+"");
			for (String query : SqlGenerator.split(SqlGenerator.createAlleleFrequenciesPerPathology(analysis))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}

			//User Annotations Evaluations
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Dropping unused indexes of "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" DROP KEY `variant_project`, DROP KEY `project`");
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Adding new primary key column of "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" ADD COLUMN `variant_gene_project_id` BIGINT UNSIGNED NULL");
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" with variant_project_id from "+Table.quoted(Suffix._variant_genes_samples, analysis.getReference())+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "UPDATE "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" AS old "
					+ "JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" AS chrom ON old.chr = chrom.chr "
					+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS ref ON MD5(old.reference) = ref.sequence_md5 "
					+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS alt ON MD5(old.alternative) = alt.sequence_md5 "
					+ "JOIN "+Table.quoted(Suffix._variants, analysis.getReference())+" AS var ON chrom.chr_id = var.chr_id AND old.pos = var.pos AND old.length = var.length AND ref.allele_id = var.ref_allele_id AND alt.allele_id = var.alt_allele_id "
					+ "JOIN "+Table.quoted(Suffix._genes, analysis.getReference())+" AS gene ON old.gene_symbol = gene.gene_symbol "
					+ "JOIN "+Table.quoted(Suffix._variant_genes_samples, analysis.getReference())+" AS vs ON vs.variant_id = var.variant_id AND vs.gene_id = gene.gene_id AND vs.project_id = old.project_id "
					+ "SET old.variant_gene_project_id = vs.variant_gene_project_id ");
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Removing duplicate entries from "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "CREATE INDEX tmp_idx_vgp ON "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" (variant_gene_project_id)");
			updateAndPrint(Schema.HIGHLANDER, "DELETE t1 FROM "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" t1 INNER JOIN "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" t2 ON t1.variant_gene_project_id = t2.variant_gene_project_id AND t1.id < t2.id");
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Changing primary key and dropping unused columns of "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" "
					+ "MODIFY `variant_gene_project_id` BIGINT UNSIGNED NOT NULL, "
					+ "DROP INDEX tmp_idx_vgp, "
					+ "DROP PRIMARY KEY, "
					+ "ADD PRIMARY KEY (`variant_gene_project_id`), "
					+ "DROP COLUMN `id`, DROP COLUMN `chr`, DROP COLUMN `pos`, "
					+ "DROP COLUMN `length`, DROP COLUMN `reference`, DROP COLUMN `alternative`, "
					+ "DROP COLUMN `gene_symbol`, DROP COLUMN `project_id`");			

			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Adding index to "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" ADD INDEX `evaluation` (`evaluation`)");
			
			//User Annotations Num Evaluations
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Rebuilding "+Table.quoted(Suffix._user_annotations_num_evaluations, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS "+Table.quoted(Suffix._user_annotations_num_evaluations, analysis)+"");
			for (String query : SqlGenerator.split(SqlGenerator.createUserAnnotationsNumEvaluations(analysis))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			DBUtils.rebuildUserAnnotationsNumEvaluations(analysis);
			
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Copy data from "+analysis+"_user_annotations_variants to "+Table.quoted(Suffix._user_annotations_variants, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "INSERT IGNORE INTO "+Table.quoted(Suffix._user_annotations_variants, analysis)+" (`variant_gene_id`, `username`, `variant_of_interest`, `variant_comments`) "
					+ "SELECT vg.variant_gene_id, old.`username`, old.`variant_of_interest`, old.`variant_comments` "
					+ "FROM `"+analysis+"_user_annotations_variants` AS old "
					+ "JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" AS chrom ON old.chr = chrom.chr "
					+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS ref ON MD5(old.reference) = ref.sequence_md5 "
					+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS alt ON MD5(old.alternative) = alt.sequence_md5 "
					+ "JOIN "+Table.quoted(Suffix._variants, analysis.getReference())+" AS var ON chrom.chr_id = var.chr_id AND old.pos = var.pos AND old.length = var.length AND ref.allele_id = var.ref_allele_id AND alt.allele_id = var.alt_allele_id "
					+ "JOIN "+Table.quoted(Suffix._genes, analysis.getReference())+" AS gene ON old.gene_symbol = gene.gene_symbol "
					+ "JOIN "+Table.quoted(Suffix._variant_genes, analysis.getReference())+" AS vg ON vg.variant_id = var.variant_id AND vg.gene_id = gene.gene_id");
			
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Copy data from "+analysis+"_user_annotations_genes to "+Table.quoted(Suffix._user_annotations_genes, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "INSERT IGNORE INTO "+Table.quoted(Suffix._user_annotations_genes, analysis)+" (`gene_id`, `username`, `gene_of_interest`, `gene_comments`) "
					+ "SELECT gene.gene_id, old.`username`, old.`gene_of_interest`, old.`gene_comments` "
					+ "FROM `"+analysis+"_user_annotations_genes` AS old "
					+ "JOIN "+Table.quoted(Suffix._genes, analysis.getReference())+" AS gene ON old.gene_symbol = gene.gene_symbol ");
			
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Copy data from "+analysis+"_user_annotations_samples to "+Table.quoted(Suffix.user_annotations_samples, analysis)+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "INSERT IGNORE INTO "+Table.quoted(Suffix.user_annotations_samples, analysis)+" (`project_id`, `username`, `sample_of_interest`, `sample_comments`) "
					+ "SELECT old.project_id, old.`username`, old.`sample_of_interest`, old.`sample_comments` "
					+ "FROM `"+analysis+"_user_annotations_samples` AS old ");
			
			//Sample annotations
			CHUNK_SIZE = 1_000_000L;
			String sourceTable = Table.get(Suffix._sample_annotations, analysis);
			
			//Dropping indexes first for performances (or the following DELETEs will be slower as they need to update the indexes)
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Dropping unused indexes of "+sourceTable+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `"+sourceTable+"` DROP KEY `private_variant`, DROP KEY `variant`, DROP KEY `project`, DROP KEY `gene_symbol`");
			//Adding new primary key column in the end of the table, nullable, for performances
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Adding new primary key column of "+sourceTable+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `"+sourceTable+"` ADD COLUMN `variant_project_id` BIGINT UNSIGNED NULL");
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Renaming some columns	of "+sourceTable+" ]---");
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `"+sourceTable+"` CHANGE `insert_date_sample` `insert_date` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP on update CURRENT_TIMESTAMP");
			
			long minPos = 0, maxPos = -1, chunkNum = 0;
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT MIN(`variant_sample_id`), MAX(`variant_sample_id`) FROM `"+sourceTable+"`")) {
				if (res.next()) {
					minPos = res.getLong(1);
					maxPos = res.getLong(2);
					chunkNum = (maxPos - minPos) / CHUNK_SIZE + 1;
				}
			}
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Populate `"+sourceTable+"` with variant_project_id from "+Table.quoted(Suffix._variant_samples, analysis.getReference())+" (variant_sample_id "+Tools.doubleToString(minPos, 0, false, true)+" -> "+Tools.doubleToString(maxPos, 0, false, true)+") ]---");
			long chunkCount = 0;
			for (long start = minPos; start <= maxPos; start += CHUNK_SIZE) {
				chunkCount++;
				long end = Math.min(start + CHUNK_SIZE - 1, maxPos);
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ `"+sourceTable+"` chunk "+chunkCount+" of "+chunkNum+" (pos "+Tools.doubleToString(start, 0, false, true)+" -> "+Tools.doubleToString(end, 0, false, true)+") ]---");
				updateAndPrint(Schema.HIGHLANDER, "UPDATE `"+sourceTable+"` AS old "
					+"JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" AS chrom ON old.chr = chrom.chr "
					+"JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS ref ON MD5(old.reference) = ref.sequence_md5 "
					+"JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS alt ON MD5(old.alternative) = alt.sequence_md5 "
					+"JOIN "+Table.quoted(Suffix._variants, analysis.getReference())+" AS var ON chrom.chr_id = var.chr_id AND old.pos = var.pos AND old.length = var.length AND ref.allele_id = var.ref_allele_id AND alt.allele_id = var.alt_allele_id "
					+"JOIN "+Table.quoted(Suffix._variant_samples, analysis.getReference())+" AS vs ON vs.variant_id = var.variant_id AND vs.project_id = old.project_id "
					+"SET old.variant_project_id = vs.variant_project_id "
					+"WHERE old.variant_sample_id BETWEEN "+start+" AND "+end);
			}
			//Deduplicate rows sharing the same variant_project_id (caused by overlapping gene_symbol)
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Adding temp index on variant_project_id of "+sourceTable+" for dedup performance ]---");
			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `"+sourceTable+"` ADD INDEX idx_variant_project_id_tmp (`variant_project_id`)");
			long minVpid = 0, maxVpid = -1;
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT MIN(`variant_project_id`), MAX(`variant_project_id`) FROM `"+sourceTable+"`")) {
				if (res.next()) {
					minVpid = res.getLong(1);
					maxVpid = res.getLong(2);
				}
			}
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Removing duplicate variant_project_id (gene_symbol overlap) from "+sourceTable+" (range "+Tools.doubleToString(minVpid, 0, false, true)+" -> "+Tools.doubleToString(maxVpid, 0, false, true)+") ]---");
			long dedupChunkNum = (maxVpid - minVpid) / CHUNK_SIZE + 1;
			long dedupChunkCount = 0;
			for (long start = minVpid; start <= maxVpid; start += CHUNK_SIZE) {
				dedupChunkCount++;
				long end = Math.min(start + CHUNK_SIZE - 1, maxVpid);
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ `"+sourceTable+"` dedup chunk "+dedupChunkCount+" of "+dedupChunkNum+" (variant_project_id "+Tools.doubleToString(start, 0, false, true)+" -> "+Tools.doubleToString(end, 0, false, true)+") ]---");
				updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `"+sourceTable+"` WHERE `variant_sample_id` IN ("
						+ "SELECT `variant_sample_id` FROM ("
						+ "SELECT `variant_sample_id`, ROW_NUMBER() OVER (PARTITION BY `variant_project_id` ORDER BY `variant_sample_id`) AS rn "
						+ "FROM `"+sourceTable+"` "
						+ "WHERE `variant_project_id` BETWEEN "+start+" AND "+end
						+ ") t WHERE rn > 1)");
			}
			
			//Removing rows with null variant_project_id
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT COUNT(*) FROM `"+sourceTable+"` WHERE `variant_project_id` IS NULL")) {
				if (res.next()) {
					long nullCount = res.getLong(1);
					if (nullCount > 0) {
						toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ "+nullCount+" rows of "+sourceTable+" have NULL variant_project_id, meaning some variants have not been created, which should not happen. ]---");
						try (Results res2 = DB.select(Schema.HIGHLANDER, "SELECT `chr`, `pos`, `reference`, `alternative`, `gene_symbol` FROM `"+sourceTable+"` WHERE `variant_project_id` IS NULL")) {
							while (res2.next()) {
								toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ NULL variant_project_id row: chr="+res2.getString(1)+", pos="+res2.getLong(2)+", reference="+res2.getString(3)+", alternative="+res2.getString(4)+", gene_symbol="+res2.getString(5)+" ]---");
							}
							toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Those rows will be deleted. PLEASE CHECK THAT IT IS OK FOR YOU !!!!! ]---");
							updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `"+sourceTable+"` WHERE `variant_project_id` IS NULL");
						}
					}
				}
			}

			updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `"+sourceTable+"` DROP INDEX idx_variant_project_id_tmp");

			try {
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Changing primary key and dropping unused columns of "+sourceTable+" ]---");
				updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE `"+sourceTable+"` "
						+ "MODIFY `variant_project_id` BIGINT UNSIGNED NOT NULL, "
						+ "DROP PRIMARY KEY, "
						+ "ADD PRIMARY KEY (`variant_project_id`), "
						+ "DROP COLUMN `variant_sample_id`, DROP COLUMN `chr`, DROP COLUMN `pos`, "
						+ "DROP COLUMN `length`, DROP COLUMN `reference`, DROP COLUMN `alternative`, "
						+ "DROP COLUMN `gene_symbol`, DROP COLUMN `project_id`;");				
			}catch(Exception ex) {
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ This ALTER TABLE on huge tables can be longer than some timeout. But query generally go to the end on MySQL side. Please check that "+sourceTable+" has its new variant_project_id primary key and old columns are deleted ]---");
				toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Error message: "+ex.getMessage()+" ]---");
			}

		}
		
		//Split custom annotations
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Create custom annotation tables linked to the reference ]---");
		for (Reference reference : Reference.getAvailableReferences()) {
			for (String query : SqlGenerator.split(SqlGenerator.createCustomAnnotationsVarGenes(reference))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}			
			List<Field> customFields = new ArrayList<>();
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT DISTINCT(`field`) FROM `fields_analyses` JOIN analyses USING(analysis) JOIN `fields` USING(`field`) WHERE `reference` = '"+reference.getName()+"' AND `table` = '_custom_annotations_vargenes'")){
				while(res.next()){
					String field = res.getString(1);
					Field f = Field.getField(field);
					if(f != null){
						customFields.add(f);
					}
				}
			}
			for (String query : SqlGenerator.split(SqlGenerator.addColumnsToCustomAnnotationsVarGenes(reference, customFields))) {
				if (query.length() > 0) {
					updateAndPrint(Schema.HIGHLANDER, query);
				}
			}
		}
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Create custom annotation tables linked to the analysis ]---");
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			for (String query : SqlGenerator.split(SqlGenerator.createCustomAnnotationsVarSamples(analysis))) {
				updateAndPrint(Schema.HIGHLANDER, query);
			}
			List<Field> customFields = new ArrayList<>();
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT DISTINCT(`field`) FROM `fields_analyses` JOIN analyses USING(analysis) JOIN `fields` USING(`field`) WHERE `analysis` = '"+analysis+"' AND `table` = '_custom_annotations_varsamples'")){
				while(res.next()){
					String field = res.getString(1);
					Field f = Field.getField(field);
					if(f != null){
						customFields.add(f);
					}
				}
			}
			for (String query : SqlGenerator.split(SqlGenerator.addColumnsToCustomAnnotationsVarSamples(analysis, customFields))) {
				if (query.length() > 0) {
					updateAndPrint(Schema.HIGHLANDER, query);
				}
			}
		}
		
		//Copy data from old custom annotation tables to new custom annotations tables linked to the reference
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Copy data from "+analysis+"_custom_annotations to "+Table.quoted(Suffix._custom_annotations_vargenes, analysis)+" ]---");
			List<Field> customFields = new ArrayList<>();
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT DISTINCT(`field`) FROM `fields_analyses` JOIN analyses USING(analysis) JOIN `fields` USING(`field`) WHERE `analysis` = '"+analysis+"' AND `table` = '_custom_annotations_vargenes'")){
				while(res.next()){
					String field = res.getString(1);
					Field f = Field.getField(field);
					if(f != null){
						customFields.add(f);
					}
				}
			}
			if (!customFields.isEmpty()) {
				String customFieldsList = "";
				for (Field f : customFields) {
					customFieldsList += ", `" + f.getName() + "`";
				}
				String customFieldsListWithTable = customFieldsList.replaceAll(", `", ", old.`");
				updateAndPrint(Schema.HIGHLANDER, "INSERT IGNORE INTO "+Table.quoted(Suffix._custom_annotations_vargenes, analysis)+" (`variant_gene_id`"+customFieldsList+") "
						+ "SELECT vg.variant_gene_id"+customFieldsListWithTable+" "
						+ "FROM `"+analysis+"_custom_annotations` AS old "
						+ "JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" AS chrom ON old.chr = chrom.chr "
						+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS ref ON MD5(old.reference) = ref.sequence_md5 "
						+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS alt ON MD5(old.alternative) = alt.sequence_md5 "
						+ "JOIN "+Table.quoted(Suffix._variants, analysis.getReference())+" AS var ON chrom.chr_id = var.chr_id AND old.pos = var.pos AND old.length = var.length AND ref.allele_id = var.ref_allele_id AND alt.allele_id = var.alt_allele_id "
						+ "JOIN "+Table.quoted(Suffix._genes, analysis.getReference())+" AS gene ON old.gene_symbol = gene.gene_symbol "
						+ "JOIN "+Table.quoted(Suffix._variant_genes, analysis.getReference())+" AS vg ON vg.variant_id = var.variant_id AND vg.gene_id = gene.gene_id");				
			}
		}

		//Copy data from old custom annotations to new custom annotations tables linked to the analysis
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Copy data from "+analysis+"_custom_annotations to "+Table.quoted(Suffix._custom_annotations_varsamples, analysis)+" ]---");
			List<Field> customFields = new ArrayList<>();
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT DISTINCT(`field`) FROM `fields_analyses` JOIN analyses USING(analysis) JOIN `fields` USING(`field`) WHERE `analysis` = '"+analysis+"' AND `table` = '_custom_annotations_varsamples'")){
				while(res.next()){
					String field = res.getString(1);
					Field f = Field.getField(field);
					if(f != null){
						customFields.add(f);
					}
				}
			}
			if (!customFields.isEmpty()) {
				String customFieldsList = "";
				for (Field f : customFields) {
					customFieldsList += ", `" + f.getName() + "`";
				}
				String customFieldsListWithTable = customFieldsList.replaceAll(", `", ", old.`");
				updateAndPrint(Schema.HIGHLANDER, "INSERT IGNORE INTO "+Table.quoted(Suffix._custom_annotations_varsamples, analysis)+" (`variant_project_id`"+customFieldsList+") "
						+ "SELECT vg.variant_project_id"+customFieldsListWithTable+" "
						+ "FROM `"+analysis+"_custom_annotations` AS old "
						+ "JOIN "+Table.quoted(Suffix._chromosomes, analysis.getReference())+" AS chrom ON old.chr = chrom.chr "
						+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS ref ON MD5(old.reference) = ref.sequence_md5 "
						+ "JOIN "+Table.quoted(Suffix._alleles, analysis.getReference())+" AS alt ON MD5(old.alternative) = alt.sequence_md5 "
						+ "JOIN "+Table.quoted(Suffix._variants, analysis.getReference())+" AS var ON chrom.chr_id = var.chr_id AND old.pos = var.pos AND old.length = var.length AND ref.allele_id = var.ref_allele_id AND alt.allele_id = var.alt_allele_id "
						+ "JOIN "+Table.quoted(Suffix._variant_samples, analysis.getReference())+" AS vg ON vg.variant_id = var.variant_id AND vg.project_id = old.project_id");				
			}
		}

		
		//Update users_data to take into account most of the structural modifications
		toConsole("---[ Update users_data to take into account some field name modifications ]---");
		updateAndPrint(Schema.HIGHLANDER, "DELETE FROM `users_data` WHERE INSTR(`key`,'POSITION|') > 0 OR INSTR(`key`,'VISIBLE|') > 0 OR INSTR(`key`,'WIDTH|') > 0");

		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomad_wes','gnomade')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomad_wgs','gnomadg')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomade_popmax_ac','gnomade_ac_grpmax')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomade_popmax_af','gnomade_af_grpmax')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomade_popmax_nhomalt','gnomade_nhomalt_grpmax')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomadg_popmax_ac','gnomadg_ac_grpmax')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomadg_popmax_af','gnomadg_af_grpmax')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomadg_popmax_nhomalt','gnomadg_nhomalt_grpmax')");

		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'dbsnp_id','existing_variation')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'ancestral_allele_altai_neandertal','ancestral_allele')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'deogen_pred','deogen2_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'deogen_rankscore','deogen2_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'deogen_score','deogen2_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'eigen_pc_phred','eigen-pc-phred_coding')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'eigen_pc_raw','eigen-pc-raw_coding')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'eigen_pc_raw_rankscore','eigen-pc-raw_coding_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'eigen_phred','eigen-phred_coding')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'eigen_rankscore','eigen-raw_coding_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'eigen_raw','eigen-raw_coding')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'fathmm_xf_pred','fathmm-xf_coding_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'fathmm_xf_rankscore','fathmm-xf_coding_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'fathmm_xf_score','fathmm-xf_coding_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_all','gene_damage_prediction_all_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_all_cancer','gene_damage_prediction_all_cancer_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_all_mendelian','gene_damage_prediction_all_mendelian_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_all_pid','gene_damage_prediction_all_pid_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_cancer_dominant','gene_damage_prediction_cancer_dominant_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_cancer_recessive','gene_damage_prediction_cancer_recessive_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_mendelian_ad','gene_damage_prediction_mendelian_ad_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_mendelian_ar','gene_damage_prediction_mendelian_ar_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_pid_ad','gene_damage_prediction_pid_ad_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gene_damage_prediction_pid_ar','gene_damage_prediction_pid_ar_disease_causing_genes')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'cds_strand','strand')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'hgvs_dna_vep','hgvs_dna')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'hgvs_protein_vep','hgvs_protein')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'refcodon','codons')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomad_pli','gnomad_lof_pLI')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomad_pnull','gnomad_lof_pNull')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'gnomad_prec','gnomad_lof_pRec')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'ccds_id','ccds')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'Interpro_domain','interpro_domain')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'lists2_pred','list-s2_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'lists2_rankscore','list-s2_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'lists2_score','list-s2_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutation_assessor_pred','mutationassessor_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutation_assessor_rankscore','mutationassessor_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutation_assessor_score','mutationassessor_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutation_taster_model','mutationtaster_model')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutation_taster_pred','mutationtaster_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutation_taster_rankscore','mutationtaster_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutation_taster_score','mutationtaster_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutpred_rankscore','mutpred2_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutpred_score','mutpred2_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'mutpred_top5_features','mutpred2_top5_mechanisms')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phastcons_100way_vertebrate','phastcons100way_vertebrate')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phastcons_100way_vertebrate_rankscore','phastcons100way_vertebrate_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phastcons_17way_primate','phastcons17way_primate')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phastcons_17way_primate_rankscore','phastcons17way_primate_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phastcons_30way_mammalian','phastcons470way_mammalian')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phastcons_30way_mammalian_rankscore','phastcons470way_mammalian_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phylop_100way_vertebrate','phylop100way_vertebrate')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phylop_100way_vertebrate_rankscore','phylop100way_vertebrate_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phylop_17way_primate','phylop17way_primate')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phylop_17way_primate_rankscore','phylop17way_primate_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phylop_30way_mammalian','phylop470way_mammalian')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'phylop_30way_mammalian_rankscore','phylop470way_mammalian_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'polyphen_hdiv_pred','polyphen2_hdiv_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'polyphen_hdiv_rankscore','polyphen2_hdiv_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'polyphen_hdiv_score','polyphen2_hdiv_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'polyphen_hvar_pred','polyphen2_hvar_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'polyphen_hvar_rankscore','polyphen2_hvar_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'polyphen_hvar_score','polyphen2_hvar_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'primate_ai_pred','primateai_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'primate_ai_rankscore','primateai_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'primate_ai_score','primateai')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'provean_rankscore','provean_converted_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'revel_score','revel')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'splicing_ada_score','ada_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'splicing_rf_score','rf_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'sift_rankscore','sift_converted_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'sift_4g_pred','sift4g_pred')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'sift_4g_rankscore','sift4g_converted_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'sift_4g_score','sift4g_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'vest_rankscore','vest4_rankscore')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'vest_score','vest4_score')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'transcript_ensembl','feature_id')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'transcript_refseq_mrna','mane_select')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'transcript_uniprot_id','uniprot_isoform')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'exon_intron_rank','exon')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'snpeff_effect','consequence_highest')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'snpeff_impact','impact')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `users_data` SET `value` = REPLACE(`value`,'snpeff_all_effects','consequence')");
		
		//gnomad global rename causes this ANNOTSV field to need a rename too
		updateAndPrint(Schema.HIGHLANDER, "ALTER TABLE "+Table.quoted(Suffix._custom_annotations_vargenes, Reference.getReference("GRCh38"))+" CHANGE COLUMN `gnomad_sv_popmax_af` `gnomad_sv_af_grpmax` DOUBLE DEFAULT NULL");

		toConsole("---[ Update default columns for each analysis ]---");
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			analysis.setDefaultColumns();
		}
		
		toConsole("---[ Update external links ]---");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `external_links` SET `url` = 'https://rgc-research.regeneron.com/me/variant/[chr_grch38]:[pos_grch38]:[reference]:[alternative]' WHERE (`name` = 'RGC Million Exome')");
		updateAndPrint(Schema.HIGHLANDER, "UPDATE `external_links` SET `url` = 'https://teide.charite.de/MTc2021/ChrPos102.cgi?chromosome=[chr_grch37]&position=[pos_grch37]&ref=[reference]&alt=[alternative]' WHERE (`name` = 'Mutation Taster')");
		

		//TODO 18 - à faire quand tout est en ordre
		//Old tables are not used anymore 
		toConsole("(" + df.format(System.currentTimeMillis()) + ") ---[ Delete old tables that are not used anymore ]---");
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()){
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+analysis+"_coverage`");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+analysis+"_coverage_regions`");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+analysis+"_custom_annotations`");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+analysis+"_gene_annotations`");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+analysis+"_static_annotations`");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+analysis+"_user_annotations_genes`");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+analysis+"_user_annotations_samples`");
			updateAndPrint(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+analysis+"_user_annotations_variants`");
		}

	}

}
