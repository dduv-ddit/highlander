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

package be.uclouvain.ngs.highlander.datatype;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import be.uclouvain.ngs.highlander.database.Field;
import be.uclouvain.ngs.highlander.database.Field.Aloft;
import be.uclouvain.ngs.highlander.database.Field.Confidence;
import be.uclouvain.ngs.highlander.database.Field.ImpactPrediction;

/**
* @author Raphael Helaers
*/

public class VEP {
	private final String[] headers;
	private final String[] csq;
	
	private static final Map<String, Set<Field>> VEP_HEADER_TO_FIELD = buildVepHeaderMap(); //Some VEP columns are divided in multiple database fields

	private static Map<String, Set<Field>> buildVepHeaderMap() {
		Map<String, Set<Field>> map = new HashMap<>();
		for (Field field : Field.getAvailableFields(false)) {
			if (field.isVEPAnnotation()) {
				map.computeIfAbsent(field.getVEPAnnotationHeader(), k -> new HashSet<>()).add(field);
			}
		}
		return map;
	}

	public VEP(String[] headers, String[] csq) {
		this.headers = headers;
		this.csq = csq;
	}

	public String get(Field field) throws Exception {
		if (!field.isVEPAnnotation()) {
			throw new Exception("Field is not a VEP annotation");
		}
		return get(field.getVEPAnnotationHeader());
	}
	
	public String get(String header) throws Exception {
		for (int i = 0; i < headers.length; i++) {
			if (headers[i].equals(header)) {
				return csq[i];
			}
		}
		return null;
	}

	/*
	 * Consider we are using this dbNSFP_replacement_logic file:
	 * 
	 * colname from to
	 * default ; ,
	 * default | §
	 * Interpro_domain , -
	 * Interpro_domain ; ,
	 * Interpro_domain | §
	 *
	 * Would be better to replace with %XX as specified in VCF format (VEP does it for its fields like HGVS notation, but plugins don't seem to do it).
	 * If it doesn't change in the future, a better dbNSFP_replacement_logic would be
	 * 
	 * colname from to
	 * default ; %3B
	 * default | %7C
	 * default , %2C
	 * 
	 */
	public Map<Field, Object> getAll(Gene gene) throws Exception {
		Map<Field, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < headers.length; i++) {
			if (VEP_HEADER_TO_FIELD.get(headers[i]) == null) {
				//System.out.println("A VEP header `" + headers[i] + "` is not mapped to any database field");
				continue;
			}
			for (Field field : VEP_HEADER_TO_FIELD.get(headers[i])) {
				String value = (i < csq.length) ? csq[i] : null;
				//System.out.println("VEP field `" + field + "` value = '" + value + "'");
				if (!isNoValue(value)) {
					if (field.hasSplittedAnnotations()) {
						//System.out.println("VEP field `" + field + "` value = '" + value + "' with splitted annotations sep " + field.getSplittedAnnotationsSeparator() + " at pos " + field.getSplittedAnnotationsPosition());
						value = value.split(Pattern.quote(field.getSplittedAnnotationsSeparator()))[field.getSplittedAnnotationsPosition() - 1];
						if (field.getSplittedAnnotationsSeparator().equals("(")) {
							value = value.replaceAll("\\)", "");
						}
					} else if (field.hasMultipleAnnotations()) {
						value = getMultipleAnnotationsValue(value, field, gene);
					}				
				}
				if (field.getName().startsWith("aloft") && value != null) {
					value = value.split("§")[0]; //ALOFT predictions can have multiple values per transcript, but can only store one value per transcript, so we keep only the first one
				}
				setFieldValue(map, field, value);
				if (field.equals(Field.consequence)) {
					map.put(Field.consequence_highest, Consequence.getHighestConsequence(value));
				}
				//if (field.getName().equals("mavedb_score")) System.out.println("VEP field `" + field + "` value = '" + value + "' --> " + map.get(field));
			}
		}
		return map;
	}

	private boolean isNoValue(String value) {
		return value == null || value.length() == 0 || value.equals(".") || value.equals("-") || value.equals("NULL");
		
	}

	/**
	 * Add an entry from a VEP columns to the given field
	 *  
	 * @param field
	 * @param value
	 */
	private void setFieldValue(Map<Field, Object> entries, Field field, String value) {
		if (isNoValue(value)) {
			entries.put(field, null);
		}else {
			if (field.getFieldClass() == String.class) {
				int fieldMaxSize = Integer.MAX_VALUE;
				if (field.getSqlDatatype().contains("VARCHAR")) {
					fieldMaxSize = field.getSqlDatatype().replaceAll("VARCHAR\\(", "").replaceAll("\\)", "").trim().isEmpty() ? Integer.MAX_VALUE : Integer.parseInt(field.getSqlDatatype().replaceAll("VARCHAR\\(", "").replaceAll("\\)", "").trim());
				}
				if (value.length() > fieldMaxSize) {
					System.err.println("VEP field `" + field + "` value `" + value + "` is too long (" + value.length() + " > " + fieldMaxSize + "), truncating");
					value = value.substring(0, fieldMaxSize-3) + "..."; //Truncate value to fit in database field, and add "..." to indicate truncation
				}
				entries.put(field, value);
			}else if (field.getFieldClass() == Double.class){
				try {
					entries.put(field, Double.parseDouble(value));
				} catch(NumberFormatException e) {
					entries.put(field, null);
				}
			}else if (field.getFieldClass() == Integer.class){
				try {
					int valueInt = Integer.parseInt(value);
					switch(field.getSqlDatatype()) {
					case "TINYINT":
						if (valueInt < -128 ) {
							valueInt = -128;
						}else if (valueInt > 127) {
							valueInt = 127;
						}
						break;
					case "TINYINT UNSIGNED":
						if (valueInt < 0 ) {
							valueInt = 0;
						}else if (valueInt > 255) {
							valueInt = 255;
						}
						break;
					case "SMALLINT":
						if (valueInt < -32768 ) {
							valueInt = -32768;
						}else if (valueInt > 32767) {
							valueInt = 32767;
						}
						break;
					case "SMALLINT UNSIGNED":
						if (valueInt < 0 ) {
							valueInt = 0;
						}else if (valueInt > 65535) {
							valueInt = 65535;
						}
						break;
					case "MEDIUMINT":
						if (valueInt < -8388608 ) {
							valueInt = -8388608;
						}else if (valueInt > 8388607) {
							valueInt = 8388607;
						}
						break;
					case "MEDIUMINT UNSIGNED":
						if (valueInt < 0 ) {
							valueInt = 0;
						}else if (valueInt > 16777215) {
							valueInt = 16777215;
						}
						break;
					}
					entries.put(field, valueInt);						
				} catch(NumberFormatException e) {
					try {
						//Regeneron AC and AN are presented as decimal for proportional ancestry weighting and probabilistic genotype dosage modelling.
						double valueDouble = Double.parseDouble(value);
						entries.put(field, Math.toIntExact(Math.round(valueDouble)));
					} catch(NumberFormatException e2) {
						entries.put(field, null);
					}
				}
			}else if (field.getFieldClass() == Long.class){
				try {
					entries.put(field, Long.parseLong(value));
				} catch(NumberFormatException e) {
					entries.put(field, null);
				}
			}else if (field.getFieldClass() == OffsetDateTime.class){
				try {
					entries.put(field, OffsetDateTime.parse(value));
				} catch(IllegalArgumentException e) {
					entries.put(field, null);
				}
			}else if (field.getFieldClass() == Boolean.class){
				entries.put(field, switch (value.toLowerCase()) {
				case "true", "1", "yes", "y", "nmd_escaping_variant" -> true;
				default -> false;
				});
			}else if (field.getFieldClass().isEnum()){
				Object enumValue = null;
				for (Object val : field.getFieldClass().getEnumConstants()){
					if(value.equals(val.toString())) {
						enumValue = val;
						break;
					}
				}
				if (enumValue == null) {
					enumValue = switch(field.getName()) {
					case "am_class" -> switch(value.toLowerCase()) {
						case "likely_pathogenic" -> ImpactPrediction.DAMAGING;
						case "ambiguous" -> ImpactPrediction.AMBIGUOUS;
						case "likely_benign" -> ImpactPrediction.TOLERATED;
					default -> null;
					};
					case "carol_pred","condel_pred" -> switch(value.toLowerCase()) {
						case "deleterious" -> ImpactPrediction.DAMAGING;
						case "neutral" -> ImpactPrediction.TOLERATED;
					default -> null;
					};
					case "eve_class" -> switch(value.toLowerCase()) {
						case "pathogenic" -> ImpactPrediction.DAMAGING;
						case "uncertain" -> ImpactPrediction.AMBIGUOUS;
						case "benign" -> ImpactPrediction.TOLERATED;
					default -> null;
					};
					case "bayesdel_addaf_pred","bayesdel_noaf_pred",
						"clinpred_pred","deogen2_pred","esm1b_pred","list-s2_pred",
						"m-cap_pred","metalr_pred","metarnn_pred","metasvm_pred",
						"primateai_pred","sift_pred","sift4g_pred" -> switch(value.toUpperCase()) {
						case "D" -> ImpactPrediction.DAMAGING;
						case "T" -> ImpactPrediction.TOLERATED;
						default -> null;
					};
					case "provean_pred","fathmm-xf_coding_pred" -> switch(value.toUpperCase()) {
						case "D" -> ImpactPrediction.DAMAGING;
						case "N" -> ImpactPrediction.TOLERATED;
						default -> null;
					};
					case "polyphen2_hdiv_pred","polyphen2_hvar_pred" -> switch(value.toUpperCase()) {
						case "D" -> ImpactPrediction.DAMAGING;
						case "P" -> ImpactPrediction.AMBIGUOUS;
						case "B" -> ImpactPrediction.TOLERATED;
						default -> null;
					};
					case "mutationassessor_pred" -> switch(value.toUpperCase()) {
						case "H","M" -> ImpactPrediction.DAMAGING; 
						case "L","N" -> ImpactPrediction.TOLERATED; 
						default -> null;
					};
					case "mutationtaster_pred" -> switch(value.toUpperCase()) {
						case "A","D" -> ImpactPrediction.DAMAGING; 
						case "N","P" -> ImpactPrediction.TOLERATED; 
						default -> null;
					};
					case "mutpred2_pred" -> switch(value.toUpperCase()) {
						case "PS","PM","PP" -> ImpactPrediction.DAMAGING;
						case "UC" -> ImpactPrediction.AMBIGUOUS;
						case "BP","BM","BS" -> ImpactPrediction.TOLERATED;
						default -> null;
					};
					case "aloft_pred" -> switch(value.toUpperCase()) {
						case "DOMINANT" -> Aloft.DOMINANT;
						case "RECESSIVE" -> Aloft.RECESSIVE;
						case "TOLERANT" -> Aloft.TOLERANT;
						default -> null;
					};
					case "aloft_confidence" -> switch(value.toUpperCase()) {
						case "HIGH" -> Confidence.HIGH;
						case "LOW" -> Confidence.LOW;
						default -> null;
					};
					//case "consensusvep_cvep" -> switch(value) {normalement OK c'est Pathogenicity}
					default -> null;
					};
				}
				entries.put(field, enumValue);
			}
		}
	}
	
	private String getMultipleAnnotationsValue(String fieldValues, Field field, Gene gene) throws Exception {
		String indexField = field.getMultipleAnnotationsField();
		String[] fieldValuesArray = fieldValues.split(Pattern.quote(field.getMultipleAnnotationsSeparator()));
		if (field.hasMaxAnnotations()) {
			double maxValue = -Double.MIN_VALUE;
			for (String stringValue : fieldValuesArray) {
				try {
					double value = Double.parseDouble(stringValue);
					if (value > maxValue) {
						maxValue = value;
					}
				} catch (NumberFormatException e) {
					// Ignore non-numeric values
				}
			}
			if (maxValue != -Double.MIN_VALUE) {
				return String.valueOf(maxValue);
			}else {
				throw new Exception("Field " + field + " has multiple values "+Arrays.toString(fieldValuesArray)+" and the maximum needs to be selected, but no numeric values were found");
			}
		}
		String indexValues = get(indexField);
		if (indexValues == null) {
			throw new Exception("Field " + field + " has multiple values "+Arrays.toString(fieldValuesArray)+" and needs CSQ column " + indexField + " but it was not found in VEP annotations.");
		}
		String[] indexValuesArray = indexValues.split(Pattern.quote(field.getMultipleAnnotationsSeparator()));
		if (fieldValuesArray.length == 1) return fieldValuesArray[0]; //Don't sweat it if there is only one value, even if multiple index values are present ...
		if (indexValuesArray.length != fieldValuesArray.length && field.getName().contains("interpro")) {
			/* Interpro uses separation caracters like , or ; INSIDE the fields values ...
			 * Sodium/solute symporter|Na(+)/glucose cotransporter SGLT4 and related proteins; solute-binding domain;Sodium/solute symporter|Na(+)/glucose cotransporter SGLT4 and related proteins; solute-binding domain;Sodium/solute symporter|Na(+)/glucose cotransporter SGLT4 and related proteins; solute-binding domain
			 * Inside values, they are followed by a space so we can them here.
			 * But only do that IF indexValuesArray.length != fieldValuesArray.length, not all the time, because sometimes we have that :
			 * dbname=; dbname=;.; dbname=; dbname=;. 
			 * '; ' that ARE separators
			 * 
			 * Interpro also has HTML codes like &quot;
			 */
			fieldValues = fieldValues.replaceAll("&quot&", "\"").replaceAll("SGLT1&solute_binding_domain", "SGLT1; solute_binding_domain").replaceAll("&_", "; ");
			fieldValuesArray = fieldValues.split(Pattern.quote(field.getMultipleAnnotationsSeparator()));
		}
		if (indexValuesArray.length < fieldValuesArray.length && field.getName().contains("mlcsplice")) {
			/*
			 * MLCsplice has some bizarre annotations, like :
			 * chrX    49332689        C       A       49332730        49332821        +       extended_acceptor       41      GAGE13  NM_001098412.4  7.187349238982598e-06
			 * chrX    49332689        C       A       49332730        49332821        +       extended_acceptor       41      GAGE13  NM_001098412.4  1.8492255610222269e-06
			 * chrX    49332689        C       A       49332730        49332821        +       extended_acceptor       41      GAGE13  NM_001098412.4  5.970222385159836e-07
			 * So 3 scores for the exact same variant.
			 */
			fieldValues = fieldValues.split(Pattern.quote(field.getMultipleAnnotationsSeparator()))[0]; //Keep only the first value
			fieldValuesArray = fieldValues.split(Pattern.quote(field.getMultipleAnnotationsSeparator()));
		}
		if (indexValuesArray.length != fieldValuesArray.length) {			
			throw new Exception("Field " + field + " has multiple values "+Arrays.toString(fieldValuesArray)+" and needs CSQ column " + indexField + " but the number of values in both columns does not match " + Arrays.toString(indexValuesArray));
		}
		String indexValue;
		if (indexField.toLowerCase().contains("aa")) {
			String aa = get(Field.amino_acids);
			if (aa.length() == 0 || !aa.contains("/")) {
				return null; //No amino acid change, so the annotation is probably for another gene
			}
			if (indexField.toLowerCase().contains("ref")) {
				indexValue = get(Field.amino_acids).split("\\/")[0];
			}else {
				indexValue = get(Field.amino_acids).split("\\/")[1];
			}
		}else if (indexField.toLowerCase().contains("gene")) {
			if (indexValues.contains("ENSG") || indexValues.contains("ENSMUSG")) {
				indexValue = gene.getEnsemblGene();				
			}else {
				indexValue = gene.getGeneSymbol();
			}
		}else{
			//We consider the alternative to be the transcript. 
			//It could be protein, but as we don't store them in the Gene object, it wouldn't work.
			//Anyway up to now, all protein based annotations are from DBNSFP, and they match each protein to an Ensembl transcript.
			if (indexValues.contains("ENST") || indexValues.contains("ENSMUST")) {
				indexValue = gene.getEnsemblTranscript();				
			}else {
				indexValue = gene.getRefSeqTranscript();
			}			
		}
		for (int i=0 ; i < indexValuesArray.length ; i++) {
			//To avoid querying Ensembl database for each variant, Gene object has been set using VEP annotations. For RefSeq, multiple values can be present (needing the contains below)
			//RefSeq mRNA identifier for transcript. The RefSeq and Ensembl transcripts aligned in this way MAY NOT, AND FREQUENTLY WILL NOT, match exactly in sequence, exon structure and protein product.
			//Also, some tools are using transcript identifiers with version numbers (e.g. ENST00000367770.8) while VEP gives transcript identifiers without version numbers (e.g. ENST00000367770).
			if (indexValuesArray[i].equals(indexValue) || (indexValuesArray[i].startsWith("ENS") && indexValuesArray[i].split("\\.")[0].equals(indexValue)) || indexValue.contains(indexValuesArray[i])) {
				return fieldValuesArray[i];
			}
		}
		/*
		 * If we arrive here, it means that the variant has multiple consequences and the gene/transcript we are annotating is not among them.
		 * It can happen when a variant has multiple VEP consequences, on different genes or even intergenic region, and not all of them are handled by the tool.
		 * That is generally correct, so we won't display an error or throw an exception which would stop the process of further annotations.
		 * But it could also mean that a specific case was not handled by this method, so uncomment this line for tests and validate any error !
		 * It generally only happens with promoterAI, which by definition annotates variants outside exons, sometimes far away, which can have multiple consequences on different genes.
		 * Example :
		 * Consequence																	IMPACT		SYMBOL		Gene						Feature_type			Feature						BIOTYPE
		 * regulatory_region_variant										MODIFIER														RegulatoryFeature	ENSR20_BFN9N			promoter
		 * 5_prime_UTR_variant													MODIFIER	GNAS			ENSG00000087460	Transcript				ENST00000371075		protein_coding
		 * upstream_gene_variant												MODIFIER						ENSG00000276722	Transcript				ENST00000613404		misc_RNA
		 * upstream_gene_variant												MODIFIER						ENSG00000276859	Transcript				ENST00000621898		misc_RNA
		 * intron_variant&non_coding_transcript_variant	MODIFIER	GNAS-AS1	ENSG00000235590	Transcript				ENST00000718285		lncRNA
		 */
		//System.err.println("Field " + field + " has multiple values "+Arrays.toString(fieldValuesArray)+" and needs CSQ column " + indexField + " but value `" + indexValue + "` was not found in VEP index values " + Arrays.toString(indexValuesArray));
		return null;
	}
	
	public String[] getCsq() {
		return csq;
	}
}
