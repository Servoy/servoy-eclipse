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

package com.servoy.eclipse.ui.tests.plainjunit.commands;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.commands.CommandStackEvent;
import com.servoy.eclipse.ui.commands.CompoundCommand;
import com.servoy.eclipse.ui.commands.ForwardUndoCompoundCommand;
import com.servoy.eclipse.ui.commands.UnexecutableCommand;

/**
 * The undo framework of the editors: the command stack keeps executed commands to undo and redo, marks the saved state and tells its listeners
 * before and after each change; compound commands run their commands in order and undo them in reverse (forward for the forward undo compound).
 */
class CommandStackTest
{
	/** a command that records what was called on it in a shared log */
	private static final class Recording extends Command
	{
		private final String name;
		private final List<String> log;
		boolean executable = true;
		boolean undoable = true;
		boolean failUndo;

		Recording(String name, List<String> log)
		{
			super(name);
			this.name = name;
			this.log = log;
		}

		@Override
		public boolean canExecute()
		{
			return executable;
		}

		@Override
		public boolean canUndo()
		{
			return undoable;
		}

		@Override
		public void execute()
		{
			log.add("execute " + name);
		}

		@Override
		public void redo()
		{
			log.add("redo " + name);
		}

		@Override
		public void undo()
		{
			if (failUndo) throw new IllegalStateException("undo " + name);
			log.add("undo " + name);
		}

		@Override
		public void dispose()
		{
			log.add("dispose " + name);
		}
	}

	@Test
	@DisplayName("executed commands are undone last first and redone; executing a new command throws away what could be redone")
	void undoRedo()
	{
		List<String> log = new ArrayList<>();
		CommandStack stack = new CommandStack();
		Recording a = new Recording("a", log);
		Recording b = new Recording("b", log);
		Recording c = new Recording("c", log);

		stack.execute(a);
		stack.execute(b);
		Command toUndo = stack.getUndoCommand();
		stack.undo();
		Command toRedo = stack.getRedoCommand();
		boolean canRedoBefore = stack.canRedo();
		stack.redo();
		stack.undo();
		stack.execute(c);

		assertAll(() -> assertSame(b, toUndo), () -> assertSame(b, toRedo), () -> assertTrue(canRedoBefore),
			() -> assertEquals(List.of("execute a", "execute b", "undo b", "redo b", "undo b", "dispose b", "execute c"), log),
			() -> assertFalse(stack.canRedo()), () -> assertNull(stack.getRedoCommand()), () -> assertArrayEquals(new Object[] { a, c }, stack.getCommands()));
	}

	@Test
	@DisplayName("a null command or one that cannot be executed is ignored; undo and redo do nothing when they cannot")
	void ignored()
	{
		List<String> log = new ArrayList<>();
		CommandStack stack = new CommandStack();
		Recording notExecutable = new Recording("x", log);
		notExecutable.executable = false;
		Recording notUndoable = new Recording("y", log);
		notUndoable.undoable = false;

		stack.execute(null);
		stack.execute(notExecutable);
		stack.undo();
		stack.redo();
		stack.execute(notUndoable);
		stack.undo();

		assertAll(() -> assertEquals(List.of("execute y"), log), () -> assertFalse(stack.canUndo()), () -> assertSame(notUndoable, stack.getUndoCommand()),
			() -> assertNull(new CommandStack().getUndoCommand()));
	}

	@Test
	@DisplayName("the stack is dirty when the commands that can be undone differ from the saved ones; a saved state that was redoable is gone after a new command")
	void dirty()
	{
		List<String> log = new ArrayList<>();
		CommandStack stack = new CommandStack();
		boolean cleanAtStart = !stack.isDirty();
		stack.execute(new Recording("a", log));
		boolean dirtyAfterExecute = stack.isDirty();
		stack.markSaveLocation();
		boolean cleanAfterSave = !stack.isDirty();
		stack.undo();
		boolean dirtyAfterUndo = stack.isDirty();
		stack.redo();
		boolean cleanAfterRedo = !stack.isDirty();
		stack.undo();
		stack.execute(new Recording("b", log));
		stack.undo();

		assertAll(() -> assertTrue(cleanAtStart), () -> assertTrue(dirtyAfterExecute), () -> assertTrue(cleanAfterSave), () -> assertTrue(dirtyAfterUndo),
			() -> assertTrue(cleanAfterRedo), () -> assertTrue(stack.isDirty(), "the saved state cannot be reached anymore"));
	}

	@Test
	@DisplayName("flush disposes all commands and makes the empty stack the saved state")
	void flush()
	{
		List<String> log = new ArrayList<>();
		CommandStack stack = new CommandStack();
		stack.execute(new Recording("a", log));
		stack.execute(new Recording("b", log));
		stack.undo();

		stack.flush();

		assertAll(() -> assertEquals(List.of("execute a", "execute b", "undo b", "dispose b", "dispose a"), log), () -> assertFalse(stack.isDirty()),
			() -> assertFalse(stack.canUndo()), () -> assertFalse(stack.canRedo()), () -> assertEquals(0, stack.getCommands().length));
	}

	@Test
	@DisplayName("with an undo limit the oldest commands are disposed")
	void undoLimit()
	{
		List<String> log = new ArrayList<>();
		CommandStack stack = new CommandStack();
		stack.setUndoLimit(2);
		Recording a = new Recording("a", log);
		Recording b = new Recording("b", log);
		Recording c = new Recording("c", log);
		stack.execute(a);
		stack.execute(b);
		stack.execute(c);

		assertAll(() -> assertEquals(2, stack.getUndoLimit()), () -> assertArrayEquals(new Object[] { b, c }, stack.getCommands()),
			() -> assertTrue(log.contains("dispose a")));
	}

	@Test
	@DisplayName("event listeners are told before and after each change, stack listeners after the content changed; removed listeners are not told")
	void listeners()
	{
		List<String> events = new ArrayList<>();
		List<String> changes = new ArrayList<>();
		CommandStack stack = new CommandStack();
		Recording a = new Recording("a", new ArrayList<>());
		com.servoy.eclipse.ui.commands.CommandStackEventListener eventListener = (CommandStackEvent event) -> events
			.add(event.getDetail() + (event.isPreChangeEvent() ? " pre " : "") + (event.isPostChangeEvent() ? " post " : "") +
				(event.getCommand() == null ? "-" : event.getCommand().getLabel()));
		com.servoy.eclipse.ui.commands.CommandStackListener changeListener = event -> changes.add(String.valueOf(event.getSource() == stack));
		stack.addCommandStackEventListener(eventListener);
		stack.addCommandStackListener(changeListener);

		stack.execute(a);
		stack.undo();
		stack.redo();
		stack.markSaveLocation();
		stack.flush();
		stack.removeCommandStackEventListener(eventListener);
		stack.removeCommandStackListener(changeListener);
		stack.execute(new Recording("b", new ArrayList<>()));

		assertAll(() -> assertEquals(List.of("1 pre a", "8 post a", "4 pre a", "32 post a", "2 pre a", "16 post a", "128 pre -", "512 post -", "64 pre -",
			"256 post -"), events), () -> assertEquals(List.of("true", "true", "true", "true", "true"), changes));
	}

	@Test
	@DisplayName("a compound command runs its commands in order, undoes them in reverse and can only run when all of them can")
	void compound()
	{
		List<String> log = new ArrayList<>();
		Recording a = new Recording("a", log);
		Recording b = new Recording("b", log);
		CompoundCommand compound = new CompoundCommand();
		compound.add(a);
		compound.add(null);
		compound.add(b);

		compound.execute();
		compound.undo();
		compound.redo();
		compound.dispose();
		b.undoable = false;
		boolean canUndoWithOne = compound.canUndo();
		a.executable = false;

		assertAll(() -> assertEquals(List.of("execute a", "execute b", "undo b", "undo a", "redo a", "redo b", "dispose a", "dispose b"), log),
			() -> assertFalse(canUndoWithOne), () -> assertFalse(compound.canExecute()), () -> assertFalse(compound.canRedo()),
			() -> assertEquals("a", compound.getLabel()), () -> assertEquals(2, compound.size()), () -> assertSame(compound, compound.unwrap()),
			() -> assertArrayEquals(new Object[] { a, b }, compound.getChildren()), () -> assertFalse(compound.isEmpty()));
	}

	@Test
	@DisplayName("an empty compound cannot run and unwraps to the unexecutable command; one command unwraps to that command; an own label wins")
	void compoundEdges()
	{
		CompoundCommand empty = new CompoundCommand();
		CompoundCommand single = new CompoundCommand("own");
		Recording a = new Recording("a", new ArrayList<>());
		single.add(a);

		assertAll(() -> assertFalse(empty.canExecute()), () -> assertFalse(empty.canUndo()), () -> assertFalse(empty.canRedo()),
			() -> assertNull(empty.getLabel()), () -> assertTrue(empty.isEmpty()), () -> assertSame(UnexecutableCommand.INSTANCE, empty.unwrap()),
			() -> assertFalse(UnexecutableCommand.INSTANCE.canExecute()), () -> assertFalse(UnexecutableCommand.INSTANCE.canUndo()),
			() -> assertSame(a, single.unwrap()), () -> assertEquals("own", single.getLabel()), () -> assertTrue(single.canRedo()));
	}

	@Test
	@DisplayName("a forward undo compound undoes in execution order; when an undo fails the undone ones are redone and the failure is thrown")
	void forwardUndo()
	{
		List<String> log = new ArrayList<>();
		ForwardUndoCompoundCommand compound = new ForwardUndoCompoundCommand("forward");
		Recording a = new Recording("a", log);
		Recording b = new Recording("b", log);
		Recording c = new Recording("c", log);
		compound.add(a);
		compound.add(b);
		compound.add(c);

		compound.undo();
		List<String> ordered = new ArrayList<>(log);
		log.clear();
		c.failUndo = true;
		IllegalStateException failure = assertThrows(IllegalStateException.class, compound::undo);

		assertAll(() -> assertEquals(List.of("undo a", "undo b", "undo c"), ordered), () -> assertEquals(List.of("undo a", "undo b", "redo b", "redo a"), log),
			() -> assertEquals("undo c", failure.getMessage()), () -> assertEquals("forward", compound.getLabel()));
	}

	@Test
	@DisplayName("a plain command can run and be undone, redo executes it again and the label can be set")
	void plainCommand()
	{
		List<String> log = new ArrayList<>();
		Command command = new Command()
		{
			@Override
			public void execute()
			{
				log.add("execute");
			}
		};
		command.setLabel("label");
		command.redo();
		command.undo();
		command.dispose();

		assertAll(() -> assertTrue(command.canExecute()), () -> assertTrue(command.canUndo()), () -> assertTrue(command.canRedo()),
			() -> assertEquals(List.of("execute"), log), () -> assertEquals("label", command.getLabel()));
	}
}
