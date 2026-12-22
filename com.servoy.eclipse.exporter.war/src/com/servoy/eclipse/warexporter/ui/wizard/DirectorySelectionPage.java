/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2011 Servoy BV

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

package com.servoy.eclipse.warexporter.ui.wizard;

import java.io.File;
import java.util.List;

import org.eclipse.jface.viewers.CheckStateChangedEvent;
import org.eclipse.jface.viewers.CheckboxTableViewer;
import org.eclipse.jface.viewers.ICheckStateListener;
import org.eclipse.jface.viewers.ICheckable;
import org.eclipse.jface.viewers.IStructuredContentProvider;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.jface.wizard.WizardPage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.PlatformUI;

import com.servoy.eclipse.ui.wizards.ICheckBoxView;
import com.servoy.eclipse.ui.wizards.SelectAllButtonsBar;

/**
 *
 * @author jcompagner
 * @since 6.1
 */
public class DirectorySelectionPage extends WizardPage implements ICheckStateListener, ICheckBoxView, IRestoreDefaultPage
{
	public static final String REQUIRED_LABEL = " (required)";

	private final File directory;
	private final List<String> files;
	private final String[] requiredFiles;
	private CheckboxTableViewer checkboxTableViewer;
	private SelectAllButtonsBar selectAllButtons;
	private final boolean selectAll;
	private final boolean includeSubdirectories;

	private final String helpString;

	public DirectorySelectionPage(String pagename, String title, String description, File directory, List<String> files, String[] requiredFiles,
		boolean selectAll)
	{
		this(pagename, title, description, directory, files, requiredFiles, selectAll, false, null);
	}

	public DirectorySelectionPage(String pagename, String title, String description, File directory, List<String> files, String[] requiredFiles,
		boolean selectAll, boolean includeSubdirectories, String helpString)
	{
		super(pagename);
		this.directory = directory;
		this.files = files;
		this.requiredFiles = requiredFiles;
		this.selectAll = selectAll;
		this.includeSubdirectories = includeSubdirectories;
		this.helpString = helpString;
		setTitle(title);
		setDescription(description);
	}

	public void createControl(Composite parent)
	{
		GridLayout gridLayout = new GridLayout();
		Composite container = new Composite(parent, SWT.NONE);
		setControl(container);
		container.setLayout(gridLayout);

		checkboxTableViewer = CheckboxTableViewer.newCheckList(container, SWT.BORDER | SWT.FULL_SELECTION);
		checkboxTableViewer.setContentProvider(new DirectoryContentProvider());
		checkboxTableViewer.setInput(directory);
		gridLayout.numColumns = 2;
		GridData gridData = new GridData();
		gridData.horizontalAlignment = GridData.FILL;
		gridData.verticalAlignment = GridData.FILL;
		gridData.grabExcessVerticalSpace = true;
		gridData.grabExcessHorizontalSpace = true;
		gridData.horizontalSpan = 2;
		checkboxTableViewer.getTable().setLayoutData(gridData);
		checkboxTableViewer.addCheckStateListener(this);
		selectAllButtons = new SelectAllButtonsBar(this, container);
		if (selectAll)
		{
			checkboxTableViewer.setAllChecked(true);
		}
		else
		{
			checkboxTableViewer.setCheckedElements(appendRequiredLabelAndFolderBrackets(files.toArray()));
		}
		if (checkboxTableViewer.getTable().getItemCount() == 0)
		{
			selectAllButtons.disableButtons();
		}
		else
		{
			selectAllButtons.enableAll();
		}
	}


	public void storeInput()
	{
		files.clear();
		String[] checkedElements = removeRequiredLabelAndFolderBrackets(checkboxTableViewer.getCheckedElements());
		for (String el : checkedElements)
			files.add(el);
	}

	public int getCheckboxesNumber()
	{
		return checkboxTableViewer.getTable().getItemCount();
	}

	public boolean hasElements()
	{
		Object[] elements = new DirectoryContentProvider().getElements(this.directory);
		return elements != null && elements.length > 0;
	}

	@Override
	public void dispose()
	{
		super.dispose();
		if (checkboxTableViewer != null) checkboxTableViewer.removeCheckStateListener(this);
	}

	String[] appendRequiredLabelAndFolderBrackets(Object[] fileNames)
	{
		return DirectorySelectionPageLogic.appendRequiredLabelAndFolderBrackets(fileNames, requiredFiles);
	}

	String[] removeRequiredLabelAndFolderBrackets(Object[] fileNames)
	{
		return DirectorySelectionPageLogic.removeRequiredLabelAndFolderBrackets(fileNames, requiredFiles);
	}

	class DirectoryContentProvider implements IStructuredContentProvider
	{
		public void dispose()
		{
		}

		public void inputChanged(Viewer viewer, Object oldInput, Object newInput)
		{
		}

		public Object[] getElements(Object inputElement)
		{
			return DirectorySelectionPageLogic.listElements(inputElement, includeSubdirectories, requiredFiles);
		}
	}

	/*
	 * (non-Javadoc)
	 *
	 * @see org.eclipse.jface.viewers.ICheckStateListener#checkStateChanged(org.eclipse.jface.viewers.CheckStateChangedEvent)
	 */
	@Override
	public void checkStateChanged(CheckStateChangedEvent event)
	{
		ICheckable checkable = event.getCheckable();
		for (String requiredLabel : DirectorySelectionPageLogic.requiredLabelsToCheck(requiredFiles, false))
			if (!checkable.getChecked(requiredLabel)) checkable.setChecked(requiredLabel, true);
		if (DirectorySelectionPageLogic.hasUncheckedItems(checkboxTableViewer.getCheckedElements().length, checkboxTableViewer.getTable().getItemCount()))
		{
			selectAllButtons.enableAll();
		}
		else
		{
			selectAllButtons.disableSelectAll();
		}
	}

	/*
	 * (non-Javadoc)
	 *
	 * @see com.servoy.eclipse.ui.wizards.ICheckBoxView#selectAll()
	 */
	@Override
	public void selectAll()
	{
		checkboxTableViewer.setAllChecked(true);
	}

	/*
	 * (non-Javadoc)
	 *
	 * @see com.servoy.eclipse.ui.wizards.ICheckBoxView#deselectAll()
	 */
	@Override
	public void deselectAll()
	{
		checkboxTableViewer.setAllChecked(false);
		for (String requiredLabel : DirectorySelectionPageLogic.requiredLabelsToCheck(requiredFiles, true))
			checkboxTableViewer.setChecked(requiredLabel, true);
	}

	@Override
	public void restoreDefaults()
	{
		checkboxTableViewer.setAllChecked(true);
		selectAllButtons.enableAll();
		selectAllButtons.disableSelectAll();
	}

	@Override
	public void performHelp()
	{
		if (helpString != null)
		{
			PlatformUI.getWorkbench().getHelpSystem().displayHelp("com.servoy.eclipse.exporter.war." + helpString);
		}
	}
}