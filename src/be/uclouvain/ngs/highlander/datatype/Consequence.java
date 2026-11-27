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

import java.awt.Color;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

import be.uclouvain.ngs.highlander.datatype.Variant.Impact;


/**
* @author Raphael Helaers
*/

public enum Consequence {
	TRANSCRIPT_ABLATION("transcript_ablation",500,"SO:0001893","A feature ablation whereby the deleted region includes a transcript feature","Transcript ablation",new Color(255, 0, 0),Impact.HIGH,1),
	TRANSCRIPT_AMPLIFICATION("transcript_amplification",500,"SO:0001889","A feature amplification of a region containing a transcript","Transcript amplification",new Color(255, 105, 180),Impact.HIGH,8),
	STOP_GAINED("stop_gained",400,"SO:0001587","A sequence variant whereby at least one base of a codon is changed, resulting in a premature stop codon, leading to a shortened transcript","Stop gained",new Color(255, 0, 0),Impact.HIGH,2),
	FRAMESHIFT_VARIANT("frameshift_variant",400,"SO:0001589","A sequence variant which causes a disruption of the translational reading frame, because the number of nucleotides inserted or deleted is not a multiple of three","Frameshift variant",new Color(148, 0, 211),Impact.HIGH,3),
	STOP_LOST("stop_lost",400,"SO:0001578","A sequence variant where at least one base of the terminator codon (stop) is changed, resulting in an elongated transcript","Stop lost",new Color(255, 0, 0),Impact.HIGH,4),
	START_LOST("start_lost",400,"SO:0002012","A codon variant that changes at least one base of the canonical start codon","Start lost",new Color(255, 215, 0),Impact.HIGH,5),
	SPLICE_ACCEPTOR_VARIANT("splice_acceptor_variant",300,"SO:0001574","A splice variant that changes the 2 base region at the 3' end of an intron","Splice acceptor variant",new Color(255, 88, 26),Impact.HIGH,6),
	SPLICE_DONOR_VARIANT("splice_donor_variant",300,"SO:0001575","A splice variant that changes the 2 base region at the 5' end of an intron","Splice donor variant",new Color(255, 88, 26),Impact.HIGH,7),
	//The parent nodes of STOP_LOST but don't seem to appear in the annotations, so we don't really care about consensus score etc 
	FEATURE_ELONGATION("feature_elongation",400,"SO:0001907","A sequence variant that causes the extension of a genomic feature, with regard to the reference sequence","Feature elongation",new Color(127, 127, 127),Impact.HIGH,9),
	//The parent nodes of STOP_GAINED and INFRAME_DELETION but don't seem to appear in the annotations, so we don't really care about consensus score etc
	FEATURE_TRUNCATION("feature_truncation",400,"SO:0001906","A sequence variant that causes the reduction of a genomic feature, with regard to the reference sequence","Feature truncation",new Color(127, 127, 127),Impact.HIGH,10),
	
	INFRAME_INSERTION("inframe_insertion",100,"SO:0001821","An inframe non synonymous variant that inserts bases into in the coding sequence","Inframe insertion",new Color(255, 105, 180),Impact.MODERATE,11),
	INFRAME_DELETION("inframe_deletion",100,"SO:0001822","An inframe non synonymous variant that deletes bases from the coding sequence","Inframe deletion",new Color(255, 105, 180),Impact.MODERATE,12),
	MISSENSE_VARIANT("missense_variant",0,"SO:0001583","A sequence variant, that changes one or more bases, resulting in a different amino acid sequence but where the length is preserved","Missense variant",new Color(255, 215, 0),Impact.MODERATE,13),
	//Parent of MISSENSE_VARIANT but don't seem to appear in the annotations, so we don't really care about consensus score etc 
	PROTEIN_ALTERING_VARIANT("protein_altering_variant",0,"SO:0001818","A sequence_variant which is predicted to change the protein encoded in the coding sequence","Protein altering variant",new Color(255, 0, 128),Impact.MODERATE,14),


	SPLICE_DONOR_5TH_BASE_VARIANT("splice_donor_5th_base_variant",300,"SO:0001787","A sequence variant that causes a change at the 5th base pair after the start of the intron in the orientation of the transcript","Splice donor 5th base variant",new Color(255, 127, 80),Impact.LOW,15),
	SPLICE_REGION_VARIANT("splice_region_variant",200,"SO:0001630","A sequence variant in which a change has occurred within the region of the splice site, either within 1-3 bases of the exon or 3-8 bases of the intron","Splice region variant",new Color(255, 127, 80),Impact.LOW,16),
	SPLICE_DONOR_REGION_VARIANT("splice_donor_region_variant",200,"SO:0002170","A sequence variant that falls in the region between the 3rd and 6th base after splice junction (5' end of intron)","Splice donor region variant",new Color(255, 127, 80),Impact.LOW,17),
	SPLICE_POLYPYRIMIDINE_TRACT_VARIANT("splice_polypyrimidine_tract_variant",0,"SO:0002169","A sequence variant that falls in the polypyrimidine tract at 3' end of intron between 17 and 3 bases from the end (acceptor -3 to acceptor -17)","Splice polypyrimidine tract variant",new Color(255, 127, 80),Impact.LOW,18),
	INCOMPLETE_TERMINAL_CODON_VARIANT("incomplete_terminal_codon_variant",0,"SO:0001626","A sequence variant where at least one base of the final codon of an incompletely annotated transcript is changed","Incomplete terminal codon variant",new Color(255, 0, 255),Impact.LOW,19),
	START_RETAINED_VARIANT("start_retained_variant",0,"SO:0002019","A sequence variant where at least one base in the start codon is changed, but the start remains","Start retained variant",new Color(118, 238, 0),Impact.LOW,20),
	STOP_RETAINED_VARIANT("stop_retained_variant",0,"SO:0001567","A sequence variant where at least one base in the terminator codon is changed, but the terminator remains","Stop retained variant",new Color(118, 238, 0),Impact.LOW,21),
	SYNONYMOUS_VARIANT("synonymous_variant",0,"SO:0001819","A sequence variant where there is no resulting change to the encoded amino acid","Synonymous variant",new Color(118, 238, 0),Impact.LOW,22),
	
	CODING_SEQUENCE_VARIANT("coding_sequence_variant",0,"SO:0001580","A sequence variant that changes the coding sequence","Coding sequence variant",new Color(69, 139, 0),Impact.MODIFIER,23),
	MATURE_MIRNA_VARIANT("mature_miRNA_variant",0,"SO:0001620","A transcript variant located with the sequence of the mature miRNA","Mature miRNA variant",new Color(69, 139, 0),Impact.MODIFIER,24),
	UTR_5_PRIME_VARIANT("5_prime_UTR_variant",0,"SO:0001623","A UTR variant of the 5' UTR","5 prime UTR variant",new Color(122, 197, 205),Impact.MODIFIER,25),
	UTR_3_PRIME_VARIANT("3_prime_UTR_variant",0,"SO:0001624","A UTR variant of the 3' UTR","3 prime UTR variant",new Color(122, 197, 205),Impact.MODIFIER,26),
	NON_CODING_TRANSCRIPT_EXON_VARIANT("non_coding_transcript_exon_variant",0,"SO:0001792","A sequence variant that changes non-coding exon sequence in a non-coding transcript","Non coding transcript exon variant",new Color(50, 205, 50),Impact.MODIFIER,27),
	INTRON_VARIANT("intron_variant",0,"SO:0001627","A transcript variant occurring within an intron","Intron variant",new Color(2, 89, 156),Impact.MODIFIER,28),
	NMD_TRANSCRIPT_VARIANT("NMD_transcript_variant",0,"SO:0001621","A variant in a transcript that is the target of NMD","NMD transcript variant",new Color(255, 69, 0),Impact.MODIFIER,29),
	NON_CODING_TRANSCRIPT_VARIANT("non_coding_transcript_variant",0,"SO:0001619","A transcript variant of a non coding RNA gene","Non coding transcript variant",new Color(50, 205, 50),Impact.MODIFIER,30),
	CODING_TRANSCRIPT_VARIANT("coding_transcript_variant",0,"SO:0001968","A transcript variant of a protein coding gene","Coding transcript variant",new Color(69, 139, 0),Impact.MODIFIER,31),
	UPSTREAM_GENE_VARIANT("upstream_gene_variant",0,"SO:0001631","A sequence variant located 5' of a gene","Upstream gene variant",new Color(162, 181, 205),Impact.MODIFIER,32),
	DOWNSTREAM_GENE_VARIANT("downstream_gene_variant",0,"SO:0001632","A sequence variant located 3' of a gene","Downstream gene variant",new Color(162, 181, 205),Impact.MODIFIER,33),
	TFBS_ABLATION("TFBS_ablation",0,"SO:0001895","A feature ablation whereby the deleted region includes a transcription factor binding site","TFBS ablation",new Color(165, 42, 42),Impact.MODIFIER,34),
	TFBS_AMPLIFICATION("TFBS_amplification",0,"SO:0001892","A feature amplification of a region containing a transcription factor binding site","TFBS amplification",new Color(165, 42, 42),Impact.MODIFIER,35),
	TF_BINDING_SITE_VARIANT("TF_binding_site_variant",0,"SO:0001782","A sequence variant located within a transcription factor binding site","TF binding site variant",new Color(165, 42, 42),Impact.MODIFIER,36),
	REGULATORY_REGION_ABLATION("regulatory_region_ablation",0,"SO:0001894","A feature ablation whereby the deleted region includes a regulatory region","Regulatory region ablation",new Color(165, 42, 42),Impact.MODIFIER,37),
	REGULATORY_REGION_AMPLIFICATION("regulatory_region_amplification",0,"SO:0001891","A feature amplification of a region containing a regulatory region","Regulatory region amplification",new Color(165, 42, 42),Impact.MODIFIER,38),
	REGULATORY_REGION_VARIANT("regulatory_region_variant",0,"SO:0001566","A sequence variant located within a regulatory region","Regulatory region variant",new Color(165, 42, 42),Impact.MODIFIER,39),
	INTERGENIC_VARIANT("intergenic_variant",0,"SO:0001628","A sequence variant located in the intergenic region, between genes","Intergenic variant",new Color(99, 99, 99),Impact.MODIFIER,40),
	SEQUENCE_VARIANT("sequence_variant",0,"SO:0001060","A sequence_variant is a non exact copy of a sequence_feature or genome exhibiting one or more sequence_alteration","Sequence variant",new Color(99, 99, 99),Impact.MODIFIER,41),
	//Used when no conversion is found (so probably a good time to update this class ...)
	NONE("",0,"","No sequence ontology term match","None",new Color(99, 99, 99),Impact.MODIFIER,42)
	;
	private final int consensusPredictionStartingValue;
	private final String sequenceOntology;
	private final String accession;
	private final String description;
	private final String displayTerm;
	private final Color color;
	private final Impact impact;
	private final int priority;
	Consequence(String sequenceOntology, int consensusPredictionStartingValue, String accession, String description, String displayTerm, Color color, Impact impact, int priority){
		this.sequenceOntology = sequenceOntology;
		this.consensusPredictionStartingValue = consensusPredictionStartingValue;
		this.accession = accession;
		this.description = description;
		this.displayTerm = displayTerm;
		this.color = color;
		this.impact = impact;
		this.priority = priority;
	}
	public int getConsensusPredictionStartingValue(){return consensusPredictionStartingValue;}
	public String getSequenceOntology(){return sequenceOntology;}
	public String getAccession(){return accession;}
	public String getDescription(){return description;}
	public String getDisplayTerm(){return displayTerm;}
	public Color getColor(){return color;}
	public Impact getImpact(){return impact;}
	public int getPriority(){return priority;}
	public static Consequence getConsequence(String sequenceOntologyTerm){
		for (Consequence consequence : values()){
			if (consequence.getSequenceOntology().equalsIgnoreCase(sequenceOntologyTerm)) {
				return consequence;
			}
		}
		return NONE;
	}
	public static Set<Consequence> parseConsequences(String sequenceOntologyTerms){
		Set<Consequence> consequences = new LinkedHashSet<>();
		for (String sequenceOntologyTerm : (sequenceOntologyTerms.contains("&")) ? sequenceOntologyTerms.split(Pattern.quote("&")) : sequenceOntologyTerms.split(Pattern.quote(","))){
			consequences.add(getConsequence(sequenceOntologyTerm));
		}
		return consequences;
	}
	public static Consequence getHighestConsequence(Set<Consequence> consequences){
		Consequence highestConsequence = NONE;
		for (Consequence consequence : consequences){
			if (consequence.getPriority() < highestConsequence.getPriority()) {
				highestConsequence = consequence;
			}
		}
		return highestConsequence;
	}
	public static Consequence getHighestConsequence(String sequenceOntologyTerms){
		return getHighestConsequence(parseConsequences(sequenceOntologyTerms));
	}
}
