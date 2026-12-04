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

package com.servoy.eclipse.designer.editor.commands;

import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;

import com.servoy.eclipse.core.elements.IFieldPositioner;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.dialogs.LeafnodesSelectionFilter;
import com.servoy.eclipse.ui.dialogs.RelationContentProvider;
import com.servoy.eclipse.ui.dialogs.TreePatternFilter;
import com.servoy.eclipse.ui.dialogs.TreeSelectDialog;
import com.servoy.eclipse.ui.labelproviders.RelatedFormsLabelProvider;
import com.servoy.eclipse.ui.labelproviders.SolutionContextDelegateLabelProvider;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.property.RelatedFormsContentProvider;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.TabPanel;

/**
 * Place TabPanel Wizard: asks for the forms (related or not) of the tabs and places a tab panel with them on the form; when a tab panel is
 * selected in the editor, the tabs are added to that tab panel instead.
 */
public class PlaceTabpanelWizard extends PlaceElementWizard
{
	private final ISelectionProvider selectionProvider;

	public PlaceTabpanelWizard(BaseVisualFormEditor editorPart, IFieldPositioner fieldPositioner, ISelectionProvider selectionProvider)
	{
		super(editorPart, fieldPositioner, VisualFormEditor.REQ_PLACE_TAB);
		this.selectionProvider = selectionProvider;
	}

	/**
	 * The tab panel when exactly one is selected, else the form.
	 */
	@Override
	protected IPersist getTarget()
	{
		ISelection selection = selectionProvider == null ? null : selectionProvider.getSelection();
		if (selection instanceof StructuredSelection && ((StructuredSelection)selection).size() == 1)
		{
			Object selectedElement = ((StructuredSelection)selection).getFirstElement();
			if (selectedElement instanceof PersistContext)
			{
				selectedElement = ((PersistContext)selectedElement).getPersist();
			}
			if (selectedElement instanceof TabPanel)
			{
				return (TabPanel)selectedElement;
			}
		}
		return super.getTarget();
	}

	@Override
	protected Command createCommand(IPersist target, DataRequest request)
	{
		if (target instanceof TabPanel)
		{
			// add tabs to the existing tab panel
			return new FormPlaceElementCommand(application, (TabPanel)target, request.getData(), request.getType(), request.getExtendedData(), null, null,
				null, null);
		}
		return super.createCommand(target, request);
	}

	@Override
	protected DataRequest createRequest(IPersist target)
	{
		Form form = (Form)getContext(IRepository.FORMS);
		if (form == null)
		{
			return null;
		}

		RelatedFormsContentProvider contentProvider = new RelatedFormsContentProvider(form)
		{
			@Override
			public Object[] getElements(Object inputElement)
			{
				Object[] initialElements = super.getElements(inputElement);
				Object[] modifiedElements = new Object[initialElements.length + 1];
				modifiedElements[0] = RelationContentProvider.NONE;
				System.arraycopy(initialElements, 0, modifiedElements, 1, initialElements.length);
				return modifiedElements;
			}

			@Override
			public boolean hasChildren(Object element)
			{
				return super.hasChildren(element) && !RelationContentProvider.NONE.equals(element);
			}
		};
		TreeSelectDialog dialog = new TreeSelectDialog(getShell(), true, true, TreePatternFilter.FILTER_LEAFS, contentProvider,
			new SolutionContextDelegateLabelProvider(RelatedFormsLabelProvider.INSTANCE, form), null, new LeafnodesSelectionFilter(contentProvider),
			SWT.MULTI, getDialogTitle(), form, null, false, TreeSelectDialog.TAB_DIALOG, null, false);
		dialog.open();

		if (dialog.getReturnCode() == Window.CANCEL)
		{
			return null;
		}

		return new DataRequest(getRequestType(), ((IStructuredSelection)dialog.getSelection()).toArray());
	}

	protected String getDialogTitle()
	{
		return "Select tabpanel form";
	}
}
