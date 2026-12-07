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

package com.servoy.eclipse.designer.tests.plainjunit.editor.commands;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.DeleteCommand;
import com.servoy.eclipse.designer.editor.commands.FormElementDeleteCommand;
import com.servoy.eclipse.designer.editor.commands.FormElementGroupDeleteCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link DeleteCommand}: the delete of the outline context menu and of the delete key. It is enabled when something that can be deleted is
 * selected (a persist, a persist context or a group) and nothing selected is an inherited element of a super form that is not overridden. A run
 * puts one {@link FormElementDeleteCommand} with all the selected persists, and one {@link FormElementGroupDeleteCommand} with all the selected
 * groups, on the command stack of the editor. The form, its elements and the group are real; the editor and its stack are mocks and the
 * selection is given by the test.
 */
class DeleteCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private WebComponent a;
	private WebComponent b;
	private FormElementGroup group;
	private CommandStack stack;
	private BaseVisualFormEditor editor;
	private final List<Object> selection = new ArrayList<>();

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
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		a = form.createNewWebComponent("a", DesignerTestSolution.BUTTON);
		b = form.createNewWebComponent("b", DesignerTestSolution.BUTTON);
		a.setGroupID("group_1");
		var flattened = DesignerTestSolution.flattened(solution);
		group = new FormElementGroup("group_1", flattened, form);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		stack = mock(CommandStack.class);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		when(editor.getCommandStack()).thenReturn(stack);
		selection.clear();
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private DeleteCommand command(BaseVisualFormEditor forEditor)
	{
		return new DeleteCommand()
		{
			@Override
			protected List<Object> getSelectionList()
			{
				return selection;
			}

			@Override
			protected BaseVisualFormEditor getEditorPart()
			{
				return forEditor;
			}
		};
	}

	@Test
	@DisplayName("a persist, a persist context or a group that is selected makes the command enabled; an empty selection or another object does not")
	void enabled()
	{
		DeleteCommand command = command(editor);
		assertFalse(command.isEnabled());

		selection.add(a);
		assertTrue(command.isEnabled());
		selection.clear();
		selection.add(PersistContext.create(a, form));
		assertTrue(command.isEnabled());
		selection.clear();
		selection.add(group);
		assertTrue(command.isEnabled());
		selection.clear();
		selection.add("not a persist");
		assertFalse(command.isEnabled());
	}

	@Test
	@DisplayName("an inherited element that the form does not override makes the command disabled and it does nothing")
	void inheritedIsReadOnly() throws Exception
	{
		Form base = solution.createNewForm(VALIDATOR, null, "base", null, false, new Dimension(100, 100));
		WebComponent inherited = base.createNewWebComponent("fromBase", DesignerTestSolution.BUTTON);
		form.setExtendsID(base.getUUID().toString());
		selection.add(PersistContext.create(inherited, form));
		DeleteCommand command = command(editor);

		assertFalse(command.isEnabled());
		assertNull(command.execute(null));

		verify(stack, never()).execute(org.mockito.ArgumentMatchers.any());
	}

	@Test
	@DisplayName("the selected persists go in one delete command and the selected groups in one group delete command")
	void deletesPersistsAndGroups() throws Exception
	{
		selection.add(a);
		selection.add(PersistContext.create(b, form));
		selection.add(group);
		selection.add("ignored");

		assertNull(command(editor).execute(null));

		ArgumentCaptor<Command> commands = ArgumentCaptor.forClass(Command.class);
		verify(stack, times(2)).execute(commands.capture());
		FormElementDeleteCommand delete = assertInstanceOf(FormElementDeleteCommand.class, commands.getAllValues().get(0));
		assertAll(() -> assertEquals(List.of(a, b), List.of(delete.getPersists())),
			() -> assertInstanceOf(FormElementGroupDeleteCommand.class, commands.getAllValues().get(1)));
	}

	@Test
	@DisplayName("only persists or only groups put only the matching command on the stack")
	void onlyOneKind() throws Exception
	{
		selection.add(a);
		command(editor).execute(null);
		verify(stack, times(1)).execute(org.mockito.ArgumentMatchers.any(FormElementDeleteCommand.class));

		selection.clear();
		selection.add(group);
		command(editor).execute(null);
		verify(stack, times(1)).execute(org.mockito.ArgumentMatchers.any(FormElementGroupDeleteCommand.class));
	}

	@Test
	@DisplayName("without an active editor nothing is deleted")
	void noEditor() throws Exception
	{
		selection.add(a);

		assertNull(command(null).execute(null));

		verify(stack, never()).execute(org.mockito.ArgumentMatchers.any());
	}
}
