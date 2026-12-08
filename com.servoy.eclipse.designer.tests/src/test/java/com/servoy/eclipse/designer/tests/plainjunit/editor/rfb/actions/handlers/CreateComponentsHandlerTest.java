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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.widgets.Display;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.CreateComponentsHandler;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link CreateComponentsHandler}: the websocket call that creates several components in one step, when the user drops a group from the palette. The
 * components of the call are created one after the other on the form, as one command on the command stack of the editor; the model is told about all of
 * them and they become the selection of the editor. A call without components creates nothing and leaves the selection alone. The form, specs and the
 * command stack are real; the ui thread runs what it gets at once, and the editor, the model and the selection provider are mocks.
 */
class CreateComponentsHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<Display> displayStatic;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private IDeveloperServoyModel model;
	private Form form;
	private CommandStack stack;
	private ISelectionProvider selection;
	private CreateComponentsHandler handler;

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
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel finderModel = mock(IServoyModel.class);
		when(finderModel.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(finderModel);
		model = mock(IDeveloperServoyModel.class);
		ServoyModelManager.setModelForTests(model);
		Display display = mock(Display.class);
		Mockito.doAnswer(i -> {
			i.<Runnable> getArgument(0).run();
			return null;
		}).when(display).asyncExec(any());
		displayStatic = Mockito.mockStatic(Display.class);
		displayStatic.when(Display::getDefault).thenReturn(display);
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		stack = new CommandStack();
		when(editor.getCommandStack()).thenReturn(stack);
		selection = mock(ISelectionProvider.class);
		handler = new CreateComponentsHandler(editor, selection);
	}

	@AfterEach
	void tearDown()
	{
		displayStatic.close();
		finderStatic.close();
		ServoyModelManager.setModelForTests(null);
	}

	private static JSONObject component(String spec, int x, int y)
	{
		return new JSONObject().put("name", spec).put("x", x).put("y", y);
	}

	private int elements()
	{
		return form.getAllObjectsAsList().size();
	}

	@Test
	@DisplayName("every component of the call is created on the form, as one command; the model is told and the new elements are selected")
	void createsAll()
	{
		JSONObject args = new JSONObject().put("components",
			new JSONArray().put(component(DesignerTestSolution.BUTTON, 10, 10)).put(component(DesignerTestSolution.BUTTON, 10, 50)));

		Object result = handler.executeMethod("createComponents", args);

		ArgumentCaptor<ISelection> selected = ArgumentCaptor.forClass(ISelection.class);
		verify(selection).setSelection(selected.capture());
		assertAll(() -> assertNull(result), () -> assertEquals(2, elements()), () -> assertEquals(1, stack.getCommands().length),
			() -> assertEquals(2, ((IStructuredSelection)selected.getValue()).size()));
		verify(model).firePersistsChanged(Mockito.eq(false), Mockito.argThat(list -> list.size() == 2));
	}

	@Test
	@DisplayName("undo deletes the created components again")
	void undo()
	{
		JSONObject args = new JSONObject().put("components", new JSONArray().put(component(DesignerTestSolution.BUTTON, 10, 10)));
		handler.executeMethod("createComponents", args);
		assertEquals(1, elements());

		stack.undo();

		assertEquals(0, elements());
	}

	@Test
	@DisplayName("a call without components creates nothing, tells nobody and leaves the selection alone")
	void noComponents()
	{
		handler.executeMethod("createComponents", new JSONObject());

		assertAll(() -> assertEquals(0, elements()), () -> assertFalse(stack.canUndo() && elements() > 0));
		verify(selection, never()).setSelection(any(ISelection.class));
		verify(model, never()).firePersistsChanged(Mockito.anyBoolean(), any());
	}
}
