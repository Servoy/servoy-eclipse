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

import java.util.List;

/**
 * A compound command that is undone in the same order as it was executed. When undoing one of the commands fails, the ones that were already undone
 * are redone (last first) and the exception is thrown again.
 */
public class ForwardUndoCompoundCommand extends CompoundCommand
{
	public ForwardUndoCompoundCommand()
	{
	}

	public ForwardUndoCompoundCommand(String label)
	{
		super(label);
	}

	@Override
	public void undo()
	{
		List<Command> commands = getCommands();
		int undone = 0;
		try
		{
			for (Command command : commands)
			{
				command.undo();
				undone++;
			}
		}
		catch (RuntimeException e)
		{
			for (int i = undone - 1; i >= 0; i--)
			{
				commands.get(i).redo();
			}
			throw e;
		}
	}
}
