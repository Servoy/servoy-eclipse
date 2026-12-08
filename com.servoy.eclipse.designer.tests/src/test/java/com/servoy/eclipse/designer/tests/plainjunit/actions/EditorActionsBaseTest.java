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

package com.servoy.eclipse.designer.tests.plainjunit.actions;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.action.IAction;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.actions.AbstractEditorActionDelegateHandler;
import com.servoy.eclipse.designer.actions.CommandStackAction;
import com.servoy.eclipse.designer.actions.PartAction;
import com.servoy.eclipse.designer.actions.PartSelectionAction;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.property.PersistPropertySource;

/**
 * The base actions of the form editor: {@link PartAction} (enablement calculated on every ask or only on update, a command run on the stack of
 * the part only when it can execute), {@link PartSelectionAction} (the selection of its provider or of the workbench window),
 * {@link CommandStackAction} (undo and redo with the label of the command on the stack, the properties view refreshed first) and
 * {@link AbstractEditorActionDelegateHandler} (enablement and checked state set on the action when the selection changes, a command run on the
 * stack of the active editor). The command stack is real; the part, the workbench and the actions that need a window are mocks.
 */
class EditorActionsBaseTest
{
	private CommandStack stack;
	private IWorkbenchPart part;
	private MockedStatic<PlatformUI> platformStatic;
	private MockedStatic<PersistPropertySource> propertiesStatic;
	private final List<String> ran = new ArrayList<>();

	@BeforeEach
	void setUp()
	{
		stack = new CommandStack();
		part = Mockito.mock(IWorkbenchPart.class, Mockito.RETURNS_DEEP_STUBS);
		when(part.getAdapter(CommandStack.class)).thenReturn(stack);
		platformStatic = Mockito.mockStatic(PlatformUI.class, Mockito.RETURNS_DEEP_STUBS);
		propertiesStatic = Mockito.mockStatic(PersistPropertySource.class);
		ran.clear();
	}

	@AfterEach
	void tearDown()
	{
		propertiesStatic.close();
		platformStatic.close();
	}

	private Command command(String label, boolean canExecute)
	{
		return new Command(label)
		{
			@Override
			public boolean canExecute()
			{
				return canExecute;
			}

			@Override
			public void execute()
			{
				ran.add("execute " + label);
			}

			@Override
			public void undo()
			{
				ran.add("undo " + label);
			}

			@Override
			public void redo()
			{
				ran.add("redo " + label);
			}
		};
	}

	private static class TestPartAction extends PartAction
	{
		boolean enabled;
		int calculated;

		TestPartAction(IWorkbenchPart part)
		{
			super(part);
		}

		@Override
		protected boolean calculateEnabled()
		{
			calculated++;
			return enabled;
		}

		void run(Command command)
		{
			execute(command);
		}
	}

	@Test
	@DisplayName("by default the enablement is calculated every time it is asked for; with lazy calculation off only on update")
	void partActionEnablement()
	{
		TestPartAction action = new TestPartAction(part);

		action.enabled = true;
		boolean first = action.isEnabled();
		action.enabled = false;
		boolean second = action.isEnabled();
		action.setLazyEnablementCalculation(false);
		action.enabled = true;
		boolean notYet = action.isEnabled();
		action.update();

		assertAll(() -> assertTrue(first), () -> assertFalse(second), () -> assertFalse(notYet), () -> assertTrue(action.isEnabled()));
	}

	@Test
	@DisplayName("a command runs on the stack of the part when it can execute; a command that cannot, and no command, are ignored")
	void partActionExecute()
	{
		TestPartAction action = new TestPartAction(part);

		action.run(command("one", true));
		action.run(command("two", false));
		action.run(null);

		assertAll(() -> assertEquals(List.of("execute one"), ran), () -> assertEquals(1, stack.getCommands().length));
	}

	private static class TestSelectionAction extends PartSelectionAction
	{
		List<Object> seen = new ArrayList<>();

		TestSelectionAction(IWorkbenchPart part)
		{
			super(part);
		}

		@Override
		protected boolean calculateEnabled()
		{
			seen = getSelectedObjects();
			return !seen.isEmpty();
		}
	}

	@Test
	@DisplayName("on update the action takes the selection of its provider and is enabled when something is selected")
	void selectionFromProvider()
	{
		TestSelectionAction action = new TestSelectionAction(part);
		ISelectionProvider provider = mock(ISelectionProvider.class);
		when(provider.getSelection()).thenReturn(new StructuredSelection(List.of("a", "b")));
		action.setSelectionProvider(provider);
		action.setLazyEnablementCalculation(false);

		action.update();

		assertAll(() -> assertEquals(List.of("a", "b"), action.seen), () -> assertTrue(action.isEnabled()));
	}

	@Test
	@DisplayName("without a provider the action takes the selection of the workbench window; a selection that is not structured is empty")
	void selectionFromWindow()
	{
		TestSelectionAction action = new TestSelectionAction(part);
		action.setLazyEnablementCalculation(false);
		when(part.getSite().getWorkbenchWindow().getSelectionService().getSelection()).thenReturn(new StructuredSelection("x"));
		action.update();
		List<Object> structured = action.seen;
		when(part.getSite().getWorkbenchWindow().getSelectionService().getSelection()).thenReturn(new org.eclipse.jface.text.TextSelection(0, 0));
		action.update();

		assertAll(() -> assertEquals(List.of("x"), structured), () -> assertTrue(action.seen.isEmpty()), () -> assertFalse(action.isEnabled()));
	}

	@Test
	@DisplayName("undo is enabled when the stack can undo, shows the label of the command, refreshes the properties view and undoes it")
	void undoAction()
	{
		CommandStackAction undo = new CommandStackAction.Undo(part);
		String initial = undo.getText();
		undo.update();
		boolean enabledEmpty = undo.isEnabled();
		stack.execute(command("move", true));

		undo.update();
		String labelled = undo.getText();
		String tooltip = undo.getToolTipText();
		boolean enabled = undo.isEnabled();
		undo.run();

		assertAll(() -> assertEquals("&Undo", initial), () -> assertFalse(enabledEmpty), () -> assertEquals("&Undo move", labelled),
			() -> assertEquals("Undo move", tooltip), () -> assertTrue(enabled), () -> assertEquals(List.of("execute move", "undo move"), ran));
		propertiesStatic.verify(PersistPropertySource::refreshPropertiesView);
	}

	@Test
	@DisplayName("redo is enabled after an undo, shows the label of the command and redoes it")
	void redoAction()
	{
		CommandStackAction redo = new CommandStackAction.Redo(part);
		stack.execute(command("resize", true));
		redo.update();
		boolean enabledBefore = redo.isEnabled();
		stack.undo();

		redo.update();
		String labelled = redo.getText();
		boolean enabled = redo.isEnabled();
		redo.run();

		assertAll(() -> assertFalse(enabledBefore), () -> assertEquals("&Redo resize", labelled), () -> assertTrue(enabled),
			() -> assertEquals(List.of("execute resize", "undo resize", "redo resize"), ran));
	}

	private class TestHandler extends AbstractEditorActionDelegateHandler
	{
		Command next;
		Boolean checked;

		@Override
		protected Command createCommand()
		{
			return next;
		}

		@Override
		protected CommandStack getCommandStack()
		{
			return stack;
		}

		@Override
		protected Boolean calculateChecked()
		{
			return checked;
		}
	}

	@Test
	@DisplayName("a change of the selection sets the enablement and the checked state on the action; a selection that is not structured is empty")
	void handlerSelectionChanged()
	{
		TestHandler handler = new TestHandler();
		IAction action = mock(IAction.class);
		handler.next = command("one", true);
		handler.checked = Boolean.TRUE;

		handler.selectionChanged(action, new StructuredSelection("a"));
		boolean selected = !handler.getSelection().isEmpty();
		handler.next = null;
		handler.checked = null;
		handler.selectionChanged(action, new org.eclipse.jface.text.TextSelection(0, 0));

		assertAll(() -> assertTrue(selected), () -> assertTrue(handler.getSelection().isEmpty()), () -> assertSame(action, handler.getCurrentAction()));
		verify(action).setEnabled(true);
		verify(action).setEnabled(false);
		verify(action).setChecked(true);
	}

	@Test
	@DisplayName("running the handler runs its command on the stack; a command that cannot execute, or none, is ignored; the result of execute is null")
	void handlerRun()
	{
		TestHandler handler = new TestHandler();
		handler.next = command("one", true);
		Object result = handler.execute();
		handler.next = command("two", false);
		handler.run();
		handler.next = null;
		handler.run(mock(IAction.class));

		assertAll(() -> assertNull(result), () -> assertEquals(List.of("execute one"), ran));
	}

	@Test
	@DisplayName("disposing the handler clears the selection and the action")
	void handlerDispose()
	{
		TestHandler handler = new TestHandler();
		handler.selectionChanged(mock(IAction.class), new StructuredSelection("a"));

		handler.dispose();

		assertAll(() -> assertTrue(handler.getSelection().isEmpty()), () -> assertNull(handler.getCurrentAction()));
	}
}
