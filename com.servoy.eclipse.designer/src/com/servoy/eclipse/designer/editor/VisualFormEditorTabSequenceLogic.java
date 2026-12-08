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

import java.util.Arrays;

import com.servoy.j2db.persistence.IFormElement;
import com.servoy.j2db.persistence.ISupportDataProviderID;
import com.servoy.j2db.persistence.ISupportTabSeq;

/**
 * The rules of the tab sequence tab of the form editor that do not need widgets. The tab sequence of the elements is an array: first the available
 * elements (not in the sequence, value SKIP), then the elements that are in the sequence, with 1, 2, 3 and so on. Adding, removing and moving
 * elements changes the values in this array, and the page saves the values that changed.
 */
public final class VisualFormEditorTabSequenceLogic
{
	private VisualFormEditorTabSequenceLogic()
	{
	}

	/** the order of the available elements: by name and data provider */
	public static int compareByName(IFormElement el1, IFormElement el2)
	{
		String name1 = "";
		String name2 = "";
		if (el1.getName() != null)
		{
			name1 += el1.getName();
		}
		if (el2.getName() != null)
		{
			name2 += el2.getName();
		}
		if (el1 instanceof ISupportDataProviderID)
		{
			name1 += ((ISupportDataProviderID)el1).getDataProviderID();
		}
		if (el2 instanceof ISupportDataProviderID)
		{
			name2 += ((ISupportDataProviderID)el2).getDataProviderID();
		}
		return name1.compareTo(name2);
	}

	/** the tab sequence as it is: the available elements skip, the elements in the sequence number from 1 */
	public static int[] baseTabIndexes(int nAvailable, int nSelected)
	{
		int[] tabSeqs = new int[nAvailable + nSelected];

		// first the non-selected
		for (int i = 0; i < nAvailable; i++)
		{
			tabSeqs[i] = ISupportTabSeq.SKIP;
		}

		// then the selected
		for (int i = 0; i < nSelected; i++)
		{
			tabSeqs[nAvailable + i] = i + 1;
		}

		return tabSeqs;
	}

	/** every element at the default tab sequence */
	public static int[] defaultTabIndexes(int nElements)
	{
		int[] tabSeqs = new int[nElements];
		Arrays.fill(tabSeqs, ISupportTabSeq.DEFAULT);
		return tabSeqs;
	}

	/** add the available elements at the given indices to the end of the sequence, in the order of the indices */
	public static int[] add(int[] tabSeqs, int[] availableIndices)
	{
		int max = 0;
		for (int element : tabSeqs)
			if (element > max) max = element;
		for (int index : availableIndices)
			tabSeqs[index] = ++max;
		return tabSeqs;
	}

	/** take the elements at the given indices of the sequence out of it, and number the rest again from 1 */
	public static int[] remove(int[] tabSeqs, int nAvailable, int[] selectedIndices)
	{
		for (int index : selectedIndices)
		{
			tabSeqs[nAvailable + index] = ISupportTabSeq.SKIP;
		}
		int count = 1;
		for (int i = 0; i < tabSeqs.length; i++)
			if (tabSeqs[i] >= 0) tabSeqs[i] = count++;
		return tabSeqs;
	}

	/** move the element at selectedIndex of the sequence up (negative moveIndex) or down by moveIndex places; nothing changes when it would leave the sequence */
	public static int[] move(int[] tabSeqs, int nAvailable, int nSelected, int selectedIndex, int moveIndex)
	{
		if (moveIndex < 0 && (selectedIndex + moveIndex) >= 0)
		{
			for (int j = moveIndex; j < 0; j++)
			{
				tabSeqs[nAvailable + selectedIndex + j] = selectedIndex + j + 2;
			}
			tabSeqs[nAvailable + selectedIndex] = selectedIndex + moveIndex + 1;
		}
		else if (moveIndex > 0 && (selectedIndex + moveIndex <= nSelected - 1))
		{
			for (int j = 1; j <= moveIndex; j++)
			{
				tabSeqs[nAvailable + selectedIndex + j] = selectedIndex + j;
			}
			tabSeqs[nAvailable + selectedIndex] = selectedIndex + moveIndex + 1;
		}
		return tabSeqs;
	}
}
