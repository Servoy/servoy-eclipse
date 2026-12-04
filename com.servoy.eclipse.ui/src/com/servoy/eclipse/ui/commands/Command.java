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

/**
 * An undoable change in an editor. A command is executed once and can then be undone and redone; the {@link CommandStack} of the editor keeps the
 * executed commands in order.
 * <p>
 * By default a command can always be executed and undone, redo executes it again and undo does nothing; subclasses override what they change.
 */
public abstract class Command
{
	private String label;

	public Command()
	{
	}

	public Command(String label)
	{
		this.label = label;
	}

	public boolean canExecute()
	{
		return true;
	}

	public boolean canUndo()
	{
		return true;
	}

	public boolean canRedo()
	{
		return canExecute();
	}

	public void execute()
	{
	}

	public void undo()
	{
	}

	public void redo()
	{
		execute();
	}

	/**
	 * Called when the command is removed from the command stack, it will not be executed, undone or redone anymore.
	 */
	public void dispose()
	{
	}

	/**
	 * The text shown for this command, for example in the undo and redo menu items.
	 */
	public String getLabel()
	{
		return label;
	}

	public void setLabel(String label)
	{
		this.label = label;
	}
}
