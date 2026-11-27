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

import java.io.File;
import java.net.InetAddress;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.Parameters;
import be.uclouvain.ngs.highlander.Tools;
import be.uclouvain.ngs.highlander.database.Table.AnnotationCategory;
import be.uclouvain.ngs.highlander.database.Table.Suffix;
import be.uclouvain.ngs.highlander.database.VariantResults.VariantIds;
import be.uclouvain.ngs.highlander.datatype.AnalysisFull;
import be.uclouvain.ngs.highlander.datatype.AnnotatedVariant;
import be.uclouvain.ngs.highlander.datatype.Reference;

/**
 * @author Raphaël Helaers
 *
 */
public class HighlanderDatabase {

	public enum DBMS {mysql}
	public enum Schema {HIGHLANDER, ENSEMBL, DBNSFP, GNOMAD_WES, GNOMAD_WGS, COSMIC, GONL, EXAC, HPO}
	private final Map<String,List<String>> availableTables = new TreeMap<String, List<String>>();

	private final Parameters parameters;
	private final HighlanderDataSource dataSourceMain;
	private final Map<String, Reference> references = new HashMap<>();

	private final Map<Statement,String> runningSelects = new LinkedHashMap<>();

	public HighlanderDatabase(Parameters parameters) {
		this(parameters, 5);
	}

	public HighlanderDatabase(Parameters parameters, int maxPoolSize) {
		this.parameters = parameters;
		dataSourceMain = new HighlanderDataSource(parameters, maxPoolSize);
		Set<String> availableReferenceNames = new HashSet<>();
		try (Results res = select(Schema.HIGHLANDER, "SELECT DISTINCT(reference) FROM `references`")) {
			while (res.next()) {
				availableReferenceNames.add(res.getString("reference"));
			}
		}catch(Exception ex) {
			System.err.println("Cannot fetch annotation schemas names");
			ex.printStackTrace();
		}
		for (String name : availableReferenceNames) {
			try (Results res = select(Schema.HIGHLANDER, "SELECT * FROM `references` WHERE reference = '"+name+"'")) {
				references.put(name, new Reference(res));
			}catch(Exception ex) {
				System.err.println("Cannot fetch annotation schemas for reference " + name);
				ex.printStackTrace();
			}
		}
	}

	public Set<Reference> getAvailableReferences(){
		return new TreeSet<>(references.values());
	}
	
	public void addReference(Reference reference) {
		references.put(reference.getName(), reference);
	}
	
	public void removeReference(Reference reference) {
		references.remove(reference.getName());
	}

	public boolean hasSchema(Reference reference, Schema schema){
		if (schema == Schema.HIGHLANDER) return true;
		if (references.containsKey(reference.getName())) {
			return references.get(reference.getName()).hasSchema(schema);  		
		}
		return false;
	}

	public HighlanderDataSource getDataSource(){
		return dataSourceMain;  		
	}  

	public DBMS getDBMS() {
		return getDataSource().getDBMS();
	}

	public String getSchemaName(Reference reference, Schema schema) throws Exception {
		if (hasSchema(reference, schema)) {
			if (schema == Schema.HIGHLANDER) return parameters.getSchemaHighlander();
			else return references.get(reference.getName()).getSchemaName(schema);		
		}
		throw new Exception("Highlander database has no schema '" + schema + "' for reference '" + reference + "'");
	}

	/**
	 * Note for prepared statements : you need to open the connection separately from the preparedStatement.
	 * <p>
	 * So don't do
	 * <p> 
	 * <code>try (PreparedStatement pstmt = DB.getConnection().prepareStatement("...")) { ... }</code>
	 * <p>
	 * But
	 * <p>
	 * <code>try (Connection con = DB.getConnection() ; PreparedStatement pstmt = con.prepareStatement("...")) { ... }</code>
	 * 
	 * @param reference
	 * @param schema
	 * @return a connection from the pool
	 * @throws Exception
	 */
	public Connection getConnection(Reference reference, Schema schema) throws Exception {
		return getDataSource().getConnection(getSchemaName(reference, schema));
	}

	public void disconnectAll(){
		dataSourceMain.close();
	}

	public Results select(Schema schema, String query) throws Exception {
		return select(null, schema, query, false);
	}

	public Results select(Reference reference, Schema schema, String query) throws Exception {
		return select(reference, schema, query, false);
	}

	public Results select(Schema schema, String query, boolean hugeResultSetExpected) throws Exception {
		return select(null, schema, query, hugeResultSetExpected);
	}

	public Results select(Reference reference, Schema schema, String query, boolean hugeResultSetExpected) throws Exception {
		System.out.println(query); //TODO comment after debugging
		String sqlStatement = formatQuery(schema, query);
		try {
			Results res = new Results(this, reference, schema, sqlStatement, hugeResultSetExpected);
			runningSelects.put(res.getStatement(), sqlStatement);
			res.executeStatement();
			runningSelects.remove(res.getStatement());
			return res;
		} catch (com.mysql.cj.jdbc.exceptions.MySQLStatementCancelledException ex){
			throw ex;
		} catch (Exception ex) {
			Tools.print("SQL statement throwing exception : " + sqlStatement);
			throw ex;
		}
	}

	/**
	 * Cancel all 'select' queries still executing.
	 * As describe in Statement.cancel(), must be used from another thread, 
	 * and both the DBMS and driver must support aborting an SQL statement. 
	 * 
	 * In addition, kill the query, as if it's in state "Sending to client",
	 * the process will continue
	 * 
	 * @throws Exception
	 */
	public void cancelActiveSelects() throws Exception {
		for (Iterator<Statement> it = runningSelects.keySet().iterator() ; it.hasNext() ;){
			Statement stmt = it.next();
			if(stmt != null && !stmt.isClosed()) {
				stmt.cancel();
				it.remove();
			}
		}
		//Kill the query if it's still present in the process list
		try (Results res = select(Schema.HIGHLANDER, "SHOW PROCESSLIST")){
			while (res.next()) {
				String host = InetAddress.getLocalHost().getHostName();
				String ip = InetAddress.getLocalHost().getHostAddress();
				String sqlHost = res.getString("Host");
				if (sqlHost.contains(host) || sqlHost.contains(ip)) {
					String command = res.getString("COMMAND");
					String info = res.getString("INFO");
					if (command.equalsIgnoreCase("Query") && !info.equalsIgnoreCase("SHOW PROCESSLIST")) {
						String id = res.getString("ID");
						System.out.println("Killing [" + res.getString("STATE") + "] - [" + info + "]");
						update(Schema.HIGHLANDER, "KILL " + id);
					}
				}
			}
		}
	}

	public Set<String> getRunningSelects() {
		return new HashSet<>(runningSelects.values());
	}
	
	public int update(Schema schema, String query) throws Exception {
		return update(null, schema, query);
	}

	/**
	 * Update a record in the database, using the connection pool.
	 * 
	 * @param reference
	 * @param schema
	 * @param query
	 * @return
	 * @throws Exception
	 */
	public int update(Reference reference, Schema schema, String query) throws Exception {
		System.out.println(query); //TODO comment after debugging
		String sqlStatement = formatQuery(schema, query);
		try (Connection con = getConnection(reference, schema)){
			try (Statement stm = con.createStatement()){
				try {
					return stm.executeUpdate(sqlStatement, Statement.NO_GENERATED_KEYS);
				} catch (SQLException ex) {
					Tools.print("SQL statement throwing exception : " + sqlStatement);
					throw ex;
				}
			}
		}
	}

	/**
	 * Update a record in the database using the provided connection.
	 * 
	 * @param schema
	 * @param con
	 * @param query
	 * @return
	 * @throws Exception
	 */
	public int update(Schema schema, Connection con, String query) throws Exception {
		System.out.println(query); //TODO comment after debugging
		String sqlStatement = formatQuery(schema, query);
		try (Statement stm = con.createStatement()){
			try {
				return stm.executeUpdate(sqlStatement, Statement.NO_GENERATED_KEYS);
			} catch (SQLException ex) {
				Tools.print("SQL statement throwing exception : " + sqlStatement);
				throw ex;
			}
		}
	}
	
	/**
	 * Update a record in the database with retry logic.
	 * Max retry time is 10 hours, with exponential backoff starting at 1 second and capped at 30 seconds.
	 *
	 * @param schema The schema to use.
	 * @param con The connection to use.
	 * @param query The SQL query to execute.
	 * @param maxAttempts The maximum number of attempts to make.
	 * @return The number of rows affected.
	 * @throws Exception If an error occurs.
	 */
	private int updateWithRetry(Schema schema, Connection con, String query) throws Exception {
		//System.out.println(query);
		long maxTotalWaitMs = TimeUnit.HOURS.toMillis(10); // maximum total wait time of 10 hours
		long start = System.currentTimeMillis();
		int attempt = 0;
		while (true) {
			try {
				return update(schema, con, query);
			} catch (SQLException ex) {
				attempt++;
				boolean transient_ = ex instanceof com.mysql.cj.jdbc.exceptions.MySQLTransactionRollbackException
						|| (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("lock wait timeout"));
				long elapsed = System.currentTimeMillis() - start;
				if (!transient_ || elapsed >= maxTotalWaitMs) throw ex;
				long backoffMs = Math.min(30000, 1000L * (1L << attempt)); // exponential backoff, capped
				System.err.println("Transient lock error (attempt " + attempt + ", elapsed " + (elapsed/1000) + "s), retry in " + backoffMs + "ms: " + ex.getMessage());
				Thread.sleep(backoffMs);
			}
		}
	}
	
	public void insert(Schema schema, String query) throws Exception {
		insert(null, schema, query);
	}

	public void insert(Reference reference, Schema schema, String query) throws Exception {
		update(reference, schema, query);
	}

	public long insertAndGetAutoId(Schema schema, String query) throws Exception {
		return insertAndGetAutoId(null, schema, query);
	}

	public long insertAndGetAutoId(Reference reference, Schema schema, String query) throws Exception {
		System.out.println(query); //TODO comment after debugging
		String sqlStatement = formatQuery(schema, query);
		try (Connection con = getConnection(reference, schema)){
			try (Statement stm = con.createStatement()){
				try {
					int r =  stm.executeUpdate(sqlStatement, Statement.RETURN_GENERATED_KEYS);
					if (r != 0) {
						long id = -1;
						try (ResultSet res = stm.getGeneratedKeys()){
							if (res.next()){
								id = res.getLong(1);
							}
						}
						if (id != -1) return id;
					}
					throw new Exception("Cannot retreive id");
				} catch (SQLException ex) {
					Tools.print("SQL statement throwing exception : " + sqlStatement);
					throw ex;
				}
			}
		}
	}

	/**
	 * Executes a statement that may return a result set (e.g. ANALYZE TABLE, CHECK TABLE, OPTIMIZE TABLE)
	 * 
	 * @param schema
	 * @param query
	 * @throws Exception
	 */
	public void execute(Schema schema, String query) throws Exception {
		String sqlStatement = formatQuery(schema, query);
		try (Connection con = getConnection(null, schema)) {
			try (Statement stm = con.createStatement()) {
				try {
					stm.execute(sqlStatement);
				} catch (SQLException ex) {
					Tools.print("SQL statement throwing exception : " + sqlStatement);
					throw ex;
				}
			}
		}
	}

	private void acquireNamedLock(Connection con, String name) throws Exception {
		try (Statement stm = con.createStatement();
				ResultSet res = stm.executeQuery("SELECT GET_LOCK('"+name+"', -1)")) {
			if (res.next() && res.getInt(1) != 1) {
				throw new Exception("Could not acquire named lock '"+name+"'");
			}
		}
	}

	private void releaseNamedLock(Connection con, String name) throws Exception {
		try (Statement stm = con.createStatement()) {
			stm.execute("SELECT RELEASE_LOCK('"+name+"')");
		}
	}

	/**
	 * check some constraints and ensure validity of strings
	 * @param schema
	 * @param input
	 * @return
	 */
	public static String format(DBMS dbms, Schema schema, String input) {
		// replaceAll("[\\p{Cf}]", "") --> remove invisible formatting indicator (pose mysql illegal mix of collations error with VUB database)
		switch(dbms){
		case mysql:
		default:
			return input.replaceAll("\\\\", "\\\\\\\\").replaceAll("\"", "\\\\\"").replaceAll("'", "\\\\'").replaceAll("[\\p{Cf}]", "");
		}
	}

	public String format(Schema schema, String input) {
		return format(getDBMS(), schema, input);
	}
	
	/**
	 * adapt queries for non-MySQL DBMS
	 * @param schema
	 * @param query
	 * @return
	 */
	public String formatQuery(Schema schema, String query){
		switch(getDBMS()){
		case mysql:
		default:
			return query;
		}  	
	}

	private static String formatHsqldbDoubleQuotes(String input){
		if (!input.contains("\"")) return input;
		String[] parts = input.split("\"");
		StringBuilder sb = new StringBuilder();
		if (input.startsWith("\"")){
			sb.append("'");
		}
		for (int i=0 ; i < parts.length ; i++){
			if (i%2 == 0){
				sb.append(parts[i]);
			}else{
				sb.append(parts[i].toUpperCase());
			}
			if (i < ((parts.length % 2 == 0) ? parts.length : parts.length-1)){
				sb.append("'");
			}
		}
		return sb.toString();
	}

	public static String formatHsqldbEscape(String input){
		input = formatHsqldbDoubleQuotes(input);
		if (!input.contains("`")) return input;
		String[] parts = input.split("`");
		StringBuilder sb = new StringBuilder();
		if (input.startsWith("`")){
			sb.append("\"");
		}
		for (int i=0 ; i < parts.length ; i++){
			if (i%2 == 0){
				sb.append(parts[i]);
			}else{
				sb.append(parts[i].toUpperCase());
			}
			if (i < ((parts.length % 2 == 0) ? parts.length : parts.length-1)){
				sb.append("\"");
			}
		}
		return sb.toString();
	}

	public String getDescribeColumnName(Results res) throws Exception {
		switch(getDBMS()){
		case mysql:
		default:
			return res.getString("field");
		}
	}

	public String getDescribeColumnType(Results res) throws Exception {
		switch(getDBMS()){
		case mysql:
		default:
			return res.getString("type");
		}
	}

	public String getDescribeColumnComment(Results res) throws Exception {
		switch(getDBMS()){
		case mysql:
		default:
			return res.getString("Comment");
		}
	}

	public void insertFile(Schema schema, String table, String columns, File insertFile, boolean replaceExisting, Parameters parameters) throws Exception {
		insertFile(null, null, schema, table, columns, insertFile, replaceExisting, parameters);
	}

	public void insertFile(Connection con, Schema schema, String table, String columns, File insertFile, boolean replaceExisting, Parameters parameters) throws Exception {
		insertFile(con, null, schema, table, columns, insertFile, replaceExisting, parameters);
	}
	
	public void insertFile(Connection con, Reference reference, Schema schema, String table, String columns, File insertFile, boolean replaceExisting, Parameters parameters) throws Exception {
		switch(getDBMS()){
		case mysql:
			String replace = (replaceExisting) ? "REPLACE" : "IGNORE";
			String url = parameters.getUrlForSqlImportFiles()+"/"+insertFile.getName();
			String loadStatement = (Tools.exists(url))
							? "LOAD DATA LOCAL INFILE '"+url+"' "+replace+" INTO TABLE `" + table+"` ("+columns+");"
          		: "LOAD DATA LOCAL INFILE '"+insertFile.getCanonicalPath().replace('\\', '/')+"' "+replace+" INTO TABLE `" + table+"` ("+columns+");";
			try {
				if (con == null)  update(reference, schema, loadStatement);
				else update(schema, con, loadStatement);
			} catch (com.mysql.cj.jdbc.exceptions.MysqlDataTruncation ex) {
				// Try to extract column name and row number from the exception message
				// Message format: "Data truncation: Data too long for column 'xxx' at row N"
				java.util.regex.Matcher m = java.util.regex.Pattern
						.compile("column '(.+?)' at row (\\d+)")
						.matcher(ex.getMessage());
				if (m.find()) {
					String badColumn = m.group(1);
					int badRow = Integer.parseInt(m.group(2));
					String badValue = extractValueFromFile(insertFile, columns, badColumn, badRow);
					String chr = extractValueFromFile(insertFile, columns, Field.chr.getName(), badRow);
					String pos = extractValueFromFile(insertFile, columns, Field.pos.getName(), badRow);
					String ref = extractValueFromFile(insertFile, columns, Field.reference.getName(), badRow);
					String alt = extractValueFromFile(insertFile, columns, Field.alternative.getName(), badRow);
					String gene_symbol = extractValueFromFile(insertFile, columns, Field.gene_symbol.getName(), badRow);
					System.err.println("Data truncation on column '" + badColumn + "' at row " + badRow
							+ " of file " + insertFile.getName() + " : value = [" + badValue + "] at variant " + chr+":" + pos + " " + ref + ">" + alt + " (gene symbol: " + gene_symbol + ")");
				}
				throw ex;
			}
			break;
		default:
			throw new Exception("Importation is not supported with DBMS '"+getDBMS()+"'");
		}
	}

	/**
	 * Read the given data row of the import file and return the value corresponding to the given column name.
	 * @param insertFile the file used in LOAD DATA LOCAL INFILE
	 * @param columns the comma-separated column list passed to LOAD DATA (same order as in the file)
	 * @param columnName the column reported as truncated
	 * @param rowNumber the 1-based row number reported by MySQL
	 * @return the offending value, or null if it could not be extracted
	 */
	private String extractValueFromFile(File insertFile, String columns, String columnName, int rowNumber) {
	    try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.FileReader(insertFile))) {
	        String[] columnNames = columns.split(",");
	        int columnIndex = -1;
	        for (int i = 0 ; i < columnNames.length ; i++) {
	            if (columnNames[i].trim().replace("`", "").equalsIgnoreCase(columnName)) {
	                columnIndex = i;
	                break;
	            }
	        }
	        if (columnIndex == -1) return null;
	        String line = null;
	        for (int i = 1 ; i <= rowNumber ; i++) {
	            line = reader.readLine();
	            if (line == null) break;
	        }
	        if (line == null) return null;
	        String[] values = line.split("\t"); // adapt separator if not tab-delimited
	        return (columnIndex < values.length) ? values[columnIndex] : null;
	    } catch (Exception ex) {
	        return null;
	    }
	}
	
	/**
	 * Return all elements of given Set in sql format : 'elem1','elem2','elem3'...
	 * @param h a Set of elements
	 * @return elements in sql format
	 */
	public static String makeSqlList(Set<?> h, Class<?> type) {
		if(type == Integer.class || type == Double.class || type == Long.class){
			return h.toString().replace('[', ' ').replace(']', ' ').trim();			
		}else{
			return h.toString().replaceAll(", ", "','").replace('[', '\'').replace(']', '\'');			
		}
	}

	/**
	 * Return all elements of given Set in sql format : 'elem1','elem2','elem3'...
	 * @param h a Set of elements
	 * @return elements in sql format
	 */
	public static String makeSqlList(List<?> h, Class<?> type) {
		if(type == Integer.class || type == Double.class || type == Long.class){
			return h.toString().replace('[', ' ').replace(']', ' ').trim();			
		}else{
			return h.toString().replaceAll(", ", "','").replace('[', '\'').replace(']', '\'');
		}
	} 

	/**
	 * Return all elements of given Set in sql format : 'elem1','elem2','elem3'...
	 * @param h a Set of elements
	 * @return elements in sql format
	 */
	public static String makeSqlFieldList(List<?> h) {
		return h.toString().substring(1,h.toString().length()-1);
	}

	public boolean checkDatabaseVersionCompatibility() throws Exception {
		try (Results res = select(Schema.HIGHLANDER,"SELECT version FROM main")) {
			if(res.next()){
				String dbVersion = res.getString("version");
				return dbVersion.equals(Highlander.databaseRequiredVersion);
			}
			return false;
		}
	}

	public List<String> getAvailableTables(Reference reference, Schema schema){
		if (hasSchema(reference, schema)){
			try {
				String schemaName = getSchemaName(reference, schema);
				if (!availableTables.containsKey(schemaName)) {
					List<String> tables = new ArrayList<String>();
					try (Results res = select(reference, schema, formatQuery(schema, "SHOW TABLES"), false)) {
						while (res.next()){
							tables.add(res.getString(1));
						}
					}
					availableTables.put(schemaName, tables);
				}
				return new ArrayList<String>(availableTables.get(schemaName));
			}catch(Exception ex) {
				Tools.exception(ex);
			}
		}
		return new ArrayList<String>();
	}

	public List<String> getAvailableColumns(Reference reference, Schema schema, String table) throws Exception {
		List<String> columns = new ArrayList<String>();
		try (Results res = select(reference, schema, "DESCRIBE "+table)) {
			while (res.next()){
				columns.add(getDescribeColumnName(res));
			}
		}
		return columns;
	}

	public static String getNullString(DBMS dbms){
		switch(dbms){
		case mysql:
		default:
			return "\\N";
		}
	}

	public boolean isBetaFunctionalitiesActivated(){
		try{
			boolean show = false;
			try (Results res = select(Schema.HIGHLANDER,"SELECT beta_functionalities FROM main")) {  		
				if(res.next()){
					show = res.getBoolean(1);
				}
			}
			return show;
		}catch(Exception ex){
			Tools.exception(ex);
		}
		return false;
	}

	/**
	 * Insert sample and static annotations from a VCF file in Highlander tables.
	 * 
	 * Note that it uses the same connection for all operations because the temporary table is only visible in the connection that created it. 
	 * Therefore, it is not possible to use a connection pool for this operation.
	 * 
	 * @param name
	 * @param reference
	 * @param category
	 * @param insertFile
	 * @throws Exception
	 */
	public void insertSample(String sample, AnalysisFull analysis, File insertFile, boolean overwriteStatic) throws Exception {
		try (Connection con = getConnection(analysis.getReference(), Schema.HIGHLANDER)) {
			con.setAutoCommit(true); 
			String stagingTable = createTempStagingTable(con, sample, analysis);
			try {
				insertFile(con, Schema.HIGHLANDER, stagingTable, AnnotatedVariant.getInsertionColumnsString(analysis), insertFile, true, parameters);
				insertFromStagingTable(con, stagingTable, analysis, overwriteStatic);
				try (Statement stm = con.createStatement();
						ResultSet res = stm.executeQuery("SELECT COUNT(*) FROM `"+stagingTable+"` WHERE `"+Field.variant_id+"` IS NULL")) {
					if (res.next() && res.getInt(1) > 0) {
						System.err.println("WARNING -- " + res.getInt(1) + " variant(s) from " + sample + " could not be resolved (no variant_id found) and were silently skipped");
					}
				}
			} finally {
				try (Statement stm = con.createStatement()) {
					stm.executeUpdate("DROP TABLE IF EXISTS `"+stagingTable+"`");
				}
			}
		}
	}

	/**
	 * Insert reference annotations from a VCF file in Highlander tables.
	 * This method is used when updating static or custom annotations with VEP.
	 * It will overwrite existing annotations in the database.
	 * 
	 * Note that it uses the same connection for all operations because the temporary table is only visible in the connection that created it. 
	 * Therefore, it is not possible to use a connection pool for this operation.
	 * 
	 * @param name
	 * @param reference
	 * @param category
	 * @param insertFile
	 * @throws Exception
	 */
	public void insertAnnotations(String name, Reference reference, AnnotationCategory category, File insertFile) throws Exception {
		try (Connection con = getConnection(reference, Schema.HIGHLANDER)) {
			con.setAutoCommit(true); 
			String stagingTable = createTempStagingTable(con, category, name);
			try {
				insertFile(con, Schema.HIGHLANDER, stagingTable, AnnotatedVariant.getInsertionColumnsString(category), insertFile, true, parameters);
				insertFromStagingTable(con, stagingTable, reference, category);
				try (Statement stm = con.createStatement();
						ResultSet res = stm.executeQuery("SELECT COUNT(*) FROM `"+stagingTable+"` WHERE `"+Field.variant_id+"` IS NULL")) {
					if (res.next() && res.getInt(1) > 0) {
						System.err.println("WARNING -- " + res.getInt(1) + " variant(s) from " + name + " could not be resolved (no variant_id found) and were silently skipped");
					}
				}
			} finally {
				try (Statement stm = con.createStatement()) {
					stm.executeUpdate("DROP TABLE IF EXISTS `"+stagingTable+"`");
				}
			}
		}
	}

	
	private String createTempStagingTable(Connection con, String sample, AnalysisFull analysis) throws Exception {
		String tableName = "staging_"+analysis+"_"+sample;
		StringBuilder sb = new StringBuilder();
		sb.append("CREATE TEMPORARY TABLE `"+parameters.getSchemaHighlander()+"`.`"+tableName+"` (");
		for (Field f : AnnotatedVariant.getStagingTableFields(analysis)) {
			sb.append("`" + f.getName()+"` "+f.getSqlDatatype()+", ");			
		}
    sb.append("`"+Field.reference+"_md5`	CHAR(32) GENERATED ALWAYS AS (MD5("+Field.reference+")) STORED, ");
    sb.append("`"+Field.alternative+"_md5`	CHAR(32) GENERATED ALWAYS AS (MD5("+Field.alternative+")) STORED, ");
    sb.append("`"+Field.variant_id+"` BIGINT UNSIGNED NULL, ");
    sb.append("`"+Field.gene_id+"` INT UNSIGNED NULL, ");
    sb.append("`"+Field.variant_gene_id+"` BIGINT UNSIGNED NULL, ");
    sb.append("`"+Field.variant_project_id+"` BIGINT UNSIGNED NULL");
		sb.append(") ENGINE=InnoDB ROW_FORMAT=DYNAMIC;");
		update(Schema.HIGHLANDER, con, sb.toString());
		return tableName;
	}
	
	private String createTempStagingTable(Connection con, AnnotationCategory category, String name) throws Exception {
		String tableName = "staging_"+category+"_"+name.replaceAll("[^a-zA-Z0-9]", "_");
		StringBuilder sb = new StringBuilder();
		sb.append("CREATE TEMPORARY TABLE `"+parameters.getSchemaHighlander()+"`.`"+tableName+"` (");
		for (Field f : AnnotatedVariant.getStagingTableFields(category)) {
			sb.append("`" + f.getName()+"` "+f.getSqlDatatype()+", ");			
		}
		sb.append("`"+Field.reference+"_md5`	CHAR(32) GENERATED ALWAYS AS (MD5("+Field.reference+")) STORED, ");
		sb.append("`"+Field.alternative+"_md5`	CHAR(32) GENERATED ALWAYS AS (MD5("+Field.alternative+")) STORED, ");
		sb.append("`"+Field.variant_id+"` BIGINT UNSIGNED NULL, ");
		sb.append("`"+Field.gene_id+"` INT UNSIGNED NULL, ");
		sb.append("`"+Field.variant_gene_id+"` BIGINT UNSIGNED NULL ");
		sb.append(") ENGINE=InnoDB ROW_FORMAT=DYNAMIC;");
		update(Schema.HIGHLANDER, con, sb.toString());
		return tableName;
	}

	private void insertFromStagingTable(Connection con, String stagingTable, AnalysisFull analysis, boolean overwriteStatic) throws Exception {
		insertFromStagingTable(con, stagingTable, analysis.getReference(), analysis, null, overwriteStatic);
	}
	
	private void insertFromStagingTable(Connection con, String stagingTable, Reference reference, AnnotationCategory category) throws Exception {
		insertFromStagingTable(con, stagingTable, reference, null, category, true);
	}
	
	private void insertFromStagingTable(Connection con, String stagingTable, Reference reference, AnalysisFull analysis, AnnotationCategory category, boolean overwriteStatic) throws Exception {
		update(Schema.HIGHLANDER, con, "ALTER TABLE `"+stagingTable+"` "
				+ "ADD INDEX idx_chr_pos (`"+Field.pos+"`,`"+Field.chr+"`,`"+Field.length+"`), "
				+ "ADD INDEX idx_ref_md5 (`"+Field.reference+"_md5`), "
				+ "ADD INDEX idx_alt_md5 (`"+Field.alternative+"_md5`), "
				+ "ADD INDEX idx_gene_symbol (`"+Field.gene_symbol+"`)");
    //Following lock is to avoid concurrent insertions of the same variant in the _variants table, which would cause a deadlock
		String lockName = "highlander_variant_insert_" + reference.getName();
    acquireNamedLock(con, lockName);
    try {
  		updateWithRetry(Schema.HIGHLANDER, con,
  				"INSERT IGNORE INTO "+Table.quoted(Suffix._alleles, reference)+" "
  						+ "(`"+Field.sequence+"`) "
  						+ "SELECT DISTINCT(`reference`) "
  						+ "FROM `"+stagingTable+"` "
  						+ "WHERE `reference` NOT IN ('A','T','G','C','N','<INS>','<DEL>','<DUP>','<DIP>')"
  				);
  		updateWithRetry(Schema.HIGHLANDER, con,
  				"INSERT IGNORE INTO "+Table.quoted(Suffix._alleles, reference)+" "
  						+ "(`"+Field.sequence+"`) "
  						+ "SELECT DISTINCT(`alternative`) "
  						+ "FROM `"+stagingTable+"` "
  						+ "WHERE `alternative` NOT IN ('A','T','G','C','N','<INS>','<DEL>','<DUP>','<DIP>')"
  				);
  		updateWithRetry(Schema.HIGHLANDER, con,
  				"INSERT IGNORE INTO "+Table.quoted(Suffix._variants, reference)+" "
  						+ "(`"+Field.chr_id+"`, `"+Field.pos+"`, `"+Field.length+"`, `"+Field.ref_allele_id+"`, `"+Field.alt_allele_id+"`) "
  						+ "SELECT DISTINCT `"+Field.chr_id+"`, `"+Field.pos+"`, `"+Field.length+"`, `ref`.`allele_id`, `alt`.`allele_id` "
  						+ "FROM `"+stagingTable+"` as `staging` "
  						+ "JOIN "+Table.quoted(Suffix._chromosomes, reference)+" ON `staging`.`"+Field.chr+"` = "+Table.quoted(Suffix._chromosomes, reference)+".`"+Field.chr+"` "
  						+ "JOIN "+Table.quoted(Suffix._alleles, reference)+" AS `ref` ON `staging`.`"+Field.reference+"_md5` = `ref`.`sequence_md5` "
  						+ "JOIN "+Table.quoted(Suffix._alleles, reference)+" AS `alt` ON `staging`.`"+Field.alternative+"_md5` = `alt`.`sequence_md5` "
  				);
  		updateWithRetry(Schema.HIGHLANDER, con,
  				"INSERT IGNORE INTO "+Table.quoted(Suffix._variant_genes, reference)+" "
  						+ "(`"+Field.variant_id+"`, `"+Field.gene_id+"`) "
  						+ "SELECT DISTINCT `var`.`"+Field.variant_id+"`, `genes`.`"+Field.gene_id+"` "
  						+ "FROM `"+stagingTable+"` as `staging` "
  						+ "JOIN "+Table.quoted(Suffix._chromosomes, reference)+" AS `chrom` ON `staging`.`"+Field.chr+"` = `chrom`.`"+Field.chr+"` "
  						+ "JOIN "+Table.quoted(Suffix._alleles, reference)+" AS `ref` ON `staging`.`"+Field.reference+"_md5` = `ref`.`sequence_md5` "
  						+ "JOIN "+Table.quoted(Suffix._alleles, reference)+" AS `alt` ON `staging`.`"+Field.alternative+"_md5` = `alt`.`sequence_md5` "
  						+ "JOIN "+Table.quoted(Suffix._variants, reference)+" AS `var` "
  						+ "ON `chrom`.`"+Field.chr_id+"` = `var`.`"+Field.chr_id+"` "
  						+ "AND `staging`.`"+Field.pos+"` = `var`.`"+Field.pos+"` "
  						+ "AND `staging`.`"+Field.length+"` = `var`.`"+Field.length+"` "
  						+ "AND `ref`.`"+Field.allele_id+"` = `var`.`"+Field.ref_allele_id+"` "
  						+ "AND `alt`.`"+Field.allele_id+"` = `var`.`"+Field.alt_allele_id+"` "
  						+ "JOIN "+Table.quoted(Suffix._genes, reference)+" AS `genes` USING(`"+Field.gene_symbol+"`) "
  				);
  		if (analysis != null) {
  			updateWithRetry(Schema.HIGHLANDER, con,
  					"INSERT IGNORE INTO "+Table.quoted(Suffix._variant_samples, reference)+" "
  							+ "(`"+Field.variant_id+"`, `"+Field.project_id+"`) "
  							+ "SELECT `var`.`"+Field.variant_id+"`, `staging`.`"+Field.project_id+"` "
  							+ "FROM `"+stagingTable+"` as `staging` "
  							+ "JOIN "+Table.quoted(Suffix._chromosomes, reference)+" AS `chrom` ON `staging`.`"+Field.chr+"` = `chrom`.`"+Field.chr+"` "
  							+ "JOIN "+Table.quoted(Suffix._alleles, reference)+" AS `ref` ON `staging`.`"+Field.reference+"_md5` = `ref`.`sequence_md5` "
  							+ "JOIN "+Table.quoted(Suffix._alleles, reference)+" AS `alt` ON `staging`.`"+Field.alternative+"_md5` = `alt`.`sequence_md5` "
  							+ "JOIN "+Table.quoted(Suffix._variants, reference)+" AS `var` "
  							+ "ON `staging`.`"+Field.pos+"` = `var`.`"+Field.pos+"` "
  							+ "AND `chrom`.`"+Field.chr_id+"` = `var`.`"+Field.chr_id+"` "
  							+ "AND `staging`.`"+Field.length+"` = `var`.`"+Field.length+"` "
  							+ "AND `ref`.`"+Field.allele_id+"` = `var`.`"+Field.ref_allele_id+"` "
  							+ "AND `alt`.`"+Field.allele_id+"` = `var`.`"+Field.alt_allele_id+"` "
  					);
  		}
  		updateWithRetry(Schema.HIGHLANDER, con,
  				"UPDATE `"+stagingTable+"` as `staging` "
  						+ "JOIN "+Table.quoted(Suffix._chromosomes, reference)+" AS `chrom` ON `staging`.`"+Field.chr+"` = `chrom`.`"+Field.chr+"` "
  						+ "JOIN "+Table.quoted(Suffix._alleles, reference)+" AS `ref` ON `staging`.`"+Field.reference+"_md5` = `ref`.`sequence_md5` "
  						+ "JOIN "+Table.quoted(Suffix._alleles, reference)+" AS `alt` ON `staging`.`"+Field.alternative+"_md5` = `alt`.`sequence_md5` "
  						+ "JOIN "+Table.quoted(Suffix._variants, reference)+" AS `var` "
  						+ "ON `staging`.`"+Field.pos+"` = `var`.`"+Field.pos+"` "
  						+ "AND `chrom`.`"+Field.chr_id+"` = `var`.`"+Field.chr_id+"` "
  						+ "AND `staging`.`"+Field.length+"` = `var`.`"+Field.length+"` "
  						+ "AND `ref`.`"+Field.allele_id+"` = `var`.`"+Field.ref_allele_id+"` "
  						+ "AND `alt`.`"+Field.allele_id+"` = `var`.`"+Field.alt_allele_id+"` "
  						+ "JOIN "+Table.quoted(Suffix._genes, reference)+" AS gene ON `staging`.`"+Field.gene_symbol+"` = `gene`.`"+Field.gene_symbol+"` "
  						+ "JOIN "+Table.quoted(Suffix._variant_genes, reference)+" AS vg ON `vg`.`"+Field.variant_id+"` = `var`.`"+Field.variant_id+"` AND `vg`.`"+Field.gene_id+"` = `gene`.`"+Field.gene_id+"` "
  						+ ((analysis != null) ? "JOIN "+Table.quoted(Suffix._variant_samples, reference)+" AS vs ON `vs`.`"+Field.variant_id+"` = `var`.`"+Field.variant_id+"` AND `vs`.`"+Field.project_id+"` = `staging`.`"+Field.project_id+"` " : "")
  						+ "SET `staging`.`"+Field.variant_id+"` = `var`.`"+Field.variant_id+"`, "
  						+ "`staging`.`"+Field.gene_id+"` = `gene`.`"+Field.gene_id+"`, "
  						+ ((analysis != null) ? "`staging`.`"+Field.variant_project_id+"` = `vs`.`"+Field.variant_project_id+"`, " : "")
  						+ "`staging`.`"+Field.variant_gene_id+"` = `vg`.`"+Field.variant_gene_id+"` "
  					);
    } finally {
        releaseNamedLock(con, lockName);
    }
		if (analysis != null) {
			for (Suffix suffix : Suffix.getSampleImportationAnnotations().toList()){ 
				updateWithRetry(Schema.HIGHLANDER, con,
						((overwriteStatic) ? "REPLACE" : "INSERT IGNORE") +" INTO "+Table.quoted(suffix, analysis)+" "
								+ "("+AnnotatedVariant.getInsertionColumnsString(analysis, suffix)+") "
								+ "SELECT "+AnnotatedVariant.getInsertionColumnsString(analysis, suffix)+" "
								+ "FROM `"+stagingTable+"`"
							);
			}
		}else {
			for (Suffix suffix : Suffix.getAnnotations(category).toList()){ 
				updateWithRetry(Schema.HIGHLANDER, con,
						((overwriteStatic) ? "REPLACE" : "INSERT IGNORE") +" INTO "+Table.quoted(suffix, reference)+" "
								+ "("+AnnotatedVariant.getInsertionColumnsString(category, suffix)+") "
								+ "SELECT "+AnnotatedVariant.getInsertionColumnsString(category, suffix)+" "
								+ "FROM `"+stagingTable+"`"
							);
			}
		}
	}

	/**
	 * Build a WHERE clause matching a set of (variant_id, gene_id, project_id) triples.
	 * Groups by (gene_id, project_id) to shrink the clause when variants share the same gene/project,
	 * and falls back to the MySQL row-constructor IN syntax for the remaining ones.
	 * The result is never empty if ids is not empty.
	 */
	public static String makeVariantIdsWhereClause(AnalysisFull analysis, boolean includeTableWithJoinON, Set<VariantIds> ids) {
		if (ids.isEmpty()) {
			return Field.variant_id.getQueryWhereName(analysis, includeTableWithJoinON) + " IS NULL";
		}
		String variantField = Field.variant_id.getQueryWhereName(analysis, includeTableWithJoinON);
		String geneField = Field.gene_id.getQueryWhereName(analysis, includeTableWithJoinON);
		String projectField = Field.project_id.getQueryWhereName(analysis, includeTableWithJoinON);

		// Group variant_id's sharing the same (gene_id, project_id): this is the main lever,
		// as a saved/filtered list of variants very often has few distinct (gene_id, project_id) combinations.
		Map<List<Integer>, Set<Long>> byGeneProject = new HashMap<>();
		for (VariantIds id : ids) {
			byGeneProject.computeIfAbsent(List.of(id.gene_id(), id.project_id()), k -> new HashSet<>()).add(id.variant_id());
		}

		StringBuilder sb = new StringBuilder();
		for (Map.Entry<List<Integer>, Set<Long>> e : byGeneProject.entrySet()) {
			sb.append("(").append(geneField).append(" = ").append(e.getKey().get(0));
			sb.append(" AND ").append(projectField).append(" = ").append(e.getKey().get(1));
			sb.append(" AND ").append(variantField).append(" IN (").append(makeSqlFieldList(new ArrayList<>(e.getValue()))).append(")) OR ");
		}
		sb.setLength(sb.length() - 4); // remove trailing " OR "
		return sb.toString();
	}

}