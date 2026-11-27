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

package be.uclouvain.ngs.highlander.UI.details;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.stream.Stream;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextArea;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.Resources;
import be.uclouvain.ngs.highlander.Resources.Img;
import be.uclouvain.ngs.highlander.Resources.Palette;
import be.uclouvain.ngs.highlander.Tools;
import be.uclouvain.ngs.highlander.UI.table.VariantsTable;
import be.uclouvain.ngs.highlander.database.Field;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase.Schema;
import be.uclouvain.ngs.highlander.database.Results;
import be.uclouvain.ngs.highlander.database.Table;
import be.uclouvain.ngs.highlander.database.Table.Suffix;
import be.uclouvain.ngs.highlander.database.VariantResults.VariantIds;
import be.uclouvain.ngs.highlander.datatype.AnalysisFull;

/**
 * Public user annotations, visible and modifiable by any user
 * 
 * @author Raphaël Helaers
 *
 */
public class DetailsBoxPublicAnnotations extends DetailsBox {

	private final long variantGeneId;
	private final int geneId;
	private final int projectId;

	private VariantsTable table;
	private DetailsPanel mainPanel;
	private boolean detailsLoaded = false;

	private JTextArea commentVariantTextArea = new JTextArea();
	private JTextArea commentGeneTextArea = new JTextArea();
	private JTextArea commentSampleTextArea = new JTextArea();
	
	private DateFormat df = new SimpleDateFormat("yyyy-MM-dd");

	public DetailsBoxPublicAnnotations(VariantIds variantIds, DetailsPanel mainPanel, VariantsTable table){
		this.variantIds = variantIds;
		variantGeneId = variantIds.variant_gene_id();
		geneId = variantIds.gene_id();
		projectId = variantIds.project_id();
		this.mainPanel = mainPanel;
		this.table = table;
		boolean visible = mainPanel.isBoxVisible(getTitle());						
		initCommonUI(visible);
	}

	@Override
	public DetailsPanel getDetailsPanel(){
		return mainPanel;
	}

	@Override
	public String getTitle(){
		return "Public annotations";
	}

	@Override
	public Palette getColor() {
		return Field.variant_comments_public.getCategory().getColor();
	}

	@Override
	protected boolean isDetailsLoaded(){
		return detailsLoaded;
	}

	@Override
	protected void loadDetails(){
		try{
			AnalysisFull analysis = Highlander.getCurrentAnalysis();
			String val_public_comments_variant = null;
			String val_public_comments_gene = null;
			String val_public_comments_sample = null;
			try (Results res = DB.select(Schema.HIGHLANDER, 
					Table.selectFrom(Stream.of(Field.variant_comments_public), analysis)
					+ "WHERE "+Field.variant_gene_id.getQueryWhereName(analysis, true)+" = " + variantGeneId)){
				if (res.next()){
					val_public_comments_variant = res.getString(Field.variant_comments_public.getName());
				}
			}
			try (Results res = DB.select(Schema.HIGHLANDER, 
					Table.selectFrom(Stream.of(Field.gene_comments_public), analysis)
					+ "WHERE "+Field.gene_id.getQueryWhereName(analysis, true)+" = " + geneId)){
				if (res.next()){
					val_public_comments_gene = res.getString(Field.gene_comments_public.getName());
				}
			}
			try (Results res = DB.select(Schema.HIGHLANDER, 
					Table.selectFrom(Stream.of(Field.sample_comments_public), analysis)
					+ "WHERE "+Field.project_id.getQueryWhereName(analysis, true)+" = " + projectId)){
				if (res.next()){
					val_public_comments_sample = res.getString(Field.sample_comments_public.getName());
				}
			}

			JPanel panel = new JPanel(new GridBagLayout());
			int y=0;
			
			commentVariantTextArea.setToolTipText(Field.variant_comments_public.getHtmlTooltip());
			commentVariantTextArea.setLineWrap(true);
			commentVariantTextArea.setWrapStyleWord(true);
			commentVariantTextArea.setRows(3);
			commentVariantTextArea.setText(val_public_comments_variant);
			
			JButton submitCommentsButton = new JButton(Img.ButtonApply.getScaledIcon(20));
			submitCommentsButton.setToolTipText("Update public comment on variant in the database");
			submitCommentsButton.setPreferredSize(new Dimension(28,28));
			submitCommentsButton.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						String txt = commentVariantTextArea.getText();
						int i = txt.indexOf("\nLast modified by "); 
						if (i >= 0){
							String newTxt = txt.substring(0, i);
							int j = txt.indexOf(".", i);
							if (j >= 0 && j+1 < txt.length()){
								newTxt += txt.substring(j+1);
							}
							txt = newTxt;
						}
						txt += "\nLast modified by " + Highlander.getLoggedUser().getUsername() + " on "+df.format(System.currentTimeMillis())+".";
						Highlander.getDB().insert(Schema.HIGHLANDER, 
								"INSERT IGNORE INTO " + Table.quoted(Suffix._user_annotations_variants, analysis)
								+ "(`"+Field.variant_gene_id+"`, `"+Field.username+"`, `variant_comments`) " +
								"VALUES ('"+variantGeneId+"', 'PUBLIC', '"+ Highlander.getDB().format(Schema.HIGHLANDER, txt) + "')");
						Highlander.getDB().update(Schema.HIGHLANDER, 
								"UPDATE " + Table.fromUserAnnotationsVariantsPublic(analysis)
								+ "SET "+Field.variant_comments_public.getQueryWhereName(analysis, false)+" = '"+ Highlander.getDB().format(Schema.HIGHLANDER, txt) + "' "
								+ "WHERE `"+Field.variant_gene_id+"` = " + variantGeneId + " AND `"+Field.username+"` = 'PUBLIC'");	
						table.updateAnnotation(VariantIds::variant_gene_id, variantGeneId, Field.variant_comments_public, txt);
						commentVariantTextArea.setText(txt);
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPublicAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			JPanel commentsPanel = new JPanel(new BorderLayout(0,0));
			commentsPanel.setBackground(Resources.getColor(getColor(), 200, false));
			commentsPanel.setToolTipText(Field.variant_comments_public.getHtmlTooltip());
			commentsPanel.setBorder(BorderFactory.createTitledBorder(Field.variant_comments_public.getName()));
			commentsPanel.add(commentVariantTextArea, BorderLayout.CENTER);
			commentsPanel.add(submitCommentsButton, BorderLayout.WEST);
			panel.add(commentsPanel, new GridBagConstraints(0, y++, 3, 1, 1.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 5, 3, 5), 0, 0));

			if (geneId > 0){	
				commentGeneTextArea.setToolTipText(Field.gene_comments_public.getHtmlTooltip());
				commentGeneTextArea.setLineWrap(true);
				commentGeneTextArea.setWrapStyleWord(true);
				commentGeneTextArea.setRows(3);
				commentGeneTextArea.setText(val_public_comments_gene);
				
				JButton submitGeneCommentsButton = new JButton(Img.ButtonApply.getScaledIcon(20));
				submitGeneCommentsButton.setToolTipText("Update public comment on gene in the database");
				submitGeneCommentsButton.setPreferredSize(new Dimension(28,28));
				submitGeneCommentsButton.addActionListener(new ActionListener() {
					@Override
					public void actionPerformed(ActionEvent e) {
						try{
							String txt = commentGeneTextArea.getText();
							int i = txt.indexOf("\nLast modified by "); 
							if (i >= 0){
								String newTxt = txt.substring(0, i);
								int j = txt.indexOf(".", i);
								if (j >= 0 && j+1 < txt.length()){
									newTxt += txt.substring(j+1);
								}
								txt = newTxt;
							}
							txt += "\nLast modified by " + Highlander.getLoggedUser().getUsername() + " on "+df.format(System.currentTimeMillis())+".";
							Highlander.getDB().insert(Schema.HIGHLANDER, 
									"INSERT IGNORE INTO " + Table.quoted(Suffix._user_annotations_genes, analysis)
									+ "(`"+Field.gene_id+"`, `"+Field.username+"`, `gene_comments`) " +
									"VALUES ('"+geneId+"', 'PUBLIC', '"+ Highlander.getDB().format(Schema.HIGHLANDER, txt) + "')");
							Highlander.getDB().update(Schema.HIGHLANDER, 
									"UPDATE " + Table.fromUserAnnotationsGenesPublic(analysis)
									+ "SET "+Field.gene_comments_public.getQueryWhereName(analysis, false)+" = '"+ Highlander.getDB().format(Schema.HIGHLANDER, txt) + "' "
									+ "WHERE `"+Field.gene_id+"` = " + geneId + " AND `"+Field.username+"` = 'PUBLIC'");		
							table.updateAnnotation(VariantIds::gene_id, geneId, Field.gene_comments_public, txt);
							commentGeneTextArea.setText(txt);
						}catch(Exception ex){
							Tools.exception(ex);
							JOptionPane.showMessageDialog(DetailsBoxPublicAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
									JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
						}
					}
				});
				JPanel geneCommentsPanel = new JPanel(new BorderLayout(0,0));
				geneCommentsPanel.setBackground(Resources.getColor(getColor(), 200, false));
				geneCommentsPanel.setToolTipText(Field.gene_comments_public.getHtmlTooltip());
				geneCommentsPanel.setBorder(BorderFactory.createTitledBorder(Field.gene_comments_public.getName()));
				geneCommentsPanel.add(commentGeneTextArea, BorderLayout.CENTER);
				geneCommentsPanel.add(submitGeneCommentsButton, BorderLayout.WEST);
				panel.add(geneCommentsPanel, new GridBagConstraints(0, y++, 3, 1, 1.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 5, 3, 5), 0, 0));
			}
			
			commentSampleTextArea.setToolTipText(Field.sample_comments_public.getHtmlTooltip());
			commentSampleTextArea.setLineWrap(true);
			commentSampleTextArea.setWrapStyleWord(true);
			commentSampleTextArea.setRows(3);
			commentSampleTextArea.setText(val_public_comments_sample);
			
			JButton submitSampleCommentsButton = new JButton(Img.ButtonApply.getScaledIcon(20));
			submitSampleCommentsButton.setToolTipText("Update public comment on sample in the database");
			submitSampleCommentsButton.setPreferredSize(new Dimension(28,28));
			submitSampleCommentsButton.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						String txt = commentSampleTextArea.getText();
						int i = txt.indexOf("\nLast modified by "); 
						if (i >= 0){
							String newTxt = txt.substring(0, i);
							int j = txt.indexOf(".", i);
							if (j >= 0 && j+1 < txt.length()){
								newTxt += txt.substring(j+1);
							}
							txt = newTxt;
						}
						txt += "\nLast modified by " + Highlander.getLoggedUser().getUsername() + " on "+df.format(System.currentTimeMillis())+".";
						Highlander.getDB().insert(Schema.HIGHLANDER, 
								"INSERT IGNORE INTO " + Table.quoted(Suffix.user_annotations_samples)
								+ "(`"+Field.project_id+"`, `"+Field.username+"`, `sample_comments`) " +
								"VALUES ("+projectId+", 'PUBLIC', '"+ Highlander.getDB().format(Schema.HIGHLANDER, txt) + "')");
						Highlander.getDB().update(Schema.HIGHLANDER, 
								"UPDATE " + Table.fromUserAnnotationsSamplesPublic()
								+ "SET "+Field.sample_comments_public.getQueryWhereName(analysis, false)+" = '"+ Highlander.getDB().format(Schema.HIGHLANDER, txt) + "' "
								+ "WHERE `"+Field.project_id+"` = " + projectId + " AND `"+Field.username+"` = 'PUBLIC'");		
						table.updateAnnotation(VariantIds::project_id, projectId, Field.sample_comments_public, txt);
						commentSampleTextArea.setText(txt);
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPublicAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			JPanel sampleCommentsPanel = new JPanel(new BorderLayout(0,0));
			sampleCommentsPanel.setToolTipText(Field.sample_comments_public.getHtmlTooltip());
			sampleCommentsPanel.setBorder(BorderFactory.createTitledBorder(Field.sample_comments_public.getName()));
			sampleCommentsPanel.add(commentSampleTextArea, BorderLayout.CENTER);
			sampleCommentsPanel.add(submitSampleCommentsButton, BorderLayout.WEST);
			sampleCommentsPanel.setBackground(Resources.getColor(getColor(), 200, false));
			panel.add(sampleCommentsPanel, new GridBagConstraints(0, y++, 3, 1, 1.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 5, 3, 5), 0, 0));

			panel.setBackground(Resources.getColor(getColor(), 200, false));
			
			detailsPanel.removeAll();
			detailsPanel.add(panel, BorderLayout.CENTER);
		}catch (Exception ex){
			Tools.exception(ex);
			detailsPanel.removeAll();
			detailsPanel.add(Tools.getMessage("Cannot create panel", ex), BorderLayout.CENTER);
		}
		detailsPanel.revalidate();
		detailsLoaded = true;
	}

}
