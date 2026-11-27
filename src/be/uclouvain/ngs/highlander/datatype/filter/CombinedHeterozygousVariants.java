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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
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

public class CombinedHeterozygousVariants extends MagicFilter {

	private String child;
	private String father;
	private String mother;

	private int nVariants = -1;

	public CombinedHeterozygousVariants(FilteringPanel filteringPanel, String child, String father, String mother, ComboFilter preFiltering){
		this.filteringPanel = filteringPanel;
		this.child = child;
		this.father = father;
		this.mother = mother;
		this.preFiltering = preFiltering;

		displayCriterionPanel();
	}

	public CombinedHeterozygousVariants(){
		child = null;
		father = null;
		mother = null;
	}

	@Override
	public FilterType getFilterType(){
		return FilterType.COMBINED_HETEROZYGOUS_VARIANTS;
	}

	@Override
	public Set<String> getIncludedSamples(){
		Set<String> set = new HashSet<String>();
		set.add(child);
		set.add(father);
		set.add(mother);
		return set;
	}

	@Override
	public Set<String> getExcludedSamples(){
		return new TreeSet<String>();
	}

	public String getChild(){
		return child;
	}

	public String getFather(){
		return father;
	}

	public String getMother(){
		return mother;
	}

	@Override
	public String toString(){
		StringBuilder sb = new StringBuilder();
		sb.append(getFilterType().getName() + ": ");
		sb.append("child = " + child + ", father = " + father + ", mother = " + mother);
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
		sb.append("<br>Child = "+child);
		sb.append("<br>Father = "+father);
		sb.append("<br>Mother = "+mother);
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
		if (preFiltering != null){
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
		return problems;
	}

	@Override
	public String getSaveString(){
		StringBuilder sb = new StringBuilder();
		sb.append(child);
		sb.append("#");
		sb.append(father);
		sb.append("#");
		sb.append(mother);
		sb.append("#");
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
		sb.append(getFilterType().getName() + ": ");
		int beginIndex = 0;
		int endIndex = saveString.indexOf("#");
		sb.append("child = " + saveString.substring(beginIndex, endIndex));
		beginIndex = endIndex+1;
		endIndex = saveString.indexOf("#", beginIndex);
		sb.append(", father = " + saveString.substring(beginIndex, endIndex));
		beginIndex = endIndex+1;
		endIndex = saveString.indexOf("#", beginIndex);
		sb.append(", mother = " + saveString.substring(beginIndex, endIndex));
		String prefilter = saveString.substring(endIndex+1);
		if (!prefilter.equals("NO_PREFILTERING")){			
			sb.append(", with prefiltering: ");
			sb.append((new ComboFilter()).parseSaveString(prefilter));
		}
		return sb.toString();
	}

	@Override
	public Filter loadCriterion(FilteringPanel filteringPanel, String saveString) throws Exception {
		int beginIndex = 0;
		int endIndex = saveString.indexOf("#");
		String loadChild = saveString.substring(beginIndex, endIndex);
		beginIndex = endIndex+1;
		endIndex = saveString.indexOf("#", beginIndex);
		String loadFather = saveString.substring(beginIndex, endIndex);
		beginIndex = endIndex+1;
		endIndex = saveString.indexOf("#", beginIndex);
		String loadMother = saveString.substring(beginIndex, endIndex);
		String prefilter = saveString.substring(endIndex+1);
		ComboFilter loadPreFiltering = null;
		if (!prefilter.equals("NO_PREFILTERING")){
			loadPreFiltering = (ComboFilter)new ComboFilter().loadCriterion(filteringPanel, prefilter);
		}
		return new CombinedHeterozygousVariants(filteringPanel, loadChild, loadFather, loadMother, loadPreFiltering);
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
		CombinedHeterozygousVariants edited = (CombinedHeterozygousVariants)cmf.getCriterion();
		if(edited != null){			
			child = edited.getChild();		
			father = edited.getFather();		
			mother = edited.getMother();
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

		Highlander.waitingPanel.setProgressString("Magic filter '" + getFilterType().getName() +"' [1/4]", true);
		Set<VariantIds> idsPreFilter = preFiltering.getResultIds(getAllSamples());
		if (preFiltering != null){
			if (idsPreFilter.isEmpty()){
				Highlander.waitingPanel.setProgressDone();
				Highlander.waitingPanel.stop();
				nVariants = 0;
				return new HashSet<VariantIds>();
			}
		}

		Highlander.waitingPanel.setProgressString("Magic filter '" + getFilterType().getName() +"' [2/4]", true);
		Map<Integer, Map<String, Map<Long, VariantIds>>> map = new HashMap<Integer, Map<String,Map<Long,VariantIds>>>();
		StringBuilder query = new StringBuilder();
		query.append(
				Table.selectFrom(Stream.of(Field.variant_gene_project_id, Field.variant_gene_id, Field.variant_project_id, Field.variant_id, Field.gene_id, Field.project_id, Field.sample), analysis)
				+ "WHERE " + Field.sample.getQueryWhereName(analysis, false) + " IN ('"+child+"','"+father+"','"+mother+"')");
		if (preFiltering != null){
			query.append(" AND "+ HighlanderDatabase.makeVariantIdsWhereClause(analysis, false, idsPreFilter));
		}
			
		Tools.print("Submitting query to the database ("+getFilterType().getName()+" filter): ");
		System.out.println(query.toString());
		int progress = 0;
		try (Results res = Highlander.getDB().select(Schema.HIGHLANDER, query.toString(), true)) {
			int count = res.getResultSetSize();
			Highlander.waitingPanel.setProgressString("Magic filter '" + getFilterType().getName() +"' [3/4]", (count == -1));
			if (count != -1) Highlander.waitingPanel.setProgressMaximum(count);
			while (res.next()){
				Highlander.waitingPanel.setProgressValue(progress++);
				int gene_id = res.getInt(Field.gene_id.getName());
				String sample = res.getString(Field.sample.getName()).toUpperCase();
				long variant_id = res.getLong(Field.variant_id.getName());
				if (!map.containsKey(gene_id)){
					map.put(gene_id, new HashMap<String, Map<Long,VariantIds>>());
				}
				Map<String, Map<Long,VariantIds>> geneMap = map.get(gene_id);
				if (!geneMap.containsKey(sample)){
					geneMap.put(sample, new HashMap<Long, VariantIds>());
				}
				geneMap.get(sample).put(variant_id, new VariantIds(
						res.getLong(Field.variant_gene_project_id.getName(), -1),
						res.getLong(Field.variant_gene_id.getName()),
						res.getLong(Field.variant_project_id.getName()),
						variant_id,
						res.getInt(Field.gene_id.getName()),
						res.getInt(Field.project_id.getName())
				));
			}
		}
		Tools.print("Query results retreived");
		
		Highlander.waitingPanel.setProgressString("Magic filter '" + getFilterType().getName() +"' [4/4]", false);
		Highlander.waitingPanel.setProgressMaximum(map.size());
		progress = 0;
		Set<VariantIds> ids = new HashSet<>();
		for (Map<String, Map<Long,VariantIds>> geneMap : map.values()){
			Highlander.waitingPanel.setProgressValue(progress++);
			if (geneMap.size() == 3){
				Map<Long, VariantIds> childMap = geneMap.get(child.toUpperCase());
				Map<Long, VariantIds> fatherMap = geneMap.get(father.toUpperCase());
				Map<Long, VariantIds> motherMap = geneMap.get(mother.toUpperCase());
				//Intersection of father/mother with the child (remove variants not found in the child)
				Set<Long> fatherIntersectChild = new HashSet<Long>(fatherMap.keySet());
				fatherIntersectChild.retainAll(childMap.keySet());
				fatherMap.keySet().retainAll(childMap.keySet());
				Set<Long> motherIntersectChild = new HashSet<Long>(motherMap.keySet());
				motherIntersectChild.retainAll(childMap.keySet());
				motherMap.keySet().retainAll(childMap.keySet());
				//Complement of father/mother intersections (remove variants found in the other parent)
				fatherMap.keySet().removeAll(motherIntersectChild);
				motherMap.keySet().removeAll(fatherIntersectChild);
				if (fatherMap.size() > 0 && motherMap.size() > 0){
					for (Long key : fatherMap.keySet()){
						ids.add(fatherMap.get(key));
						ids.add(childMap.get(key));
					}
					for (Long key : motherMap.keySet()){
						ids.add(motherMap.get(key));
						ids.add(childMap.get(key));
					}
				}
			}
		}

		Highlander.waitingPanel.setProgressDone();
		Highlander.waitingPanel.stop();
		nVariants = ids.size();
		return ids;
	}
}
