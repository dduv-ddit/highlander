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

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.database.DBUtils;
import be.uclouvain.ngs.highlander.database.Field;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase.Schema;
import be.uclouvain.ngs.highlander.database.Results;
import be.uclouvain.ngs.highlander.database.SqlGenerator;
import be.uclouvain.ngs.highlander.database.Table;
import be.uclouvain.ngs.highlander.database.Table.AnnotationCategory;
import be.uclouvain.ngs.highlander.database.Table.Level;
import be.uclouvain.ngs.highlander.database.Table.Suffix;

/**
 * A genome of reference
 * 
 * Map the 'reference' table in the database
 * 
 * @author Raphaël Helaers
 *
 */
public class Reference implements Comparable<Reference> {
	
	public enum ReferenceAnnotationSources {DBNSFP,GNOMAD,PHENOTYPEORTHOLOGOUS}
	
	private String name;
	private List<String> chromosomes = new ArrayList<String>();
	private String description;
	private final Map<Schema, String> schemas = new EnumMap<Schema, String>(Schema.class);

	public Reference(String name) throws Exception {
		if (name == null) throw new Exception("Reference name is null");
		this.name = name;
		fetchInfo();
	}
			
	public Reference(Results res) throws Exception {
		setFields(res);
	}
	
	public Reference(String name, List<String> chromosomes, String description, Map<Schema, String> schemas){
		this.name = name;
		this.chromosomes.addAll(chromosomes);
		this.description = description;
		this.schemas.putAll(schemas);
	}

	public Reference(String name, List<String> chromosomes, String description, Schema schema, String schemaName){
		this.name = name;
		this.chromosomes.addAll(chromosomes);
		this.description = description;
		this.schemas.put(schema, schemaName);
	}
	
	public void fetchInfo() throws Exception {
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT * "+Table.from(Suffix.references)+" WHERE `reference` = '"+name+"'")) {
			setFields(res);
		}
	}

	private void setFields(Results res) throws Exception {
		while (res.next()) {
			name = res.getString("reference");
			if (res.getString("chromosomes") != null && chromosomes.isEmpty()) {
				for (String chr : res.getString("chromosomes").split(",")) {
					chromosomes.add(chr);
				}
			}
			description = res.getString("description");
			String schema_code = res.getString("annotation_code"); 
			String path = res.getString("annotation_schema");
			try {
				Schema schema = Schema.valueOf(schema_code.toUpperCase());  			
				schemas.put(schema,path);
			}catch(Exception ex) {
				System.err.println("Schema " + schema_code + " for reference " + name + " is not recognized by Highlander.");
			}
		}
	}

	/**
	 * Insert this reference in the database.
	 * The reference name MUST NOT already exist.
	 * 
	 * @throws Exception
	 */
	public void insert() throws Exception {
		int count = 0;
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT COUNT(*) "+Table.from(Suffix.references)+" WHERE `reference` = '"+getName()+"'")) {
			if (res.next()){
				count = res.getInt(1);
			}
		}
		if (count > 0){
			throw new Exception("Reference '"+getName()+"' already exists in the database");
		}else {
			if (!schemas.containsKey(Schema.ENSEMBL)) {
				throw new Exception("Reference '"+getName()+"' must define the ENSEMBL schema");
			}else{
				for (Schema schema : getAvailableSchemas()) {
					Highlander.getDB().update(Schema.HIGHLANDER, "INSERT INTO "+Table.quoted(Suffix.references)+" (reference, annotation_code, annotation_schema, chromosomes, description) " +
							"VALUES (" +
							"'"+Highlander.getDB().format(Schema.HIGHLANDER, getName())+"', " +
							"'"+((schema == null)?"":schema.toString())+"', " +
							"'"+((schema == null)?"":getSchemaName(schema))+"', " +
							"'"+Highlander.getDB().format(Schema.HIGHLANDER, getChromosomesAsString())+"', " +
							"'"+Highlander.getDB().format(Schema.HIGHLANDER, getDescription())+"')");		
				}
				//Creating all Highlander annotation tables for this reference
				try (Connection con = Highlander.getDB().getConnection(null, Schema.HIGHLANDER)){
					List<String> statements = new ArrayList<>();
					statements.addAll(Arrays.asList(SqlGenerator.createChromosomes(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createAlleles(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createVariants(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createGenes(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createVariantGenes(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createVariantSamples(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createVariantGenesSamples(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsIds(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsClinvar(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsConservation(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsFreq(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsGnomade(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsGnomadg(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsPreds(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsScores(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsSplicing(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsStrings(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsTexts(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createStaticAnnotationsTopo(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createGeneAnnotationsExpression(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createGeneAnnotationsOthers(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createGeneAnnotationsScores(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createGeneAnnotationsTexts(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createUserAnnotationsVariants(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createUserAnnotationsGenes(this).toString().split(";\n")));
					statements.addAll(Arrays.asList(SqlGenerator.createCustomAnnotationsVarGenes(this).toString().split(";\n")));
					try (Statement st = con.createStatement()){
						for (int i=0 ; i < statements.size() ; i++){
							st.addBatch(statements.get(i));
						}
						st.executeBatch();
					}
				}
				//TODO 18 - Populate alleles, genes and gene_annotations_xxx here ? Or in AdminTools ?
				//Adding to current pool of references in Highlander
				Highlander.getDB().addReference(this);
			}			
		}
	}
	
	/**
	 * Add or modify given schema for this reference in the database
	 * 
	 * @param schema
	 * @param schemaName
	 */
	public void updateSchema(Schema schema, String schemaName) throws Exception {
		Highlander.getDB().update(Schema.HIGHLANDER, Table.deleteFrom(Suffix.references)+" WHERE `reference` = '"+name+"' AND annotation_code = '"+schema.toString()+"'");
		Highlander.getDB().update(Schema.HIGHLANDER, "INSERT INTO "+Table.quoted(Suffix.references)+" (`reference`,`chromosomes`,`description`,`annotation_code`,`annotation_schema`) "
				+ "VALUES ("
				+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getName())+"',"
				+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getChromosomesAsString())+"',"
				+ "'"+Highlander.getDB().format(Schema.HIGHLANDER, getDescription())+"',"
				+ "'"+schema.toString()+"',"
				+ "'"+schemaName+"')");
		schemas.put(schema,schemaName);
	}
	
	/**
	 * Delete given schema for this reference in the database
	 * @param schema
	 * @throws Exception
	 */
	public void deleteSchema(Schema schema) throws Exception {
		if (schema == Schema.ENSEMBL) {
			throw new Exception("The ENSEMBL schema cannot be deleted");
		}else{
			Highlander.getDB().update(Schema.HIGHLANDER, Table.deleteFrom(Suffix.references)+" WHERE `reference` = '"+name+"' AND annotation_code = '"+schema.toString()+"'");
			schemas.remove(schema);
		}
	}
	
	/**
	 * Modify description for this reference in the database
	 * @param newDescription
	 * @throws Exception
	 */
	public void updateChromosomes(List<String> newChromosomes) throws Exception {
		this.chromosomes = new ArrayList<>(newChromosomes);
		Highlander.getDB().update(Schema.HIGHLANDER, "UPDATE "+Table.quoted(Suffix.references)+" SET chromosomes = '"+Highlander.getDB().format(Schema.HIGHLANDER, getChromosomesAsString())+"' WHERE `reference` = '"+getName()+"'");
	}
	
	/**
	 * Modify description for this reference in the database
	 * @param newDescription
	 * @throws Exception
	 */
	public void updateDescription(String newDescription) throws Exception {
		Highlander.getDB().update(Schema.HIGHLANDER, "UPDATE "+Table.quoted(Suffix.references)+" SET description = '"+Highlander.getDB().format(Schema.HIGHLANDER, newDescription)+"' WHERE `reference` = '"+getName()+"'");
		this.description = newDescription;
	}
	
	/**
	 * Modify name for this reference in the database
	 * The reference name MUST NOT already exist. 
	 * @param newName
	 * @throws Exception
	 */
	//TODO APRES DB 18 FONCTIONNELLE - rename annotation tables
	public void updateName(String newName) throws Exception {
		int count = 0;
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT COUNT(*) "+Table.from(Suffix.references)+" WHERE `reference` = '"+newName+"'")) {
			if (res.next()){
				count = res.getInt(1);
			}
		}
		if (count > 0){
			throw new Exception("Reference '"+newName+"' already exist in the database");
		}else {
			Highlander.getDB().update(Schema.HIGHLANDER, "UPDATE "+Table.quoted(Suffix.references)+" SET `reference` = '"+newName+"' WHERE `reference` = '"+getName()+"'");
			Highlander.getDB().update(Schema.HIGHLANDER, "UPDATE "+Table.quoted(Suffix.analyses)+" SET `reference` = '"+newName+"' WHERE `reference` = '"+getName()+"'");
			Highlander.getDB().update(Schema.HIGHLANDER, "UPDATE "+Table.quoted(Suffix.users_data)+" SET analysis = '"+newName+"' WHERE analysis = '"+getName()+"' AND `type` = 'INTERVALS'");
			this.name = newName;
		}
	}
	
	public void delete() throws Exception {
		int count = 0;
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT COUNT(*) FROM `analyses` WHERE `reference` = '"+getName()+"'")) {
			if (res.next()){
				count = res.getInt(1);
			}
		}
		if (count == 0){
			Highlander.getDB().update(Schema.HIGHLANDER, "DELETE FROM "+Table.quoted(Suffix.references)+" WHERE `reference` = '"+getName()+"'");
			for (Suffix suffix : Suffix.values()) {
				if (suffix.getLevel() == Level.REFERENCE) {
					Highlander.getDB().update(Schema.HIGHLANDER, "DROP TABLE " + Table.quoted(suffix, this));
				}
			}
			Highlander.getDB().removeReference(this);
		}else{
			throw new Exception(count + " analyses are still linked to this reference. Delete those analyses or link them to another reference.");
		}
	}

	public String getName() {
		return name;
	}
	
	public List<String> getChromosomes(){
		return new ArrayList<>(chromosomes);
	}
	
	public String getChromosomesAsString(){
		StringBuilder sb = new StringBuilder();
		for (String chr : chromosomes) {
			sb.append(chr);
			sb.append(",");
		}
		if (sb.length() > 0) sb.deleteCharAt(sb.length()-1);
		return sb.toString();
	}
	
	public String getDescription() {
		return description;
	}
	
	public boolean hasSchema(Schema schema) {
		return (schemas.containsKey(schema) && schemas.get(schema) != null);
	}
	
	public Set<Schema> getAvailableSchemas() {
		return EnumSet.copyOf(schemas.keySet());
	}

	public String getSchemaName(Schema schema) throws Exception {
		if (hasSchema(schema)) {
			return schemas.get(schema);
		}
		throw new Exception("Highlander database has no schema '" + schema + "' for reference '" + name + "'");
	}
	
	public boolean usesSameReferenceSequenceAs(Reference reference) {
		return schemas.get(Schema.ENSEMBL).equals(reference.schemas.get(Schema.ENSEMBL));
	}
	
	public String getSpecies() {
		return schemas.get(Schema.ENSEMBL).substring(0, schemas.get(Schema.ENSEMBL).indexOf("_core"));
	}

	public int getEnsemblVersion() {
		String[] parse = schemas.get(Schema.ENSEMBL).split("_");
		int version = -1;
		try {
			version = Integer.parseInt(parse[parse.length-2]);
		}catch(NumberFormatException ex) {
			ex.printStackTrace();
		}
		return version;
	}
	
	public int getGenomeVersion() {
		String[] parse = schemas.get(Schema.ENSEMBL).split("_");
		int version = -1;
		try {
			version = Integer.parseInt(parse[parse.length-1]);
		}catch(NumberFormatException ex) {
			ex.printStackTrace();
		}
		return version;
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
		return name.equals(obj.toString());
	}

	@Override
	public int compareTo (Reference r) {
		return name.compareTo(r.name);
	}
	
	public static Set<Reference> getAvailableReferences() {
		return Highlander.getDB().getAvailableReferences();
	}

	public static Reference getReference(String name) throws Exception {
		for (Reference r : getAvailableReferences()){
			if (r.getName().equalsIgnoreCase(name)) return r;
		}
		throw new Exception("Reference " + name + " doesn't exist");
	}
	
	/**
	 * Create alleles A,C,G,T + N and CNV INS/DEL/DUP/DIP so they are the first ones -- non-CNV INDEL and MNP will be added when encountered in importations
	 * 
	 * Should be called after creating the reference in the database, 
	 * but never after the first importation of variants for this reference, 
	 * as allele ids have already been assigned.
	 * 
	 */
	public void setAlleles() throws Exception {
		//
		Highlander.getDB().insert(Schema.HIGHLANDER, "INSERT IGNORE INTO "+Table.quoted(Suffix._alleles, this)+" (`sequence`) VALUES ('A'),('C'),('G'),('T'),('N'),('<INS>'),('<DEL>'),('<DUP>'),('<DIP>')");		
	}
	
	/**
	 * Create chromosomes depending on Ensembl data
	 * 
	 * Should be called after creating the reference in the database, 
	 * but never after the first importation of variants for this reference, 
	 * as chromosome ids have already been assigned.
	 * 
	 * @throws Exception
	 */
	public void setChromosomes() throws Exception {
		//Add all chromosomes to chromosomes table
		for (String chr : DBUtils.getAllChromosomes(this)) {
			boolean isPrimary = false;
			int chrLength = 0;
			String assembly = "";
			Pattern pat = Pattern.compile("[^0-9]");
			if(!pat.matcher(chr).find() || chr.equalsIgnoreCase("X") || chr.equalsIgnoreCase("Y")) {
				isPrimary = true;
			}
			try (Results res = Highlander.getDB().select(this, Schema.ENSEMBL, 
					"SELECT `seq_region`.`length`, `coord_system`.`version` "
							+ "FROM seq_region "
							+ "JOIN coord_system USING(coord_system_id) " 
							+ "WHERE `rank` = 1 AND `seq_region`.`name` = '"+chr+"'"
					)){	
				if (res.next()){
					chrLength = res.getInt("length");
					assembly = res.getString("version");
				}
			}
			Highlander.getDB().insert(Schema.HIGHLANDER, "INSERT INTO "+Table.quoted(Suffix._chromosomes, this)+" (`chr`,`chr_length`,`assembly`,`is_primary`) VALUES ('"+chr+"',"+chrLength+",'"+assembly+"',"+isPrimary+")");
		}
	}
	
	/**
	 * Create genes depending on Ensembl data
	 * 
	 * Should be called after creating the reference in the database, 
	 * but never after the first importation of variants for this reference, 
	 * as gene ids have already been assigned.
	 * 
	 * @throws Exception
	 */
	public void setGenes() throws Exception {
		Highlander.getDB().insert(Schema.HIGHLANDER, "INSERT INTO "+Table.quoted(Suffix._genes, this)+" (`gene_symbol`,`gene_ensembl`) VALUES ('','')");
		Highlander.getDB().update(Schema.HIGHLANDER, "UPDATE "+Table.quoted(Suffix._genes, this)+" SET `gene_id` = '0' WHERE (`gene_id` = '1');");
		/* Get all gene_symbols from ENSEMBL schema and populate genes table
		 * Priorities to keep unique gene_symbol:
		 * 1. xref source: HGNC > RFAM/miRBase/others
		 * 2. Biotype: protein_coding > specific ncRNA types > misc_RNA/generic
		 * 3. gene.source: ensembl_havana (manual fusion+auto) > havana (manual) > ensembl (auto)
		 * 4. Position: last resort, smallest seq_region_start (or oldest stable_id) so it's reproducible
		 * 5. Chromosome: Y is penalized, so if a gene_symbol is present on both X and Y, the X one will be kept
		 */
		Highlander.getDB().insert(this, Schema.ENSEMBL, 
		    "INSERT INTO `"+Highlander.getDB().getSchemaName(this, Schema.HIGHLANDER)+"`."+Table.quoted(Suffix._genes, this)+" (`gene_symbol`,`gene_ensembl`) " + """
		    SELECT display_label, stable_id
		    FROM (
		        SELECT
		            x.display_label,
		            g.stable_id,
		            g.gene_id,
		            ROW_NUMBER() OVER (
		                PARTITION BY x.display_label
		                ORDER BY
		                    CASE WHEN e.db_name = 'HGNC' THEN 0 ELSE 1 END,
		                    CASE WHEN g.biotype = 'protein_coding' THEN 0 ELSE 1 END,
		                    CASE g.source
		                        WHEN 'ensembl_havana' THEN 0
		                        WHEN 'havana' THEN 1
		                        ELSE 2
		                    END,
		                    CASE R.name
		                        WHEN 'Y' THEN 1
		                        ELSE 0
		                    END,
		                    g.seq_region_start
		            ) AS rn
		        FROM gene g
		        JOIN seq_region R USING(seq_region_id)
		        JOIN coord_system C USING(coord_system_id)
		        JOIN xref x ON g.display_xref_id = x.xref_id
		        JOIN external_db e ON x.external_db_id = e.external_db_id
		        WHERE C.rank = 1
		    ) t
		    WHERE rn = 1
		    ORDER BY display_label
		    """);
		/*
		# Query to list genes eliminated by the above query, for audit purposes
		SELECT
		    ranked.display_label,
		    ranked.stable_id       AS ensg_eliminated,
		    ranked.chr,
		    ranked.biotype,
		    ranked.source,
		    ranked.db_name         AS xref_source,
		    ranked.rn               AS rnk,
		    winner.stable_id        AS ensg_kept,
		    winner.chr              AS chr_kept,
		    winner.biotype          AS biotype_kept,
		    winner.source           AS source_kept,
		    winner.db_name          AS xref_source_kept
		FROM (
		    SELECT
		        x.display_label,
		        g.stable_id,
		        g.gene_id,
		        g.biotype,
		        g.source,
		        e.db_name,
		        R.name AS chr,
		        g.seq_region_start,
		        ROW_NUMBER() OVER (
		            PARTITION BY x.display_label
		            ORDER BY
		                CASE WHEN e.db_name = 'HGNC' THEN 0 ELSE 1 END,
		                CASE WHEN g.biotype = 'protein_coding' THEN 0 ELSE 1 END,
		                CASE g.source
		                    WHEN 'ensembl_havana' THEN 0
		                    WHEN 'havana' THEN 1
		                    ELSE 2
		                END,
		                g.seq_region_start
		        ) AS rn
		    FROM gene g
		    JOIN seq_region R USING(seq_region_id)
		    JOIN coord_system C USING(coord_system_id)
		    JOIN xref x ON g.display_xref_id = x.xref_id
		    JOIN external_db e ON x.external_db_id = e.external_db_id
		    WHERE C.rank = 1
		) ranked
		JOIN (
		    SELECT
		        x.display_label,
		        g.stable_id,
		        g.biotype,
		        g.source,
		        e.db_name,
		        R.name AS chr,
		        ROW_NUMBER() OVER (
		            PARTITION BY x.display_label
		            ORDER BY
		                CASE WHEN e.db_name = 'HGNC' THEN 0 ELSE 1 END,
		                CASE WHEN g.biotype = 'protein_coding' THEN 0 ELSE 1 END,
		                CASE g.source
		                    WHEN 'ensembl_havana' THEN 0
		                    WHEN 'havana' THEN 1
		                    ELSE 2
		                END,
		                g.seq_region_start
		        ) AS rn
		    FROM gene g
		    JOIN seq_region R USING(seq_region_id)
		    JOIN coord_system C USING(coord_system_id)
		    JOIN xref x ON g.display_xref_id = x.xref_id
		    JOIN external_db e ON x.external_db_id = e.external_db_id
		    WHERE C.rank = 1
		) winner ON winner.display_label = ranked.display_label AND winner.rn = 1
		WHERE ranked.rn > 1
		ORDER BY
		    CASE WHEN ranked.db_name = 'HGNC' THEN 0 ELSE 1 END,
		    CASE WHEN ranked.biotype = 'protein_coding' THEN 0 ELSE 1 END,
		    ranked.display_label;
		 */
	}
	
	
	/**
	 * Update genes depending on Ensembl data.
	 * 
	 * Should be called after upgrading Ensembl version for this reference.
	 * - Genes are matched by gene_ensembl (Ensembl's stable_id), which stays stable across
	 *   releases even when gene_symbol changes -- so gene_id never changes for a continuing
	 *   gene, and every dependent table (variant_genes, gene_annotations_*, user curation...)
	 *   stays valid without any extra work.
	 * - Symbol transfers between two genes (Ensembl curation moving a display_label from one
	 *   stable_id to another -- e.g. TTC30B -> IFT70B) are applied automatically: Ensembl's
	 *   ranking (HGNC > other xref source, protein_coding > other biotype, ensembl_havana >
	 *   havana > ensembl, X preferred over Y, position as tie-break) is authoritative, we just
	 *   follow it. A two-phase update avoids any UNIQUE constraint collision regardless of
	 *   transfer order or chains.
	 * - Genes whose gene_ensembl no longer exists in the new release are pruned at the end,
	 *   cascading through every dependent table (see pruneObsoleteGenes()).
	 * 
	 * @throws Exception
	 */
	public void updateGenes() throws Exception {
		String schema = Highlander.getDB().getSchemaName(this, Schema.HIGHLANDER);

		// 1. Rank Ensembl genes exactly as in setGenes(), staged in a real table (not TEMPORARY:
		//    it must stay visible across the ENSEMBL-routed and HIGHLANDER-routed connections
		//    used further down, which a session-scoped TEMPORARY TABLE would not survive)
		Highlander.getDB().update(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+schema+"`.staging_genes_new");
		Highlander.getDB().update(Schema.HIGHLANDER,
				"CREATE TABLE `"+schema+"`.staging_genes_new ("
				+ "`gene_symbol` VARCHAR(50) NOT NULL, `gene_ensembl` VARCHAR(25) NOT NULL, "
				+ "PRIMARY KEY (`gene_ensembl`)) ENGINE=InnoDB");
		Highlander.getDB().insert(this, Schema.ENSEMBL,
				"INSERT INTO `"+schema+"`.staging_genes_new (`gene_symbol`,`gene_ensembl`) " + """
				SELECT display_label, stable_id
				FROM (
				    SELECT
				        x.display_label,
				        g.stable_id,
				        R.name AS chr,
				        g.gene_id,
				        ROW_NUMBER() OVER (
				            PARTITION BY x.display_label
				            ORDER BY
				                CASE WHEN e.db_name = 'HGNC' THEN 0 ELSE 1 END,
				                CASE WHEN g.biotype = 'protein_coding' THEN 0 ELSE 1 END,
				                CASE g.source
				                    WHEN 'ensembl_havana' THEN 0
				                    WHEN 'havana' THEN 1
				                    ELSE 2
				                END,
				                CASE R.name
				                    WHEN 'Y' THEN 1
				                    ELSE 0
				                END,
				                g.seq_region_start
				        ) AS rn
				    FROM gene g
				    JOIN seq_region R USING(seq_region_id)
				    JOIN coord_system C USING(coord_system_id)
				    JOIN xref x ON g.display_xref_id = x.xref_id
				    JOIN external_db e ON x.external_db_id = e.external_db_id
				    WHERE C.rank = 1
				) t
				WHERE rn = 1
				""");

		// 2. Phase 1: release gene_symbol for every existing gene that is either
		//    (a) about to receive a different symbol this release, or
		//    (b) not present in staging at all (its gene_ensembl vanished -> obsolete, will be pruned
		//        in step 5; freeing its symbol now avoids blocking a legitimate transfer in phase 2)
		//    Placeholder is derived from the immutable gene_id -> guaranteed unique, no collision possible
		//    whatever the order MySQL processes rows in.
		Highlander.getDB().update(Schema.HIGHLANDER,
				"UPDATE "+Table.quoted(Suffix._genes, this)+" hg "
				+ "LEFT JOIN `"+schema+"`.staging_genes_new s ON s.gene_ensembl = hg.gene_ensembl "
				+ "SET hg.gene_symbol = CONCAT('__staging_', hg.gene_id) "
				+ "WHERE hg.gene_id != 0 " // never touch the empty gene placeholder
				+ "AND (s.gene_ensembl IS NULL OR hg.gene_symbol != s.gene_symbol)");

		// 3. Phase 2: apply final symbol for genes matched in staging. Every target symbol
		//    is now free (its previous holder, if any, was moved to a placeholder in phase 1).
		Highlander.getDB().update(Schema.HIGHLANDER,
        "UPDATE `"+Table.quoted(Suffix._genes, this)+"` hg "
        + "JOIN `"+schema+"`.staging_genes_new s ON s.gene_ensembl = hg.gene_ensembl "
        + "SET hg.gene_symbol = s.gene_symbol "
        + "WHERE hg.gene_symbol != s.gene_symbol");

		// 4. Insert genes never seen before (new gene_ensembl)
		Highlander.getDB().insert(Schema.HIGHLANDER,
        "INSERT INTO "+Table.quoted(Suffix._genes, this)+" (`gene_symbol`,`gene_ensembl`) "
        + "SELECT s.gene_symbol, s.gene_ensembl FROM `"+schema+"`.staging_genes_new s "
        + "LEFT JOIN "+Table.quoted(Suffix._genes, this)+" hg ON hg.gene_ensembl = s.gene_ensembl "
        + "WHERE hg.gene_id IS NULL");

		Highlander.getDB().update(Schema.HIGHLANDER, "DROP TABLE IF EXISTS `"+schema+"`.staging_genes_new");

		// 5. Prune genes whose gene_ensembl no longer exists in this Ensembl release
		pruneObsoleteGenes();
		
		// 6. Recompute values for _user_annotations_num_evaluations, as some genes may have been pruned and some gene_symbols may have changed
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()) {
			if (analysis.getReference().getName().equals(getName())) {
				Highlander.getDB().update(Schema.HIGHLANDER, "TRUNCATE TABLE "+Table.quoted(Suffix._user_annotations_num_evaluations, analysis));
				DBUtils.rebuildUserAnnotationsNumEvaluations(analysis);
			}
		}
	}
	
	/**
	 * Remove genes that no longer exist in the current Ensembl release for this reference,
	 * along with every row depending on them (annotations, variant associations, user curation).
	 * 
	 * Should be called after updateGenes(), once per Ensembl version upgrade.
	 * User-authored content (_user_annotations_evaluations) tied to
	 * removed genes is archived to _user_annotations_evaluations_archives before deletion.
	 * 
	 * @throws Exception
	 */
	public void pruneObsoleteGenes() throws Exception {
		// 1. Build the list of gene_id no longer produced by the current Ensembl ranked query
		Highlander.getDB().update(Schema.HIGHLANDER, "DROP TABLE IF EXISTS staging_genes_obsolete");
		Highlander.getDB().update(Schema.HIGHLANDER, "CREATE TABLE staging_genes_obsolete (gene_id INT UNSIGNED PRIMARY KEY) ENGINE=InnoDB");
		Highlander.getDB().insert(this, Schema.ENSEMBL,
				"INSERT INTO `"+Highlander.getDB().getSchemaName(this, Schema.HIGHLANDER)+"`.staging_genes_obsolete "
						+ "SELECT hg.gene_id FROM `"+Highlander.getDB().getSchemaName(this, Schema.HIGHLANDER)+"`."+Table.quoted(Suffix._genes, this)+" hg "
						+ "WHERE hg.gene_id != 0 " // never touch the empty gene placeholder
						+ "AND hg.gene_ensembl  NOT IN ("
						+ "  SELECT DISTINCT g.stable_id FROM gene g "
						+ "  JOIN seq_region R USING(seq_region_id) "
						+ "  JOIN coord_system C USING(coord_system_id) "
						+ "  WHERE C.rank = 1"
						+ ")");

		// 2. Archive user-curated content before it's lost (adapt table name/columns to your audit schema)
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()) {
			if (analysis.getReference().getName().equals(getName())) {
				Highlander.getDB().insert(Schema.HIGHLANDER,
						"INSERT INTO "+Table.quoted(Suffix._user_annotations_evaluations_archives, analysis)+" "
								+ "(`chr`,`pos`,`length`,`reference`,`alternative`,`gene_symbol`,`sample`,"
								+ "`evaluation`,`evaluation_username`,`evaluation_date`,`check_insilico`,`check_insilico_username`,`check_insilico_date`,"
								+ "`reporting`,`reporting_username`,`reporting_date`,`check_validated_variant`,`check_validated_variant_username`,`check_validated_variant_date`,"
								+ "`check_somatic_variant`,`check_somatic_variant_username`,`check_somatic_variant_date`,"
								+ "`check_segregation`,`check_segregation_username`,`check_segregation_date`,`evaluation_comments`,`evaluation_comments_username`,`evaluation_comments_date`,"
								+ "`history`,`archive_date`) "
								+ "SELECT c.`chr`,v.`pos`,v.`length`,ref.`sequence`,alt.`sequence`,g.`gene_symbol`,p.`sample`,"
								+ "`evaluation`,`evaluation_username`,`evaluation_date`,`check_insilico`,`check_insilico_username`,`check_insilico_date`,"
								+ "`reporting`,`reporting_username`,`reporting_date`,`check_validated_variant`,`check_validated_variant_username`,`check_validated_variant_date`,"
								+ "`check_somatic_variant`,`check_somatic_variant_username`,`check_somatic_variant_date`,"
								+ "`check_segregation`,`check_segregation_username`,`check_segregation_date`,`evaluation_comments`,`evaluation_comments_username`,`evaluation_comments_date`,"
								+ "`history`, NOW() "
								+ "FROM "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" uae "
								+ "JOIN "+Table.quoted(Suffix._variant_genes_samples, this)+" vgs ON vgs.variant_gene_project_id = uae.variant_gene_project_id "
								+ "JOIN staging_genes_obsolete o ON o.gene_id = vgs.gene_id "
								+ "JOIN "+Table.quoted(Suffix._genes, this)+" g ON g.gene_id = vgs.gene_id "
								+ "JOIN "+Table.quoted(Suffix.projects)+" p ON p.project_id = vgs.project_id "
								+ "JOIN "+Table.quoted(Suffix._variants, this)+" v ON v.variant_id = vgs.variant_id "
								+ "JOIN "+Table.quoted(Suffix._chromosomes, this)+" c ON c.chr_id = v.chr_id "
								+ "JOIN "+Table.quoted(Suffix._alleles, this)+" ref ON ref.allele_id = v.ref_allele_id "
								+ "JOIN "+Table.quoted(Suffix._alleles, this)+" alt ON alt.allele_id = v.alt_allele_id "
						);
			}
		}

		// 3. Cascade delete, deepest dependents first
		
		// ANALYSIS level
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()) {
			if (analysis.getReference().getName().equals(getName())) {
				for (Suffix suffix : Suffix.values()) {
					// Tables using variant_gene_project_id
					if (suffix.getLevel() == Level.ANALYSIS && suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("variant_gene_project_id")) {
						Highlander.getDB().update(Schema.HIGHLANDER,
								"DELETE t FROM "+Table.quoted(suffix, analysis)+" t "
										+ "JOIN "+Table.quoted(Suffix._variant_genes_samples, this)+" vgs USING (variant_gene_project_id) "
										+ "JOIN staging_genes_obsolete o ON o.gene_id = vgs.gene_id");
					}
					// Tables using variant_gene_id
					if (suffix.getLevel() == Level.ANALYSIS && suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("variant_gene_id")) {
						Highlander.getDB().update(Schema.HIGHLANDER,
								"DELETE t FROM "+Table.quoted(suffix, analysis)+" t "
										+ "JOIN "+Table.quoted(Suffix._variant_genes, this)+" vg USING (variant_gene_id) "
										+ "JOIN staging_genes_obsolete o ON o.gene_id = vg.gene_id");
					}
				}
			}
		}

		// REFERENCE level
		for (Suffix suffix : Suffix.values()) {
			// Tables using variant_gene_project_id
			if (suffix.getLevel() == Level.REFERENCE && suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("variant_gene_project_id") && suffix != Suffix._variant_genes_samples) {
				Highlander.getDB().update(Schema.HIGHLANDER,
						"DELETE t FROM "+Table.quoted(suffix, this)+" t "
								+ "JOIN "+Table.quoted(Suffix._variant_genes_samples, this)+" vgs USING (variant_gene_project_id) "
								+ "JOIN staging_genes_obsolete o ON o.gene_id = vgs.gene_id");
			}
			// Tables using variant_gene_id
			if (suffix.getLevel() == Level.REFERENCE && suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("variant_gene_id") && suffix != Suffix._variant_genes) {
				Highlander.getDB().update(Schema.HIGHLANDER,
						"DELETE t FROM "+Table.quoted(suffix, this)+" t "
								+ "JOIN "+Table.quoted(Suffix._variant_genes, this)+" vg USING (variant_gene_id) "
								+ "JOIN staging_genes_obsolete o ON o.gene_id = vg.gene_id");
			}
			// Tables using gene_id
			if (suffix.getLevel() == Level.REFERENCE && suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("gene_id") && suffix != Suffix._genes) {
				Highlander.getDB().update(Schema.HIGHLANDER,
						"DELETE t FROM "+Table.quoted(suffix, this)+" t "
								+ "JOIN staging_genes_obsolete o ON o.gene_id = t.gene_id");
			}
		}
		
		// Surrogate keys tables
		Highlander.getDB().update(Schema.HIGHLANDER,
				"DELETE vgs FROM "+Table.quoted(Suffix._variant_genes_samples, this)+" vgs "
						+ "JOIN staging_genes_obsolete o ON o.gene_id = vgs.gene_id");

		Highlander.getDB().update(Schema.HIGHLANDER,
				"DELETE vg FROM "+Table.quoted(Suffix._variant_genes, this)+" vg "
						+ "JOIN staging_genes_obsolete o ON o.gene_id = vg.gene_id");

		Highlander.getDB().update(Schema.HIGHLANDER,
				"DELETE g FROM "+Table.quoted(Suffix._genes, this)+" g "
						+ "JOIN staging_genes_obsolete o ON o.gene_id = g.gene_id");
		
		Highlander.getDB().update(Schema.HIGHLANDER, "DROP TABLE IF EXISTS staging_genes_obsolete");
	}
	
	/**
	 * Remove (variant, gene) pairs that have no VEP annotation (no row in _static_annotations_ids),
	 * along with every dependent row. User evaluations are archived first.
	 * Must be called explicitly, only once all VEP-annotated VCFs have been imported.
	 */
	public void pruneUnannotatedVariantGenes() throws Exception {
		final long chunk = 1_000_000L;
		// 1. List orphan variant_gene_id
		Highlander.getDB().update(Schema.HIGHLANDER, "DROP TABLE IF EXISTS staging_vg_orphans");
		Highlander.getDB().update(Schema.HIGHLANDER, "CREATE TABLE staging_vg_orphans (variant_gene_id BIGINT UNSIGNED PRIMARY KEY) ENGINE=InnoDB");
		Highlander.getDB().insert(Schema.HIGHLANDER, "INSERT INTO staging_vg_orphans "
				+ "SELECT vg.variant_gene_id FROM "+Table.quoted(Suffix._variant_genes, this)+" vg "
				+ "LEFT JOIN "+Table.quoted(Suffix._static_annotations_ids, this)+" a ON a.variant_gene_id = vg.variant_gene_id "
				+ "WHERE a.variant_gene_id IS NULL");
		long min = 0, max = -1;
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, "SELECT MIN(variant_gene_id), MAX(variant_gene_id) FROM staging_vg_orphans")) {
			if (res.next() && res.getString(1) != null) { min = res.getLong(1); max = res.getLong(2); }
		}
		String vgs = Table.quoted(Suffix._variant_genes_samples, this);
		String vg = Table.quoted(Suffix._variant_genes, this);
		for (long from = min ; from <= max ; from += chunk) {
			String range = "o.variant_gene_id >= "+from+" AND o.variant_gene_id < "+(from+chunk);
			// 2. Archive user-curated content
			for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()) {
				if (!analysis.getReference().getName().equals(getName())) continue;
				Highlander.getDB().insert(Schema.HIGHLANDER,
						"INSERT INTO "+Table.quoted(Suffix._user_annotations_evaluations_archives, analysis)+" "
						+ "(`chr`,`pos`,`length`,`reference`,`alternative`,`gene_symbol`,`sample`,"
						+ "`evaluation`,`evaluation_username`,`evaluation_date`,`check_insilico`,`check_insilico_username`,`check_insilico_date`,"
						+ "`reporting`,`reporting_username`,`reporting_date`,`check_validated_variant`,`check_validated_variant_username`,`check_validated_variant_date`,"
						+ "`check_somatic_variant`,`check_somatic_variant_username`,`check_somatic_variant_date`,"
						+ "`check_segregation`,`check_segregation_username`,`check_segregation_date`,`evaluation_comments`,`evaluation_comments_username`,`evaluation_comments_date`,"
						+ "`history`,`archive_date`) "
						+ "SELECT c.`chr`,v.`pos`,v.`length`,ref.`sequence`,alt.`sequence`,g.`gene_symbol`,p.`sample`,"
						+ "`evaluation`,`evaluation_username`,`evaluation_date`,`check_insilico`,`check_insilico_username`,`check_insilico_date`,"
						+ "`reporting`,`reporting_username`,`reporting_date`,`check_validated_variant`,`check_validated_variant_username`,`check_validated_variant_date`,"
						+ "`check_somatic_variant`,`check_somatic_variant_username`,`check_somatic_variant_date`,"
						+ "`check_segregation`,`check_segregation_username`,`check_segregation_date`,`evaluation_comments`,`evaluation_comments_username`,`evaluation_comments_date`,"
						+ "`history`, NOW() "
						+ "FROM "+Table.quoted(Suffix._user_annotations_evaluations, analysis)+" uae "
						+ "JOIN "+vgs+" vgs ON vgs.variant_gene_project_id = uae.variant_gene_project_id "
						+ "JOIN "+vg+" vg ON vg.variant_id = vgs.variant_id AND vg.gene_id = vgs.gene_id "
						+ "JOIN staging_vg_orphans o ON o.variant_gene_id = vg.variant_gene_id "
						+ "JOIN "+Table.quoted(Suffix._genes, this)+" g ON g.gene_id = vgs.gene_id "
						+ "JOIN "+Table.quoted(Suffix.projects)+" p ON p.project_id = vgs.project_id "
						+ "JOIN "+Table.quoted(Suffix._variants, this)+" v ON v.variant_id = vgs.variant_id "
						+ "JOIN "+Table.quoted(Suffix._chromosomes, this)+" c ON c.chr_id = v.chr_id "
						+ "JOIN "+Table.quoted(Suffix._alleles, this)+" ref ON ref.allele_id = v.ref_allele_id "
						+ "JOIN "+Table.quoted(Suffix._alleles, this)+" alt ON alt.allele_id = v.alt_allele_id "
						+ "WHERE " + range);
			}
			// 3. Cascade delete, dependents first
			String viaVgs = "JOIN "+vgs+" vgs USING (variant_gene_project_id) "
					+ "JOIN "+vg+" vg ON vg.variant_id = vgs.variant_id AND vg.gene_id = vgs.gene_id "
					+ "JOIN staging_vg_orphans o ON o.variant_gene_id = vg.variant_gene_id WHERE " + range;
			String viaVg = "JOIN "+vg+" vg USING (variant_gene_id) "
					+ "JOIN staging_vg_orphans o ON o.variant_gene_id = vg.variant_gene_id WHERE " + range;
			for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()) {
				if (!analysis.getReference().getName().equals(getName())) continue;
				for (Suffix suffix : Suffix.values()) {
					if (suffix.getLevel() != Level.ANALYSIS) continue;
					if (suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("variant_gene_project_id")) Highlander.getDB().update(Schema.HIGHLANDER, "DELETE t FROM "+Table.quoted(suffix, analysis)+" t "+viaVgs);
					if (suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("variant_gene_id")) Highlander.getDB().update(Schema.HIGHLANDER, "DELETE t FROM "+Table.quoted(suffix, analysis)+" t "+viaVg);
				}
			}
			for (Suffix suffix : Suffix.values()) {
				if (suffix.getLevel() != Level.REFERENCE) continue;
				if (suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("variant_gene_project_id") && suffix != Suffix._variant_genes_samples)
					Highlander.getDB().update(Schema.HIGHLANDER, "DELETE t FROM "+Table.quoted(suffix, this)+" t "+viaVgs);
				if (suffix.getPrimaryKey() != null && suffix.getPrimaryKey().equals("variant_gene_id") && suffix != Suffix._variant_genes)
					Highlander.getDB().update(Schema.HIGHLANDER, "DELETE t FROM "+Table.quoted(suffix, this)+" t "+viaVg);
			}
			// Surrogate key tables: samples first, then the pairs themselves
			Highlander.getDB().update(Schema.HIGHLANDER, "DELETE vgs FROM "+vgs+" vgs "
					+ "JOIN "+vg+" vg ON vg.variant_id = vgs.variant_id AND vg.gene_id = vgs.gene_id "
					+ "JOIN staging_vg_orphans o ON o.variant_gene_id = vg.variant_gene_id WHERE " + range);
			Highlander.getDB().update(Schema.HIGHLANDER, "DELETE vg FROM "+vg+" vg "
					+ "JOIN staging_vg_orphans o ON o.variant_gene_id = vg.variant_gene_id WHERE " + range);
		}
		Highlander.getDB().update(Schema.HIGHLANDER, "DROP TABLE IF EXISTS staging_vg_orphans");
		// 4. Recompute evaluation counters
		for (AnalysisFull analysis : AnalysisFull.getAvailableAnalyses()) {
			if (analysis.getReference().getName().equals(getName())) {
				Highlander.getDB().update(Schema.HIGHLANDER, "TRUNCATE TABLE "+Table.quoted(Suffix._user_annotations_num_evaluations, analysis));
				DBUtils.rebuildUserAnnotationsNumEvaluations(analysis);
			}
		}
	}

	/**
	 * Fetch other informations from ENSEMBL using canonical transcripts and populate _gene_annotations_others table
	 * Existing annotations will be overwritten, so this method can be called after upgrading Ensembl version for this reference.
	 * 
	 * @throws Exception
	 */
	public void setEnsemblAnnotations() throws Exception {
		//MANE_Select replaced the old canonical transcript definition ; but query still works for older homo_sapiens versions or non-human (using canonical transcript)
		Highlander.getDB().update(this, Schema.ENSEMBL, "SET SESSION group_concat_max_len = 1000000");
		Highlander.getDB().insert(this, Schema.ENSEMBL, 
				"REPLACE INTO `"+Highlander.getDB().getSchemaName(this, Schema.HIGHLANDER)+"`."+Table.quoted(Suffix._gene_annotations_others, this) + """
				    (`gene_id`, `symbol_source`, `biotype`, `feature_type`, `feature_id`, `canonical`,
						     `mane`, `mane_select`, `mane_plus_clinical`, `tsl`, `appris`, `ccds`, `refseq_ids`,
						     `ensp`, `swissprot_id`, `trembl`, `uniparc`, `uniprot_isoform`)
						SELECT
					    hg.gene_id `gene_id`,
					    ed.db_name `symbol_source`,
					    t.biotype `biotype`,
					    'Transcript' `feature_type`,
					    t.stable_id `feature_id`,
					    IF(t.transcript_id = g.canonical_transcript_id, 1, 0) `canonical`,
					    IF(mane_sel.value IS NOT NULL, 'MANE_Select',
					       IF(mane_pc.value IS NOT NULL, 'MANE_Plus_Clinical', NULL)) `mane`,
					    mane_sel.value `mane_select`,
					    mane_pc.value `mane_plus_clinical`,
					    NULLIF(SUBSTRING_INDEX(REPLACE(tsl.value,'tsl',''), ' ', 1), 'NA') `tsl`,
					    REPLACE(REPLACE(appris.value, 'principal', 'P'), 'alternative', 'A') `appris`,
					    (SELECT CONCAT(xr.dbprimary_acc,'.',xr.version)
					       FROM object_xref ox JOIN xref xr ON xr.xref_id = ox.xref_id
					       JOIN external_db edb ON edb.external_db_id = xr.external_db_id AND edb.db_name = 'CCDS'
					       WHERE ox.ensembl_id = t.transcript_id AND ox.ensembl_object_type = 'Transcript' LIMIT 1) `ccds`,
					    (SELECT GROUP_CONCAT(DISTINCT CONCAT(xr.dbprimary_acc,'.',xr.version) SEPARATOR ',')
					       FROM object_xref ox JOIN xref xr ON xr.xref_id = ox.xref_id
					       JOIN external_db edb ON edb.external_db_id = xr.external_db_id
					            AND edb.db_name IN ('RefSeq_mRNA','RefSeq_mRNA_predicted','RefSeq_ncRNA','RefSeq_ncRNA_predicted')
					       WHERE ox.ensembl_id = t.transcript_id AND ox.ensembl_object_type = 'Transcript') `refseq_ids`,
					    tl.stable_id `ensp`,
					    (SELECT CONCAT(xr.dbprimary_acc,'.',xr.version)
					       FROM object_xref ox JOIN xref xr ON xr.xref_id = ox.xref_id
					       JOIN external_db edb ON edb.external_db_id = xr.external_db_id AND edb.db_name = 'Uniprot/SWISSPROT'
					       WHERE ox.ensembl_id = tl.translation_id AND ox.ensembl_object_type = 'Translation' LIMIT 1) `swissprot_id`,
					    (SELECT CONCAT(xr.dbprimary_acc,'.',xr.version)
					       FROM object_xref ox JOIN xref xr ON xr.xref_id = ox.xref_id
					       JOIN external_db edb ON edb.external_db_id = xr.external_db_id AND edb.db_name = 'Uniprot/SPTREMBL'
					       WHERE ox.ensembl_id = tl.translation_id AND ox.ensembl_object_type = 'Translation' LIMIT 1) `trembl`,
					    (SELECT xr.dbprimary_acc
					       FROM object_xref ox JOIN xref xr ON xr.xref_id = ox.xref_id
					       JOIN external_db edb ON edb.external_db_id = xr.external_db_id AND edb.db_name = 'UniParc'
					       WHERE ox.ensembl_id = tl.translation_id AND ox.ensembl_object_type = 'Translation' LIMIT 1) `uniparc`,
					    (SELECT xr.dbprimary_acc
					       FROM object_xref ox JOIN xref xr ON xr.xref_id = ox.xref_id
					       JOIN external_db edb ON edb.external_db_id = xr.external_db_id AND edb.db_name = 'Uniprot_isoform'
					       WHERE ox.ensembl_id = tl.translation_id AND ox.ensembl_object_type = 'Translation' LIMIT 1) `uniprot_isoform`
						FROM `"""+Highlander.getDB().getSchemaName(this, Schema.HIGHLANDER)+"`."+Table.quoted(Suffix._genes, this)+" hg " + """
						JOIN gene g ON g.stable_id = hg.gene_ensembl
						JOIN transcript t ON t.transcript_id = COALESCE(
						    (SELECT tt.transcript_id FROM transcript tt
						       JOIN transcript_attrib mta ON mta.transcript_id = tt.transcript_id
						       JOIN attrib_type mat ON mat.attrib_type_id = mta.attrib_type_id AND mat.code = 'MANE_Select'
						       WHERE tt.gene_id = g.gene_id LIMIT 1),
						    (SELECT tt.transcript_id FROM transcript tt
						       JOIN transcript_attrib mta ON mta.transcript_id = tt.transcript_id
						       JOIN attrib_type mat ON mat.attrib_type_id = mta.attrib_type_id AND mat.code = 'MANE_Plus_Clinical'
						       WHERE tt.gene_id = g.gene_id LIMIT 1),
						    g.canonical_transcript_id
						)
						LEFT JOIN translation tl ON tl.transcript_id = t.transcript_id
						LEFT JOIN xref x            ON g.display_xref_id = x.xref_id
						LEFT JOIN external_db ed    ON ed.external_db_id = x.external_db_id
						LEFT JOIN transcript_attrib mane_sel ON mane_sel.transcript_id = t.transcript_id
						    AND mane_sel.attrib_type_id = (SELECT attrib_type_id FROM attrib_type WHERE code = 'MANE_Select')
						LEFT JOIN transcript_attrib mane_pc  ON mane_pc.transcript_id = t.transcript_id
						    AND mane_pc.attrib_type_id = (SELECT attrib_type_id FROM attrib_type WHERE code = 'MANE_Plus_Clinical')
						LEFT JOIN transcript_attrib tsl      ON tsl.transcript_id = t.transcript_id
						    AND tsl.attrib_type_id = (SELECT attrib_type_id FROM attrib_type WHERE code = 'TSL')
						LEFT JOIN transcript_attrib appris   ON appris.transcript_id = t.transcript_id
						    AND appris.attrib_type_id = (SELECT attrib_type_id FROM attrib_type WHERE code = 'appris')
						"""
				);
	}
	
	/**
	 * Fetch other informations from a DBNSFP genes, gnomAD constraints or PhenotypeOrthologous file and populate _gene_annotations_xxx tables
	 * Existing annotations will be overwritten, so this method can be called after upgrading Ensembl version for this reference.
	 * Original gz file from dbNSFP can be submitted
	 * 
	 * @throws Exception
	 */
	public void setGeneAnnotations(ReferenceAnnotationSources source, File annotationFile) throws Exception {
		//Build list of fields to import from the annotation file
		Field geneField = Field.gene_symbol;
		Field transcriptField = Field.feature_id;
		List<Field> fields = new ArrayList<>();
		fields.add(geneField);
		if (source == ReferenceAnnotationSources.GNOMAD) fields.add(transcriptField);
		for (Field field : Field.getAvailableFields(false)) {
			for (Suffix suffix : Suffix.getAnnotations(AnnotationCategory.GENE).collect(Collectors.toList())) {
				if (field.getTableSuffix() != null && field.getTableSuffix().equals(suffix) && field.getSource().toUpperCase().startsWith(source.toString().toUpperCase())) {
					fields.add(field);
					break;
				}
			}
		}
		//Create temporary importation table
		String tempTableName = "staging_" + source.toString().toLowerCase();
		StringBuilder sb = new StringBuilder();
		sb.append("CREATE TEMPORARY TABLE ").append(tempTableName).append(" (");
		for (Field field : fields) {
			sb.append("`").append(field.getName()).append("` ").append(field.getSqlDatatype()).append(",");
		}
		sb.deleteCharAt(sb.length() - 1);
		sb.append(") ENGINE=InnoDB ROW_FORMAT=DYNAMIC;");
		Highlander.getDB().update(Schema.HIGHLANDER, sb.toString());
		//Gather records from the annotation file and insert them into the temporary table
		List<String[]> records = new ArrayList<>(); 
		String[] headers = null;
		try (FileInputStream fileInputStream = new FileInputStream(annotationFile)){
			InputStream is = (annotationFile.getName().endsWith(".gz")) ? new GZIPInputStream(fileInputStream) : fileInputStream;
			try (BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(is))) {
				String line;
				while ((line = bufferedReader.readLine()) != null) {
					if (headers == null) {
						headers = line.split("\t");
					} else {
						String[] values = line.split("\t");
						String[] record = new String[fields.size()];
						for (int i=0 ; i < headers.length ; i++) {
							for (int j=0 ; j < fields.size() ; j++) {
								Field field = fields.get(j);
								if (
										(j > 0 && field.getAnnotationHeader().equalsIgnoreCase(headers[i])) 
										|| (j == 0 && headers[i].equalsIgnoreCase(switch(source) {
												case DBNSFP -> "Gene_name";
												case GNOMAD -> "gene";
												case PHENOTYPEORTHOLOGOUS -> "Name";
												default -> throw new IllegalArgumentException("Unexpected ReferenceAnnotationSources: " + source);
												}))
										|| (source == ReferenceAnnotationSources.GNOMAD && j == 1 && headers[i].equalsIgnoreCase("transcript"))
										) {
									String value = values[i];
									if (value.equals(".") || value.equals("NA")) value = null;
									record[j] = value;
									break;
								}
							}
						}
						records.add(record);
					}
					if (records.size() >= 1000) flushRecords(records, fields, tempTableName);
				}
				flushRecords(records, fields, tempTableName); // flush remaining records after EOF
			}
		}
		//Insert records from the temporary table into the final gene annotation tables (JOIN with genes table to get gene_id)
		for (Suffix suffix : Suffix.getAnnotations(AnnotationCategory.GENE).collect(Collectors.toList())) {
			sb = new StringBuilder();
			sb.append("INSERT INTO ").append(Table.quoted(suffix, this)).append(" (");
			sb.append("`").append(Field.gene_id.getName()).append("`,");
			int countFields = 0;
			for (Field field : fields) {
				if (!field.getName().equals(geneField.getName()) && !field.getName().equals(transcriptField.getName()) 
						&& field.getTableSuffix() != null && field.getTableSuffix().equals(suffix)) {
					sb.append("`").append(field.getName()).append("`,");
					countFields++;
				}
			}
			sb.deleteCharAt(sb.length() - 1);
			sb.append(") SELECT ");
			sb.append("g.`").append(Field.gene_id.getName()).append("`,");
			for (Field field : fields) {
				if (!field.getName().equals(geneField.getName()) && !field.getName().equals(transcriptField.getName()) 
						&& field.getTableSuffix() != null && field.getTableSuffix().equals(suffix)) {
					sb.append("s.`").append(field.getName()).append("`,");
				}
			}
			sb.deleteCharAt(sb.length() - 1);
			sb.append(" FROM ").append(tempTableName).append(" s JOIN ").append(Table.quoted(Suffix._genes, this)).append(" g ON s.").append(geneField.getName()).append(" = g.").append(geneField.getName());
			if (source == ReferenceAnnotationSources.GNOMAD) {
				// Also match on transcript (feature_id), since gnomAD constraints are per-transcript
				sb.append(" JOIN ").append(Table.quoted(Suffix._gene_annotations_others, this)).append(" o ON o.").append(Field.gene_id.getName()).append(" = g.").append(Field.gene_id.getName())
				.append(" AND o.").append(transcriptField.getName()).append(" = s.").append(transcriptField.getName());
			}
			sb.append(" ON DUPLICATE KEY UPDATE ");
			for (Field field : fields) {
				if (!field.getName().equals(geneField.getName()) && !field.getName().equals(transcriptField.getName()) 
						&& field.getTableSuffix() != null && field.getTableSuffix().equals(suffix)) {
					sb.append("`").append(field.getName()).append("` = VALUES(`").append(field.getName()).append("`),");
				}
			}
			sb.deleteCharAt(sb.length() - 1);
			//System.out.println(sb.toString());
			if (countFields > 0) Highlander.getDB().insert(Schema.HIGHLANDER, sb.toString());
		}
	}

	private void flushRecords(List<String[]> records, List<Field> fields, String tempTableName) throws Exception {
		if (records.isEmpty()) return;
		StringBuilder sb = new StringBuilder();
		sb.append("INSERT INTO " + tempTableName + " (");
		for (Field field : fields) {
			sb.append("`" + field.getName() + "`,");
		}
		sb.deleteCharAt(sb.length() - 1);
		sb.append(") VALUES ");
		for (String[] record : records) {
			sb.append("(");
			for (String value : record) {
				if (value == null) {
					sb.append("NULL,");
				} else {
					sb.append("'" + Highlander.getDB().format(Schema.HIGHLANDER, value) + "',");
				}
			}
			sb.deleteCharAt(sb.length() - 1);
			sb.append("),");
		}
		sb.deleteCharAt(sb.length() - 1);
		Highlander.getDB().insert(Schema.HIGHLANDER, sb.toString());
		records.clear();
	}

}
