/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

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

package com.servoy.eclipse.exporter.mobile.ui.wizard;

import java.util.Arrays;
import java.util.List;

final class MediaOrderPageLogic
{
	private MediaOrderPageLogic()
	{
	}

	static boolean moveUp(List<String> input, int[] selectionIndices)
	{
		Arrays.sort(selectionIndices);
		if (selectionIndices[0] > 0)
		{
			for (int index : selectionIndices)
			{
				String obj = input.remove(index - 1);
				input.add(index, obj);
			}
			return true;
		}
		return false;
	}

	static boolean moveDown(List<String> input, int[] selectionIndices)
	{
		Arrays.sort(selectionIndices);
		if (selectionIndices[selectionIndices.length - 1] < (input.size() - 1))
		{
			for (int i = selectionIndices.length; --i >= 0;)
			{
				String obj = input.remove(selectionIndices[i] + 1);
				input.add(selectionIndices[i], obj);
			}
			return true;
		}
		return false;
	}
}
