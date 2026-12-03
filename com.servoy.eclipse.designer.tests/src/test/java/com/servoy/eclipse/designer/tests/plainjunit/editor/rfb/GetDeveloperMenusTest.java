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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;


import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.rfb.GetDeveloperMenus;
import com.servoy.eclipse.developersolution.DeveloperBridge;
import com.servoy.j2db.scripting.solutionmodel.developer.IJSDeveloperBridge;
import com.servoy.j2db.scripting.solutionmodel.developer.JSDeveloperMenu;

/**
 * {@link GetDeveloperMenus}: the form editor page asks which menus a developer solution registered, grouped by where they are shown (on all
 * components, on components of a type, on the form).
 */
class GetDeveloperMenusTest
{
	@AfterEach
	void tearDown()
	{
		DeveloperBridge.menus.clear();
	}

	@Test
	@DisplayName("developer menus are grouped by component type, on all components and on the form, in the order they were added")
	void developerMenus() throws Exception
	{
		DeveloperBridge.menus.put(new JSDeveloperMenu("For all components", IJSDeveloperBridge.LOCATION.getCOMPONENT()), null);
		DeveloperBridge.menus.put(new JSDeveloperMenu("For grids", new String[] { "aggrid-groupingtable", "aggrid-datasettable" }), null);
		DeveloperBridge.menus.put(new JSDeveloperMenu("For tables too", new String[] { "aggrid-groupingtable" }), null);
		DeveloperBridge.menus.put(new JSDeveloperMenu("On the form", IJSDeveloperBridge.LOCATION.getFORM()), null);
		DeveloperBridge.menus.put(
			new JSDeveloperMenu("Everywhere", IJSDeveloperBridge.LOCATION.getFORM() | IJSDeveloperBridge.LOCATION.getCOMPONENT()), null);

		JSONObject menus = (JSONObject)new GetDeveloperMenus().executeMethod("getDeveloperMenus", new JSONObject());

		JSONObject components = menus.getJSONObject("COMPONENT");
		assertAll(() -> assertEquals("[\"For all components\",\"Everywhere\"]", components.getJSONArray("").toString()),
			() -> assertEquals("[\"For grids\",\"For tables too\"]", components.getJSONArray("aggrid-groupingtable").toString()),
			() -> assertEquals("[\"For grids\"]", components.getJSONArray("aggrid-datasettable").toString()),
			() -> assertEquals("[\"On the form\",\"Everywhere\"]", menus.getJSONArray("FORM").toString()));
	}

	@Test
	@DisplayName("without developer menus the answer is empty")
	void noDeveloperMenus() throws Exception
	{
		assertEquals(0, ((JSONObject)new GetDeveloperMenus().executeMethod("getDeveloperMenus", new JSONObject())).length());
	}
}
