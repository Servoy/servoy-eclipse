/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2014 Servoy BV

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

package com.servoy.eclipse.designer.editor.rfb;

import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Menu;

/**
 * When the browser editor has to refresh. A change that needs a refresh while the editor is hidden is remembered and done when the editor becomes
 * visible again: a full refresh (reload of the url) wins over a palette refresh. While visible the refresh is done at once.
 */
public class RfbRefreshState
{
	public enum RefreshType
	{
		NO_REFRESH, FULL_REFRESH, PALETTE_REFRESH;
	}

	private boolean hidden = false;
	private RefreshType pending = RefreshType.NO_REFRESH;

	/** a change that needs a full refresh; returns what to do now */
	public RefreshType fullRefreshWanted()
	{
		if (!hidden) return RefreshType.FULL_REFRESH;
		pending = RefreshType.FULL_REFRESH;
		return RefreshType.NO_REFRESH;
	}

	/** a change that needs a refresh of the palette; returns what to do now */
	public RefreshType paletteRefreshWanted()
	{
		if (!hidden) return RefreshType.PALETTE_REFRESH;
		if (pending != RefreshType.FULL_REFRESH) pending = RefreshType.PALETTE_REFRESH;
		return RefreshType.NO_REFRESH;
	}

	/** the editor became visible; returns the refresh that was waiting, if any */
	public RefreshType shown()
	{
		RefreshType result = pending;
		pending = RefreshType.NO_REFRESH;
		hidden = false;
		return result;
	}

	/** the editor was hidden */
	public void hidden()
	{
		hidden = true;
	}

	/**
	 * The refresh that a change of the first changed persist needs: the style files and the variants of a solution need a full refresh, a menu a
	 * palette refresh, anything else none.
	 */
	public static RefreshType persistChangeRefresh(Object persist)
	{
		if (persist instanceof Media mediaFile)
		{
			String name = mediaFile.getName();
			if (name.equals("variants.json") || name.endsWith(".less") || name.endsWith(".css")) return RefreshType.FULL_REFRESH;
			return RefreshType.NO_REFRESH;
		}
		if (persist instanceof Menu) return RefreshType.PALETTE_REFRESH;
		return RefreshType.NO_REFRESH;
	}
}
