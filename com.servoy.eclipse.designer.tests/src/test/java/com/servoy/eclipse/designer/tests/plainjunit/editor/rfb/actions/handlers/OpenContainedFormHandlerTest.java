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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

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
import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.GhostHandler;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.OpenContainedFormHandler;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;

/**
 * {@link OpenContainedFormHandler}: a double click on a tab of a tab panel in the form editor opens the form shown in that tab in its own design
 * editor. The form is found by the uuid in the form typed property of the tab. The solution, forms and tabs are real; the model lookup and
 * the editor are mocks, and opening a form is recorded.
 */
class OpenContainedFormHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Form form;
	private Form shown;
	private WebComponent panel;
	private OpenContainedFormHandler handler;
	private final List<Form> opened = new ArrayList<>();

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
		shown = solution.createNewForm(VALIDATOR, null, "shown", null, false, new Dimension(100, 100));
		panel = form.createNewWebComponent("panel", DesignerTestSolution.TABPANEL);
		panel.setLocation(new Point(10, 10));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		handler = new OpenContainedFormHandler(editor)
		{
			@Override
			protected void runInUIThread(Runnable runnable)
			{
				runnable.run();
			}

			@Override
			protected boolean openForm(Form toOpen)
			{
				opened.add(toOpen);
				return true;
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private String tabWith(Object containedForm) throws Exception
	{
		WebCustomType tab = AddContainerCommand.addCustomType(panel, "tabs", "tab_1", -1, null);
		tab.setProperty("containedForm", containedForm);
		return GhostHandler.getGhostPersistIdentifier(panel, tab).toJSONString();
	}

	@Test
	@DisplayName("the form named by the form property of the tab opens in its design editor")
	void opensForm() throws Exception
	{
		String id = tabWith(shown.getUUID().toString());

		assertNull(handler.executeMethod("openContainedForm", new JSONObject().put("uuid", id)));

		assertEquals(List.of(shown), opened);
	}

	@Test
	@DisplayName("a tab whose form property holds no form, a missing form property or an unknown uuid opens nothing")
	void opensNothing() throws Exception
	{
		String id = tabWith(com.servoy.j2db.util.UUID.randomUUID().toString());

		handler.executeMethod("openContainedForm", new JSONObject().put("uuid", id));
		handler.executeMethod("openContainedForm", new JSONObject().put("uuid",
			com.servoy.j2db.util.PersistIdentifier.fromSimpleUUID(com.servoy.j2db.util.UUID.randomUUID()).toJSONString()));
		handler.executeMethod("openContainedForm", new JSONObject());

		assertEquals(List.of(), opened);
	}
}
