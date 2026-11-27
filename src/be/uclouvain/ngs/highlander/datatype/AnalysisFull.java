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

package be.uclouvain.ngs.highlander.datatype;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.sql.Blob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;

import org.apache.commons.lang.WordUtils;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.Resources;
import be.uclouvain.ngs.highlander.administration.users.User;
import be.uclouvain.ngs.highlander.administration.users.User.Settings;
import be.uclouvain.ngs.highlander.database.Field;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase.Schema;
import be.uclouvain.ngs.highlander.database.Results;
import be.uclouvain.ngs.highlander.database.SqlGenerator;
import be.uclouvain.ngs.highlander.database.Table;
import be.uclouvain.ngs.highlander.database.Table.Suffix;

/**
 * 	Analysis only contains analysis name
 * 	AnalysisFull contains all information available in the database (reference, sequencing target, URLs, icon, file extensions, ...)
 * 	AnalysisFull extends Analysis.
 * 
 * 	In some case, like when creating a new empty database, you don't have all information yet.
 * 	In other cases, like with some dbBuilder functions, you don't have a database at all, but you manipulate Analysis names.
 * 
 *  "Dividing" the class in 2 makes sure that if a methods needs e.g. the variant caller, it asks for an AnalysisFull. 
 *  
 * @author Raphaël Helaers
 *
 */
public class AnalysisFull extends Analysis implements Comparable<Analysis> {

	public static enum VariantCaller {GATK,MUTECT,TORRENT,LIFESCOPE,SV,OTHER}

	protected String sequencingTarget;
	protected Reference reference;
	protected VariantCaller variantCaller;
	
	private int ordering;
	private ImageIcon icon;
	private ImageIcon smallIcon;
	private String bamURL;
	private String vcfURL;
	private String bamDIR;
	private String vcfDIR;
	private String vcfExtension;

	public AnalysisFull(String name, VariantCaller caller, Reference reference, String sequencingTarget, String bamURL, String vcfURL, String bamDIR, String vcfDIR, String vcfExtension, String vcfIndelExtension){
		super(name);
		this.variantCaller = caller;
		this.reference = reference;
		this.sequencingTarget = sequencingTarget;
		this.bamURL = bamURL;
		this.vcfURL = vcfURL;
		this.bamDIR = bamDIR;
		this.vcfDIR = vcfDIR;
		this.vcfExtension = vcfExtension;
	}

	public AnalysisFull(Analysis analysis) throws Exception {
		super(analysis.name);
		fetchInfo();
	}
	
	public AnalysisFull(String name) throws Exception{
		super(name);
		fetchInfo();
	}
	
	public AnalysisFull(Results res) throws Exception {
		super(res.getString("analysis"));
		setFields(res);
	}

	public void fetchInfo() throws Exception {
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT * " + Table.from(Suffix.analyses) + " WHERE `analysis` = '"+name+"'")) {
			if (res.next()){
				setFields(res);
			}
		}
	}

	private void setFields(Results res) throws Exception {
		name = res.getString("analysis");
		String refName = res.getString("reference");
		if (refName != null) {
			reference = new Reference(refName);
		}else {
			throw new Exception("Analysis " + name + " has no reference genome !");
		}
		sequencingTarget = res.getString("sequencing_target");
		variantCaller = VariantCaller.valueOf(res.getString("variant_caller"));	
		try{
			//Won't work when updating to version 17 because of vcf_extension renamed
			vcfExtension = res.getString("vcf_extension");
			Blob imagedata = res.getBlob("icon") ;
			//Won't work on a Unix without X11, put the try/catch for the dbBuilder to work on those
			BufferedImage img = ImageIO.read(imagedata.getBinaryStream());
			icon = new ImageIcon(img);	
			smallIcon = Resources.getScaledIcon(icon.getImage(), 24);
		}catch(Exception ex){
			//ex.printStackTrace();
		}
		bamURL = res.getString("bam_url");
		vcfURL = res.getString("vcf_url");
		bamDIR = res.getString("bam_dir");
		vcfDIR = res.getString("vcf_dir");
		ordering = res.getInt("ordering");
	}

	public void insert(File iconFile) throws Exception {
		int count = 0;
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT COUNT(*) " + Table.from(Suffix.analyses) + " WHERE `"+Field.analysis+"` = '"+name+"'")) {
			if (res.next()){
				count = res.getInt(1);
			}
		}
		if (count > 0){
			throw new Exception("Analisys '"+name+"' already exists in the database");
		}else {
			List<AnalysisFull> availableAnalyses = getAvailableAnalyses();
			//Creating all Highlander tables for this analysis
			try (Connection con = Highlander.getDB().getConnection(null, Schema.HIGHLANDER)){
				List<String> statements = new ArrayList<>();
					statements.addAll(Arrays.asList(SqlGenerator.createSampleAnnotations(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createCustomAnnotationsVarSamples(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createAlleleFrequencies(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createAlleleFrequenciesPerPathology(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createUserAnnotationsEvaluations(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createUserAnnotationsNumEvaluations(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createPossibleValues(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createCoverageRegions(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createCoverage(this).toString().split(";\n")));
					try (Statement st = con.createStatement()){
						for (int i=0 ; i < statements.size() ; i++){
							st.addBatch(statements.get(i));
						}
						st.executeBatch();
					}
			}
			//Insert this analysis in analyses table
			ordering = 0;
			for (AnalysisFull a : availableAnalyses) {
				if (a.getOrdering() > ordering) ordering = a.getOrdering();
			}
			ordering++;
			try (Connection con = Highlander.getDB().getConnection(null, Schema.HIGHLANDER)){
				try (PreparedStatement pstmt = con.prepareStatement(Highlander.getDB().formatQuery(Schema.HIGHLANDER, 
						"INSERT INTO " + Table.quoted(Suffix.analyses) + " "
								+ "(`analysis`,`reference`,`icon`,`ordering`,`sequencing_target`,`variant_caller`,"
								+ "`bam_url`,`vcf_url`,`bam_dir`,`vcf_dir`,`vcf_extension`) "
								+ "VALUES ("
								+ "'"+name+"',"
								+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getReference().toString())+"',"
								+ "?,"
								+ ""+ordering+","
								+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getSequencingTarget())+"',"
								+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getVariantCaller().toString())+"',"
								+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getBamRepository())+"',"
								+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getVcfRepository())+"',"
								+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getBamDirectory())+"',"
								+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getVcfDirectory())+"',"
								+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getVcfExtension())+"'"
								+ ")"))){
					FileInputStream input = new FileInputStream(iconFile);
					pstmt.setBinaryStream(1, input);
					pstmt.executeUpdate();
				}
			}
			Image img = ImageIO.read(iconFile);
			icon = new ImageIcon(img);	
			smallIcon = Resources.getScaledIcon(icon.getImage(), 24);
			//Link all non custom annotation fields to this new analysis 
			Highlander.getDB().insert(Schema.HIGHLANDER, 
					"INSERT INTO " + Table.quoted(Suffix.fields_analyses) + " (`field`,`analysis`) "
					+ "SELECT `field`, '"+name+"' " + Table.from(Suffix.fields) + " WHERE `table` != '"+Suffix._custom_annotations_vargenes+"' AND `table` != '"+Suffix._custom_annotations_varsamples+"'");
			//Set default columns
			setDefaultColumns();
		}
	}
	
	public void update() throws Exception {
		Highlander.getDB().update(Schema.HIGHLANDER, "UPDATE " + Table.quoted(Suffix.analyses) + " SET " +
				"reference = '"+Highlander.getDB().format(Schema.HIGHLANDER, getReference().toString())+"', " +
				"ordering = "+getOrdering()+", " +
				"sequencing_target = '"+Highlander.getDB().format(Schema.HIGHLANDER, getSequencingTarget())+"', " +
				"bam_url = '"+Highlander.getDB().format(Schema.HIGHLANDER, getBamRepository())+"', " +
				"vcf_url = '"+Highlander.getDB().format(Schema.HIGHLANDER, getVcfRepository())+"', " +
				"bam_dir = '"+Highlander.getDB().format(Schema.HIGHLANDER, getBamDirectory())+"', " +
				"vcf_dir = '"+Highlander.getDB().format(Schema.HIGHLANDER, getVcfDirectory())+"', " +
				"vcf_extension = '"+Highlander.getDB().format(Schema.HIGHLANDER, getVcfExtension())+"', " +
				"variant_caller = '"+Highlander.getDB().format(Schema.HIGHLANDER, getVariantCaller().toString())+"' " +
				"WHERE analysis = '"+name+"'");		
	}
	
	public void delete() throws Exception {
		//Delete Highlander tables supporting this analysis
		for (Suffix s : Suffix.values()) {
			if (s.getLevel() == Table.Level.ANALYSIS) {
		    Highlander.getDB().update(Schema.HIGHLANDER, "DROP table " + Table.quoted(s, this));
			}
		}
		//Delete project imported in this analysis
		Highlander.getDB().update(Schema.HIGHLANDER, Table.deleteFrom(Suffix.projects_analyses)+" WHERE `analysis` = '"+name+"'");
		//Delete user data (filters, etc) linked to this analysis
		Highlander.getDB().update(Schema.HIGHLANDER, Table.deleteFrom(Suffix.users_data)+" WHERE `analysis` = '"+name+"' OR `value` = 'found_in_" + name + "'");
		Highlander.getDB().update(Schema.HIGHLANDER, "UPDATE "+Table.quoted(Suffix.users_data)+" SET `value` = REPLACE(`value`,'°found_in_" + name + "°','°') WHERE `analysis` = '"+name+"'");
		//Delete entry from analyses table
		Highlander.getDB().update(Schema.HIGHLANDER, Table.deleteFrom(Suffix.analyses)+" WHERE analysis = '"+name+"'");
	}
	
	public void updateIcon(File file) throws Exception {
		try (Connection con = Highlander.getDB().getConnection(null, Schema.HIGHLANDER)){
			try (PreparedStatement pstmt = con.prepareStatement(Highlander.getDB().formatQuery(Schema.HIGHLANDER,"UPDATE analyses SET icon = ? WHERE analysis = '"+name+"'"))){
				FileInputStream input = new FileInputStream(file);
				pstmt.setBinaryStream(1, input);
				pstmt.executeUpdate();
			}
		}
		Image img = ImageIO.read(file);
		icon = new ImageIcon(img);	
		smallIcon = Resources.getScaledIcon(icon.getImage(), 24);
	}
	
	//TODO APRES DB 18 FONCTIONNELLE - update liste des colonnes par défaut
	public void setDefaultColumns() throws Exception {
		List<String> fields = new ArrayList<>();
		if (!getReference().getSpecies().equals("homo_sapiens")){
			fields.add("chr");
			fields.add("pos");
			fields.add("length");
			fields.add("reference");
			fields.add("alternative");
			fields.add("gene_symbol");
			fields.add("variant_type");
			fields.add("sample");
			fields.add("pathology");
			fields.add("population");
			fields.add("sample_type");
			fields.add("hgvs_dna");
			fields.add("hgvs_protein");
			fields.add("strand");
			fields.add("amino_acids");
			fields.add("exon");
			fields.add("intron");
			fields.add("num_genes");
			fields.add("allele_num");
			fields.add("filters");
			fields.add("confidence");
			fields.add("zygosity");
			fields.add("read_depth");
			fields.add("allelic_depth_ref");
			fields.add("allelic_depth_alt");
			fields.add("allelic_depth_proportion_ref");
			fields.add("allelic_depth_proportion_alt");
			fields.add("consequence_highest");
			fields.add("consequence");
			fields.add("impact");
			fields.add("local_af");
			fields.add("local_ac");
			fields.add("local_het");
			fields.add("local_hom");
			fields.add("local_pathologies");
			fields.add("feature_id");
			fields.add("biotype");
			fields.add("variant_of_interest");
			fields.add("gene_of_interest");
			fields.add("sample_of_interest");
			fields.add("evaluation");
			fields.add("num_evaluated_as_type_1");
			fields.add("num_evaluated_as_type_2");
			fields.add("num_evaluated_as_type_3");
			fields.add("num_evaluated_as_type_4");
			fields.add("num_evaluated_as_type_5");
			fields.add("check_insilico");
			fields.add("reporting");
			fields.add("check_validated_variant");
			fields.add("check_somatic_variant");
			fields.add("check_segregation");
		}else if (variantCaller == VariantCaller.SV){
			fields.add("chr");
			fields.add("pos");
			fields.add("sv_start");
			fields.add("sv_end");
			fields.add("length");
			fields.add("reference");
			fields.add("alternative");
			fields.add("gene_symbol");
			fields.add("variant_type");
			fields.add("sv_type");
			fields.add("sample");
			fields.add("pathology");
			fields.add("population");
			fields.add("sample_type");
			fields.add("cnv_nexons");
			fields.add("num_genes");
			fields.add("dbvar_event");
			fields.add("promoters");
			fields.add("dbvar_variant");
			fields.add("dbvar_status");
			fields.add("tad_coordinates");
			fields.add("encode_experiments");
			fields.add("cosmic_cnv_id");
			fields.add("cosmic_cnv_mut_typ");
			fields.add("gc_content_left");
			fields.add("gc_content_right");
			fields.add("repeats_type_left");
			fields.add("repeats_coord_left");
			fields.add("repeats_type_right");
			fields.add("repeats_coord_right");
			fields.add("nearest_ss_dist");
			fields.add("nearest_ss_type");
			fields.add("seg_dup_left");
			fields.add("seg_dup_right");
			fields.add("gap_left");
			fields.add("gap_right");
			fields.add("encode_blacklist_characteristics_left");
			fields.add("encode_blacklist_left");
			fields.add("encode_blacklist_characteristics_right");
			fields.add("encode_blacklist_right");
			fields.add("filters");
			fields.add("confidence");
			fields.add("num_hom_overlap");
			fields.add("num_het_overlap");
			fields.add("ratio_het_hom_overlap");
			fields.add("ratio_het_total_overlap");
			fields.add("num_total_cohort");
			fields.add("compound_het");
			fields.add("cnv_read_ratio");
			fields.add("zygosity");
			fields.add("annotsv_ranking");
			fields.add("annotsv_ranking_criteria");
			fields.add("local_af");
			fields.add("local_ac");
			fields.add("local_het");
			fields.add("local_hom");
			fields.add("local_pathologies");
			fields.add("ddd_del_if");
			fields.add("ddd_dup_if");
			fields.add("dgv_gain_if");
			fields.add("dgv_loss_if");
			fields.add("imh_af");
			fields.add("p3_1000g_sv_af");
			fields.add("gnomad_sv_id");
			fields.add("gnomad_sv_an");
			fields.add("gnomad_sv_het");
			fields.add("gnomad_sv_nhomalt");
			fields.add("gnomad_sv_af");
			fields.add("gnomad_sv_af_grpmax");
			fields.add("gnomad_sv_id_others");
			fields.add("feature_id");
			fields.add("uniprot_isoform");
			fields.add("mane_select");
			fields.add("sv_cds_length");
			fields.add("sv_tx_length");
			fields.add("sv_location");
			fields.add("sv_location_cds");
			fields.add("sv_frame_shift");
			fields.add("acmg_genes");
			fields.add("exac_missense_score");
			fields.add("exac_synonymous_score");
			fields.add("gnomad_lof_pLI");
			fields.add("gnomad_lof_pRec");
			fields.add("gnomad_lof_pNull");
			fields.add("exac_del_score");
			fields.add("exac_dup_score");
			fields.add("exac_cnv_score");
			fields.add("exac_cnv_flag");
			fields.add("rvis_percentile_evs");
			fields.add("lof_fdr_exac");
			fields.add("rvis_percentile_exac");
			fields.add("gdi_phred");
			fields.add("loftool_score");
			fields.add("essential_gene");
			fields.add("gene_indispensability_pred");
			fields.add("haploinsufficiency");
			fields.add("haploinsufficiency_ghis");
			fields.add("recessive_probability");
			fields.add("clingen_haploinsufficiency_score");
			fields.add("omim_phenotypes");
			fields.add("omim_inheritance");
			fields.add("omim_morbidgenes");
			fields.add("omim_morbidgenes_candidates");
			fields.add("ddd_status");
			fields.add("ddd_mode");
			fields.add("ddd_consequence");
			fields.add("ddd_disease");
			fields.add("ddd_pmids");
			fields.add("ddd_haploinsufficiency");
			fields.add("variant_of_interest");
			fields.add("gene_of_interest");
			fields.add("sample_of_interest");
			fields.add("evaluation");
			fields.add("num_evaluated_as_type_1");
			fields.add("num_evaluated_as_type_2");
			fields.add("num_evaluated_as_type_3");
			fields.add("num_evaluated_as_type_4");
			fields.add("num_evaluated_as_type_5");
			fields.add("check_insilico");
			fields.add("reporting");
			fields.add("check_validated_variant");
			fields.add("check_somatic_variant");
			fields.add("check_segregation");
		}else if (variantCaller == VariantCaller.MUTECT){
			fields.add("chr");
			fields.add("pos");
			fields.add("length");
			fields.add("reference");
			fields.add("alternative");
			fields.add("gene_symbol");
			fields.add("variant_type");
			fields.add("sample");
			fields.add("pathology");
			fields.add("population");
			fields.add("sample_type");
			fields.add("hgvs_dna");
			fields.add("hgvs_protein");
			fields.add("strand");
			fields.add("amino_acids");
			fields.add("exon");
			fields.add("intron");
			fields.add("num_genes");
			fields.add("allele_num");
			fields.add("filters");
			fields.add("confidence");
			fields.add("event_count");
			fields.add("haplotype_count");
			fields.add("max_events_distance");
			fields.add("min_events_distance");
			fields.add("normal_lod_score");
			fields.add("tumor_lod_score");
			fields.add("pon_count");
			fields.add("allele_fraction_tumor");
			fields.add("fraction_oxog");
			fields.add("alternative_F1R2");
			fields.add("alternative_F2R1");
			fields.add("reference_F1R2");
			fields.add("reference_F2R1");
			fields.add("phasing_haplotype");
			fields.add("phasing_id");
			fields.add("quality_score_sum_ref");
			fields.add("quality_score_sum_alt");
			fields.add("contamination_quality");
			fields.add("germline_quality");
			fields.add("median_base_quality_alt");
			fields.add("median_base_quality_ref");
			fields.add("median_fragment_length_alt");
			fields.add("median_fragment_length_ref");
			fields.add("median_mapping_quality_alt");
			fields.add("median_mapping_quality_ref");
			fields.add("median_pos");
			fields.add("n_count");
			fields.add("neg_artifact_lod");
			fields.add("original_contig_match");
			fields.add("pop_af");
			fields.add("read_orientation_quality");
			fields.add("sequencing_quality");
			fields.add("str_quality");
			fields.add("strand_bias_quality");
			fields.add("symmetric_odds_ratio");
			fields.add("unique_alt_read_count");
			fields.add("zygosity");
			fields.add("read_depth");
			fields.add("allelic_depth_ref");
			fields.add("allelic_depth_alt");
			fields.add("allelic_depth_proportion_ref");
			fields.add("allelic_depth_proportion_alt");
			fields.add("consequence_highest");
			fields.add("consequence");
			fields.add("impact");
			fields.add("clinvar_sci");
			fields.add("consensus_prediction");
			fields.add("consensus_prediction_missense");
			fields.add("consensus_prediction_splicing");
			fields.add("am_class");
			fields.add("primateai_pred");
			fields.add("mutationtaster_pred");
			fields.add("aloft_pred");
			fields.add("bayesdel_addaf_pred");
			fields.add("carol_pred");
			fields.add("clinpred_pred");
			fields.add("condel_pred");
			fields.add("consensusvep_cvep");
			fields.add("deogen2_pred");
			fields.add("eve_class");
			fields.add("esm1b_pred");
			fields.add("list-s2_pred");
			fields.add("m-cap_pred");
			fields.add("metalr_pred");
			fields.add("metarnn_pred");
			fields.add("metasvm_pred");
			fields.add("mutpred2_pred");
			fields.add("mutationassessor_pred");
			fields.add("provean_pred");
			fields.add("polyphen2_hdiv_pred");
			fields.add("sift4g_pred");
			fields.add("sift_pred");
			fields.add("fathmm-xf_coding_pred");
			fields.add("cadd_phred");
			fields.add("dann_score");
			fields.add("gmvp_score");
			fields.add("gpn_msa_score");
			fields.add("mpc_score");
			fields.add("mutformer_score");
			fields.add("mutscore_score");
			fields.add("mvp_score");
			fields.add("phactboost_score");
			fields.add("revel");
			fields.add("remm");
			fields.add("varity_r_score");
			fields.add("vest4_score");
			fields.add("promoterai_promoterai");
			fields.add("spliceai_pred_ds_ag");
			fields.add("spliceai_pred_ds_al");
			fields.add("spliceai_pred_ds_dg");
			fields.add("spliceai_pred_ds_dl");
			fields.add("pangolin_gain_score");
			fields.add("pangolin_loss_score");
			fields.add("mlcsplice_mlcsplice_score");
			fields.add("maxentscan_diff");
			fields.add("ada_score");
			fields.add("rf_score");
			fields.add("local_af");
			fields.add("local_ac");
			fields.add("local_het");
			fields.add("local_hom");
			fields.add("local_pathologies");
			fields.add("gnomadg_ac");
			fields.add("gnomadg_af");
			fields.add("gnomadg_nhomalt");
			fields.add("gnomade_ac");
			fields.add("gnomade_af");
			fields.add("gnomade_nhomalt");
			fields.add("feature_id");
			fields.add("mane_select");
			fields.add("uniprot_isoform");
			fields.add("cosmic_id");
			fields.add("biotype");
			fields.add("gnomad_lof_oe_ci_upper");
			fields.add("gnomad_lof_pLI");
			fields.add("haploinsufficiency");
			fields.add("clingen_haploinsufficiency_score");
			fields.add("recessive_probability");
			fields.add("variant_of_interest");
			fields.add("gene_of_interest");
			fields.add("sample_of_interest");
			fields.add("evaluation");
			fields.add("num_evaluated_as_type_1");
			fields.add("num_evaluated_as_type_2");
			fields.add("num_evaluated_as_type_3");
			fields.add("num_evaluated_as_type_4");
			fields.add("num_evaluated_as_type_5");
			fields.add("check_insilico");
			fields.add("reporting");
			fields.add("check_validated_variant");
			fields.add("check_somatic_variant");
			fields.add("check_segregation");
		}else if (variantCaller == VariantCaller.TORRENT){
			fields.add("chr");
			fields.add("pos");
			fields.add("length");
			fields.add("reference");
			fields.add("alternative");
			fields.add("gene_symbol");
			fields.add("variant_type");
			fields.add("sample");
			fields.add("pathology");
			fields.add("population");
			fields.add("sample_type");
			fields.add("hgvs_dna");
			fields.add("hgvs_protein");
			fields.add("strand");
			fields.add("amino_acids");
			fields.add("exon");
			fields.add("intron");
			fields.add("num_genes");
			fields.add("allele_num");
			fields.add("filters");
			fields.add("confidence");
			fields.add("test_messy_reads_pval");
			fields.add("test_messy_reads_pred");
			fields.add("test_messy_end_prop");
			fields.add("test_messy_end_pred");
			fields.add("test_low_phred_score_mean");
			fields.add("test_low_phred_score_median");
			fields.add("test_low_phred_score_prop");
			fields.add("test_low_phred_score_pred");
			fields.add("test_low_mapqv_value_mean");
			fields.add("test_low_mapqv_value_median");
			fields.add("test_low_mapqv_value_prop");
			fields.add("test_low_mapqv_value_pred");
			fields.add("test_strand_bias_pval");
			fields.add("test_strand_bias_pred");
			fields.add("test_under_influence_of_homopolymer");
			fields.add("test_likely_caused_by_homopolymer");
			fields.add("test_number_of_alternatives");
			fields.add("test_not_in_all_amplicons");
			fields.add("test_in_repeat");
			fields.add("zygosity");
			fields.add("read_depth");
			fields.add("allelic_depth_ref");
			fields.add("allelic_depth_alt");
			fields.add("allelic_depth_proportion_ref");
			fields.add("allelic_depth_proportion_alt");
			fields.add("consequence_highest");
			fields.add("consequence");
			fields.add("impact");
			fields.add("clinvar_clnsig");
			fields.add("consensus_prediction");
			fields.add("consensus_prediction_missense");
			fields.add("consensus_prediction_splicing");
			fields.add("am_class");
			fields.add("primateai_pred");
			fields.add("mutationtaster_pred");
			fields.add("aloft_pred");
			fields.add("bayesdel_addaf_pred");
			fields.add("carol_pred");
			fields.add("clinpred_pred");
			fields.add("condel_pred");
			fields.add("consensusvep_cvep");
			fields.add("deogen2_pred");
			fields.add("eve_class");
			fields.add("esm1b_pred");
			fields.add("list-s2_pred");
			fields.add("m-cap_pred");
			fields.add("metalr_pred");
			fields.add("metarnn_pred");
			fields.add("metasvm_pred");
			fields.add("mutpred2_pred");
			fields.add("mutationassessor_pred");
			fields.add("provean_pred");
			fields.add("polyphen2_hdiv_pred");
			fields.add("sift4g_pred");
			fields.add("sift_pred");
			fields.add("fathmm-xf_coding_pred");
			fields.add("cadd_phred");
			fields.add("dann_score");
			fields.add("gmvp_score");
			fields.add("gpn_msa_score");
			fields.add("mpc_score");
			fields.add("mutformer_score");
			fields.add("mutscore_score");
			fields.add("mvp_score");
			fields.add("phactboost_score");
			fields.add("revel");
			fields.add("remm");
			fields.add("varity_r_score");
			fields.add("vest4_score");
			fields.add("promoterai_promoterai");
			fields.add("spliceai_pred_ds_ag");
			fields.add("spliceai_pred_ds_al");
			fields.add("spliceai_pred_ds_dg");
			fields.add("spliceai_pred_ds_dl");
			fields.add("pangolin_gain_score");
			fields.add("pangolin_loss_score");
			fields.add("mlcsplice_mlcsplice_score");
			fields.add("maxentscan_diff");
			fields.add("ada_score");
			fields.add("rf_score");
			fields.add("local_af");
			fields.add("local_ac");
			fields.add("local_het");
			fields.add("local_hom");
			fields.add("local_pathologies");
			fields.add("gnomadg_ac");
			fields.add("gnomadg_af");
			fields.add("gnomadg_nhomalt");
			fields.add("gnomade_ac");
			fields.add("gnomade_af");
			fields.add("gnomade_nhomalt");
			fields.add("feature_id");
			fields.add("mane_select");
			fields.add("uniprot_isoform");
			fields.add("cosmic_id");
			fields.add("biotype");
			fields.add("gnomad_lof_oe_ci_upper");
			fields.add("gnomad_lof_pLI");
			fields.add("haploinsufficiency");
			fields.add("clingen_haploinsufficiency_score");
			fields.add("recessive_probability");
			fields.add("variant_of_interest");
			fields.add("gene_of_interest");
			fields.add("sample_of_interest");
			fields.add("evaluation");
			fields.add("num_evaluated_as_type_1");
			fields.add("num_evaluated_as_type_2");
			fields.add("num_evaluated_as_type_3");
			fields.add("num_evaluated_as_type_4");
			fields.add("num_evaluated_as_type_5");
			fields.add("check_insilico");
			fields.add("reporting");
			fields.add("check_validated_variant");
			fields.add("check_somatic_variant");
			fields.add("check_segregation");
		}else {
			fields.add("chr");
			fields.add("pos");
			fields.add("length");
			fields.add("reference");
			fields.add("alternative");
			fields.add("gene_symbol");
			fields.add("variant_type");
			fields.add("sample");
			fields.add("pathology");
			fields.add("population");
			fields.add("sample_type");
			fields.add("hgvs_dna");
			fields.add("hgvs_protein");
			fields.add("strand");
			fields.add("amino_acids");
			fields.add("exon");
			fields.add("intron");
			fields.add("num_genes");
			fields.add("allele_num");
			fields.add("filters");
			fields.add("confidence");
			fields.add("zygosity");
			fields.add("read_depth");
			fields.add("allelic_depth_ref");
			fields.add("allelic_depth_alt");
			fields.add("allelic_depth_proportion_ref");
			fields.add("allelic_depth_proportion_alt");
			fields.add("impact");
			fields.add("consequence_highest");
			fields.add("consequence");
			fields.add("clinvar_clnsig");
			fields.add("consensus_prediction");
			fields.add("consensus_prediction_missense");
			fields.add("consensus_prediction_splicing");
			fields.add("am_class");
			fields.add("primateai_pred");
			fields.add("mutationtaster_pred");
			fields.add("aloft_pred");
			fields.add("bayesdel_addaf_pred");
			fields.add("carol_pred");
			fields.add("clinpred_pred");
			fields.add("condel_pred");
			fields.add("consensusvep_cvep");
			fields.add("deogen2_pred");
			fields.add("eve_class");
			fields.add("esm1b_pred");
			fields.add("list-s2_pred");
			fields.add("m-cap_pred");
			fields.add("metalr_pred");
			fields.add("metarnn_pred");
			fields.add("metasvm_pred");
			fields.add("mutpred2_pred");
			fields.add("mutationassessor_pred");
			fields.add("provean_pred");
			fields.add("polyphen2_hdiv_pred");
			fields.add("sift4g_pred");
			fields.add("sift_pred");
			fields.add("fathmm-xf_coding_pred");
			fields.add("cadd_phred");
			fields.add("dann_score");
			fields.add("gmvp_score");
			fields.add("gpn_msa_score");
			fields.add("mpc_score");
			fields.add("mutformer_score");
			fields.add("mutscore_score");
			fields.add("mvp_score");
			fields.add("phactboost_score");
			fields.add("revel");
			fields.add("remm");
			fields.add("varity_r_score");
			fields.add("vest4_score");
			fields.add("promoterai_promoterai");
			fields.add("spliceai_pred_ds_ag");
			fields.add("spliceai_pred_ds_al");
			fields.add("spliceai_pred_ds_dg");
			fields.add("spliceai_pred_ds_dl");
			fields.add("pangolin_gain_score");
			fields.add("pangolin_loss_score");
			fields.add("mlcsplice_mlcsplice_score");
			fields.add("maxentscan_diff");
			fields.add("ada_score");
			fields.add("rf_score");
			fields.add("local_af");
			fields.add("local_ac");
			fields.add("local_het");
			fields.add("local_hom");
			fields.add("local_pathologies");
			fields.add("gnomade_ac_grpmax");
			fields.add("gnomade_af_grpmax");
			fields.add("gnomade_nhomalt_grpmax");
			fields.add("gnomade_ac");
			fields.add("gnomade_af");
			fields.add("gnomade_nhomalt");
			fields.add("gnomadg_ac_grpmax");
			fields.add("gnomadg_af_grpmax");
			fields.add("gnomadg_nhomalt_grpmax");
			fields.add("gnomadg_ac");
			fields.add("gnomadg_af");
			fields.add("gnomadg_nhomalt");
			fields.add("feature_id");
			fields.add("mane_select");
			fields.add("uniprot_isoform");
			fields.add("cosmic_id");
			fields.add("biotype");
			fields.add("gnomad_lof_oe_ci_upper");
			fields.add("gnomad_lof_pLI");
			fields.add("haploinsufficiency");
			fields.add("clingen_haploinsufficiency_score");
			fields.add("recessive_probability");
			fields.add("variant_of_interest");
			fields.add("gene_of_interest");
			fields.add("sample_of_interest");
			fields.add("evaluation");
			fields.add("num_evaluated_as_type_1");
			fields.add("num_evaluated_as_type_2");
			fields.add("num_evaluated_as_type_3");
			fields.add("num_evaluated_as_type_4");
			fields.add("num_evaluated_as_type_5");
			fields.add("check_insilico");
			fields.add("reporting");
			fields.add("check_validated_variant");
			fields.add("check_somatic_variant");
			fields.add("check_segregation");
		}
		User.saveDefaultSettings(name, Settings.DEFAULT_COLUMNS, fields);
	}
	
	public void setSequencingTarget(String sequencingTarget) {
		this.sequencingTarget = sequencingTarget;
	}

	public void setReference(Reference reference) {
		this.reference = reference;
	}

	public void setOrdering(int ordering) {
		this.ordering = ordering;
	}

	public void setBamURL(String bamURL) {
		this.bamURL = bamURL;
	}

	public void setVcfURL(String vcfURL) {
		this.vcfURL = vcfURL;
	}

	public void setBamDIR(String bamDIR) {
		this.bamDIR = bamDIR;
	}

	public void setVcfDIR(String vcfDIR) {
		this.vcfDIR = vcfDIR;
	}

	public void setVcfExtension(String vcfExtension) {
		this.vcfExtension = vcfExtension;
	}

	public int getOrdering() {
		return ordering;
	}
	
	public String getSequencingTarget(){
		return sequencingTarget;
	}

	public Reference getReference(){
		return reference;
	}

	public VariantCaller getVariantCaller(){
		return variantCaller;
	}

	public void setVariantCaller(VariantCaller variantCaller) {
		this.variantCaller = variantCaller;
	}

	public ImageIcon getIcon(){
		return icon;
	}

	public ImageIcon getSmallIcon(){
		return smallIcon;
	}

	public String getBamRepository(){
		return bamURL;
	}

	public String getVcfRepository(){
		return vcfURL;
	}
	
	public String getBamDirectory(){
		return bamDIR;
	}

	public String getBamFilename(String sample){
		return sample+".bam";
	}

	public String getBamURL(String sample){
		String url = bamURL;
		if (url.contains("@")){
			url = url.replace("@", sample);
		}
		if (url.contains("$")){
			String pathology = "unknown";
			try{
				try (Results res = Highlander.getDB().select(Schema.HIGHLANDER,
						"SELECT "+Field.pathology.getQuerySelectName(this, false)+" "
						+ Table.from(Suffix.projects)+" "
						+ Table.join(Suffix.pathologies)
						+ Table.join(Suffix.projects_analyses)
						+ "WHERE "+Field.analysis.getQueryWhereName(this, false)+" = '"+name+"' AND "+Field.sample.getQueryWhereName(this, false)+" = '"+sample+"'")) {
					if (res.next()) pathology = res.getString(1);
				}
			}catch(Exception ex){
				ex.printStackTrace();
			}
			url = url.replace("$", pathology);				
		}
		if (url.contains("#")){
			String population = "unknown";
			try{
				try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, 
						"SELECT "+Field.population.getQuerySelectName(this, false)+" "
						+ Table.from(Suffix.projects)+" "
						+ Table.join(Suffix.populations)
						+ Table.join(Suffix.projects_analyses)
						+ "WHERE "+Field.analysis.getQueryWhereName(this, false)+" = '"+name+"' AND "+Field.sample.getQueryWhereName(this, false)+" = '"+sample+"'")) {
					if (res.next()) population = res.getString(1);
				}
			}catch(Exception ex){
				ex.printStackTrace();
			}
			url = url.replace("#", population);				
		}
		return url+"/"+getBamFilename(sample);		
	}

	public String getVcfExtension(){
		return vcfExtension;
	}

	public String getVcfDirectory(){
		return vcfDIR;
	}

	public String getVcfFilename(String sample){
		return sample+vcfExtension;
	}

	public String getVcfURL(String sample){
		String url = vcfURL;
		if (url.contains("@")){
			url = url.replace("@", sample);
		}
		if (url.contains("$")){
			String pathology = "unknown";
			try{
				try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, 
						"SELECT "+Field.pathology.getQuerySelectName(this, false)+" "
						+ Table.from(Suffix.projects)+" "
						+ Table.join(Suffix.pathologies)
						+ Table.join(Suffix.projects_analyses)
						+ "WHERE "+Field.analysis.getQueryWhereName(this, false)+" = '"+name+"' AND "+Field.sample.getQueryWhereName(this, false)+" = '"+sample+"'")) {
					if (res.next()) pathology = res.getString(1);
				}
			}catch(Exception ex){
				ex.printStackTrace();
			}
			url = url.replace("$", pathology);				
		}
		if (url.contains("#")){
			String population = "unknown";
			try{
				try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, 
						"SELECT "+Field.population.getQuerySelectName(this, false)+" "
						+ Table.from(Suffix.projects)+" "
						+ Table.join(Suffix.populations)
						+ Table.join(Suffix.projects_analyses)
						+ "WHERE "+Field.analysis.getQueryWhereName(this, false)+" = '"+name+"' AND "+Field.sample.getQueryWhereName(this, false)+" = '"+sample+"'")) {
					if (res.next()) population = res.getString(1);
				}
			}catch(Exception ex){
				ex.printStackTrace();
			}
			url = url.replace("#", population);				
		}
		return url+"/"+sample+vcfExtension;
	}

	public String getHtmlTooltip() {
		return "<html><b>"+name+"</b><br>"+
				"<table>"+
				"<tr>" + "<td>" + "Target: " + "</td><td>" + getSequencingTarget() + "</td></tr>" +
				"<tr>" + "<td>" + "Reference: " + "</td><td>" + getReference().getName() + "</td></tr>" +
				"<tr>" + "<td>" + "" + "</td><td><i>" + getReference().getDescription() + "</i></td></tr>" +
				"<tr>" + "<td>" + "Species: " + "</td><td>" + WordUtils.capitalize(getReference().getSpecies().replace('_', ' ')) + "</td></tr>" +
				"<tr>" + "<td>" + "Genome version: " + "</td><td>" + getReference().getGenomeVersion() + "</td></tr>" +
				"<tr>" + "<td>" + "Ensembl version: " + "</td><td>" + getReference().getEnsemblVersion() + "</td></tr>" +
				"</table>"+
				"</html>";
	}
	
	public static List<AnalysisFull> getAvailableAnalyses() throws Exception {
		List<AnalysisFull> analyses = new ArrayList<AnalysisFull>();
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT * "+Table.from(Suffix.analyses)+" ORDER BY ordering")) {
			while (res.next()){
				analyses.add(new AnalysisFull(res));
			}
		}
		return analyses;
	}
	

}
