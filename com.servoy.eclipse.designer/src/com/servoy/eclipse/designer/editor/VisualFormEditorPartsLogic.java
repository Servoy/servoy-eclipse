/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2010 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 */

package com.servoy.eclipse.designer.editor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.util.PersistHelper;
import com.servoy.j2db.util.Utils;

/**
 * The rules of the parts tab of the form editor that do not need widgets: which part types may still be added to a form (below the parts of a super
 * form, only one of each type unless the type can be moved, fewer types for NG client only solutions), which parts the form uses, how a selection
 * survives a refresh, the part above or below a part, the parts that are inherited and so cannot be removed, and the group-by data providers of a part.
 */
public final class VisualFormEditorPartsLogic
{
	private VisualFormEditorPartsLogic()
	{
	}

	/** the last part of a (flattened) super form, or null when there is no super form or it has no parts */
	public static Part lastPart(Form flattenedSuperForm)
	{
		Part lastSuperPart = null;
		if (flattenedSuperForm != null)
		{
			// there is a super-form, can only add parts on the bottom
			for (Part p : Utils.iterate(flattenedSuperForm.getParts()))
			{
				lastSuperPart = p;
			}
		}
		return lastSuperPart;
	}

	/** the parts that the form itself uses, not the ones that only exist as an override of nothing */
	public static List<Part> currentParts(Form flattenedForm)
	{
		List<Part> currentPartList = new ArrayList<Part>();
		for (Part p : Utils.iterate(flattenedForm.getParts()))
		{
			if (!PersistHelper.isOverrideOrphanElement(p))
			{
				currentPartList.add(p);
			}
		}
		return currentPartList;
	}

	/** the part types that may be added to the form, in the order of the form */
	public static List<Integer> availablePartTypes(Part lastSuperPart, List<Part> currentPartList, boolean isNGClientOnly)
	{
		Set<Integer> currentTypes = new HashSet<Integer>();
		for (Part p : currentPartList)
		{
			currentTypes.add(Integer.valueOf(p.getPartType()));
		}
		List<Integer> partTypes = new ArrayList<Integer>();
		addAvailablePartType(Part.TITLE_HEADER, lastSuperPart, currentTypes, partTypes);
		addAvailablePartType(Part.HEADER, lastSuperPart, currentTypes, partTypes);
		if (!isNGClientOnly) addAvailablePartType(Part.LEADING_GRAND_SUMMARY, lastSuperPart, currentTypes, partTypes);
		if (!isNGClientOnly) addAvailablePartType(Part.LEADING_SUBSUMMARY, lastSuperPart, currentTypes, partTypes);
		addAvailablePartType(Part.BODY, lastSuperPart, currentTypes, partTypes);
		if (!isNGClientOnly) addAvailablePartType(Part.TRAILING_SUBSUMMARY, lastSuperPart, currentTypes, partTypes);
		if (!isNGClientOnly) addAvailablePartType(Part.TRAILING_GRAND_SUMMARY, lastSuperPart, currentTypes, partTypes);
		addAvailablePartType(Part.FOOTER, lastSuperPart, currentTypes, partTypes);
		if (!isNGClientOnly) addAvailablePartType(Part.TITLE_FOOTER, lastSuperPart, currentTypes, partTypes);
		return partTypes;
	}

	private static void addAvailablePartType(int partType, Part lastSuperPart, Set<Integer> currentTypes, List<Integer> partTypes)
	{
		if (lastSuperPart != null && (lastSuperPart.getPartType() > partType || (!lastSuperPart.canBeMoved() && lastSuperPart.getPartType() == partType)))
		{
			// may not be added to current form
			return;
		}

		if (Part.canBeMoved(partType) || !currentTypes.contains(Integer.valueOf(partType)))
		{
			partTypes.add(Integer.valueOf(partType));
		}
	}

	/**
	 * The selected parts after a refresh: keep the selection even if a part was overridden or its override removed (the part type alone is not enough
	 * because of the subsummaries), so a new part is the same as an old one when it is the same object, or has the same type and base part.
	 */
	public static List<Object> keepSelection(Object[] selectedParts, List<Part> currentPartList)
	{
		List<Object> newSelection = new ArrayList<Object>();
		for (Object o : selectedParts)
		{
			if (o instanceof Part oldP)
			{
				for (Part newP : currentPartList)
				{
					if (newP == oldP || (newP.getPartType() == oldP.getPartType() && PersistHelper.getBasePersist(newP) == PersistHelper.getBasePersist(oldP)))
					{
						newSelection.add(newP);
						break;
					}
				}
			}
		}
		return newSelection;
	}

	/** the part above (up) or below the part in the form, or null */
	public static Part getSiblingPart(Form form, Part part, boolean up)
	{
		Iterator<Part> formParts = form.getParts();

		Part prevPart = null;
		while (formParts.hasNext())
		{
			Part formPart = formParts.next();
			if (up)
			{
				if (formPart == part)
				{
					return prevPart;
				}
				prevPart = formPart;
			}
			else if (formPart == part && formParts.hasNext())
			{
				return formParts.next();
			}
		}
		return null;
	}

	/** is one of the parts not of the form itself, or an override of an inherited part */
	public static boolean hasInheritedPart(Form form, Iterator<Part> parts)
	{
		for (Part part : Utils.iterate(parts))
		{
			if (part.getAncestor(IRepository.FORMS) != form || PersistHelper.isOverrideElement(part))
			{
				return true;
			}
		}
		return false;
	}

	/** the group-by data providers with the new ones added after the selected index, or at the end when nothing is selected (index below zero) */
	public static String[] insertGroupBy(String[] old, String[] added, int selectedIndex)
	{
		int position = selectedIndex >= 0 ? selectedIndex + 1 : old.length;
		return Utils.arrayInsert(old, added, position, added.length);
	}

	/** the group-by data providers without those at the given (sorted) indices */
	public static String[] removeGroupBy(String[] dataProviderIds, int[] indices)
	{
		List<String> lst = new ArrayList<String>();
		int idx = 0;
		for (int i = 0; i < dataProviderIds.length; i++)
		{
			if (idx < indices.length && indices[idx] == i)
			{
				// skip this data provider
				idx++;
			}
			else
			{
				lst.add(dataProviderIds[i]);
			}
		}
		return lst.toArray(new String[lst.size()]);
	}

	/** the number in the text, or the default when it is not a number */
	public static int parseInteger(String value, int def)
	{
		try
		{
			return Integer.parseInt(value);
		}
		catch (NumberFormatException e)
		{
			return def;
		}
	}
}
