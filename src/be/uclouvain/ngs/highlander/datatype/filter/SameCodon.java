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
import java.util.LinkedHashSet;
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
import be.uclouvain.ngs.highlander.datatype.Variant.VariantType;

public class SameCodon extends MagicFilter {

	private Set<String> samples;

	private int nVariants = -1;

	public SameCodon(FilteringPanel filteringPanel, Set<String> samples, ComboFilter preFiltering){
		this.filteringPanel = filteringPanel;
		this.samples = samples;
		this.preFiltering = preFiltering;
		displayCriterionPanel();
	}

	public SameCodon(){
		samples = null;
	}

	@Override
	public FilterType getFilterType(){
		return FilterType.SAME_CODON;
	}

	@Override
	public Set<String> getIncludedSamples(){
		return samples;
	}

	@Override
	public Set<String> getExcludedSamples(){
		return new TreeSet<String>();
	}

	@Override
	public String toString(){
		StringBuilder sb = new StringBuilder();
		sb.append(getFilterType().getName() + ": ");
		for (String sample : samples){
			sb.append(sample + ", ");
		}
		if (!samples.isEmpty()) sb.delete(sb.length()-2, sb.length());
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
		sb.append("<br>Sample set: ");
		for (String sample : samples){
			sb.append(sample + ", ");
		}
		if (!samples.isEmpty()) sb.delete(sb.length()-2, sb.length());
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
		for (String sample : samples){
			sb.append(sample);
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
		sb.append(getFilterType().getName() + ": ");
		for (String sample : filter.split("#")){
			sb.append(sample + ", ");
		}
		if (filter.split("#").length > 0) sb.delete(sb.length()-2, sb.length());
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
		Set<String> set = new LinkedHashSet<String>();
		for (String sample : filter.split("#")){
			set.add(sample);
		}		
		ComboFilter loadPreFiltering = null;
		if (!prefilter.equals("NO_PREFILTERING")){
			loadPreFiltering = (ComboFilter)new ComboFilter().loadCriterion(filteringPanel, prefilter);
		}
		return new SameCodon(filteringPanel, set, loadPreFiltering);
	}

	@Override
	public boolean checkFieldCompatibility(Analysis analysis){
		if (!Field.protein_pos.hasAnalysis(analysis)) return false;
		if (!Field.variant_type.hasAnalysis(analysis)) return false;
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
		SameCodon edited = (SameCodon)cmf.getCriterion();
		if(edited != null){			
			samples = edited.getIncludedSamples();		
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
		if (samples.isEmpty()) {
			nVariants = 0;
			return new HashSet<VariantIds>();
		}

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
		Map<Integer, Map<Integer, Map<String, Map<Integer,VariantIds>>>> map = new HashMap<>();
		Map<Integer, Map<Integer, Map<String, Map<Integer,String>>>> proteinPos = new HashMap<>();

		StringBuilder query = new StringBuilder();
		query.append(
				Table.selectFrom(Stream.of(Field.variant_gene_project_id, Field.variant_gene_id, Field.variant_project_id, Field.variant_id, Field.gene_id, Field.project_id, Field.chr, Field.pos, Field.protein_pos), Stream.of(Field.variant_type, Field.sample), analysis)
						+ "WHERE " + Field.sample.getQueryWhereName(analysis, false) + " IN ("+HighlanderDatabase.makeSqlList(samples, String.class)+") "
						+ "AND " + Field.protein_pos.getQueryWhereName(analysis, false) + " > 0 "
						+ "AND " + Field.variant_type.getQueryWhereName(analysis, false) + " = '"+VariantType.SNV+"'"
						);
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
				int project_id = res.getInt(Field.project_id.getName());
				int gene_id = res.getInt(Field.gene_id.getName());
				String chr = res.getString(Field.chr.getName());
				int pos = res.getInt(Field.pos.getName());
				String protPos = res.getString(Field.protein_pos.getName());
				VariantIds variantIds = new VariantIds(
						res.getLong(Field.variant_gene_project_id.getName(), -1),
						res.getLong(Field.variant_gene_id.getName()),
						res.getLong(Field.variant_project_id.getName()),
						res.getLong(Field.variant_id.getName()),
						res.getInt(Field.gene_id.getName()),
						res.getInt(Field.project_id.getName())
				);
				if (!map.containsKey(project_id)){
					map.put(project_id, new HashMap<Integer,Map<String, Map<Integer,VariantIds>>>());
				}
				if (!map.get(project_id).containsKey(gene_id)){
					map.get(project_id).put(gene_id, new HashMap<String, Map<Integer,VariantIds>>());
				}
				if (!map.get(project_id).get(gene_id).containsKey(chr)){
					map.get(project_id).get(gene_id).put(chr, new HashMap<Integer,VariantIds>());
				}
				map.get(project_id).get(gene_id).get(chr).put(pos, variantIds);

				if (!proteinPos.containsKey(project_id)){
					proteinPos.put(project_id, new HashMap<Integer,Map<String, Map<Integer,String>>>());
				}
				if (!proteinPos.get(project_id).containsKey(gene_id)){
					proteinPos.get(project_id).put(gene_id, new HashMap<String, Map<Integer,String>>());
				}				
				if (!proteinPos.get(project_id).get(gene_id).containsKey(chr)){
					proteinPos.get(project_id).get(gene_id).put(chr, new HashMap<Integer,String>());
				}
				proteinPos.get(project_id).get(gene_id).get(chr).put(pos, protPos);				
			}
		}
		Tools.print("Query results retreived");

		Highlander.waitingPanel.setProgressString("Magic filter '" + getFilterType().getName() +"' [4/4]", false);
		Highlander.waitingPanel.setProgressMaximum(map.size()*24);
		progress = 0;
		Set<VariantIds> ids = new HashSet<>();
		for (Integer project_id : map.keySet()){
			for (Integer gene_id : map.get(project_id).keySet()){
				for (String chr : map.get(project_id).get(gene_id).keySet()){
					Map<Integer,VariantIds> chrMap = map.get(project_id).get(gene_id).get(chr);
					Highlander.waitingPanel.setProgressValue(progress++);
					for (int pos : chrMap.keySet()){
						if (chrMap.containsKey(pos+1) && (proteinPos.get(project_id).get(gene_id).get(chr).get(pos).equals(proteinPos.get(project_id).get(gene_id).get(chr).get(pos+1)))){
							ids.add(chrMap.get(pos));
							ids.add(chrMap.get(pos+1));						
						}
						if (chrMap.containsKey(pos+2) && (proteinPos.get(project_id).get(gene_id).get(chr).get(pos).equals(proteinPos.get(project_id).get(gene_id).get(chr).get(pos+2)))){
							ids.add(chrMap.get(pos));
							ids.add(chrMap.get(pos+2));
						}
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
