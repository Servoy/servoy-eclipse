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

package com.servoy.eclipse.designer.rfb.tests.plainjunit.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.Point;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.designer.rfb.endpoint.HeadlessFormTemplateContent;
import com.servoy.eclipse.designer.rfb.tests.plainjunit.utils.RfbTestSolution;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;

/**
 * {@link HeadlessFormTemplateContent}: the form state json and the component specs of the form template page, generated without an editor or
 * client. Besides the requested form the json holds every form nested in it through a form typed property (the forms of the tabs of a tab
 * panel), followed across levels and guarded against forms that contain each other. The solution, its forms and the component specs are real.
 */
class HeadlessFormTemplateContentGenerationTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Solution solution;
	private FlattenedSolution flattened;
	private HeadlessFormTemplateContent content;

	@BeforeAll
	static void loadSpecs()
	{
		RfbTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void unloadSpecs()
	{
		RfbTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		solution = RfbTestSolution.newSolution("sol");
		RfbTestSolution.installApplicationServer(solution);
		content = new HeadlessFormTemplateContent()
		{
			@Override
			protected FlattenedSolution getEditingFlattenedSolution()
			{
				return flattened;
			}

			@Override
			protected WebObjectSpecification getWebObjectSpecification(String typeName)
			{
				return WebComponentSpecProvider.getSpecProviderState().getWebObjectSpecification(typeName);
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		RfbTestSolution.uninstallApplicationServer();
	}

	private Form form(String name) throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, name, null, false, new Dimension(300, 200));
		form.setNavigatorID(Form.NAVIGATOR_NONE);
		return form;
	}

	/** a tab panel on the form whose tabs show the given forms, the first by name and the others by uuid, as the designer stores them */
	private WebComponent tabsTo(Form form, Form... shown) throws Exception
	{
		WebComponent panel = form.createNewWebComponent("panel_" + form.getName(), RfbTestSolution.TABPANEL);
		panel.setLocation(new Point(0, 0));
		panel.setSize(new Dimension(200, 100));
		for (int i = 0; i < shown.length; i++)
		{
			WebCustomType tab = WebCustomType.createNewInstance(panel,
				panel.getPropertyDescription().getProperty("tabs").getType() instanceof org.sablo.specification.property.ICustomType< ? > custom
					? custom.getCustomJSONTypeDefinition() : null,
				"tabs", i);
			tab.setTypeName("tab");
			tab.setProperty("containedForm", i == 0 ? shown[i].getName() : shown[i].getUUID().toString());
		}
		return panel;
	}

	private JSONObject formState(String formName) throws Exception
	{
		flattened = RfbTestSolution.flattened(solution);
		return new JSONObject(content.getFormDataJS(formName, false));
	}

	@Test
	@DisplayName("the form state holds the requested form and the forms of its tabs, by name and by uuid, and the forms nested in those")
	void nestedForms() throws Exception
	{
		Form main = form("main");
		Form orders = form("orders");
		Form items = form("items");
		Form details = form("details");
		form("unrelated");
		tabsTo(main, orders, items);
		tabsTo(items, details);

		JSONObject state = formState("main");

		assertAll(() -> assertTrue(state.has("main"), state.keySet().toString()), () -> assertTrue(state.has("orders"), state.keySet().toString()),
			() -> assertTrue(state.has("items"), state.keySet().toString()), () -> assertTrue(state.has("details"), state.keySet().toString()),
			() -> assertFalse(state.has("unrelated"), state.keySet().toString()));
	}

	@Test
	@DisplayName("forms that show each other in their tabs are each generated once")
	void formsShowingEachOther() throws Exception
	{
		Form first = form("first");
		Form second = form("second");
		tabsTo(first, second);
		tabsTo(second, first);

		JSONObject state = formState("first");

		assertAll(() -> assertTrue(state.has("first")), () -> assertTrue(state.has("second")),
			() -> assertTrue(state.keySet().size() == 2, state.keySet().toString()));
	}

	@Test
	@DisplayName("the component specs hold the components that need client side types, also from nested forms; without such components there are none")
	void componentSpecs() throws Exception
	{
		Form main = form("main");
		Form orders = form("orders");
		Form buttons = form("buttons");
		tabsTo(main, orders);
		tabsTo(orders, buttons);
		buttons.createNewWebComponent("button1", RfbTestSolution.BUTTON);
		flattened = RfbTestSolution.flattened(solution);

		String specs = content.getComponentSpecsJSON("main");
		String onlyButtons = content.getComponentSpecsJSON("buttons");

		assertNotNull(specs);
		JSONObject json = new JSONObject(specs);
		// the button spec has no property with a client side type (custom types, dates, ...), so it adds nothing
		assertAll(() -> assertTrue(json.has(RfbTestSolution.TABPANEL), json.keySet().toString()),
			() -> assertFalse(json.has(RfbTestSolution.BUTTON), json.keySet().toString()),
			() -> org.junit.jupiter.api.Assertions.assertNull(onlyButtons, onlyButtons));
	}
}
