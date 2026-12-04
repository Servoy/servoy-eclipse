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

package com.servoy.eclipse.designer.actions;

import org.eclipse.jface.action.Action;
import org.eclipse.ui.IWorkbenchPart;

import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;

/**
 * Base action of the form editor that works on a workbench part and runs its commands on the command stack of that part (found as adapter of the
 * part).
 * <p>
 * By default the enablement is calculated each time it is asked for; {@link #setLazyEnablementCalculation(boolean)} with false calculates it only on
 * {@link #update()}.
 */
public abstract class PartAction extends Action implements IUpdatableAction
{
	private final IWorkbenchPart workbenchPart;
	private boolean lazyEnablement = true;

	public PartAction(IWorkbenchPart part)
	{
		this.workbenchPart = part;
		init();
	}

	protected abstract boolean calculateEnabled();

	@Override
	public void dispose()
	{
	}

	/**
	 * Executes the command on the command stack of the part, when it can be executed.
	 */
	protected void execute(Command command)
	{
		if (command == null || !command.canExecute())
		{
			return;
		}
		getCommandStack().execute(command);
	}

	protected CommandStack getCommandStack()
	{
		return getWorkbenchPart().getAdapter(CommandStack.class);
	}

	protected IWorkbenchPart getWorkbenchPart()
	{
		return workbenchPart;
	}

	/**
	 * Called from the constructor to set the text, id and images of the action.
	 */
	protected void init()
	{
	}

	@Override
	public boolean isEnabled()
	{
		if (lazyEnablement)
		{
			setEnabled(calculateEnabled());
		}
		return super.isEnabled();
	}

	protected void refresh()
	{
		setEnabled(calculateEnabled());
	}

	public void setLazyEnablementCalculation(boolean value)
	{
		lazyEnablement = value;
	}

	@Override
	public void update()
	{
		refresh();
	}
}
