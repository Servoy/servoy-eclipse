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

import java.util.EventObject;

/**
 * A change of a {@link CommandStack}: the detail is one of the PRE_ or POST_ constants of the stack, the command is the one executed, undone or
 * redone (null for a flush or save mark).
 */
public class CommandStackEvent extends EventObject
{
	private final Command command;
	private final int detail;

	public CommandStackEvent(CommandStack stack, Command command, int detail)
	{
		super(stack);
		this.command = command;
		this.detail = detail;
	}

	public Command getCommand()
	{
		return command;
	}

	public int getDetail()
	{
		return detail;
	}

	public final boolean isPreChangeEvent()
	{
		return (detail & CommandStack.PRE_MASK) != 0;
	}

	public final boolean isPostChangeEvent()
	{
		return (detail & CommandStack.POST_MASK) != 0;
	}
}
