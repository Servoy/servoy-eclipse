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
package com.servoy.eclipse.ui.views.solutionexplorer.actions;


import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.ui.IWorkbenchWizard;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.node.UserNodeType;
import com.servoy.eclipse.ui.wizards.NewFormWizard;
import com.servoy.j2db.persistence.Form;

/**
 * Action for opening the new form wizard. It is only enabled on the active solution node if there is an active solution.
 *
 * @author acostescu
 */
public class OpenNewFormWizardAction extends OpenWizardAction implements ISelectionChangedListener
{
	private Form newForm;
	private boolean openDesigner = true;
	private final boolean testForm;

	public OpenNewFormWizardAction()
	{
		this(true, true);
	}

	public OpenNewFormWizardAction(boolean openDesigner, boolean saveDirtyEditors)
	{
		this(openDesigner, saveDirtyEditors, false);
	}

	/**
	 * @param testForm if true, the action creates a test form (saved under the 'tests/forms' folder of the solution) and is enabled on the TESTS and TEST_FORMS nodes.
	 */
	public OpenNewFormWizardAction(boolean openDesigner, boolean saveDirtyEditors, boolean testForm)
	{
		super(NewFormWizard.class, Activator.loadImageDescriptorFromBundle("new_form_wizard.png"), testForm ? "Create test form" : "Create new form",
			saveDirtyEditors);
		this.openDesigner = openDesigner;
		this.testForm = testForm;
	}

	public void selectionChanged(SelectionChangedEvent event)
	{
		IStructuredSelection sel = (IStructuredSelection)event.getSelection();
		boolean state = (sel.size() == 1);
		if (state)
		{
			SimpleUserNode node = (SimpleUserNode)sel.getFirstElement();
			UserNodeType type = node.getType();
			if (testForm) state = type == UserNodeType.TESTS || type == UserNodeType.TEST_FORMS;
			else state = (type == UserNodeType.FORMS || type == UserNodeType.TABLE || type == UserNodeType.INMEMORY_DATASOURCE || type == UserNodeType.VIEW ||
				type == UserNodeType.SOLUTION || type == UserNodeType.WORKING_SET);
			// a new form can only be created on a partition that is not hidden in developer
			if (type == UserNodeType.PARTITION) state = (node.getAppearenceFlags() & SimpleUserNode.TEXT_GRAYED_OUT) == 0;
		}
		setEnabled(state);
	}

	@Override
	public boolean isEnabled()
	{
		// if not active solution then it is not enabled
		if (ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject() == null)
		{
			return false;
		}
		else return super.isEnabled();
	}

	@Override
	public void handleWizardReturnValue(IWorkbenchWizard wizard)
	{
		super.handleWizardReturnValue(wizard);
		newForm = ((NewFormWizard)wizard).getForm();
	}

	@Override
	public void initWizard(IWorkbenchWizard wizard)
	{
		super.initWizard(wizard);
		((NewFormWizard)wizard).setOpenDesigner(openDesigner);
	}

	/**
	 * @return the newForm
	 */
	public Form getNewForm()
	{
		return newForm;
	}
}
