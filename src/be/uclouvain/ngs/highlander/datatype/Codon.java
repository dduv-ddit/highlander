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


/**
* @author Raphael Helaers
*/

public enum Codon {
	TTT("F"),
	TTC("F"),
	TTA("L"),
	TTG("L"),
	TCT("S"),
	TCC("S"),
	TCA("S"),
	TCG("S"),
	TAT("Y"),
	TAC("Y"),
	TAA("*"),
	TAG("*"),
	TGT("C"),
	TGC("C"),
	TGA("*"),
	TGG("W"),
	CTT("L"),
	CTC("L"),
	CTA("L"),
	CTG("L"),
	CCT("P"),
	CCC("P"),
	CCA("P"),
	CCG("P"),
	CAT("H"),
	CAC("H"),
	CAA("Q"),
	CAG("Q"),
	CGT("R"),
	CGC("R"),
	CGA("R"),
	CGG("R"),
	ATT("I"),
	ATC("I"),
	ATA("I"),
	ATG("M"),
	ACT("T"),
	ACC("T"),
	ACA("T"),
	ACG("T"),
	AAT("N"),
	AAC("N"),
	AAA("K"),
	AAG("K"),
	AGT("S"),
	AGC("S"),
	AGA("R"),
	AGG("R"),
	GTT("V"),
	GTC("V"),
	GTA("V"),
	GTG("V"),
	GCT("A"),
	GCC("A"),
	GCA("A"),
	GCG("A"),
	GAT("D"),
	GAC("D"),
	GAA("E"),
	GAG("E"),
	GGT("G"),
	GGC("G"),
	GGA("G"),
	GGG("G"),
	;
	private final String AA;
	Codon(String AA){
		this.AA = AA;
	}
	public String toAA(){return AA;}
}
