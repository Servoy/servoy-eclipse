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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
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
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.CreateComponentHandler;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link CreateComponentHandler}: what the form editor sends when the user drops an element from the palette. The request is read into the
 * options of a create component command that goes on the command stack of the editor, and the created element is selected. A drop on the form
 * while a container is zoomed in does nothing; the names "component", "template" and "*" open the add dialog instead of creating anything;
 * a menu element asks which component it is for. The form and specs are real; the editor, the selection, the model lookup and the dialogs are
 * mocks or the answers of the test.
 */
class CreateComponentHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Form form;
	private BaseVisualFormEditor editor;
	private RfbVisualFormEditorDesignPage page;
	private CommandStack stack;
	private ISelectionProvider selection;
	private CreateComponentHandler handler;
	private final List<String> addCommands = new ArrayList<>();
	private WebObjectSpecification chosenSpec;
	private int specDialogs;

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
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		page = mock(RfbVisualFormEditorDesignPage.class);
		when(editor.getGraphicaleditor()).thenReturn(page);
		stack = mock(CommandStack.class);
		when(editor.getCommandStack()).thenReturn(stack);
		selection = mock(ISelectionProvider.class);
		handler = new CreateComponentHandler(editor, selection)
		{
			@Override
			protected void runInUIThread(Runnable runnable)
			{
				runnable.run();
			}

			@Override
			protected void executeAddContainerCommand(String name)
			{
				addCommands.add(name);
			}

			@Override
			protected WebObjectSpecification selectMenuSpec(List<WebObjectSpecification> specs)
			{
				specDialogs++;
				return chosenSpec;
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private JSONObject drop(String name)
	{
		return new JSONObject().put("name", name).put("x", 10).put("y", 20);
	}

	@Test
	@DisplayName("a drop of a component puts one create component command on the stack of the editor and does not open the add dialog")
	void dropComponent()
	{
		assertNull(handler.executeMethod("createComponent", drop(DesignerTestSolution.BUTTON)));

		ArgumentCaptor<Command> command = ArgumentCaptor.forClass(Command.class);
		verify(stack).execute(command.capture());
		assertAll(() -> assertTrue(command.getValue().getClass().getSimpleName().equals("CreateComponentCommand")), () -> assertEquals(List.of(), addCommands),
			() -> assertEquals(0, specDialogs));
	}

	@Test
	@DisplayName("a drop directly on the form while a container is zoomed in does nothing; with a drop target it is handled")
	void zoomedIn()
	{
		when(page.getShowedContainer()).thenReturn(mock(com.servoy.j2db.persistence.LayoutContainer.class));

		handler.executeMethod("createComponent", drop(DesignerTestSolution.BUTTON));
		verify(stack, never()).execute(any());

		handler.executeMethod("createComponent",
			drop(DesignerTestSolution.BUTTON).put("dropTargetUUID", com.servoy.j2db.util.PersistIdentifier.fromSimpleUUID(com.servoy.j2db.util.UUID.randomUUID()).toJSONString()));
		verify(stack).execute(any());
	}

	@Test
	@DisplayName("the names component, template and * run the add command and create nothing")
	void addCommand()
	{
		handler.executeMethod("createComponent", drop("component"));
		handler.executeMethod("createComponent", drop("template"));
		handler.executeMethod("createComponent", drop("*"));

		assertEquals(List.of("component", "template", "*"), addCommands);
		verify(stack, never()).execute(any());
	}

	@Test
	@DisplayName("a menu element that the user cancels creates nothing; one without a menu is not asked for")
	void menuCancelled()
	{
		chosenSpec = null;

		assertNull(handler.executeMethod("createComponent", drop("servoymenu-main")));

		assertAll(() -> assertEquals(1, specDialogs), () -> assertEquals(List.of(), addCommands));
		verify(stack, never()).execute(any());
	}

	@Test
	@DisplayName("a drop with no name still goes through the create component command; the selection is only set when the command produced one")
	void noName()
	{
		handler.executeMethod("createComponent", new JSONObject().put("x", 1).put("y", 2));

		verify(stack).execute(any());
		verify(selection, never()).setSelection(any(ISelection.class));
	}
}
