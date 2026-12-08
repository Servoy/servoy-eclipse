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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;

import org.eclipse.swt.widgets.Display;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.GetPartStylesHandler;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link GetPartStylesHandler}: the websocket call that gives the browser editor the size of the form and the name and style of every part of the
 * (flattened) form, as json. The form and parts are real; the ui thread runs what it gets at once and the model lookup is a mock.
 */
class GetPartStylesHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<Display> displayStatic;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private Form form;
	private GetPartStylesHandler handler;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 400));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		Display display = mock(Display.class);
		Mockito.doAnswer(i -> {
			i.<Runnable> getArgument(0).run();
			return null;
		}).when(display).syncExec(any());
		displayStatic = Mockito.mockStatic(Display.class);
		displayStatic.when(Display::getDefault).thenReturn(display);
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		handler = new GetPartStylesHandler(editor);
	}

	@AfterEach
	void tearDown()
	{
		displayStatic.close();
		finderStatic.close();
	}

	@Test
	@DisplayName("the result has the width and height of the form and one entry with name and style for each part")
	void partStyles() throws Exception
	{
		form.createNewPart(Part.HEADER, 50);
		form.createNewPart(Part.BODY, 200);

		JSONObject result = (JSONObject)handler.executeMethod("getPartStyles", new JSONObject());

		JSONArray parts = result.getJSONArray("parts");
		assertAll(() -> assertEquals(300, result.getJSONObject("formSize").getInt("width")), () -> assertEquals(2, parts.length()),
			() -> assertNotNull(parts.getJSONObject(0).getString("name")), () -> assertNotNull(parts.getJSONObject(0).getJSONObject("style")),
			() -> assertNotNull(parts.getJSONObject(1).getJSONObject("style")));
	}

	@Test
	@DisplayName("a form without parts gives an empty parts array")
	void noParts() throws Exception
	{
		JSONObject result = (JSONObject)handler.executeMethod("getPartStyles", new JSONObject());

		assertEquals(0, result.getJSONArray("parts").length());
	}
}
