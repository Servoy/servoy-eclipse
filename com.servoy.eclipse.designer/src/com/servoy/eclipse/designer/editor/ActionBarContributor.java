/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2010 Servoy BV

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
package com.servoy.eclipse.designer.editor;

import org.eclipse.jface.action.IAction;
import org.eclipse.ui.IActionBars;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.actions.ActionFactory;
import org.eclipse.ui.part.EditorActionBarContributor;

import com.servoy.eclipse.designer.actions.DesignerActionRegistry;

/**
 * ActionBarContributor for the form designer: cut, delete, undo, redo, copy, paste and select all of the workbench are handled by the actions of
 * the active design page.
 *
 * @author rgansevles
 */

public class ActionBarContributor extends EditorActionBarContributor
{
	private static final String[] GLOBAL_ACTION_IDS = { ActionFactory.CUT.getId(), ActionFactory.DELETE.getId(), ActionFactory.UNDO.getId(), ActionFactory.REDO
		.getId(), ActionFactory.COPY.getId(), ActionFactory.PASTE.getId(), ActionFactory.SELECT_ALL.getId() };

	public ActionBarContributor()
	{
	}

	@Override
	public void setActiveEditor(IEditorPart editor)
	{
		DesignerActionRegistry editorRegistry = editor.getAdapter(DesignerActionRegistry.class);
		IActionBars bars = getActionBars();
		for (String id : GLOBAL_ACTION_IDS)
		{
			IAction handler = editorRegistry != null ? editorRegistry.getAction(id) : null;
			bars.setGlobalActionHandler(id, handler);
		}
	}
}
