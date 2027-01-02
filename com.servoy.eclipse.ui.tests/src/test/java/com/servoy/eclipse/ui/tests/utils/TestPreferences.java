/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.tests.utils;

import org.eclipse.core.internal.preferences.EclipsePreferences;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;

/**
 * A preference node that lives in memory only: {@link EclipsePreferences} without a parent and without storage, so get/put/remove and the
 * listeners work without the OSGi preferences service. flush() and sync() do nothing.
 */
@SuppressWarnings("restriction")
public final class TestPreferences extends EclipsePreferences
{
	public TestPreferences()
	{
		super(null, "test");
	}

	@Override
	protected boolean isAlreadyLoaded(IEclipsePreferences node)
	{
		return true;
	}

	@Override
	protected void load()
	{
		// nothing is stored
	}

	@Override
	protected void save()
	{
		// nothing is stored
	}

	@Override
	public void flush()
	{
		// nothing is stored
	}

	@Override
	public void sync()
	{
		// nothing is stored
	}
}
