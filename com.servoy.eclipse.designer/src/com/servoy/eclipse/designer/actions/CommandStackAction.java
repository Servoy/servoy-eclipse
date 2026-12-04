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

import java.text.MessageFormat;

import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.actions.ActionFactory;

import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.property.PersistPropertySource;

/**
 * Undo or redo on the command stack of the form editor. The label names the command that is undone or redone; before running, the properties view
 * is refreshed.
 */
public abstract class CommandStackAction extends PartAction
{
	private final String labelPattern;
	private final String tooltipPattern;

	private CommandStackAction(IWorkbenchPart part, String id, String labelPattern, String tooltipPattern, String image, String disabledImage)
	{
		super(part);
		this.labelPattern = labelPattern;
		this.tooltipPattern = tooltipPattern;
		setId(id);
		setText(MessageFormat.format(labelPattern, "").trim());
		setToolTipText(MessageFormat.format(tooltipPattern, "").trim());
		ISharedImages sharedImages = PlatformUI.getWorkbench().getSharedImages();
		setImageDescriptor(sharedImages.getImageDescriptor(image));
		setDisabledImageDescriptor(sharedImages.getImageDescriptor(disabledImage));
	}

	protected abstract Command getStackCommand();

	protected static String getLabelForCommand(Command command)
	{
		if (command == null || command.getLabel() == null)
		{
			return "";
		}
		return command.getLabel();
	}

	@Override
	protected void refresh()
	{
		String label = getLabelForCommand(getStackCommand());
		setToolTipText(MessageFormat.format(tooltipPattern, label).trim());
		setText(MessageFormat.format(labelPattern, label).trim());
		super.refresh();
	}

	public static class Undo extends CommandStackAction
	{
		public Undo(IWorkbenchPart part)
		{
			super(part, ActionFactory.UNDO.getId(), "&Undo {0}", "Undo {0}", ISharedImages.IMG_TOOL_UNDO, ISharedImages.IMG_TOOL_UNDO_DISABLED);
		}

		@Override
		protected boolean calculateEnabled()
		{
			return getCommandStack().canUndo();
		}

		@Override
		protected Command getStackCommand()
		{
			return getCommandStack().getUndoCommand();
		}

		@Override
		public void run()
		{
			PersistPropertySource.refreshPropertiesView();
			getCommandStack().undo();
		}
	}

	public static class Redo extends CommandStackAction
	{
		public Redo(IWorkbenchPart part)
		{
			super(part, ActionFactory.REDO.getId(), "&Redo {0}", "Redo {0}", ISharedImages.IMG_TOOL_REDO, ISharedImages.IMG_TOOL_REDO_DISABLED);
		}

		@Override
		protected boolean calculateEnabled()
		{
			return getCommandStack().canRedo();
		}

		@Override
		protected Command getStackCommand()
		{
			return getCommandStack().getRedoCommand();
		}

		@Override
		public void run()
		{
			PersistPropertySource.refreshPropertiesView();
			getCommandStack().redo();
		}
	}
}
