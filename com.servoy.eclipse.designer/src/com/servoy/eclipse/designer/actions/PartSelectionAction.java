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

import java.util.Collections;
import java.util.List;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.IWorkbenchPart;

/**
 * Action of the form editor that works on a selection. On {@link #update()} it takes the selection of its selection provider, or of the workbench
 * window when it has none, and recalculates its enablement.
 */
public abstract class PartSelectionAction extends PartAction
{
	private ISelectionProvider provider;
	private ISelection selection;

	public PartSelectionAction(IWorkbenchPart part)
	{
		super(part);
	}

	@Override
	public void dispose()
	{
		this.selection = StructuredSelection.EMPTY;
		super.dispose();
	}

	@SuppressWarnings("unchecked")
	protected List<Object> getSelectedObjects()
	{
		if (!(getSelection() instanceof IStructuredSelection))
		{
			return Collections.emptyList();
		}
		return ((IStructuredSelection)getSelection()).toList();
	}

	protected ISelection getSelection()
	{
		return selection;
	}

	protected void handleSelectionChanged()
	{
		refresh();
	}

	protected void setSelection(ISelection selection)
	{
		this.selection = selection;
		handleSelectionChanged();
	}

	public void setSelectionProvider(ISelectionProvider provider)
	{
		this.provider = provider;
	}

	@Override
	public void update()
	{
		if (provider != null)
		{
			setSelection(provider.getSelection());
		}
		else
		{
			setSelection(getWorkbenchPart().getSite().getWorkbenchWindow().getSelectionService().getSelection());
		}
	}
}
