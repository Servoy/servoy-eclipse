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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;

import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.MoveCommand;
import com.servoy.eclipse.designer.editor.commands.MoveDownCommand;
import com.servoy.eclipse.designer.editor.commands.MoveUpCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ChangeParentCommand;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link MoveUpCommand} and {@link MoveDownCommand}: move the selected element of a responsive form one place up or down among its siblings, which
 * are ordered by their position. The command is only enabled for a single selected element that has a sibling in that direction, and it
 * puts one {@link ChangeParentCommand} on the command stack of the editor. The form and its containers are real; the editor, its stack and the
 * selection are mocks.
 */
class MoveUpDownCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Form form;
	private LayoutContainer first;
	private LayoutContainer second;
	private LayoutContainer third;
	private CommandStack stack;
	private BaseVisualFormEditor editor;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		form.setResponsiveLayout(true);
		first = container(1);
		second = container(2);
		third = container(3);
		stack = mock(CommandStack.class);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		when(editor.getCommandStack()).thenReturn(stack);
	}

	private LayoutContainer container(int position) throws Exception
	{
		LayoutContainer container = form.createNewLayoutContainer();
		container.setLocation(new Point(position, position));
		return container;
	}

	private ISelectionProvider selection(Object... selected)
	{
		ISelectionProvider provider = mock(ISelectionProvider.class);
		when(provider.getSelection()).thenReturn(new StructuredSelection(selected));
		return provider;
	}

	@Test
	@DisplayName("move up is enabled for every element but the first, move down for every element but the last")
	void enabled()
	{
		assertAll(() -> assertFalse(new MoveUpCommand(editor, selection(first)).isEnabled()),
			() -> assertTrue(new MoveUpCommand(editor, selection(second)).isEnabled()), () -> assertTrue(new MoveUpCommand(editor, selection(third)).isEnabled()),
			() -> assertTrue(new MoveDownCommand(editor, selection(first)).isEnabled()),
			() -> assertTrue(new MoveDownCommand(editor, selection(second)).isEnabled()),
			() -> assertFalse(new MoveDownCommand(editor, selection(third)).isEnabled()));
	}

	@Test
	@DisplayName("with no selection or with more than one selected element the commands are disabled")
	void notSingleSelection()
	{
		assertAll(() -> assertFalse(new MoveUpCommand(editor, selection()).isEnabled()),
			() -> assertFalse(new MoveDownCommand(editor, selection(first, second)).isEnabled()));
	}

	@Test
	@DisplayName("a persist context of the selection is unwrapped to its persist")
	void persistContextSelection()
	{
		assertTrue(new MoveUpCommand(editor, selection(PersistContext.create(second, form))).isEnabled());
	}

	@Test
	@DisplayName("moving a middle element puts one change parent command on the stack of the editor, from the service and from the handler")
	void movesMiddle() throws Exception
	{
		MoveCommand up = new MoveUpCommand(editor, selection(second));
		MoveCommand down = new MoveDownCommand(editor, selection(second));

		assertNull(up.executeMethod("responsive_move_up", new JSONObject()));
		assertNull(down.execute());

		ArgumentCaptor<Command> commands = ArgumentCaptor.forClass(Command.class);
		verify(stack, org.mockito.Mockito.times(2)).execute(commands.capture());
		assertAll(() -> assertInstanceOf(ChangeParentCommand.class, commands.getAllValues().get(0)),
			() -> assertInstanceOf(ChangeParentCommand.class, commands.getAllValues().get(1)));
	}

	@Test
	@DisplayName("moving the first element up or the last element down does nothing")
	void edgesDoNothing()
	{
		new MoveUpCommand(editor, selection(first)).execute();
		new MoveDownCommand(editor, selection(third)).execute();

		verify(stack, never()).execute(org.mockito.ArgumentMatchers.any());
	}

	@Test
	@DisplayName("a selected element that is not a child of a persist the command can sort gives nothing")
	void noSelectedParent()
	{
		IPersist notInForm = mock(LayoutContainer.class);

		assertFalse(new MoveUpCommand(editor, selection(notInForm)).isEnabled());
	}
}
