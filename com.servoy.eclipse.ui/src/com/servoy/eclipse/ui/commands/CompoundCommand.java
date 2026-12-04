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
import java.util.List;

/**
 * A command made of other commands: they are executed and redone in the order they were added and undone in the reverse order. It can only be
 * executed (or undone, redone) when it has commands and each of them can.
 */
public class CompoundCommand extends Command
{
	private final List<Command> commands = new ArrayList<>();

	public CompoundCommand()
	{
	}

	public CompoundCommand(String label)
	{
		super(label);
	}

	/**
	 * Adds the command; null is ignored.
	 */
	public void add(Command command)
	{
		if (command != null)
		{
			commands.add(command);
		}
	}

	@Override
	public boolean canExecute()
	{
		if (commands.isEmpty()) return false;
		for (Command command : commands)
		{
			if (!command.canExecute()) return false;
		}
		return true;
	}

	@Override
	public boolean canUndo()
	{
		if (commands.isEmpty()) return false;
		for (Command command : commands)
		{
			if (!command.canUndo()) return false;
		}
		return true;
	}

	@Override
	public boolean canRedo()
	{
		if (commands.isEmpty()) return false;
		for (Command command : commands)
		{
			if (!command.canRedo()) return false;
		}
		return true;
	}

	@Override
	public void execute()
	{
		for (Command command : commands)
		{
			command.execute();
		}
	}

	@Override
	public void redo()
	{
		for (Command command : commands)
		{
			command.redo();
		}
	}

	@Override
	public void undo()
	{
		for (int i = commands.size() - 1; i >= 0; i--)
		{
			commands.get(i).undo();
		}
	}

	@Override
	public void dispose()
	{
		for (Command command : commands)
		{
			command.dispose();
		}
	}

	/**
	 * The own label when set, else the label of the first command.
	 */
	@Override
	public String getLabel()
	{
		String label = super.getLabel();
		if (label != null || commands.isEmpty()) return label;
		return commands.get(0).getLabel();
	}

	/**
	 * The commands in the order they were added; the list itself, not a copy.
	 */
	public List<Command> getCommands()
	{
		return commands;
	}

	public Object[] getChildren()
	{
		return commands.toArray();
	}

	public boolean isEmpty()
	{
		return commands.isEmpty();
	}

	public int size()
	{
		return commands.size();
	}

	/**
	 * This command without the compound around a single command: {@link UnexecutableCommand#INSTANCE} when it is empty, the one command when it has
	 * one, else this.
	 */
	public Command unwrap()
	{
		switch (commands.size())
		{
			case 0 :
				return UnexecutableCommand.INSTANCE;
			case 1 :
				return commands.get(0);
			default :
				return this;
		}
	}
}
