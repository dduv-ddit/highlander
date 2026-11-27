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

package be.uclouvain.ngs.highlander.datatype.filter;


import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.stream.Stream;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.Tools;
import be.uclouvain.ngs.highlander.UI.dialog.CreateMagicFilter;
import be.uclouvain.ngs.highlander.UI.toolbar.FilteringPanel;
import be.uclouvain.ngs.highlander.database.Field;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase.Schema;
import be.uclouvain.ngs.highlander.database.Results;
import be.uclouvain.ngs.highlander.database.Table;
import be.uclouvain.ngs.highlander.database.VariantResults.VariantIds;
import be.uclouvain.ngs.highlander.datatype.Analysis;
import be.uclouvain.ngs.highlander.datatype.AnalysisFull;

public class SampleSpecificVariants extends MagicFilter {

	private Map<List<String>, List<String>> samples;
	private Map<List<String>, LogicalOperator> toKeepOperator;
	private int nVariants = -1;

	public SampleSpecificVariants(FilteringPanel filteringPanel, Map<List<String>, List<String>> samples, Map<List<String>, LogicalOperator> toKeepOperator, ComboFilter preFiltering){
		this.filteringPanel = filteringPanel;
		this.samples = samples;
		this.toKeepOperator = toKeepOperator;
		this.preFiltering = preFiltering;
		displayCriterionPanel();
	}

	public SampleSpecificVariants(){
		samples = null;
	}

	@Override
	public FilterType getFilterType(){
		return FilterType.SAMPLE_SPECIFIC_VARIANTS;
	}

	public Map<List<String>, List<String>> getFilterSamples(){
		return samples;
	}

	public Map<List<String>, LogicalOperator> getToKeepOperator(){
		return toKeepOperator;
	}

	@Override
	public Set<String> getIncludedSamples(){
		Set<String> set = new HashSet<String>();
		for (List<String> toKeep : samples.keySet()){
			set.addAll(toKeep);
		}
		return set;
	}

	@Override
	public Set<String> getExcludedSamples(){
		Set<String> set = new HashSet<String>();
		for (List<String> toExclude : samples.values()){
			set.addAll(toExclude);
		}
		return set;
	}

	@Override
	public String toString(){
		StringBuilder sb = new StringBuilder();
		sb.append(getFilterType().getName() +": ");
		for (Entry<List<String>, List<String>> e : samples.entrySet()){
			sb.append("Exclude "+e.getValue()+" variants from "+((toKeepOperator.get(e.getKey())==LogicalOperator.OR)?"UNION of ":"INTERSECTION of ")+e.getKey() + " OR ");
		}
		if (!samples.isEmpty()) sb.delete(sb.length()-4, sb.length());
		if (preFiltering != null){			
			sb.append(", with prefiltering: " + preFiltering.toString());
		}
		return sb.toString();
	}

	@Override
	public String toHtmlString(){
		StringBuilder sb = new StringBuilder();
		sb.append("<html>");
		sb.append(getFilterType().getDescription().replace("\n", "<br>"));
		for (Entry<List<String>, List<String>> e : samples.entrySet()){
			sb.append("<br> * Exclude "+e.getValue()+" variants from "+((toKeepOperator.get(e.getKey())==LogicalOperator.OR)?"UNION of ":"INTERSECTION of ")+e.getKey());
		}
		if (preFiltering != null){
			sb.append("<br>Prefiltering: ");
			sb.append("<br>");
			sb.append(preFiltering.toHtmlString());
		}
		sb.append("</html>");
		return sb.toString();
	}

	@Override
	public boolean isFilterValid(){
		if (samples.isEmpty()){
			return false;
		}else if (preFiltering != null){
			return preFiltering.isFilterValid();
		}else{
			return true;
		}
	}

	@Override
	public List<String> getValidationProblems(){
		List<String> problems = new ArrayList<String>();
		if (preFiltering != null){
			problems.addAll(preFiltering.getValidationProblems());
		}
		if (samples.isEmpty()){
			problems.add("No sample has been selected for a Magic Filter of type " + getFilterType());
		}
		return problems;
	}

	@Override
	public String getSaveString(){
		StringBuilder sb = new StringBuilder();
		for (Entry<List<String>, List<String>> e : samples.entrySet()){
			for (String s : e.getKey()){
				sb.append(s);
				if (toKeepOperator.get(e.getKey()) == LogicalOperator.AND) sb.append("!");
				else sb.append("&");
			}
			if (sb.length() > 0) sb.delete(sb.length()-1, sb.length());
			sb.append("|");
			for (String s : e.getValue()){
				sb.append(s);
				sb.append("&");
			}
			if (sb.length() > 0) sb.delete(sb.length()-1, sb.length());
			sb.append("#");
		}
		if (sb.length() > 0) sb.delete(sb.length()-1, sb.length());
		sb.append("µ");
		if (preFiltering != null){
			sb.append(preFiltering.getSaveString());
		}else{
			sb.append("NO_PREFILTERING");
		}
		return sb.toString();
	}

	@Override
	public String parseSaveString(String saveString){
		StringBuilder sb = new StringBuilder();
		boolean hasPrefilter = saveString.indexOf('µ') > 0;
		String prefilter = (hasPrefilter) ? saveString.substring(saveString.indexOf('µ')+1) : "NO_PREFILTERING";		
		String filter = (hasPrefilter) ? saveString.substring(0,saveString.indexOf('µ')) : saveString;
		String[] entries = filter.split("#");
		sb.append(getFilterType().getName() +": ");
		for (String entry : entries){
			StringBuilder toKeepSb = new StringBuilder();
			StringBuilder toExcludeSb = new StringBuilder();
			String[] elems = entry.split("\\|");
			if (elems[0].contains("!")){
				for (String elem : elems[0].split("!")){
					toKeepSb.append(elem + " AND ");
				}
				toKeepSb.delete(sb.length()-5, sb.length());
			}else{
				for (String elem : elems[0].split("\\&")){
					toKeepSb.append(elem + " OR ");
				}
				toKeepSb.delete(sb.length()-4, sb.length());
			}
			for (String elem : elems[1].split("\\&")){
				toExcludeSb.append(elem + ", ");
			}
			toExcludeSb.delete(sb.length()-2, sb.length());
			sb.append("Exclude (");
			sb.append(toExcludeSb.toString());
			sb.append(") from (");
			sb.append(toKeepSb.toString());
			sb.append(") OR ");
		}		
		if (entries.length > 0) sb.delete(sb.length()-4, sb.length());
		if (!prefilter.equals("NO_PREFILTERING")){			
			sb.append(", with prefiltering: ");
			sb.append((new ComboFilter()).parseSaveString(prefilter));
		}
		return sb.toString();
	}

	@Override
	public Filter loadCriterion(FilteringPanel filteringPanel, String saveString) throws Exception {
		boolean hasPrefilter = saveString.indexOf('µ') > 0;
		String prefilter = (hasPrefilter) ? saveString.substring(saveString.indexOf('µ')+1) : "NO_PREFILTERING";		
		String filter = (hasPrefilter) ? saveString.substring(0,saveString.indexOf('µ')) : saveString;
		Map<List<String>, List<String>> map = new LinkedHashMap<List<String>, List<String>>();
		Map<List<String>, LogicalOperator> log = new LinkedHashMap<List<String>, LogicalOperator>();
		String[] entries = filter.split("#");
		for (String entry : entries){
			String[] elems = entry.split("\\|");
			List<String> a = new ArrayList<String>();
			if (elems[0].contains("!")){
				for (String elem : elems[0].split("!")){
					a.add(elem);
				}
			}else{
				for (String elem : elems[0].split("\\&")){
					a.add(elem);
				}				
			}
			if (elems[0].contains("!")){
				log.put(a, LogicalOperator.AND);
			}else{
				log.put(a, LogicalOperator.OR);
			}
			List<String> b = new ArrayList<String>();
			for (String elem : elems[1].split("\\&")){
				b.add(elem);
			}
			map.put(a, b);
		}		
		ComboFilter loadPreFiltering = null;
		if (!prefilter.equals("NO_PREFILTERING")){
			loadPreFiltering = (ComboFilter)new ComboFilter().loadCriterion(filteringPanel, prefilter);
		}
		return new SampleSpecificVariants(filteringPanel, map, log, loadPreFiltering);
	}

	@Override
	public boolean checkFieldCompatibility(Analysis analysis){
		if (preFiltering != null && !preFiltering.checkFieldCompatibility(analysis)) return false;
		return true;
	}

	@Override
	public boolean changeAnalysis(Analysis analysis){
		if (preFiltering != null) return preFiltering.changeAnalysis(analysis);
		return (checkFieldCompatibility(analysis));
	}

	@Override
	public void editFilter(){
		CreateMagicFilter cmf = new CreateMagicFilter(filteringPanel, this);
		Tools.centerWindow(cmf, false);
		cmf.setVisible(true);
		SampleSpecificVariants edited = (SampleSpecificVariants)cmf.getCriterion();
		if(edited != null){			
			samples = edited.getFilterSamples();
			toKeepOperator = edited.getToKeepOperator();
			preFiltering = edited.getPreFiltering();		
			label.setToolTipText(toHtmlString());
		}
	}

	@Override
	public int getNumberOfVariants() {
		return nVariants;
	}

	@Override
	public Set<VariantIds> getResultIds(Set<String> autoSamples) throws Exception {
		nVariants = -1;
		Highlander.waitingPanel.start(true);
		AnalysisFull analysis = Highlander.getCurrentAnalysis();

		Highlander.waitingPanel.setProgressString("Magic filter '" + getFilterType().getName() +"' [1/2]", true);
		Set<VariantIds> idsPreFilter = preFiltering.getResultIds(getAllSamples());
		if (preFiltering != null){
			if (idsPreFilter.isEmpty()){
				Highlander.waitingPanel.setProgressDone();
				Highlander.waitingPanel.stop();
				nVariants = 0;
				return new HashSet<VariantIds>();
			}
		}

		Highlander.waitingPanel.setProgressString("Magic filter '" + getFilterType().getName() +"' [2/2]", false);
		Highlander.waitingPanel.setProgressMaximum(samples.size()*4);
		int progress = 0;
		Set<VariantIds> ids = new HashSet<>();
		for (Entry<List<String>, List<String>> entry : samples.entrySet()){
			Highlander.waitingPanel.setProgressValue(progress++);
			/**
			 * Done as one request : join of 2 tables, seems to be reaaaally slow 
			ResultSet res = Highlander.getDB().select(Schema.HIGHLANDER, 
					"SELECT KEEP.id FROM "+analysis+" as EXCL JOIN "+analysis+" as KEEP " +
					"on (EXCL.chr = KEEP.chr AND EXCL.pos = KEEP.pos AND EXCL.reference = KEEP.reference AND EXCL.alternative = KEEP.alternative AND EXCL.variant_type = KEEP.variant_type) " +
					"WHERE EXCL.sample IN ("+HighlanderDatabase.makeSqlList(e.getValue())+") AND KEEP.sample IN ("+HighlanderDatabase.makeSqlList(e.getKey())+")");
			Set<Integer> commons = new HashSet<Integer>();
			while (res.next()){
				commons.add(res.getInt(1));
			}
			}
			 */
			if (!entry.getKey().isEmpty()){
				StringBuilder query = new StringBuilder();
				query.append(
						Table.selectFrom(Stream.of(Field.variant_gene_project_id, Field.variant_gene_id, Field.variant_project_id, Field.variant_id, Field.gene_id, Field.project_id), Stream.of(Field.sample), analysis)
						+ "WHERE " + Field.sample.getQueryWhereName(analysis, false) + " IN ("+HighlanderDatabase.makeSqlList(entry.getKey(), String.class)+")");
				if (preFiltering != null){
					query.append(" AND "+ HighlanderDatabase.makeVariantIdsWhereClause(analysis, false, idsPreFilter));
				}

				Tools.print("Submitting query to the database ("+getFilterType().getName()+" filter - retreiving to keep variants): ");
				System.out.println(query.toString());
				Map<Long,List<VariantIds>> toKeep = new HashMap<Long, List<VariantIds>>();
				try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, query.toString(), true)) {
					while (res.next()){
						long variant_id = res.getLong(Field.variant_id.getName());
						if (!toKeep.containsKey(variant_id)){
							toKeep.put(variant_id, new ArrayList<VariantIds>());
						}				
						toKeep.get(variant_id).add(new VariantIds(
								res.getLong(Field.variant_gene_project_id.getName(), -1),
								res.getLong(Field.variant_gene_id.getName()),
								res.getLong(Field.variant_project_id.getName()),
								res.getLong(Field.variant_id.getName()),
								res.getInt(Field.gene_id.getName()),
								res.getInt(Field.project_id.getName())
						));
					}
				}
				Tools.print("Query results retreived");
				if (toKeepOperator.get(entry.getKey()) == LogicalOperator.AND){
					for(Iterator<Long> it = toKeep.keySet().iterator() ; it.hasNext() ; ){
						if (toKeep.get(it.next()).size() < entry.getKey().size()) it.remove();
					}
				}
				Highlander.waitingPanel.setProgressValue(progress++);

				query = new StringBuilder();
				query.append(
						Table.selectFrom(Stream.of(Field.variant_gene_project_id, Field.variant_gene_id, Field.variant_project_id, Field.variant_id, Field.gene_id, Field.project_id), Stream.of(Field.sample), analysis)
						+ "WHERE " + Field.sample.getQueryWhereName(analysis, false) + " IN ("+HighlanderDatabase.makeSqlList(entry.getValue(), String.class)+")");
				if (preFiltering != null){
					query.append(" AND "+ HighlanderDatabase.makeVariantIdsWhereClause(analysis, false, idsPreFilter));
				}
				
				Tools.print("Submitting query to the database ("+getFilterType().getName()+" filter - retreiving to remove variants): ");
				System.out.println(query.toString());
				Set<Long> toRemove = new HashSet<Long>();
				try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, query.toString(), true)) {
					while (res.next()){
						long variant_id = res.getLong(Field.variant_id.getName());
						toRemove.add(variant_id);
					}
				}
				Tools.print("Query results retreived");
				Highlander.waitingPanel.setProgressValue(progress++);			
				toKeep.keySet().removeAll(toRemove);
				for (List<VariantIds> list : toKeep.values()){
					for (VariantIds variantIds : list){
						ids.add(variantIds);
					}
				}
				Highlander.waitingPanel.setProgressValue(progress++);
			}
		}
		Highlander.waitingPanel.setProgressDone();
		Highlander.waitingPanel.stop();
		nVariants = ids.size();
		return ids;
	}

}
