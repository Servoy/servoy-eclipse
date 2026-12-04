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

import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.runtime.Assert;
import org.eclipse.jface.action.IAction;

/**
 * The actions of a form editor design page by id; the action bar contributor and the outline install them as global action handlers.
 */
public class DesignerActionRegistry
{
	private final Map<String, IAction> actions = new HashMap<>();

	public void registerAction(IAction action)
	{
		Assert.isNotNull(action.getId(), "action must have an ID");
		actions.put(action.getId(), action);
	}

	public IAction getAction(String id)
	{
		return actions.get(id);
	}

	public void dispose()
	{
		for (IAction action : actions.values())
		{
			if (action instanceof IUpdatableAction updatable)
			{
				updatable.dispose();
			}
		}
	}
}
