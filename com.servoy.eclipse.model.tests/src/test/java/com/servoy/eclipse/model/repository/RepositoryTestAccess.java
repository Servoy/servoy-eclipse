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

package com.servoy.eclipse.model.repository;

import org.json.JSONObject;

/**
 * Test-side bridge to package-private members of com.servoy.eclipse.model.repository, so plainjunit tests need no reflection (this
 * bundle is a fragment of com.servoy.eclipse.model, so this class shares the package).
 */
public final class RepositoryTestAccess
{
	private RepositoryTestAccess()
	{
	}

	/** puts the comments that were in a script file (json array text) on a persist, the way the deserializer does when it reads a script file */
	public static void setExtraDocComments(com.servoy.j2db.persistence.AbstractBase persist, String commentsJsonArray)
	{
		persist.putCustomProperty(new String[] { SolutionDeserializer.EXTRA_DOC_COMMENTS }, commentsJsonArray);
	}

	/** @see SolutionSerializer#normalizeFormComponentChildCustomProperties(JSONObject) */
	public static JSONObject normalizeFormComponentChildCustomProperties(JSONObject jsonValue)
	{
		return SolutionSerializer.normalizeFormComponentChildCustomProperties(jsonValue);
	}
}
