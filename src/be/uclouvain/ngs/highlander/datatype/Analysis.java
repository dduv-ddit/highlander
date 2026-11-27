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

import java.io.Serializable;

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
public class Analysis implements Serializable, Comparable<Analysis> {

	private static final long serialVersionUID = 1L;
	
	protected String name;

	public Analysis(String name){
		this.name = name;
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
	public int compareTo (Analysis a) {
		return name.compareTo(a.name);
	} 
	
}
