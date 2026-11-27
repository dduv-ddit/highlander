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

/**
*
* @author Raphael Helaers
*
*/

package be.uclouvain.ngs.highlander.database;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.swing.JLabel;
import javax.swing.SwingConstants;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.Tools;
import be.uclouvain.ngs.highlander.UI.tools.BurdenTest.Source;
import be.uclouvain.ngs.highlander.administration.users.User;
import be.uclouvain.ngs.highlander.administration.users.User.Settings;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase.Schema;
import be.uclouvain.ngs.highlander.database.Table.AnnotationCategory;
import be.uclouvain.ngs.highlander.database.Table.Suffix;
import be.uclouvain.ngs.highlander.datatype.Analysis;
import be.uclouvain.ngs.highlander.datatype.AnalysisFull;
import be.uclouvain.ngs.highlander.datatype.Consequence;
import be.uclouvain.ngs.highlander.datatype.Reference;
import be.uclouvain.ngs.highlander.datatype.SNPEffect.Effect;
import be.uclouvain.ngs.highlander.datatype.Variant.Impact;
import be.uclouvain.ngs.highlander.datatype.Variant.SOVariantClass;
import be.uclouvain.ngs.highlander.datatype.Variant.VariantType;
import be.uclouvain.ngs.highlander.datatype.Variant.Zygosity;
import be.uclouvain.ngs.highlander.datatype.filter.CustomFilter.ComparisonOperator;

public class Field implements Serializable, Comparable<Field> {

	private static final long serialVersionUID = 1L;

	public enum SampleType {Germline,Somatic}
	public enum StructuralVariantType {INS,DEL,DUP,INV,CNV,BND,LINE1,SVA,ALU}
	public enum ImpactPrediction {DAMAGING,TOLERATED,AMBIGUOUS}
	public enum Pathogenicity {Benign,Likely_benign,Uncertain_significance,Likely_pathogenic,Pathogenic}
	public enum SplicingPrediction {AFFECTING_SPLICING,SPLICING_UNAFFECTED}
	public enum TorrentEvaluation {SIGNIFICANT,NON_SIGNIFICANT}
	public enum FitCons {HIGHLY_SIGNIFICANT,SIGNIFICANT,INFORMATIVE,OTHER}
	public enum Aloft {DOMINANT,RECESSIVE,TOLERANT}
	public enum Confidence {HIGH,LOW}
	public enum FeatureType {Transcript,RegulatoryFeature,MotifFeature}
	public enum Mane {MANE_Select,MANE_Plus_Clinical}
	public enum Appris {P1,P2,P3,P4,A1,A2}
	public enum GDI {Low,Medium,High}
	public enum SplicingRegion {exonic,core_acceptor,core_donor,extended_acceptor,extended_donor}
	public enum SplicingSite {Donor_loss,Acceptor_loss}

	public enum Insilico {NOT_CHECKED,OK,SUSPECT,NOT_OK}
	public enum Reporting {NOT_CHECKED,YES,NO}
	public enum Validation {NOT_CHECKED,VALIDATED,SUSPECT,INVALIDATED}
	public enum Mosaicism {NOT_CHECKED,SOMATIC,DUBIOUS,GERMLINE}
	public enum Segregation {NOT_CHECKED,SINGLE,COSEG,CARRIERS,NO_COSEG,NO_COSEG_OTHER}


	private static List<Field> availableFields = new ArrayList<Field>();

	private static Map<String,Integer> fieldWidths = new LinkedHashMap<String, Integer>();
	private static Map<String,Integer> fieldAlignments = new LinkedHashMap<String, Integer>();

	//Foreign keys
	public static Field project_id;
	public static Field gene_id;
	public static Field variant_id;
	public static Field variant_gene_id;
	public static Field variant_project_id;
	public static Field variant_gene_project_id;
	public static Field chr_id;
	public static Field ref_allele_id;
	public static Field alt_allele_id;
	public static Field allele_id;
	public static Field analysis; //This field MUST be linked to table/suffix `projects_analyses` and NOT `analyses` - Methods getFrom and selectFrom in Table will always need to JOIN `projects_analyses` and never `analyses`
	public static Field category;
	public static Field field;
	public static Field pathology_id;
	public static Field population_id;
	public static Field username;
	public static Field tag;
	public static Field region_id; //TODO COVERAGE - remove -- coverage tables will disappear
	
	//Fields defining variants and samples
	public static Field individual;
	public static Field family;
	public static Field sample; 
	public static Field pathology;
	public static Field pathology_description;
	public static Field population;
	public static Field outsourcing;
	public static Field platform;
	public static Field run_label;
	public static Field sample_type;
	public static Field chr; 
	public static Field pos;
	public static Field length;
	public static Field reference; 
	public static Field alternative;
	public static Field allele;
	public static Field sequence;
	public static Field sequence_md5;
	public static Field variant_type;
	public static Field num_genes;
	public static Field gene_symbol; 
	public static Field variant_external_id;
	public static Field existing_variation;
	public static Field protein_pos;	//Note that since VEP is used, this field has been changed to VARCHAR because it can be a range like 521-522. protein_pos > 0 still works in MySQL (and ranges will be retrieved)
	public static Field hgvs_dna;	//Note that since VEP is used, this field includes Ensembl transcript id (e.g. ENST00000383070.2:c.551C>T)
	public static Field hgvs_protein;	//Note that since VEP is used, this field includes Ensembl transcript id (e.g. ENST00000383070.2:p.174A>G)
	public static Field amino_acids;
	
	//Fields for sample specific annotations
	public static Field allelic_depth_ref;
	public static Field allelic_depth_alt;
	public static Field allelic_depth_proportion_ref;
	public static Field allelic_depth_proportion_alt;
	public static Field confidence;
	public static Field filters;
	public static Field zygosity;
	public static Field genotype_likelihood_hom_ref;
	public static Field genotype_likelihood_het;
	public static Field genotype_likelihood_hom_alt;
	public static Field read_depth;
	public static Field allele_num;
	
	//Fields for static variant annotations
	public static Field consequence;	//Note that since VEP is used, field snpeff_effect was replaced by VEP consequence ; new list of possible values ; VARCHAR instead of ENUM because a variant can have multiple consequences
	public static Field impact; 
	public static Field gene_ensembl;
	public static Field feature_id;
	public static Field feature_type;
	public static Field swissprot_id;
	public static Field refseq_ids;
	public static Field mane_select;
	public static Field biotype;	//Note: with VEP using --regulatory, biotype can for regulatory features, not only transcripts (promoter, promoter_flanking_region, enhancer, CTCF_binding_site, open_chromatin_region, TF_binding_site)
	public static Field gnomade_af;
	public static Field gnomadg_af;
	
	//Fields used in consensus_prediction computation
	public static Field consensus_prediction;
	public static Field consensus_prediction_missense;
	public static Field consensus_prediction_splicing;
	public static Field consequence_highest;
	public static Field cadd_phred;
	public static Field dann_score;
	public static Field gmvp_score;
	public static Field gpn_msa_score;
	public static Field mpc_score;
	public static Field mutformer_score;
	public static Field mutscore_score;
	public static Field mvp_score;
	public static Field phactboost_score;
	public static Field promoterai_promoterai;
	public static Field remm;
	public static Field revel_score;
	public static Field varity_r_score;
	public static Field vest_score;
	public static Field ada_score;
	public static Field rf_score;
	public static Field maxentscan_diff;
	public static Field mlcsplice_mlcsplice_score;
	public static Field pangolin_gain_score;
	public static Field pangolin_loss_score;
	public static Field spliceai_pred_ds_ag;
	public static Field spliceai_pred_ds_al;
	public static Field spliceai_pred_ds_dg;
	public static Field spliceai_pred_ds_dl;
	
	//Field used for user annotations and evaluations
	public static Field variant_of_interest;
	public static Field variant_comments_private;
	public static Field variant_comments_public;
	public static Field gene_of_interest;
	public static Field gene_comments_private;
	public static Field gene_comments_public;
	public static Field sample_of_interest;
	public static Field sample_comments_private;
	public static Field sample_comments_public;
	public static Field evaluation;
	public static Field evaluation_username;
	public static Field evaluation_date;
	public static Field num_evaluated_as_type_1;
	public static Field num_evaluated_as_type_2;
	public static Field num_evaluated_as_type_3;
	public static Field num_evaluated_as_type_4;
	public static Field num_evaluated_as_type_5;
	public static Field check_insilico;
	public static Field check_insilico_username;
	public static Field check_insilico_date;
	public static Field reporting;
	public static Field reporting_username;
	public static Field reporting_date;
	public static Field check_validated_variant;
	public static Field check_validated_variant_username;
	public static Field check_validated_variant_date;
	public static Field check_somatic_variant;
	public static Field check_somatic_variant_username;
	public static Field check_somatic_variant_date;
	public static Field check_segregation;
	public static Field check_segregation_username;
	public static Field check_segregation_date;
	public static Field evaluation_comments;
	public static Field evaluation_comments_username;
	public static Field evaluation_comments_date;
	public static Field history;

	
	public static List<Field> getAvailableFields(boolean alphabeticalOrder){
		if (alphabeticalOrder){
			return new ArrayList<Field>(new TreeSet<Field>(availableFields));
		}else {
			return new ArrayList<Field>(availableFields);
		}
	}

	public static List<Field> getAvailableFields(AnnotationCategory category, boolean alphabeticalOrder){
		List<Field> list = new ArrayList<>();
		list.add(Field.chr);
		list.add(Field.pos);
		list.add(Field.reference);
		list.add(Field.alternative);
		list.add(Field.length);
		list.add(Field.gene_symbol);
		if (category == AnnotationCategory.SAMPLE) {
			list.add(Field.project_id);
			list.add(Field.sample);
		}
		for (Field field : availableFields) {
			if(Suffix.getAnnotations(category).anyMatch(s -> s == field.tableSuffix)  && !field.isExcludedFromAvailableFields()) {
				list.add(field);
			}
		}
		if (alphabeticalOrder){
			return new ArrayList<Field>(new TreeSet<Field>(list));
		}else {
			return list;
		}
	}
	
	public static List<Field> getAvailableFields(Analysis analysis, boolean alphabeticalOrder){
		List<Field> list = new ArrayList<>();
		for (Field field : availableFields) {
			if (field.hasAnalysis(analysis) && !field.isExcludedFromAvailableFields()) {
				list.add(field);
			}
		}
		if (alphabeticalOrder){
			return new ArrayList<Field>(new TreeSet<Field>(list));
		}else {
			return list;
		}
	}
	
	public static List<Field> getAvailableFields(Analysis analysis, List<Suffix> suffixes, boolean alphabeticalOrder){
		List<Field> list = new ArrayList<>();
		for (Field field : availableFields) {
			if (field.hasAnalysis(analysis) && !field.isExcludedFromAvailableFields()) {
				for (Suffix suffix : suffixes) {
					if (field.tableSuffix != null && field.tableSuffix.equals(suffix)) {
						list.add(field);						
						break;
					}
				}
			}
		}
		if (alphabeticalOrder){
			return new ArrayList<Field>(new TreeSet<Field>(list));
		}else {
			return list;
		}
	}
	
	public static List<Field> getAvailableFieldsWithPossibleValues(HighlanderDatabase DB, AnalysisFull analysis, boolean alphabeticalOrder){
		List<Field> list = getAvailableFields(analysis, alphabeticalOrder);
		try {
			Set<String> possible = new TreeSet<>();
			try (Results res = DB.select(Schema.HIGHLANDER, 
					"SELECT `"+Field.field+"` " + Table.from(Suffix._possible_values, analysis) 
					+ "WHERE `"+Field.field+"` IN ("+HighlanderDatabase.makeSqlList(list, Field.class)+") "
					+ "GROUP BY `"+Field.field+"`")
					) {
				while(res.next()) {
					possible.add(res.getString(1));
				}
			}
			for (Iterator<Field> it = list.iterator() ; it.hasNext() ; ) {
				Field field = it.next();
				if (!possible.contains(field.getName())) {
					it.remove();
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		if (alphabeticalOrder){
			return new ArrayList<Field>(new TreeSet<Field>(list));
		}else {
			return list;
		}
	}

	public static final Class<?>[] AVAILABLE_CLASSES = new Class<?>[]{
		String.class,
		Double.class,
		Integer.class,
		Long.class,
		Boolean.class,
		OffsetDateTime.class,
		SampleType.class,
		StructuralVariantType.class,
		ImpactPrediction.class,
		Pathogenicity.class,
		SplicingPrediction.class,
		TorrentEvaluation.class,
		Aloft.class,
		FitCons.class,
		Confidence.class,
		FeatureType.class,
		Mane.class,
		Appris.class,
		GDI.class,
		SplicingRegion.class,
		SplicingSite.class,
		Insilico.class,
		Reporting.class,
		Validation.class,
		Mosaicism.class,
		Segregation.class,
		Impact.class,
		VariantType.class,
		Zygosity.class,
		SOVariantClass.class,
		Consequence.class,
		Effect.class,		
		Source.class,
		};

	public enum Tag {FORMAT_PERCENT_0,FORMAT_PERCENT_2,IMPACT_RANKSCORE,IMPACT_PREDICTION,CONSERVATION_RANKSCORE}
	
	public enum AnnotationType {STATIC,SAMPLE,OTHER}
	
	public enum Annotation {
		HIGHLANDER (AnnotationType.OTHER, null, "Information is available in Highlander tables (like user annotations, projects, allele frequencies)"),	
		FIXED (AnnotationType.STATIC, null, "Information is available in Highlander tables, that have been populated using external sources once (like gene annotations from gnomAD, that need to be imported only once in Highlander)."),
		VCF (AnnotationType.SAMPLE, null, "Information will be parsed from the VCF"),											
		COMPUTED (AnnotationType.SAMPLE, null, "Information necessitate a minor computation during importation, generally extracted from some fields present in the VCF"),									
		CONSENSUS (AnnotationType.STATIC, null, "Information necessitate a major computation during importation, generally from a combination of multiple fields. In this case it's computation of consensus predictions."), 								
		ANNOTSV (AnnotationType.SAMPLE, null, "Information need to be parsed from an additional file (not in the VCF). In this case it's the TSV generated by AnnotSV software."),										
		ALAMUT (AnnotationType.SAMPLE, null, "Information need to be parsed from an additional file (not in the VCF). In this case it's the TSV generated by Alamut software."),										
		FALSEPOSITIVEEXAMINER (AnnotationType.SAMPLE, null, "Software that directly update Highlander after importation (FalsePositiveExaminer in this case)."), 		
		ENSEMBL (AnnotationType.STATIC, Schema.ENSEMBL, "Information is fetched from annotation tables, name must match an HighlanderDatabase.Schema"), 
		DBNSFP (AnnotationType.STATIC, Schema.DBNSFP, "Information is fetched from annotation tables, name must match an HighlanderDatabase.Schema"), 
		GNOMAD_WES (AnnotationType.STATIC, Schema.GNOMAD_WES, "Information is fetched from annotation tables, name must match an HighlanderDatabase.Schema"), 
		GNOMAD_WGS (AnnotationType.STATIC, Schema.GNOMAD_WGS, "Information is fetched from annotation tables, name must match an HighlanderDatabase.Schema"), 
		COSMIC (AnnotationType.STATIC, Schema.COSMIC, "Information is fetched from annotation tables, name must match an HighlanderDatabase.Schema"), 
		GONL (AnnotationType.STATIC, Schema.GONL, "Information is fetched from annotation tables, name must match an HighlanderDatabase.Schema"), 
		EXAC (AnnotationType.STATIC, Schema.EXAC, "Information is fetched from annotation tables, name must match an HighlanderDatabase.Schema"), 
		;
		private AnnotationType type;
		private Schema schema;
		private String description;
		Annotation(AnnotationType type, Schema schema, String description) {
			this.type = type;
			this.schema = schema;
			this.description = description;
		}
		public AnnotationType getAnnotationType() {
			return type;
		}
		public boolean hasDatabaseSchema() {
			return schema != null;
		}
		public Schema getDatabaseSchema() {
			return schema;
		}
		public String getDescription() {
			return description;
		}
		public static Set<Annotation> getAnnotations(AnnotationType type){
			Set<Annotation> set = new TreeSet<>();
			for (Annotation a : values()) {
				if (a.getAnnotationType() == type) {
					set.add(a);
				}
			}
			return set;
		}
	}
	
	public enum JSon {READGROUPSETS,VARIANTS,CALLS,INFO,EXCLUDED}

	private String name;
	private Schema schema = Schema.HIGHLANDER;
	private Suffix tableSuffix = null;
	private String sqlDatatype = "VARCHAR(255)";
	private Class<?> fieldClass = String.class;
	private boolean perVariant = false;
	private boolean perGene = false;
	private boolean perSample = false;
	private String description = "unknown field";
	private Annotation annotation = Annotation.HIGHLANDER;
	private String header = "";
	private String source = "unknown";
	private Category cat = null;
	private int ordering = 1000;
	private int size = 100;
	private int alignment = JLabel.LEFT;
	private JSon jsonPath = JSon.INFO;	

	private List<ComparisonOperator> comparisonOps = new ArrayList<ComparisonOperator>();
	private Set<Tag> tags = new HashSet<Tag>();
	private Set<AnalysisFull> analyses = new TreeSet<>();

	/**
	 * Dummy field
	 * @param name
	 */
	public Field(String name) {
		this.name = name;
	}
	
	public Field(String name, Schema schema, Suffix table, String type, boolean perVariant, boolean perGene, boolean perSample, JSon jsonPath, String description, Annotation annotation, String header, String source, int ordering, Category category, int size, int alignment){
		this.name = name;
		this.schema = schema;
		this.tableSuffix = table;
		this.sqlDatatype = type;
		this.perVariant = perVariant;
		this.perGene = perGene;
		this.perSample = perSample;
		this.jsonPath = jsonPath;
		this.description = description;
		this.annotation = annotation;
		this.header = header;
		this.source = source;
		this.ordering = ordering;
		this.cat = category;
		this.size = size;
		this.alignment = alignment;
		comparisonOps.add(ComparisonOperator.EQUAL);
		comparisonOps.add(ComparisonOperator.DIFFERENT);
		if (type.toLowerCase().startsWith("char")){
			fieldClass = String.class;
			comparisonOps.add(ComparisonOperator.CONTAINS);
			comparisonOps.add(ComparisonOperator.DOESNOTCONTAINS);
		}else if (type.toLowerCase().equals("double") || type.toLowerCase().equals("float") || type.toLowerCase().equals("decimal")){
			fieldClass = Double.class;
			comparisonOps.add(ComparisonOperator.GREATER);
			comparisonOps.add(ComparisonOperator.GREATEROREQUAL);
			comparisonOps.add(ComparisonOperator.SMALLER);
			comparisonOps.add(ComparisonOperator.SMALLEROREQUAL);
			comparisonOps.add(ComparisonOperator.RANGE_II);
			comparisonOps.add(ComparisonOperator.RANGE_IE);
			comparisonOps.add(ComparisonOperator.RANGE_EI);
			comparisonOps.add(ComparisonOperator.RANGE_EE);
		}else if (type.toLowerCase().contains("text")){
			fieldClass = String.class;
			comparisonOps.add(ComparisonOperator.CONTAINS);
			comparisonOps.add(ComparisonOperator.DOESNOTCONTAINS);
		}else if (type.toLowerCase().equals("timestamp") || type.toLowerCase().equals("datetime")){
			fieldClass = OffsetDateTime.class;
			comparisonOps.add(ComparisonOperator.GREATER);
			comparisonOps.add(ComparisonOperator.GREATEROREQUAL);
			comparisonOps.add(ComparisonOperator.SMALLER);
			comparisonOps.add(ComparisonOperator.SMALLEROREQUAL);
			comparisonOps.add(ComparisonOperator.CONTAINS);
			comparisonOps.add(ComparisonOperator.DOESNOTCONTAINS);
			comparisonOps.add(ComparisonOperator.RANGE_II);
			comparisonOps.add(ComparisonOperator.RANGE_IE);
			comparisonOps.add(ComparisonOperator.RANGE_EI);
			comparisonOps.add(ComparisonOperator.RANGE_EE);
		}else if (type.toLowerCase().equals("tinyint(1)") || type.toLowerCase().equals("boolean")){
			fieldClass = Boolean.class;
			comparisonOps.remove(ComparisonOperator.DIFFERENT);
		}else if (type.toLowerCase().startsWith("varchar")){
			fieldClass = String.class;
			comparisonOps.add(ComparisonOperator.CONTAINS);
			comparisonOps.add(ComparisonOperator.DOESNOTCONTAINS);
		}else if (type.toLowerCase().startsWith("enum(")){
			//Order is important to catch the good enum
			if (type.contains("Germline")){
				fieldClass = SampleType.class;
			}else if (type.contains(SOVariantClass.complex_chromosomal_rearrangement.toString())){
				fieldClass = SOVariantClass.class;
			}else if (type.contains(Consequence.SPLICE_ACCEPTOR_VARIANT.toString())){
				fieldClass = Consequence.class;
			}else if (type.contains(Impact.MODIFIER.toString())){
				fieldClass = Impact.class;
			}else if (type.contains(Zygosity.Homozygous.toString())){
				fieldClass = Zygosity.class;
			}else if (type.contains(VariantType.INS.toString()) && type.contains(VariantType.DEL.toString())){
				fieldClass = VariantType.class;
			}else if (type.contains(Source.HIGHLANDER.toString())){
				fieldClass = Source.class;
			}else if (type.contains(Insilico.NOT_OK.toString())){
				fieldClass = Insilico.class;
			}else if (type.contains(Validation.VALIDATED.toString())){
				fieldClass = Validation.class;
			}else if (type.contains(Mosaicism.SOMATIC.toString())){
				fieldClass = Mosaicism.class;
			}else if (type.contains(Segregation.COSEG.toString())){
				fieldClass = Segregation.class;
			}else if (type.contains(Reporting.NOT_CHECKED.toString()) && type.contains(Reporting.YES.toString())){
				fieldClass = Reporting.class;
			}else if (type.contains(StructuralVariantType.LINE1.toString())){
				fieldClass = StructuralVariantType.class;
			}else if (type.contains("CDS")){
				fieldClass = Effect.class;
			}else if (type.contains(ImpactPrediction.DAMAGING.toString()) && type.contains(ImpactPrediction.TOLERATED.toString())){
				fieldClass = ImpactPrediction.class;
			}else if (type.contains(Pathogenicity.Pathogenic.toString()) && type.contains(Pathogenicity.Benign.toString()) && type.contains(Pathogenicity.Uncertain_significance.toString())){
				fieldClass = Pathogenicity.class;
			}else if (type.contains(SplicingPrediction.AFFECTING_SPLICING.toString())){
				fieldClass = SplicingPrediction.class;
			}else if (type.contains(Aloft.DOMINANT.toString()) && type.contains(Aloft.RECESSIVE.toString())){
				fieldClass = Aloft.class;
			}else if (type.contains(FitCons.HIGHLY_SIGNIFICANT.toString())){
				fieldClass = FitCons.class;
			}else if (type.contains(GDI.High.toString()) && type.contains(GDI.Low.toString()) && type.contains(GDI.Medium.toString())){
				fieldClass = GDI.class;
			}else if (type.contains(Confidence.HIGH.toString()) && type.contains(Confidence.LOW.toString())){
				fieldClass = Confidence.class;
			}else if (type.contains(FeatureType.RegulatoryFeature.toString())){
				fieldClass = FeatureType.class;
			}else if (type.contains(Mane.MANE_Select.toString())){
				fieldClass = Mane.class;
			}else if (type.contains(Appris.A1.toString()) && type.contains(Appris.P1.toString())){
				fieldClass = Appris.class;
			}else if (type.contains(SplicingRegion.extended_acceptor.toString())){
				fieldClass = SplicingRegion.class;
			}else if (type.contains(SplicingSite.Acceptor_loss.toString()) && type.contains(SplicingSite.Donor_loss.toString())){
				fieldClass = SplicingSite.class;
			}else{
				fieldClass = String.class;
			}
			if (getDefaultValue() == null || !getDefaultValue().equals("NOT_CHECKED")) { 
				//contains operator pose problem for fields that should not be NULL (because of another default value) but could be because of LEFT JOIN
				//e.g. "empty" user evaluations are not created for all variants, but only when a user creates one. So a LEFT JOIN will generate NULL values instead of e.g. default 'NOT_CHECKED' 
				comparisonOps.add(ComparisonOperator.CONTAINS);
				comparisonOps.add(ComparisonOperator.DOESNOTCONTAINS);
			}
		}else if (type.toLowerCase().contains("int")){
			if (type.toLowerCase().contains("bigint")) fieldClass = Long.class;
			else fieldClass = Integer.class;
			comparisonOps.add(ComparisonOperator.GREATER);
			comparisonOps.add(ComparisonOperator.GREATEROREQUAL);
			comparisonOps.add(ComparisonOperator.SMALLER);
			comparisonOps.add(ComparisonOperator.SMALLEROREQUAL);
			comparisonOps.add(ComparisonOperator.RANGE_II);
			comparisonOps.add(ComparisonOperator.RANGE_IE);
			comparisonOps.add(ComparisonOperator.RANGE_EI);
			comparisonOps.add(ComparisonOperator.RANGE_EE);
		}else{
			fieldClass = String.class;
			comparisonOps.add(ComparisonOperator.CONTAINS);
			comparisonOps.add(ComparisonOperator.DOESNOTCONTAINS);
		}
	}

	public Set<AnalysisFull> getAnalyses() {
		return analyses;
	}

	public void addAnalysis(AnalysisFull analysis) {
		analyses.add(analysis);
	}
	
	public void removeAnalysis(Analysis analysis) {
		analyses.remove(analysis);
	}

	public boolean hasAnalysis(Analysis analysis) {
		return analyses.contains(analysis);
	}
	
	public Set<Tag> getTags() {
		return tags;
	}

	public void addTag(Tag tag) {
		tags.add(tag);
	}
	
	public void removeTag(Tag tag) {
		tags.remove(tag);
	}
	
	public boolean hasTag(Tag tag) {
		return tags.contains(tag);
	}
	
	public void saveUserSize(int userSize){
		if (userSize != getSize()){
			try{
				size = userSize;
				Highlander.getLoggedUser().saveSettings(Settings.WIDTH, getName(), userSize+"");
			}catch(Exception ex){
				Tools.exception(ex);
			}
		}
	}

	public static Field getField(Results res) throws Exception {
		String field = res.getString("field").toLowerCase();
		Suffix table = Suffix.valueOf(res.getString("table"));
		Category category = Category.valueOf(res.getString("category"));
		int size = fieldWidths.get(res.getString("size"));
		int alignment = fieldAlignments.get(res.getString("alignment"));	
		JSon json = JSon.valueOf(res.getString("json").toUpperCase());
		Annotation annotation = Annotation.valueOf(res.getString("annotation_code").toUpperCase());
		Field f = new Field(field, Schema.HIGHLANDER, table, res.getString("sql_datatype"), res.getBoolean("per_variant"), res.getBoolean("per_gene"), res.getBoolean("per_sample"), json, res.getString("description"), annotation, res.getString("annotation_header"), res.getString("source"), res.getInt("ordering"), category, size, alignment);
		if (res.getString("tags") != null) {
			for (String tag : res.getString("tags").split(",")) {
				f.tags.add(Tag.valueOf(tag));
			}
		}
		if (res.getString("analyses") != null) {
			for (String analysis : res.getString("analyses").split(",")) {
				f.analyses.add(Highlander.getAnalysis(analysis));
			}
		}
		return f;
	}
	
	public static void fetchAvailableFields(HighlanderDatabase DB) throws Exception {
		fieldWidths.put("smallest", 70);
		fieldWidths.put("small", 85);
		fieldWidths.put("medium", 100);
		fieldWidths.put("moderate", 130);
		fieldWidths.put("large", 160);
		fieldWidths.put("largest", 200);
		fieldWidths.put("huge", 300);
		try (Results res = DB.select(Schema.HIGHLANDER, "SELECT * FROM field_sizes")) {
			while(res.next()){
				fieldWidths.put(res.getString("size"), res.getInt("width"));			
			}
		}

		fieldAlignments.put("LEFT", SwingConstants.LEFT);
		fieldAlignments.put("CENTER", SwingConstants.CENTER);
		fieldAlignments.put("RIGHT", SwingConstants.RIGHT);

		availableFields.clear();
		try (Results res = DB.select(Schema.HIGHLANDER, 
				"SELECT `fields`.*, group_concat(`tag`) as tags, group_concat(`analysis`) as analyses "
						+ "FROM `fields` "
						+ "JOIN `field_categories` USING(`category`)  "
						+ "LEFT JOIN `fields_tags` USING(`field`) "
						+ "LEFT JOIN `fields_analyses` USING(`field`) "
						+ "GROUP BY `field`, `table`, `sql_datatype`, `per_variant`, `per_gene`, `per_sample`, `json`, `description`, `annotation_code`, `annotation_header`, `source`, `ordering`, `category`, `size`, `alignment` "
						+ "ORDER BY `field_categories`.`ordering`, `fields`.`ordering` ASC"
				)) {
			while (res.next()){
				String fieldname = res.getString("field").toLowerCase();
				Field f = getField(res);
				availableFields.add(f);
				/* 
				 * Assignment of static variables for the most commonly used fields, so they can be easily referenced in the code (e.g.: project_id, individual, sample, ...)
				 * Using reflection to avoid a long if/else chain for all fields, and to avoid having to update this list every time a new field is added to the database
				 */
				try {
					java.lang.reflect.Field staticRef = Field.class.getDeclaredField(fieldname);
					if (staticRef.getType() == Field.class && staticRef.get(null) == null) {
						staticRef.set(null, f);
					}
				} catch (NoSuchFieldException e) {
					// This DB field does not have a dedicated static variable, it's normal
				}
			}
		}
	}

	public static void setUserCustomWidths(HighlanderDatabase DB, User user) throws Exception {
		//Fetch user custom field sizes
		Map<String, Integer> customWidth = new HashMap<>();
		if (Highlander.getLoggedUser() != null){
			try (Results res = DB.select(Schema.HIGHLANDER, "SELECT SUBSTRING(`key`,7) as field, `value` as width FROM `users_data` WHERE `username` = '"+user.getUsername()+"' AND `type` = 'SETTINGS' AND INSTR(`key`,'"+Settings.WIDTH+"|') > 0")) {
				while(res.next()){
					String key = res.getString("field").toLowerCase();
					if (res.getObject("width") != null) {
						customWidth.put(key, res.getInt("width"));
					}
				}
			}
		}
		for (Field field : availableFields) {
			if (customWidth.containsKey(field.getName().toLowerCase())) {
				field.size = customWidth.get(field.getName().toLowerCase());
			}
		}
	}
	
	/**
	 * Check if a field exists in the database, based on its column name
	 * 
	 * @param columnName
	 * @return
	 */
	public static boolean exists(String columnName) {
		for (Field f : availableFields){
			if (f.getName().equalsIgnoreCase(columnName)) return true;
		}
		return false;
	}

	/**
	 * Return a field based on its column name.
	 * 
	 * @param columnName
	 * @return the field, or an empty field with given name if it doesn't exist
	 */
	public static Field getField(String columnName) {
		for (Field f : availableFields){
			if (f.getName().equalsIgnoreCase(columnName)) return f;
		}
		return new Field(columnName);
	}
	
	public void updateName(String newName) throws Exception {
		int count = 0;
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT COUNT(*) FROM `fields` WHERE `field` = '"+newName+"'")) {
			if (res.next()){
				count = res.getInt(1);
			}
		}
		if (count > 0){
			throw new Exception("Field '"+newName+"' already exist in the database");
		}else {
			Highlander.getDB().update(Schema.HIGHLANDER, 
					"UPDATE `fields` SET " +
							"`field` = '"+Highlander.getDB().format(Schema.HIGHLANDER, newName)+"' " +
							"WHERE `field` = '"+getName()+"'");	
			Highlander.getDB().update(Schema.HIGHLANDER, 
					"UPDATE `fields_analyses` SET " +
							"`field` = '"+Highlander.getDB().format(Schema.HIGHLANDER, newName)+"' " +
							"WHERE `field` = '"+getName()+"'");
			Highlander.getDB().update(Schema.HIGHLANDER, 
					"UPDATE `fields_tags` SET " +
							"`field` = '"+Highlander.getDB().format(Schema.HIGHLANDER, newName)+"' " +
							"WHERE `field` = '"+getName()+"'");
			for (AnalysisFull analysis : analyses) {
				Highlander.getDB().update(Schema.HIGHLANDER, 
					"ALTER TABLE "+(isPerSample() ? Table.quoted(Suffix._custom_annotations_varsamples, analysis) : Table.quoted(Suffix._custom_annotations_vargenes, analysis))+" "
							+ "CHANGE `"+getName()+"` `"+Highlander.getDB().format(Schema.HIGHLANDER, newName)+"` "+getSqlDatatype()+" DEFAULT NULL");
			}
			this.name = newName;
		}
	}

	public void setSchema(Schema schema) {
		this.schema = schema;
	}

	public void setSqlDatatype(String sqlDatatype) {
		this.sqlDatatype = sqlDatatype;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public void setAnnotation(Annotation annotation) {
		this.annotation = annotation;
	}

	public void setHeader(String header) {
		this.header = header;
	}

	public void setSource(String source) {
		this.source = source;
	}

	public void setCategory(Category category) {
		this.cat = category;
	}

	public void setOrdering(int ordering) {
		this.ordering = ordering;
	}

	public void setSize(int size) {
		this.size = size;
	}

	public void setSize(String size) {
		this.size = fieldWidths.get(size);
	}
	
	public void setAlignment(int alignment) {
		this.alignment = alignment;
	}

	public void setAlignment(String alignment) {
		this.alignment = fieldAlignments.get(alignment);
	}
	
	public void setPerVariant(boolean perVariant) {
		this.perVariant = perVariant;
	}
	
	public void setPerGene(boolean perGene) {
		this.perGene = perGene;
	}
	
	public void setPerSample(boolean perSample) {
		this.perSample = perSample;
	}
	
	public void setJsonPath(JSon jsonPath) {
		this.jsonPath = jsonPath;
	}

	public void setTableSuffix(Suffix tableSuffix) {
		this.tableSuffix = tableSuffix;
	}
	
	public void insert() throws Exception {
		int count = 0;
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT COUNT(*) FROM `fields` WHERE `field` = '"+getName()+"'")) {
			if (res.next()){
				count = res.getInt(1);
			}
		}
		if (count > 0){
			throw new Exception("Field '"+getName()+"' already exist in the database");
		}else {
			ordering = 0;
			for (Field f : getAvailableFields(false)) {
				if (f.getOrdering() > ordering) ordering = f.getOrdering();
			}
			ordering++;
			String sizeString = "medium";
			for (String s : fieldWidths.keySet()) {
				if (fieldWidths.get(s) == size) {
					sizeString = s;
				}
			}
			String alignmentString = "LEFT";
			for (String s : fieldAlignments.keySet()) {
				if (fieldAlignments.get(s) == alignment) {
					alignmentString = s;
				}
			}
			Highlander.getDB().update(Schema.HIGHLANDER, 
					"INSERT INTO `fields` "
					+ "(`field`,`table`,`sql_datatype`,`per_variant`,`per_gene`,`per_sample`,`json`,`description`,`annotation_code`,`annotation_header`,`source`,`ordering`,`category`,`size`,`alignment`) "
					+ "VALUES ("
					+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getName())+"', "
					+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getTableSuffix().toString())+"', "
					+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getSqlDatatype())+"', "
					+ ((isPerVariant())?"TRUE":"FALSE")+", "
					+ ((isPerGene())?"TRUE":"FALSE")+", "
					+ ((isPerSample())?"TRUE":"FALSE")+", "
					+ "'"+getJSonPath()+"', "
					+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getDescription())+"', "
					+ "'"+getAnnotationCode()+"', "
					+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, header)+"', "
					+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getSource())+"', "
					+ ""+getOrdering()+", "
					+ "'"+getCategory().getName()+"', "
					+ "'"+sizeString+"', "
					+ "'"+alignmentString+"' "
					+ ")");		
			for (Tag tag : tags) {
				Highlander.getDB().insert(Schema.HIGHLANDER, "INSERT INTO `fields_tags` (`field`,`tag`) VALUES ('"+getName()+"','"+tag+"')");
			}
			for (Analysis analysis : analyses) {
				Highlander.getDB().insert(Schema.HIGHLANDER, "INSERT INTO `fields_analyses` (`field`,`analysis`) VALUES ('"+getName()+"','"+analysis+"')");
			}
		}
	}

	public void update() throws Exception {
		String sizeString = "medium";
		for (String s : fieldWidths.keySet()) {
			if (fieldWidths.get(s) == size) {
				sizeString = s;
			}
		}
		String alignmentString = "LEFT";
		for (String s : fieldAlignments.keySet()) {
			if (fieldAlignments.get(s) == alignment) {
				alignmentString = s;
			}
		}
		Highlander.getDB().update(Schema.HIGHLANDER, 
				"UPDATE `fields` SET " +
				"`table` = '"+Highlander.getDB().format(Schema.HIGHLANDER, getTableSuffix().toString())+"', " +
				"`sql_datatype` = '"+Highlander.getDB().format(Schema.HIGHLANDER, getSqlDatatype())+"', " +
				"`per_variant` = "+((isPerVariant())?"TRUE":"FALSE")+", " +
				"`per_gene` = "+((isPerGene())?"TRUE":"FALSE")+", " +
				"`per_sample` = "+((isPerSample())?"TRUE":"FALSE")+", " +
				"`json` = '"+getJSonPath()+"', " +
				"`description` = '"+Highlander.getDB().format(Schema.HIGHLANDER, getDescription())+"', " +
				"`annotation_code` = '"+getAnnotationCode()+"', " +
				"`annotation_header` = '"+Highlander.getDB().format(Schema.HIGHLANDER, header)+"', " +
				"`source` = '"+Highlander.getDB().format(Schema.HIGHLANDER, getSource())+"', " +
				"`ordering` = "+getOrdering()+", " +
				"`category` = '"+getCategory().getName()+"', " +
				"`size` = '"+sizeString+"', " +
				"`alignment` = '"+alignmentString+"' " +
				"WHERE `field` = '"+getName()+"'");	
		Highlander.getDB().update(Schema.HIGHLANDER, 
				"DELETE FROM `fields_tags` " +
				"WHERE `field` = '"+getName()+"'");
		for (Tag tag : tags)
			Highlander.getDB().insert(Schema.HIGHLANDER, "INSERT INTO `fields_tags` (`field`,`tag`) VALUES ('"+getName()+"','"+tag+"')");
		Highlander.getDB().update(Schema.HIGHLANDER, 
				"DELETE FROM `fields_analyses` " +
						"WHERE `field` = '"+getName()+"'");
		for (Analysis analysis : analyses)
			Highlander.getDB().insert(Schema.HIGHLANDER, "INSERT INTO `fields_analyses` (`field`,`analysis`) VALUES ('"+getName()+"','"+analysis+"')");
	}
	
	public void delete() throws Exception {
		for (AnalysisFull analysis : analyses) {
			Highlander.getDB().update(Schema.HIGHLANDER, "ALTER TABLE "+(isPerSample() ? Table.quoted(Suffix._custom_annotations_varsamples, analysis) : Table.quoted(Suffix._custom_annotations_vargenes, analysis))+" DROP COLUMN `"+getName()+"`");
		}
		Highlander.getDB().update(Schema.HIGHLANDER, "DELETE "+Table.from(Suffix.fields)+" WHERE `"+Field.field+"` = '"+getName()+"'");
	}
	
	public String getName() {
		return name;
	}

	/**
	 * Return the full name of the field to use in any WHERE field list of an SQL query.
	 * Generally the form `name` is sufficient, as most joins are of the form JOIN ... USING (field_list).
	 * But some fields necessitate more formatting, like constructed fields (e.g. variant_comments_public and variant_comments_private).
	 * For the few joins using JOIN ... ON, the form must be `table`.`name` to avoid ambiguities.
	 * It's only the case for tables xxx_user_annotations_variants, xxx_user_annotations_genes and xxx_user_annotations_samples.
	 * If any of those 3 tables are included in your query, you MUST set queryHasJoinON to true (then table xxx_sample_annotations MUST also be present).
	 * 
	 * @param analysis analysis in which the query will be used
	 * @param queryHasJoinON set to true if the query has JOIN ... ON in its FROM clause
	 * @return the name of the field usable in an SQL query
	 */
	public String getQueryWhereName(AnalysisFull analysis, boolean queryHasJoinON) {
		switch(name.toLowerCase()) {
		case "reference":
			return "`ref`.`sequence`";
		case "alternative":
			return "`alt`.`sequence`";
		case "variant_comments_public":
			return "`"+getTable(analysis)+"_public`.`variant_comments`";
		case "variant_comments_private":
			return "`"+getTable(analysis)+"`.`variant_comments`";
		case "gene_comments_public":
			return "`"+getTable(analysis)+"_public`.`gene_comments`";
		case "gene_comments_private":
			return "`"+getTable(analysis)+"`.`gene_comments`";
		case "sample_comments_public":
			return "`"+getTable(analysis)+"_public`.`sample_comments`";
		case "sample_comments_private":
			return "`"+getTable(analysis)+"`.`sample_comments`";
		default:
			if (queryHasJoinON && isKey()) {
				return "`"+getTable(analysis)+"`.`"+name+"`";
			}else if (queryHasJoinON && 
					(		getTableSuffix() == Suffix._user_annotations_variants ||
							getTableSuffix() == Suffix._user_annotations_genes ||
							getTableSuffix() == Suffix.user_annotations_samples )
					) {				
				return "`"+getTable(analysis)+"`.`"+name+"`";
			}else {
				return "`"+name+"`";
			}
		}
	}

	/**
	 * Return the full name of the field to use in any SELECT field list of an SQL query.
	 * Generally the form `name` is sufficient, as most joins are of the form JOIN ... USING (field_list).
	 * But some fields necessitate more formatting, like constructed fields (e.g. variant_comments_public and variant_comments_private).
	 * For the few joins using JOIN ... ON, the form must be `table`.`name` to avoid ambiguities.
	 * It's only the case for tables xxx_user_annotations_variants, xxx_user_annotations_genes and xxx_user_annotations_samples.
	 * If any of those 3 tables are included in your query, you MUST set queryHasJoinON to true (then table xxx_sample_annotations MUST also be present).
	 * 
	 * @param analysis analysis in which the query will be used
	 * @param queryHasJoinON set to true if the query has JOIN ... ON in its FROM clause
	 * @return the name of the field usable in an SQL query
	 */
	public String getQuerySelectName(AnalysisFull analysis, boolean queryHasJoinON) {
		switch(name.toLowerCase()) {
		case "reference":
			return "`ref`.`sequence` as `"+name+"`";
		case "alternative":
			return "`alt`.`sequence` as `"+name+"`";
		case "variant_comments_public":
			return "IF(`"+getTable(analysis)+"_public`.`variant_comments` IS NULL, '', `"+getTable(analysis)+"_public`.`variant_comments`) as `"+name+"`";
		case "variant_comments_private":
			return "IF(`"+getTable(analysis)+"`.`variant_comments` IS NULL, '', `"+getTable(analysis)+"`.`variant_comments`) as `"+name+"`";
		case "gene_comments_public":
			return "IF(`"+getTable(analysis)+"_public`.`gene_comments` IS NULL, '', `"+getTable(analysis)+"_public`.`gene_comments`) as `"+name+"`";
		case "gene_comments_private":
			return "IF(`"+getTable(analysis)+"`.`gene_comments` IS NULL, '', `"+getTable(analysis)+"`.`gene_comments`) as `"+name+"`";
		case "sample_comments_public":
			return "IF(`"+getTable(analysis)+"_public`.`sample_comments` IS NULL, '', `"+getTable(analysis)+"_public`.`sample_comments`) as `"+name+"`";
		case "sample_comments_private":
			return "IF(`"+getTable(analysis)+"`.`sample_comments` IS NULL, '', `"+getTable(analysis)+"`.`sample_comments`) as `"+name+"`";
		default:
			if (getDefaultValue() != null && !name.toLowerCase().equals("gene_symbol")) {
				return "IF(`"+getTable(analysis)+"`.`"+name+"` IS NULL, '"+getDefaultValue()+"', `"+getTable(analysis)+"`.`"+name+"`) as `"+name+"`";
			}else if (isKey()) {
				return "`"+getTable(analysis)+"`.`"+name+"` as `"+name+"`";
			}else if (queryHasJoinON && 
					(		getTableSuffix() == Suffix._user_annotations_variants ||
							getTableSuffix() == Suffix._user_annotations_genes ||
							getTableSuffix() == Suffix.user_annotations_samples )
					) {				
				return "`"+getTable(analysis)+"`.`"+name+"` as `"+name+"`";
			}else {
				return "`"+name+"`";
			}
		}
	}
	
	public String getDefaultValue() {
		switch(name.toLowerCase()) {
		case "variant_comments_public":
		case "variant_comments_private":
		case "gene_comments_public":
		case "gene_comments_private":
		case "sample_comments_public":
		case "sample_comments_private":
		case "evaluation_comments":
		case "history":
		case "gene_symbol":
			return "";
		case "evaluation":
		case "num_evaluated_as_type_1":
		case "num_evaluated_as_type_2":
		case "num_evaluated_as_type_3":
		case "num_evaluated_as_type_4":
		case "num_evaluated_as_type_5":
			return "0";
		case "check_insilico":
		case "reporting":
		case "check_validated_variant":
		case "check_somatic_variant":
		case "check_segregation":
			return "NOT_CHECKED";
		default:
			return null;
		}
	}
	
	public Schema getSchema() {
		return schema;
	}

	public Suffix getTableSuffix() {
		return tableSuffix;
	}

	public String getTable(Reference reference) throws Exception {
		return switch(tableSuffix.getLevel()) {
		case GENERAL -> tableSuffix.toString();
		case REFERENCE -> "all_" + reference.getName() + tableSuffix;
		case ANALYSIS -> throw new Exception("This method is only for general and reference tables. For analysis specific tables, please use the corresponding method.");
		};
	}
	
	public String getTable(AnalysisFull analysis) {
		return switch(tableSuffix.getLevel()) {
		case GENERAL -> tableSuffix.toString();
		case REFERENCE -> "all_" + analysis.getReference().getName() + tableSuffix;
		case ANALYSIS -> analysis + tableSuffix.toString();
		};
	}

	/**
	 * Return true if this field is a primary key for the given table (or table suffix) with auto-increment.
	 * 
	 * @param table
	 * @return
	 */
	public boolean isAutoPrimaryKey(Suffix table) {
		String f = table.getPrimaryKey();
		return f != null && f.equalsIgnoreCase(name) && !table.isPrimaryKeyForeign();
	}
	
	/**
	 * Return true if this field is a foreign key for the given table (or table suffix).
	 * Some fields are present in multiple tables, but {@link #getTable() getTable} method only gives the main table.
	 * 
	 * @param table
	 * @return
	 */
	public boolean isForeignKey(Suffix table) {
		switch(name) {
		case "project_id":
			return (
					table == Suffix._variant_samples ||
					table == Suffix._variant_genes_samples ||
					table == Suffix.user_annotations_samples ||
					table == Suffix.projects_info ||
					table == Suffix.projects_analyses ||
					table == Suffix.projects_users );
		case "gene_id":
			return (
					table == Suffix._variant_genes ||
					table == Suffix._variant_genes_samples ||
					table == Suffix._gene_annotations_others ||
					table == Suffix._gene_annotations_scores ||
					table == Suffix._gene_annotations_expression ||
					table == Suffix._gene_annotations_texts ||
					table == Suffix._user_annotations_genes );
		case "variant_id":
			return (
					table == Suffix._variant_genes ||
					table == Suffix._variant_samples ||
					table == Suffix._variant_genes_samples ||
					table == Suffix._static_annotations_conservation ||
					table == Suffix._static_annotations_gnomadg ||
					table == Suffix._static_annotations_gnomade ||
					table == Suffix._static_annotations_freq ||
					table == Suffix._allele_frequencies ||
					table == Suffix._allele_frequencies_per_pathology );
		case "variant_gene_id":
			return (
					table == Suffix._static_annotations_ids ||
					table == Suffix._static_annotations_clinvar ||
					table == Suffix._static_annotations_preds ||
					table == Suffix._static_annotations_scores ||
					table == Suffix._static_annotations_splicing ||
					table == Suffix._static_annotations_strings ||
					table == Suffix._static_annotations_texts ||
					table == Suffix._static_annotations_topo ||
					table == Suffix._custom_annotations_vargenes ||
					table == Suffix._user_annotations_variants ||
					table == Suffix._user_annotations_num_evaluations );
		case "variant_project_id":
			return (
					table == Suffix._sample_annotations ||
					table == Suffix._custom_annotations_varsamples );
		case "variant_gene_project_id":
			return (
					table == Suffix._user_annotations_evaluations );
		case "chr_id":
			return (
					table == Suffix._variants ||
					table == Suffix._genes );
		case "allele_id":
			return false;
		case "analysis":
			return (
					table == Suffix.fields_analyses ||
					table == Suffix.users_data ||
					table == Suffix.reports ||
					table == Suffix.projects_analyses );
		case "category":
			return (
					table == Suffix.fields );
		case "field":
			return (
					table == Suffix._possible_values ||
					table == Suffix.fields_analyses ||
					table == Suffix.fields_tags );
		case "pathology_id":
			return (
					table == Suffix._allele_frequencies_per_pathology ||
					table == Suffix.projects );
		case "population_id":
			return (
					table == Suffix.projects );
		case "username":
			return (
					table == Suffix._user_annotations_variants ||
					table == Suffix._user_annotations_genes ||
					table == Suffix.user_annotations_samples ||
					table == Suffix.projects_users ||
					table == Suffix.users_data );
		case "tag":
			return false;
		case "region_id":
			return (
					table == Suffix._coverage );
		default:
			return false;
		}
	}
	
	/**
	 * Return true if this field is a primay key or a foreign key for the any table.
	 * 
	 * @param table
	 * @return
	 */
	public boolean isKey() {
		switch(name) {
		case "project_id":
		case "gene_id":
		case "variant_id":
		case "variant_gene_id":
		case "variant_project_id":
		case "variant_gene_project_id":
		case "chr_id":
		case "allele_id":
		case "ref_allele_id":
		case "alt_allele_id":
		case "analysis":
		case "category":
		case "field":
		case "pathology_id":
		case "population_id":
		case "username":
		case "tag":
		case "region_id":
			return true;
		default:
			return false;
		}
	}
	
	public boolean isExcludedFromAvailableFields() {
		if (isKey()) return true;
		switch(name) {
		case "sequence":
		case "sequence_md5":
			return true;
		default:
			return false;
		}
	}
	
	/**
	 * If a table is joined using project_id, it can affect the list of samples involved in a query.
	 * _sample_annotations, _custom_annotations and _user_annotations_evaluations are not taken into account because query will generally be far too long to worth it.
	 * A sample is a minimum requirement for a query (to avoid querying the whole database),
	 * so methods that try to narrow the list of sample can use this method.
	 * 
	 * @return true if this field can affect the list of samples involved
	 */
	public boolean isSampleRelated() {
		boolean isRelated = false;
		if (tableSuffix == Suffix.projects
				|| tableSuffix == Suffix.pathologies
				|| tableSuffix == Suffix.populations
				|| tableSuffix == Suffix.user_annotations_samples
				) {
			isRelated = true;
		}
		return isRelated;
	}
	
	public String getSqlDatatype() {
		return sqlDatatype;
	}
	
	public boolean isPerVariant() {
		return perVariant;
	}
	
	public boolean isPerGene() {
		return perGene;
	}
	
	public boolean isPerSample() {
		return perSample;
	}
	
	public JSon getJSonPath() {
		return jsonPath;
	}

	public String getDescription() {
		return description;
	}

	public Annotation getAnnotationCode() {
		return annotation;
	}

	public String getAnnotationHeader() {
		return header;
	}
	
	public String[] getAnnotationHeaders() {
		if (header == null || header.length() == 0) return null;
		return header.split("&")[0].split("\\|");
	}
	
	public String getAnnotationHeaderColumn() {
		String[] headers = getAnnotationHeaders();
		return headers[headers.length-1];
	}
	
	public boolean isVEPAnnotation() {
		if (header == null || header.length() == 0) return false;
		return header.startsWith("INFO|CSQ|");
	}
	
	public String getVEPAnnotationHeader() {
		if (!isVEPAnnotation()) return null;
		return header.split("&")[0].split("\\|")[2];
	}
	
	/**
	 * Some annotations can contain multiple values, depending on another specific field.
	 * For example, in dbNSFP, the column FATHMM_score contains multiple scores separated by ";", corresponding to the column Ensembl_proteinid.
	 * The annotation header is then like "FATHMM_score&;Ensembl_proteinid", where the first part is the field name, the second part is the separator, and the third part is the field used to distinguish multiple entries.
	 * 
	 * @return true if this field can contain multiple entries in the annotation source 
	 */
	public boolean hasMultipleAnnotations() {
		if (header == null || header.length() == 0) return false;
		if (header.split("&").length == 1) return false;
		return header.split("&")[1].length() > 2;
	}
	
	/**
	 * Some annotations can contain multiple values, and the maximum amongst them must be selected.
	 * 
	 * @return
	 */
	public boolean hasMaxAnnotations() {
		if (!hasMultipleAnnotations()) return false;
		return header.split("&")[1].substring(1).equalsIgnoreCase("MAX");
	}
	
	/**
	 * Some annotations must be splitted in multiple fields.
	 * For example, in VEP, the CSQ of Condel is like "deleterious(0.919)", which should be splitted in fields condel_pred and condel_score.
	 * The annotation header is then like "INFO|CSQ|Condel&(1" for condel_pred and "INFO|CSQ|Condel&(2" for condel_score.
	 * 
	 * @return true if this field must be splitted in multiple fields in the annotation source
	 */
	public boolean hasSplittedAnnotations() {
		if (header == null || header.length() == 0) return false;
		if (header.split("&").length == 1) return false;
		return header.split("&")[1].length() == 2;
	}

	/**
	 * The annotation contains multiple values, depending on another specific field.
	 * For example, in dbNSFP, the column FATHMM_score contains multiple scores separated by ";", corresponding to the column Ensembl_proteinid.
	 * The annotation header is then like "FATHMM_score&;Ensembl_proteinid", where the first part is the field name, the second part is the separator, and the third part is the field used to distinguish multiple entries.
	 * In that case this method would return "Ensembl_proteinid". 
	 * 
	 * @return the field used to distinguish multiple entries, or NULL if it's a single entry field.
	 */
	public String getMultipleAnnotationsField() {
		if (!hasMultipleAnnotations()) return null;
		return header.split("&")[1].substring(1);				
	}
	
	/**
	 * The annotation must be splitted in multiple fields.
	 * For example, in VEP, the CSQ of Condel is like "deleterious(0.919)", which should be splitted in fields condel_pred and condel_score.
	 * The annotation header is then like "INFO|CSQ|Condel&(1" for condel_pred and "INFO|CSQ|Condel&(2" for condel_score.
	 * In that case this method would return "1" for condel_pred and "2" for condel_score.
	 * 
	 * @return the position of the value in the splitted annotation, or -1 if it's a single field.
	 */
	public int getSplittedAnnotationsPosition() {
		if (!hasSplittedAnnotations()) return -1;
		return Integer.parseInt(header.split("&")[1].substring(1));							
	}
	
	/**
	 * The annotation contains multiple values, depending on another specific field.
	 * For example, in dbNSFP, the column FATHMM_score contains multiple scores separated by ";", corresponding to the column Ensembl_proteinid.
	 * The annotation header is then like "FATHMM_score&;Ensembl_proteinid", where the first part is the field name, the second part is the separator, and the third part is the field used to distinguish multiple entries.
	 * In that case this method would return ";". 
	 * 
	 * @return the separator used to distinguish multiple entries, or NULL if it's a single entry field..
	 */
	public String getMultipleAnnotationsSeparator() {
		if (!hasMultipleAnnotations()) return null;
		if (isVEPAnnotation() && getAnnotationCode() == Annotation.VCF) return "&"; //VEP replace any separator by "&" in the VCF INFO field
		return header.split("&")[1].substring(0,1);		
	}
	
	/**
	 * The annotation must be splitted in multiple fields.
	 * For example, in VEP, the CSQ of Condel is like "deleterious(0.919)", which should be splitted in fields condel_pred and condel_score.
	 * The annotation header is then like "INFO|CSQ|Condel&(1" for condel_pred and "INFO|CSQ|Condel&(2" for condel_score.
	 * In that case this method would return "(".
	 * 
	 * @return the separator used to split the annotation in multiple fields, or NULL if it's a single field.
	 */
	public String getSplittedAnnotationsSeparator() {
		if (!hasSplittedAnnotations()) return null;
		return header.split("&")[1].substring(0,1);		
	}
	
	/**
	 * The annotation contains one value per alternative allele (and no value for the reference allele)
	 * @return
	 */
	public boolean needsAnnotationForEachAlternative() {
		if (header == null || header.length() == 0) return false;
		if (header.split("&").length == 1) return false;
		return header.split("&")[1].equalsIgnoreCase("A");
	}
	
	/**
	 * The annotation contains one value for the reference allele and one value per alternative allele.
	 * This field must hold the reference value.
	 * @return
	 */
	public boolean needsAnnotationForReference() {
		if (header == null || header.length() == 0) return false;
		if (header.split("&").length == 1) return false;
		return header.split("&")[1].equalsIgnoreCase("R");
	}
	
	/**
	 * The annotation contains one value for the reference allele and one value per alternative allele.
	 * This field must hold the alternative value.
	 * @return
	 */
	public boolean needsAnnotationForEachAlternativeAndReference() {
		if (header == null || header.length() == 0) return false;
		if (header.split("&").length == 1) return false;
		return header.split("&")[1].equalsIgnoreCase("RA");
	}
	
	public String getSource() {
		return source;
	}
	
	public String getDescriptionAndSource() {
		String res = description;
		if (source.length() > 0){
			if (!res.endsWith(".")) res += ".";
			res += " Source: " + source;
		}
		return res;
	}

	public String getHtmlTooltip(){
		String improvedSource = source;
		if (improvedSource.equalsIgnoreCase("ensembl") && Highlander.getCurrentAnalysis() != null) {
			improvedSource = improvedSource + " " + Highlander.getCurrentAnalysis().getReference().getEnsemblVersion();
		}
		if (this == consequence) {
			StringBuilder table = new StringBuilder();
			table.append("<tr><td><b>Sequence Ontology</b></td><td><b>Impact</b></td><td><b>Consensus prediction</b></td><td><b>Description</b></td></tr>");
			for (Consequence csq : Consequence.values()) {
				table.append("<tr><td>"+csq.getDisplayTerm()+"</td><td>"+csq.getImpact()+"</td><td style=\"text-align: center;\">"+csq.getConsensusPredictionStartingValue()+"</td><td>"+csq.getDescription()+"</td></tr>");
			}
			return "<html><BODY style=\"font-family: Verdana; font-size: 7px; \"><b>["+getName()+"]</b><br>"+
					"<table border=0 cellspacing=0>"+table.toString()+"</table>"+
					((improvedSource.length() > 0)?"<br><i>Source: "+improvedSource+"</i>":"")+"</BODY></html>";
		}else {
			return "<html><b>["+getName()+"]</b><br>"+
				getDescription().replace("<", "&lt;").replace(">", "&gt;").replace("i.e.", "<i>i.e.</i>").replace("e.g.", "<i>e.g.</i>").replace(". ", ".<br>").replace(": ", ":<br>").replace(" ; ", ";<br>")+
				((improvedSource.length() > 0)?"<br><i>Source: "+improvedSource+"</i>":"")+"</html>";
		}
	}

	public Class<?> getFieldClass() {
		return fieldClass;
	}

	public String getVcfClass() {
		switch (fieldClass.getSimpleName()) {
		case "Integer":
		case "Long":
			return "Integer";
		case "Double":
		case "Float":
			return "Float";
			//Not implemented yet, now just a string field, like field=true/field=false
			//case "Boolean":
			//	return "Flag";
		case "Character":
			return "Character";
		default:
			return "String";
		}
	}

	public List<ComparisonOperator> getPossibleComparisonOperators(){
		return new ArrayList<ComparisonOperator>(comparisonOps);
	}

	public Category getCategory(){
		return cat;
	}

	public int getSize(){
		return size;
	}

	public static Map<String, Integer> getDefaultWidths(){
		return new LinkedHashMap<>(fieldWidths);
	}
	
	public int getAlignment(){
		return alignment;
	}

	public static Map<String, Integer> getDefaultAlignments(){
		return new LinkedHashMap<>(fieldAlignments);
	}
	
	public int getOrdering(){
		return ordering;
	}

	public boolean hasPossibleValues(HighlanderDatabase DB, AnalysisFull analysis){
		boolean has = false;
		try{
			try (Results res = DB.select(Schema.HIGHLANDER, 
					"SELECT * " + Table.from(Suffix._possible_values, analysis) 
					+ "WHERE `"+Field.field+"` = '"+getName()+"' LIMIT 1")) {
				if (res.next()){
					has = true;
				}
			}
		}catch(Exception ex){
			ex.printStackTrace();
		}
		return has;
	}

	@Override
	public String toString(){
		return name;
	}

	@Override
	public int hashCode() {
		return name.hashCode();
	}

	@Override
	public boolean equals(Object obj){
		if (this == obj)
			return true;
		if (obj == null)
			return false;
		if (!(obj instanceof Field))
			return false;
		return compareTo((Field)obj) == 0;
	}

	@Override
	public int compareTo(Field field){
		//If two fields have the same name in different tables, they are considered equal (it should be a e.g. foreign key)
		//return (table+"."+toString()).compareTo(field.table+"."+field.toString());
		return name.compareTo(field.name);
	}
}
