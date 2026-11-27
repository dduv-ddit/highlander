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

import be.uclouvain.ngs.highlander.database.HighlanderDatabase.Schema;

/**
* @author Raphael Helaers
*/

public class Version_Development extends Version {

	public Version_Development() {
		super("2000");
	}

	
	@Override
	protected void makeUpdate() throws Exception {

		updateAndPrint(Schema.HIGHLANDER, "SET SESSION sql_log_bin=0");
		long CHUNK_SIZE = 2_000_000L;
		DateFormat df = new SimpleDateFormat("dd-MM-yyyy - HH:mm:ss");

		
		/* TO RESET fields and categories using SQLGenerator.fillFields()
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
		*/

		//TODO 18 - Remplir les _static_annotations qui passent de analysis à reference
		/*
		 * nécessite de générer un énorme VCF (1 par chromosome) avec tous les variants de toutes les analyses d'une même référence, puis d'annoter avec VEP et de remplir les tables static_annotations de chaque reference
		 * java -jar -Xmx${MEM} -Duser.dir=$(dirname "${DBUPDATER}") $DBUPDATER --tool annotations --genome $REFERENCE --vcf $VCF --caller $CALLER --verbose
		 */				
		//TODO 18 - pour les fréquences mieux vaut vider les tables, et les reremplir avec finalstats pour éviter tout variant "manquant" dans static_annotations qui n'aurait pas son nouvel identifiant -> faire un final_stats qui suit les imports statiques

		
		//TODO 18 - how to set up annotations from files (gnomad, dbnsfp, phenoOrtho) ? -> By hand at the end, because we have a button to do it in the reference management interface and it's easier to select the files
		
		//TODO 18 - coverage -- bien voir l'alternative avant d'effacer les tables
		
		System.exit(0);

	}

}
