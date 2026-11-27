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
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;

import be.uclouvain.ngs.highlander.Highlander;
import be.uclouvain.ngs.highlander.Resources;
import be.uclouvain.ngs.highlander.Resources.Img;
import be.uclouvain.ngs.highlander.Resources.Palette;
import be.uclouvain.ngs.highlander.Tools;
import be.uclouvain.ngs.highlander.UI.table.VariantsTable;
import be.uclouvain.ngs.highlander.administration.users.User;
import be.uclouvain.ngs.highlander.database.Field;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase;
import be.uclouvain.ngs.highlander.database.HighlanderDatabase.Schema;
import be.uclouvain.ngs.highlander.database.Results;
import be.uclouvain.ngs.highlander.database.Table;
import be.uclouvain.ngs.highlander.database.Table.Suffix;
import be.uclouvain.ngs.highlander.database.VariantResults.VariantIds;
import be.uclouvain.ngs.highlander.datatype.AnalysisFull;

/**
 * Private user annotations, visible an modifiable only by the user
 * 
 * @author Raphaël Helaers
 *
 */
public class DetailsBoxPrivateAnnotations extends DetailsBox {

	private VariantsTable table;
	private DetailsPanel mainPanel;
	private boolean detailsLoaded = false;

	List<VariantIds> variantIdsList;
	private JButton statusOfInterestVariant = new JButton();
	private JButton statusOfInterestGene = new JButton();
	private JButton statusOfInterestSample = new JButton();
	private JTextArea commentVariantTextArea = new JTextArea();
	private JTextArea commentGeneTextArea = new JTextArea();
	private JTextArea commentSampleTextArea = new JTextArea();

	public DetailsBoxPrivateAnnotations(List<VariantIds> variantIdsList, DetailsPanel mainPanel, VariantsTable table){
		this.variantIdsList = variantIdsList;
		this.variantIds = variantIdsList.get(0);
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
		return "Private annotations";
	}

	@Override
	public Palette getColor() {
		return Field.variant_comments_private.getCategory().getColor();
	}

	@Override
	protected boolean isDetailsLoaded(){
		return detailsLoaded;
	}

	private void set_of_interest_variant(String val){
		if (val != null && (val.equals("1") || val.equalsIgnoreCase("true"))){
			statusOfInterestVariant.setIcon(Img.ButtonApply.getScaledIcon(24));
			statusOfInterestVariant.setToolTipText("You have marked this variant as 'of interest'");
		}else if (val != null && (val.equals("0") || val.equalsIgnoreCase("false"))){
			statusOfInterestVariant.setIcon(Img.Cross.getScaledIcon(24));
			statusOfInterestVariant.setToolTipText("You have marked this variant as 'not interesting'");
		}else{
			statusOfInterestVariant.setIcon(Img.Question.getScaledIcon(24));
			statusOfInterestVariant.setToolTipText("You don't have marked this variant ... yet");
		}
	}

	private void set_of_interest_gene(String val){
		if (val != null && (val.equals("1") || val.equalsIgnoreCase("true"))){
			statusOfInterestGene.setIcon(Img.ButtonApply.getScaledIcon(24));
			statusOfInterestGene.setToolTipText("You have marked this gene as 'of interest'");
		}else if (val != null && (val.equals("0") || val.equalsIgnoreCase("false"))){
			statusOfInterestGene.setIcon(Img.Cross.getScaledIcon(24));
			statusOfInterestGene.setToolTipText("You have marked this gene as 'not interesting'");
		}else{
			statusOfInterestGene.setIcon(Img.Question.getScaledIcon(24));
			statusOfInterestGene.setToolTipText("You don't have marked this gene ... yet");
		}
	}

	private void set_of_interest_sample(String val){
		if (val != null && (val.equals("1") || val.equalsIgnoreCase("true"))){
			statusOfInterestSample.setIcon(Img.ButtonApply.getScaledIcon(24));
			statusOfInterestSample.setToolTipText("You have marked this sample as 'of interest'");
		}else if (val != null && (val.equals("0") || val.equalsIgnoreCase("false"))){
			statusOfInterestSample.setIcon(Img.Cross.getScaledIcon(24));
			statusOfInterestSample.setToolTipText("You have marked this sample as 'not interesting'");
		}else{
			statusOfInterestSample.setIcon(Img.Question.getScaledIcon(24));
			statusOfInterestSample.setToolTipText("You don't have marked this sample ... yet");
		}
	}
	
	private void updateDatabaseVariant(Field field, Object value) throws Exception {
		AnalysisFull analysis = Highlander.getCurrentAnalysis();
		for (VariantIds variantIds : variantIdsList){
			Highlander.getDB().insert(Schema.HIGHLANDER, 
					"INSERT IGNORE INTO " + Table.quoted(Suffix._user_annotations_variants, Highlander.getCurrentAnalysis())
					+ "(`"+Field.variant_gene_id+"`, `username`, `variant_comments`) " +
					"VALUES ('"+variantIds.variant_gene_id()+"', '"+Highlander.getLoggedUser().getUsername()+"', '')");
		}
		String updateValue = "NULL";
		if (value != null) {
			if (field.getFieldClass() == Boolean.class) {
				updateValue = value.toString();
			}else {
				updateValue = "'"+Highlander.getDB().format(Schema.HIGHLANDER, value.toString())+"'";
			}
		}
		Highlander.getDB().update(Schema.HIGHLANDER, 
				"UPDATE " + Table.fromUserAnnotationsVariantsPrivate(Highlander.getCurrentAnalysis())
				+ "SET "+field.getQueryWhereName(analysis, false)+" = "+updateValue + " "
				+ "WHERE "+Field.variant_gene_id.getQueryWhereName(analysis, false)+" IN (" + HighlanderDatabase.makeSqlList(new HashSet<Long>(variantIdsList.stream().map(VariantIds::variant_gene_id).collect(Collectors.toList())), Long.class) + ")");		
		for (VariantIds variantIds : variantIdsList){
			table.updateAnnotation(VariantIds::variant_gene_id, variantIds.variant_gene_id(), field, value);
		}
	}

	private void updateDatabaseGene(Field field, Object value) throws Exception {
		AnalysisFull analysis = Highlander.getCurrentAnalysis();
		for (VariantIds variantIds : variantIdsList){
			Highlander.getDB().insert(Schema.HIGHLANDER, 
					"INSERT IGNORE INTO " + Table.quoted(Suffix._user_annotations_genes, Highlander.getCurrentAnalysis())
					+ "(`"+Field.gene_id+"`, `username`, `gene_comments`) " +
					"VALUES ('"+variantIds.gene_id()+"', '"+Highlander.getLoggedUser().getUsername()+"', '')");
		}
		String updateValue = "NULL";
		if (value != null) {
			if (field.getFieldClass() == Boolean.class) {
				updateValue = value.toString();
			}else {
				updateValue = "'"+Highlander.getDB().format(Schema.HIGHLANDER, value.toString())+"'";
			}
		}
		Highlander.getDB().update(Schema.HIGHLANDER, 
				"UPDATE " + Table.fromUserAnnotationsGenesPrivate(Highlander.getCurrentAnalysis())
				+ "SET "+field.getQueryWhereName(analysis, false)+" = "+updateValue + " "
				+ "WHERE "+Field.gene_id.getQueryWhereName(analysis, false)+" IN (" + HighlanderDatabase.makeSqlList(new HashSet<Integer>(variantIdsList.stream().map(VariantIds::gene_id).collect(Collectors.toList())), Integer.class) + ")");		
		for (VariantIds variantIds : variantIdsList){
			table.updateAnnotation(VariantIds::gene_id, variantIds.gene_id(), field, value);
		}
	}
	
	private void updateDatabaseSample(Field field, Object value) throws Exception {
		AnalysisFull analysis = Highlander.getCurrentAnalysis();
		for (VariantIds variantIds : variantIdsList){
			Highlander.getDB().insert(Schema.HIGHLANDER, 
					"INSERT IGNORE INTO " + Table.quoted(Suffix.user_annotations_samples, Highlander.getCurrentAnalysis())
					+ "(`"+Field.project_id+"`, `username`, `sample_comments`) " +
					"VALUES ('"+variantIds.project_id()+"', '"+Highlander.getLoggedUser().getUsername()+"', '')");
		}
		String updateValue = "NULL";
		if (value != null) {
			if (field.getFieldClass() == Boolean.class) {
				updateValue = value.toString();
			}else {
				updateValue = "'"+Highlander.getDB().format(Schema.HIGHLANDER, value.toString())+"'";
			}
		}
		Highlander.getDB().update(Schema.HIGHLANDER, 
				"UPDATE " + Table.fromUserAnnotationsSamplesPrivate()
				+ "SET "+field.getQueryWhereName(analysis, false)+" = "+updateValue + " "
				+ "WHERE "+Field.project_id.getQueryWhereName(analysis, false)+" IN (" + HighlanderDatabase.makeSqlList(new HashSet<Integer>(variantIdsList.stream().map(VariantIds::project_id).collect(Collectors.toList())), Integer.class) + ")");		
		for (VariantIds variantIds : variantIdsList){
			table.updateAnnotation(VariantIds::project_id, variantIds.project_id(), field, value);
		}
	}
	
	@Override
	protected void loadDetails(){
		try{
			AnalysisFull analysis = Highlander.getCurrentAnalysis();
			String val_of_interest_variant = null;
			String val_private_comments_variant = null;
			String val_of_interest_gene = null;
			String val_private_comments_gene = null;
			String val_of_interest_sample = null;
			String val_private_comments_sample = null;

			try (Results res = DB.select(Schema.HIGHLANDER, 
					Table.selectFrom(Stream.of(Field.variant_of_interest, Field.variant_comments_private), analysis)
					+ "WHERE "+Field.variant_gene_id.getQueryWhereName(analysis, true)+" = " + variantIds.variant_gene_id())){
				if (res.next()){
					val_of_interest_variant = res.getString(Field.variant_of_interest.getName());
					val_private_comments_variant = res.getString(Field.variant_comments_private.getName());
				}
			}
			try (Results res = DB.select(Schema.HIGHLANDER, 
					Table.selectFrom(Stream.of(Field.gene_of_interest, Field.gene_comments_private), analysis)
					+ "WHERE "+Field.gene_id.getQueryWhereName(analysis, true)+" = " + variantIds.gene_id())){
				if (res.next()){
					val_of_interest_gene = res.getString(Field.gene_of_interest.getName());
					val_private_comments_gene = res.getString(Field.gene_comments_private.getName());
				}
			}
			try (Results res = DB.select(Schema.HIGHLANDER, 
					Table.selectFrom(Stream.of(Field.sample_of_interest, Field.sample_comments_private), analysis)
					+ "WHERE "+Field.project_id.getQueryWhereName(analysis, true)+" = " + variantIds.project_id())){
				if (res.next()){
					val_of_interest_sample = res.getString(Field.sample_of_interest.getName());
					val_private_comments_sample = res.getString(Field.sample_comments_private.getName());
				}
			}

			JPanel panel = new JPanel(new GridBagLayout());
			panel.setBackground(Resources.getColor(getColor(), 200, false));
			int y=0;
			
			statusOfInterestVariant = new JButton();
			statusOfInterestVariant.setPreferredSize(new Dimension(28,28));
			final JPopupMenu statusInterestVariantPopupMenu = new JPopupMenu();
			JMenuItem itemInterestVariantNull = new JMenuItem("You don't have marked this variant ... yet",Img.Question.getScaledIcon(24));
			itemInterestVariantNull.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						updateDatabaseVariant(Field.variant_of_interest,null);
						set_of_interest_variant(null);
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			statusInterestVariantPopupMenu.add(itemInterestVariantNull);
			JMenuItem itemInterestVariantTrue = new JMenuItem("You have marked this variant as 'of interest' (in all samples)",Img.ButtonApply.getScaledIcon(24));
			itemInterestVariantTrue.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						updateDatabaseVariant(Field.variant_of_interest,true);
						set_of_interest_variant("1");
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			statusInterestVariantPopupMenu.add(itemInterestVariantTrue);
			JMenuItem itemInterestVariantFalse = new JMenuItem("You have marked this variant as 'not interesting' (in all samples)",Img.Cross.getScaledIcon(24));
			itemInterestVariantFalse.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						updateDatabaseVariant(Field.variant_of_interest,false);
						set_of_interest_variant("0");
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			statusInterestVariantPopupMenu.add(itemInterestVariantFalse);
			MouseListener statusInterestVariantPopupListener = new MouseListener() {
				@Override
				public void mouseReleased(MouseEvent e) {}
				@Override
				public void mousePressed(MouseEvent e) {}
				@Override
				public void mouseExited(MouseEvent e) {}
				@Override
				public void mouseEntered(MouseEvent e) {}
				@Override
				public void mouseClicked(MouseEvent e) {
					statusInterestVariantPopupMenu.show(e.getComponent(), e.getX(), e.getY());
				}
			};
			statusOfInterestVariant.addMouseListener(statusInterestVariantPopupListener);
			panel.add(statusOfInterestVariant, new GridBagConstraints(0, y, 1, 1, 0.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.BOTH, new Insets(3, 5, 3, 3), 0, 0));
			JLabel labelInterestVariant = new JLabel(Field.variant_of_interest.getName(), SwingConstants.LEFT);
			labelInterestVariant.setToolTipText(Field.variant_of_interest.getHtmlTooltip());
			panel.add(labelInterestVariant, new GridBagConstraints(1, y, 1, 1, 0.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 3, 3, 3), 0, 0));
			set_of_interest_variant(val_of_interest_variant);
			y++;

			if (variantIds.gene_id() > 0){
				statusOfInterestGene = new JButton();
				statusOfInterestGene.setPreferredSize(new Dimension(28,28));
				final JPopupMenu statusInterestGenePopupMenu = new JPopupMenu();
				JMenuItem itemInterestGeneNull = new JMenuItem("You don't have marked this gene ... yet",Img.Question.getScaledIcon(24));
				itemInterestGeneNull.addActionListener(new ActionListener() {
					@Override
					public void actionPerformed(ActionEvent e) {
						try{
							updateDatabaseGene(Field.gene_of_interest,null);
							set_of_interest_gene(null);
						}catch(Exception ex){
							Tools.exception(ex);
							JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
									JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
						}
					}
				});
				statusInterestGenePopupMenu.add(itemInterestGeneNull);
				JMenuItem itemInterestGeneTrue = new JMenuItem("You have marked this gene as 'of interest'",Img.ButtonApply.getScaledIcon(24));
				itemInterestGeneTrue.addActionListener(new ActionListener() {
					@Override
					public void actionPerformed(ActionEvent e) {
						try{
							updateDatabaseGene(Field.gene_of_interest,true);
							set_of_interest_gene("1");
						}catch(Exception ex){
							Tools.exception(ex);
							JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
									JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
						}
					}
				});
				statusInterestGenePopupMenu.add(itemInterestGeneTrue);
				JMenuItem itemInterestGeneFalse = new JMenuItem("You have marked this gene as 'not interesting'",Img.Cross.getScaledIcon(24));
				itemInterestGeneFalse.addActionListener(new ActionListener() {
					@Override
					public void actionPerformed(ActionEvent e) {
						try{
							updateDatabaseGene(Field.gene_of_interest,false);
							set_of_interest_gene("0");
						}catch(Exception ex){
							Tools.exception(ex);
							JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
									JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
						}
					}
				});
				statusInterestGenePopupMenu.add(itemInterestGeneFalse);
				MouseListener statusInterestGenePopupListener = new MouseListener() {
					@Override
					public void mouseReleased(MouseEvent e) {}
					@Override
					public void mousePressed(MouseEvent e) {}
					@Override
					public void mouseExited(MouseEvent e) {}
					@Override
					public void mouseEntered(MouseEvent e) {}
					@Override
					public void mouseClicked(MouseEvent e) {
						statusInterestGenePopupMenu.show(e.getComponent(), e.getX(), e.getY());
					}
				};
				statusOfInterestGene.addMouseListener(statusInterestGenePopupListener);
				panel.add(statusOfInterestGene, new GridBagConstraints(0, y, 1, 1, 0.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.BOTH, new Insets(3, 5, 3, 3), 0, 0));
				JLabel labelInterestGene = new JLabel(Field.gene_of_interest.getName(), SwingConstants.LEFT);
				labelInterestGene.setToolTipText(Field.gene_of_interest.getHtmlTooltip());
				panel.add(labelInterestGene, new GridBagConstraints(1, y, 1, 1, 0.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 3, 3, 3), 0, 0));
				set_of_interest_gene(val_of_interest_gene);
			}
			y++;
			
			statusOfInterestSample = new JButton();
			statusOfInterestSample.setPreferredSize(new Dimension(28,28));
			final JPopupMenu statusInterestSamplePopupMenu = new JPopupMenu();
			JMenuItem itemInterestSampleNull = new JMenuItem("You don't have marked this sample ... yet",Img.Question.getScaledIcon(24));
			itemInterestSampleNull.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						updateDatabaseSample(Field.sample_of_interest,null);
						set_of_interest_sample(null);
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			statusInterestSamplePopupMenu.add(itemInterestSampleNull);
			JMenuItem itemInterestSampleTrue = new JMenuItem("You have marked this sample as 'of interest'",Img.ButtonApply.getScaledIcon(24));
			itemInterestSampleTrue.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						updateDatabaseSample(Field.sample_of_interest,true);
						set_of_interest_sample("1");
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			statusInterestSamplePopupMenu.add(itemInterestSampleTrue);
			JMenuItem itemInterestSampleFalse = new JMenuItem("You have marked this sample as 'not interesting'",Img.Cross.getScaledIcon(24));
			itemInterestSampleFalse.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						updateDatabaseSample(Field.sample_of_interest,false);
						set_of_interest_sample("0");
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			statusInterestSamplePopupMenu.add(itemInterestSampleFalse);
			MouseListener statusInterestSamplePopupListener = new MouseListener() {
				@Override
				public void mouseReleased(MouseEvent e) {}
				@Override
				public void mousePressed(MouseEvent e) {}
				@Override
				public void mouseExited(MouseEvent e) {}
				@Override
				public void mouseEntered(MouseEvent e) {}
				@Override
				public void mouseClicked(MouseEvent e) {
					statusInterestSamplePopupMenu.show(e.getComponent(), e.getX(), e.getY());
				}
			};
			statusOfInterestSample.addMouseListener(statusInterestSamplePopupListener);
			panel.add(statusOfInterestSample, new GridBagConstraints(0, y, 1, 1, 0.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.BOTH, new Insets(3, 5, 3, 3), 0, 0));
			JLabel labelInterestSample = new JLabel(Field.sample_of_interest.getName(), SwingConstants.LEFT);
			labelInterestSample.setToolTipText(Field.sample_of_interest.getHtmlTooltip());
			panel.add(labelInterestSample, new GridBagConstraints(1, y, 1, 1, 0.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 3, 3, 3), 0, 0));
			set_of_interest_sample(val_of_interest_sample);
			y++;
			
			commentVariantTextArea.setToolTipText("<html><b>[variant_comments_private]</b><br>Private comments about the variant in all samples, visible only by you.</html>");
			commentVariantTextArea.setLineWrap(true);
			commentVariantTextArea.setWrapStyleWord(true);
			commentVariantTextArea.setRows(3);
			commentVariantTextArea.setText(val_private_comments_variant);
			JButton submitCommentsVariantButton = new JButton(Img.ButtonApply.getScaledIcon(20));
			submitCommentsVariantButton.setToolTipText("Update private comment for this variant in the database");
			submitCommentsVariantButton.setPreferredSize(new Dimension(28,28));
			submitCommentsVariantButton.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						updateDatabaseVariant(Field.variant_comments_private,commentVariantTextArea.getText());
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});

			JButton shareCommentsVariantButton = new JButton(Img.Users.getScaledIcon(20));
			shareCommentsVariantButton.setToolTipText("Share private comment for this variant with another user");
			shareCommentsVariantButton.setPreferredSize(new Dimension(28,28));
			shareCommentsVariantButton.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						User[] users = User.fetchList().toArray((new User[0]));
						User user = (User)JOptionPane.showInputDialog(null, "Select the user with whom you want to share comments: ", 
								"Sharing comments from profile", JOptionPane.QUESTION_MESSAGE, Img.Users.getScaledIcon(64), users, null);
						if (user != null){
							String txt = "\nFrom " + Highlander.getLoggedUser().getUsername() + " : " + commentVariantTextArea.getText();
							Highlander.getDB().insert(Schema.HIGHLANDER, 
									"INSERT IGNORE INTO " + Table.quoted(Suffix._user_annotations_variants, analysis)
									+ "(`"+Field.variant_gene_id+"`, `"+Field.username+"`, `variant_comments`) " +
									"VALUES ('"+variantIds.variant_gene_id()+"', '"+user.getUsername()+"', '')");
							Highlander.getDB().update(Schema.HIGHLANDER, 
									"UPDATE " + Table.fromUserAnnotationsVariantsPrivate(analysis)
									+ "SET "+Field.variant_comments_private.getQueryWhereName(analysis, false)+" = CONCAT("+Field.variant_comments_private.getQueryWhereName(analysis, false)+",'"+Highlander.getDB().format(Schema.HIGHLANDER, txt)+"') "
									+ "WHERE `"+Field.variant_gene_id+"` = " + variantIds.variant_gene_id() + " AND `"+Field.username+"` = '"+user.getUsername()+"'");
						}
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			JPanel commentsPanelVariant = new JPanel(new BorderLayout(0,0));
			commentsPanelVariant.setBackground(Resources.getColor(getColor(), 200, false));
			commentsPanelVariant.setToolTipText("<html><b>[variant_comments_private]</b><br>Private comments about the variant, visible only by you.</html>");
			commentsPanelVariant.setBorder(BorderFactory.createTitledBorder("variant_comments_private"));
			commentsPanelVariant.add(commentVariantTextArea, BorderLayout.CENTER);
			commentsPanelVariant.add(submitCommentsVariantButton, BorderLayout.WEST);
			commentsPanelVariant.add(shareCommentsVariantButton, BorderLayout.EAST);
			panel.add(commentsPanelVariant, new GridBagConstraints(0, y, 3, 1, 1.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 5, 3, 5), 0, 0));
			y++;
			
			if (variantIds.gene_id() > 0){
				commentGeneTextArea.setToolTipText("<html><b>[gene_comments_private]</b><br>Private comments about the gene, visible only by you.</html>");
				commentGeneTextArea.setLineWrap(true);
				commentGeneTextArea.setWrapStyleWord(true);
				commentGeneTextArea.setRows(3);
				commentGeneTextArea.setText(val_private_comments_gene);
				JButton submitCommentsGeneButton = new JButton(Img.ButtonApply.getScaledIcon(20));
				submitCommentsGeneButton.setToolTipText("Update private comment in the database");
				submitCommentsGeneButton.setPreferredSize(new Dimension(28,28));
				submitCommentsGeneButton.addActionListener(new ActionListener() {
					@Override
					public void actionPerformed(ActionEvent e) {
						try{
							updateDatabaseGene(Field.gene_comments_private,commentGeneTextArea.getText());
						}catch(Exception ex){
							Tools.exception(ex);
							JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
									JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
						}
					}
				});
				JButton shareCommentsGeneButton = new JButton(Img.Users.getScaledIcon(20));
				shareCommentsGeneButton.setToolTipText("Share private comment for this gene with another user");
				shareCommentsGeneButton.setPreferredSize(new Dimension(28,28));
				shareCommentsGeneButton.addActionListener(new ActionListener() {
					@Override
					public void actionPerformed(ActionEvent e) {
						try{
							User[] users = User.fetchList().toArray((new User[0]));
							User user = (User)JOptionPane.showInputDialog(null, "Select the user with whom you want to share comments: ", 
									"Sharing comments from profile", JOptionPane.QUESTION_MESSAGE, Img.Users.getScaledIcon(64), users, null);
							if (user != null){
								String txt = "\nFrom " + Highlander.getLoggedUser().getUsername() + " : " + commentGeneTextArea.getText();
								Highlander.getDB().insert(Schema.HIGHLANDER, 
										"INSERT IGNORE INTO " + Table.quoted(Suffix._user_annotations_genes, analysis)
										+ "(`"+Field.gene_id+"`, `"+Field.username+"`, `gene_comments`) " +
										"VALUES ('"+variantIds.gene_id()+"', '"+user.getUsername()+"', '')");
								Highlander.getDB().update(Schema.HIGHLANDER, 
										"UPDATE " + Table.fromUserAnnotationsGenesPrivate(analysis)
										+ "SET "+Field.gene_comments_private.getQueryWhereName(analysis, false)+" = CONCAT("+Field.gene_comments_private.getQueryWhereName(analysis, false)+",'"+Highlander.getDB().format(Schema.HIGHLANDER, txt)+"') "
										+ "WHERE `"+Field.gene_id+"` = " + variantIds.gene_id() + " AND `"+Field.username+"` = '"+user.getUsername() + "'");
							}
						}catch(Exception ex){
							Tools.exception(ex);
							JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
									JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
						}
					}
				});
				JPanel commentsPanelGene = new JPanel(new BorderLayout(0,0));
				commentsPanelGene.setBackground(Resources.getColor(getColor(), 200, false));
				commentsPanelGene.setToolTipText("<html><b>[gene_comments_private]</b><br>Private comments about the gene, visible only by you.</html>");
				commentsPanelGene.setBorder(BorderFactory.createTitledBorder("gene_comments_private"));
				commentsPanelGene.add(commentGeneTextArea, BorderLayout.CENTER);
				commentsPanelGene.add(submitCommentsGeneButton, BorderLayout.WEST);
				commentsPanelGene.add(shareCommentsGeneButton, BorderLayout.EAST);
				panel.add(commentsPanelGene, new GridBagConstraints(0, y, 3, 1, 1.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 5, 3, 5), 0, 0));
				y++;
			}

			commentSampleTextArea.setToolTipText("<html><b>[sample_comments_private]</b><br>Private comments about the sample, visible only by you.</html>");
			commentSampleTextArea.setLineWrap(true);
			commentSampleTextArea.setWrapStyleWord(true);
			commentSampleTextArea.setRows(3);
			commentSampleTextArea.setText(val_private_comments_sample);
			JButton submitCommentsSampleButton = new JButton(Img.ButtonApply.getScaledIcon(20));
			submitCommentsSampleButton.setToolTipText("Update private comment in the database");
			submitCommentsSampleButton.setPreferredSize(new Dimension(28,28));
			submitCommentsSampleButton.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						updateDatabaseSample(Field.sample_comments_private,commentSampleTextArea.getText());
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			JButton shareCommentsSampleButton = new JButton(Img.Users.getScaledIcon(20));
			shareCommentsSampleButton.setToolTipText("Share private comment for this sample with another user");
			shareCommentsSampleButton.setPreferredSize(new Dimension(28,28));
			shareCommentsSampleButton.addActionListener(new ActionListener() {
				@Override
				public void actionPerformed(ActionEvent e) {
					try{
						User[] users = User.fetchList().toArray((new User[0]));
						User user = (User)JOptionPane.showInputDialog(null, "Select the user with whom you want to share comments: ", 
								"Sharing comments from profile", JOptionPane.QUESTION_MESSAGE, Img.Users.getScaledIcon(64), users, null);
						if (user != null){
							String txt = "\nFrom " + Highlander.getLoggedUser().getUsername() + " : " + commentSampleTextArea.getText();
							Highlander.getDB().insert(Schema.HIGHLANDER, 
									"INSERT IGNORE INTO " + Table.fromUserAnnotationsSamplesPrivate()
									+ "(`"+Field.project_id+"`, `"+Field.username+"`, `sample_comments`) " +
									"VALUES ('"+variantIds.project_id()+"', '"+user.getUsername()+"', '')");
							Highlander.getDB().update(Schema.HIGHLANDER, 
									"UPDATE " + Table.fromUserAnnotationsSamplesPrivate()
									+ "SET "+Field.sample_comments_private.getQueryWhereName(analysis, false)+" = CONCAT("+Field.sample_comments_private.getQueryWhereName(analysis, false)+",'"+Highlander.getDB().format(Schema.HIGHLANDER, txt)+"') "
									+ "WHERE `"+Field.project_id+"` = " + variantIds.project_id() + " AND `"+Field.username+"` = '"+user.getUsername() + "'");
						}
					}catch(Exception ex){
						Tools.exception(ex);
						JOptionPane.showMessageDialog(DetailsBoxPrivateAnnotations.this,  Tools.getMessage("Cannot update database", ex), "Updating database field",
								JOptionPane.ERROR_MESSAGE, Img.Cross.getScaledIcon(64));
					}
				}
			});
			JPanel commentsPanelSample = new JPanel(new BorderLayout(0,0));
			commentsPanelSample.setBackground(Resources.getColor(getColor(), 200, false));
			commentsPanelSample.setToolTipText("<html><b>[sample_comments_private]</b><br>Private comments about the sample, visible only by you.</html>");
			commentsPanelSample.setBorder(BorderFactory.createTitledBorder("sample_comments_private"));
			commentsPanelSample.add(commentSampleTextArea, BorderLayout.CENTER);
			commentsPanelSample.add(submitCommentsSampleButton, BorderLayout.WEST);
			commentsPanelSample.add(shareCommentsSampleButton, BorderLayout.EAST);
			panel.add(commentsPanelSample, new GridBagConstraints(0, y, 3, 1, 1.0, 0.0, GridBagConstraints.CENTER, GridBagConstraints.HORIZONTAL, new Insets(3, 5, 3, 5), 0, 0));
			y++;
			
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
