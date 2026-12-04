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

package com.servoy.eclipse.designer.editor.rfb.actions.handlers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import com.servoy.eclipse.ui.preferences.DesignerPreferences;
import com.servoy.j2db.persistence.CSSPositionUtils;
import com.servoy.j2db.persistence.ISupportBounds;

/**
 * The moves that distribute form elements: equal spacing, equal distance between the centers, or packed together with the small step of the
 * designer preferences, horizontally or vertically.
 *
 * @author rgansevles
 */
public final class DistributeChildren
{
	public enum Distribution
	{
		HORIZONTAL_SPACING, HORIZONTAL_CENTERS, HORIZONTAL_PACK, VERTICAL_SPACING, VERTICAL_CENTERS, VERTICAL_PACK
	}

	private DistributeChildren()
	{
	}

	/**
	 * A rectangle with the union of draw2d: a union with an empty rectangle (width or height not positive) leaves this one as is.
	 */
	static final class Box
	{
		final int x;
		final int y;
		final int width;
		final int height;

		Box(int x, int y, int width, int height)
		{
			this.x = x;
			this.y = y;
			this.width = width;
			this.height = height;
		}

		Box getUnion(Box other)
		{
			if (other == null || other.width <= 0 || other.height <= 0)
			{
				return new Box(x, y, width, height);
			}
			int right = Math.max(x + width, other.x + other.width);
			int bottom = Math.max(y + height, other.y + other.height);
			int newX = Math.min(x, other.x);
			int newY = Math.min(y, other.y);
			return new Box(newX, newY, right - newX, bottom - newY);
		}
	}

	/**
	 * The move of each element, in the order of their position (left to right, top to bottom, or by their centers, depending on the distribution);
	 * null when there are fewer than 3 elements.
	 */
	public static List<java.awt.Point> getDeltas(List<ISupportBounds> elements, final Distribution distribution)
	{
		if (elements == null || elements.size() < 3)
		{
			return null;
		}
		return getDeltas(elements, distribution, new DesignerPreferences().getAlignmentDistances()[0]); // small step
	}

	/**
	 * The moves as {@link #getDeltas(List, Distribution)}, with the given gap between packed elements.
	 */
	public static List<java.awt.Point> getDeltas(List<ISupportBounds> elements, final Distribution distribution, int packGap)
	{
		if (elements == null || elements.size() < 3)
		{
			return null;
		}

		int size = elements.size();

		// find the bbox of all selected objects
		Box _bbox = null;
		int leftMostCenter = Integer.MAX_VALUE;
		int rightMostCenter = 0;
		int topMostCenter = Integer.MAX_VALUE;
		int bottomMostCenter = 0;

		int totalWidth = 0, totalHeight = 0;

		for (ISupportBounds supportBounds : elements)
		{
			Box r = new Box(CSSPositionUtils.getLocation(supportBounds).x, CSSPositionUtils.getLocation(supportBounds).y,
				CSSPositionUtils.getSize(supportBounds).width, CSSPositionUtils.getSize(supportBounds).height);
			_bbox = _bbox == null ? r : _bbox.getUnion(r);
			leftMostCenter = Math.min(leftMostCenter, r.x + r.width / 2);
			rightMostCenter = Math.max(rightMostCenter, r.x + r.width / 2);
			topMostCenter = Math.min(topMostCenter, r.y + r.height / 2);
			bottomMostCenter = Math.max(bottomMostCenter, r.y + r.height / 2);

			// find the sum of the widths and heights of all selected objects
			totalWidth += CSSPositionUtils.getSize(supportBounds).width;
			totalHeight += CSSPositionUtils.getSize(supportBounds).height;
		}


		float gap = 0, oncenter = 0;
		float xNext = 0, yNext = 0;

		switch (distribution)
		{
			case HORIZONTAL_SPACING :
				xNext = _bbox.x;
				gap = (_bbox.width - totalWidth) / Math.max(size - 1, 1);
				break;
			case HORIZONTAL_CENTERS :
				xNext = leftMostCenter;
				oncenter = (rightMostCenter - leftMostCenter) / Math.max(size - 1, 1);
				break;
			case HORIZONTAL_PACK :
				xNext = _bbox.x;
				gap = packGap;
				break;
			case VERTICAL_SPACING :
				yNext = _bbox.y;
				gap = (_bbox.height - totalHeight) / Math.max(size - 1, 1);
				break;
			case VERTICAL_CENTERS :
				yNext = topMostCenter;
				oncenter = (bottomMostCenter - topMostCenter) / Math.max(size - 1, 1);
				break;
			case VERTICAL_PACK :
				yNext = _bbox.y;
				gap = packGap;
				break;
		}

		//sort top-to-bottom or left-to-right, this maintains visual order when we set the coordinates
		//Sorting is also done according to leftmost, rightmost, topmost, bottommost and center point
		ISupportBounds[] eps = elements.toArray(new ISupportBounds[elements.size()]);
		Arrays.sort(eps, new Comparator<ISupportBounds>()
		{
			public int compare(ISupportBounds o1, ISupportBounds o2)
			{
				int a, b;
				if (distribution == Distribution.HORIZONTAL_SPACING || distribution == Distribution.HORIZONTAL_PACK)
				{
					a = CSSPositionUtils.getLocation(o1).x;
					b = CSSPositionUtils.getLocation(o2).x;
				}
				else if (distribution == Distribution.VERTICAL_SPACING || distribution == Distribution.VERTICAL_PACK)
				{
					a = CSSPositionUtils.getLocation(o1).y;
					b = CSSPositionUtils.getLocation(o2).y;
				}
				else if (distribution == Distribution.HORIZONTAL_CENTERS)
				{
					a = CSSPositionUtils.getLocation(o1).x + CSSPositionUtils.getSize(o1).width / 2;
					b = CSSPositionUtils.getLocation(o2).x + CSSPositionUtils.getSize(o2).width / 2;
				}
				else
				//VERTICAL_CENTERS
				{
					a = CSSPositionUtils.getLocation(o1).y + CSSPositionUtils.getSize(o1).height / 2;
					b = CSSPositionUtils.getLocation(o2).y + CSSPositionUtils.getSize(o2).height / 2;
				}
				if (a > b) return 1;
				if (a < b) return -1;
				return 0;
			}
		});

		List<java.awt.Point> moveDeltas = new ArrayList<java.awt.Point>();
		for (ISupportBounds supportBounds : eps)
		{
			java.awt.Point moveDelta = null;
			switch (distribution)
			{
				case HORIZONTAL_SPACING :
				case HORIZONTAL_PACK :
					moveDelta = new java.awt.Point((int)xNext - CSSPositionUtils.getLocation(supportBounds).x, 0);
					xNext += CSSPositionUtils.getSize(supportBounds).width + gap;
					break;
				case HORIZONTAL_CENTERS :
					moveDelta = new java.awt.Point(
						(int)xNext - CSSPositionUtils.getSize(supportBounds).width / 2 - CSSPositionUtils.getLocation(supportBounds).x, 0);
					xNext += oncenter;
					break;
				case VERTICAL_SPACING :
				case VERTICAL_PACK :
					moveDelta = new java.awt.Point(0, (int)yNext - CSSPositionUtils.getLocation(supportBounds).y);
					yNext += CSSPositionUtils.getSize(supportBounds).height + gap;
					break;
				case VERTICAL_CENTERS :
					moveDelta = new java.awt.Point(0,
						(int)yNext - CSSPositionUtils.getSize(supportBounds).height / 2 - CSSPositionUtils.getLocation(supportBounds).y);
					yNext += oncenter;
					break;
			}
			moveDeltas.add(moveDelta);
		}

		return moveDeltas;
	}
}
