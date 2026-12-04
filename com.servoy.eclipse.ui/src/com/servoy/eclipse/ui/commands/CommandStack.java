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

package com.servoy.eclipse.ui.commands;

import java.util.ArrayList;
import java.util.EventObject;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The undo and redo history of an editor. {@link #execute(Command)} runs a command and makes it the one to undo; undo moves it to the redo side,
 * redo moves it back, and executing a new command clears what could be redone. The editor is dirty when the number of commands that can be undone
 * differs from the one at the last {@link #markSaveLocation()}.
 * <p>
 * Event listeners are told before and after each change (the PRE_ and POST_ details); stack listeners are told after the content changed.
 */
public class CommandStack
{
	public static final int PRE_EXECUTE = 1;
	public static final int PRE_REDO = 2;
	public static final int PRE_UNDO = 4;
	public static final int POST_EXECUTE = 8;
	public static final int POST_REDO = 16;
	public static final int POST_UNDO = 32;
	public static final int PRE_FLUSH = 64;
	public static final int PRE_MARK_SAVE = 128;
	public static final int POST_FLUSH = 256;
	public static final int POST_MARK_SAVE = 512;

	public static final int PRE_MASK = PRE_EXECUTE | PRE_UNDO | PRE_REDO | PRE_FLUSH | PRE_MARK_SAVE;
	public static final int POST_MASK = POST_EXECUTE | POST_UNDO | POST_REDO | POST_FLUSH | POST_MARK_SAVE;

	private final List<CommandStackEventListener> eventListeners = new CopyOnWriteArrayList<>();
	private final List<CommandStackListener> listeners = new CopyOnWriteArrayList<>();

	/** the commands that can be undone, the last one on top */
	private final List<Command> undoable = new ArrayList<>();
	/** the commands that can be redone, the last one on top */
	private final List<Command> redoable = new ArrayList<>();
	/** the size of the undoable list at the last save, -1 when that state cannot be reached anymore */
	private int saveLocation = 0;
	private int undoLimit = 0;

	public void addCommandStackEventListener(CommandStackEventListener listener)
	{
		eventListeners.add(listener);
	}

	public void removeCommandStackEventListener(CommandStackEventListener listener)
	{
		eventListeners.remove(listener);
	}

	public void addCommandStackListener(CommandStackListener listener)
	{
		listeners.add(listener);
	}

	public void removeCommandStackListener(CommandStackListener listener)
	{
		listeners.remove(listener);
	}

	/**
	 * Executes the command and keeps it to be undone; a null command or one that cannot be executed is ignored.
	 */
	public void execute(Command command)
	{
		if (command == null || !command.canExecute()) return;
		clear(redoable);
		fireEvent(command, PRE_EXECUTE);
		try
		{
			command.execute();
			if (undoLimit > 0)
			{
				while (undoable.size() >= undoLimit)
				{
					undoable.remove(0).dispose();
					if (saveLocation > -1) saveLocation--;
				}
			}
			if (saveLocation > undoable.size())
			{
				// the saved state was one that could be redone, it is gone now
				saveLocation = -1;
			}
			undoable.add(command);
			fireChanged();
		}
		finally
		{
			fireEvent(command, POST_EXECUTE);
		}
	}

	public boolean canUndo()
	{
		return !undoable.isEmpty() && top(undoable).canUndo();
	}

	public boolean canRedo()
	{
		return !redoable.isEmpty() && top(redoable).canRedo();
	}

	public void undo()
	{
		if (!canUndo()) return;
		Command command = undoable.remove(undoable.size() - 1);
		fireEvent(command, PRE_UNDO);
		try
		{
			command.undo();
			redoable.add(command);
			fireChanged();
		}
		finally
		{
			fireEvent(command, POST_UNDO);
		}
	}

	public void redo()
	{
		if (!canRedo()) return;
		Command command = redoable.remove(redoable.size() - 1);
		fireEvent(command, PRE_REDO);
		try
		{
			command.redo();
			undoable.add(command);
			fireChanged();
		}
		finally
		{
			fireEvent(command, POST_REDO);
		}
	}

	/**
	 * The command that undo would undo, null when there is none.
	 */
	public Command getUndoCommand()
	{
		return undoable.isEmpty() ? null : top(undoable);
	}

	/**
	 * The command that redo would redo, null when there is none.
	 */
	public Command getRedoCommand()
	{
		return redoable.isEmpty() ? null : top(redoable);
	}

	/**
	 * All commands of the stack: the ones that can be undone from the oldest, then the ones that can be redone from the next one to redo.
	 */
	public Object[] getCommands()
	{
		List<Command> all = new ArrayList<>(undoable);
		for (int i = redoable.size() - 1; i >= 0; i--)
		{
			all.add(redoable.get(i));
		}
		return all.toArray();
	}

	/**
	 * Removes and disposes all commands; the empty stack is the saved state.
	 */
	public void flush()
	{
		fireEvent(null, PRE_FLUSH);
		clear(redoable);
		clear(undoable);
		saveLocation = 0;
		fireChanged();
		fireEvent(null, POST_FLUSH);
	}

	public void dispose()
	{
		clear(undoable);
		clear(redoable);
	}

	public boolean isDirty()
	{
		return undoable.size() != saveLocation;
	}

	public void markSaveLocation()
	{
		fireEvent(null, PRE_MARK_SAVE);
		saveLocation = undoable.size();
		fireChanged();
		fireEvent(null, POST_MARK_SAVE);
	}

	/**
	 * At most this many commands are kept to be undone, the oldest are disposed; 0 (the default) keeps all.
	 */
	public void setUndoLimit(int undoLimit)
	{
		this.undoLimit = undoLimit;
	}

	public int getUndoLimit()
	{
		return undoLimit;
	}

	private static Command top(List<Command> commands)
	{
		return commands.get(commands.size() - 1);
	}

	private static void clear(List<Command> commands)
	{
		while (!commands.isEmpty())
		{
			commands.remove(commands.size() - 1).dispose();
		}
	}

	protected void fireChanged()
	{
		EventObject event = new EventObject(this);
		for (CommandStackListener listener : listeners)
		{
			listener.commandStackChanged(event);
		}
	}

	protected void fireEvent(Command command, int detail)
	{
		CommandStackEvent event = new CommandStackEvent(this, command, detail);
		for (CommandStackEventListener listener : eventListeners)
		{
			listener.stackChanged(event);
		}
	}
}
