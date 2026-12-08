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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb.actions.handlers;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;

import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ExecuteDeveloperMenu;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.developersolution.DeveloperBridge;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.BaseComponent;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.scripting.FunctionDefinition;
import com.servoy.j2db.scripting.solutionmodel.developer.JSDeveloperMenu;

/**
 * {@link ExecuteDeveloperMenu}: the websocket call that runs a developer menu that a solution registered, from the context menu of the browser editor.
 * A menu for the form runs on the editing form; a menu for components runs on the selected components of the form when the menu has no component names
 * (it is for all), when a selected component is not a web component, or when the type of the first selected web component is one of the menu's names.
 * The menu is found by its text; an unknown menu, or a call without the form flag and name, does nothing. The editor is a mock that gets the call;
 * the form and components are real.
 */
class ExecuteDeveloperMenuTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private BaseVisualFormEditor editor;
	private Form form;
	private WebComponent button;
	private FunctionDefinition callback;

	@BeforeAll
	static void loadSpecs()
	{
		DesignerTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void unloadSpecs()
	{
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingPersist(form.getUUID())).thenReturn(form);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		editor = mock(BaseVisualFormEditor.class);
		callback = mock(FunctionDefinition.class);
		DeveloperBridge.menus.clear();
	}

	@AfterEach
	void tearDown()
	{
		DeveloperBridge.menus.clear();
		finderStatic.close();
	}

	private ExecuteDeveloperMenu handler(Object... selected)
	{
		ISelectionProvider provider = mock(ISelectionProvider.class);
		when(provider.getSelection()).thenReturn(new StructuredSelection(selected));
		return new ExecuteDeveloperMenu(editor, form.getUUID(), provider);
	}

	private JSONObject call(boolean isForm, String name)
	{
		return new JSONObject().put("isForm", isForm).put("name", name);
	}

	@Test
	@DisplayName("a menu for the form runs on the editing form, with no components")
	void formMenu() throws Exception
	{
		DeveloperBridge.menus.put(new JSDeveloperMenu("Fix form", 0), callback);

		Object result = handler().executeMethod("executeDeveloperMenu", call(true, "Fix form"));

		assertNull(result);
		verify(editor).executeDeveloperMenuCommand(Mockito.eq(callback), Mockito.argThat(forms -> forms.length == 1 && forms[0] == form),
			Mockito.argThat(components -> components.length == 0));
	}

	@Test
	@DisplayName("a menu without component names runs on the selected components of the form")
	void componentMenuForAll() throws Exception
	{
		DeveloperBridge.menus.put(new JSDeveloperMenu("Fix component", new String[0]), callback);

		handler(PersistContext.create(button, form)).executeMethod("executeDeveloperMenu", call(false, "Fix component"));

		verify(editor).executeDeveloperMenuCommand(Mockito.eq(callback), Mockito.argThat(forms -> forms[0] == form),
			Mockito.argThat((BaseComponent[] components) -> components.length == 1 && components[0] == button));
	}

	@Test
	@DisplayName("a menu with component names runs only when the type of the first selected component is one of them")
	void componentMenuForType() throws Exception
	{
		String type = button.getTypeName();
		DeveloperBridge.menus.put(new JSDeveloperMenu("Buttons only", new String[] { type }), callback);
		DeveloperBridge.menus.put(new JSDeveloperMenu("Tabs only", new String[] { "other-type" }), mock(FunctionDefinition.class));

		handler(PersistContext.create(button, form)).executeMethod("executeDeveloperMenu", call(false, "Buttons only"));
		handler(PersistContext.create(button, form)).executeMethod("executeDeveloperMenu", call(false, "Tabs only"));

		verify(editor).executeDeveloperMenuCommand(Mockito.eq(callback), any(), any());
		verify(editor, Mockito.times(1)).executeDeveloperMenuCommand(any(), any(), any());
	}

	@Test
	@DisplayName("an unknown menu, or a call without the form flag or the name, does nothing")
	void nothingToRun() throws Exception
	{
		DeveloperBridge.menus.put(new JSDeveloperMenu("Fix form", 0), callback);

		handler().executeMethod("executeDeveloperMenu", call(true, "Unknown"));
		handler().executeMethod("executeDeveloperMenu", new JSONObject().put("name", "Fix form"));
		handler().executeMethod("executeDeveloperMenu", new JSONObject().put("isForm", true));

		verify(editor, never()).executeDeveloperMenuCommand(any(), any(), any());
	}
}
