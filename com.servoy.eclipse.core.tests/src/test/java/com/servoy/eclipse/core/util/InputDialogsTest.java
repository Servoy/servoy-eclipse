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
package com.servoy.eclipse.core.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.jface.viewers.CheckboxTableViewer;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.ListViewer;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;

import com.servoy.eclipse.core.tests.utils.SwtWidgets;

/**
 * The input dialogs of UIUtils that ask for a name together with a choice (from a combo or a list) or a check box, and the dialog with a
 * group of check boxes: what they show and what they give back. The SWT widgets and the JFace viewers are mocks, so the dialog areas are
 * built and the widgets driven without opening the dialogs.
 */
class InputDialogsTest
{
	private SwtWidgets swt;

	@BeforeEach
	void widgets()
	{
		swt = new SwtWidgets();
	}

	@AfterEach
	void close()
	{
		swt.close();
	}

	@Test
	void theComboDialogShowsTheOptionsAndGivesTheChosenOne()
	{
		String[] options = { "crm", "orders", "invoices" };
		UIUtils.InputAndComboDialog dialog = new UIUtils.InputAndComboDialog(null, "New form", "Form name", "orders_form", null, options,
			"Solution", 1);

		Control area = dialog.createDialogArea(mock(Composite.class));

		assertSame(swt.composites.constructed().get(0), area);
		verify(swt.labels.constructed().get(0)).setText("Solution");
		Combo combo = swt.combos.constructed().get(0);
		verify(combo).setItems(options);
		verify(combo).select(1);
		assertEquals("orders", dialog.getExtendedValue());

		when(Integer.valueOf(combo.getSelectionIndex())).thenReturn(Integer.valueOf(2));
		SwtWidgets.selectionListener(combo).widgetSelected(SwtWidgets.selectionOf(combo));
		assertEquals("invoices", dialog.getExtendedValue());

		when(Integer.valueOf(combo.getSelectionIndex())).thenReturn(Integer.valueOf(-1));
		SwtWidgets.selectionListener(combo).widgetDefaultSelected(SwtWidgets.selectionOf(combo));
		assertNull(dialog.getExtendedValue(), "no option chosen");
	}

	@Test
	void theCheckDialogStartsAsGivenAndFollowsTheCheckBox()
	{
		UIUtils.InputAndCheckDialog dialog = new UIUtils.InputAndCheckDialog(null, "Duplicate", "New name", "orders_copy", null,
			"Also duplicate the methods", true);

		dialog.createDialogArea(mock(Composite.class));

		Button check = swt.buttons.constructed().get(0);
		verify(check).setText("Also duplicate the methods");
		verify(check).setSelection(true);
		assertEquals(Boolean.TRUE, dialog.getExtendedValue());
		when(Boolean.valueOf(check.getSelection())).thenReturn(Boolean.FALSE);
		SwtWidgets.selectionListener(check).widgetSelected(SwtWidgets.selectionOf(check));
		assertEquals(Boolean.FALSE, dialog.getExtendedValue());
	}

	@Test
	void theListDialogShowsTheOptionsAndGivesTheSelectedOne()
	{
		String[] options = { "default", "bootstrap" };
		try (MockedConstruction<ListViewer> viewers = mockConstruction(ListViewer.class,
			(viewer, context) -> when(viewer.getControl()).thenReturn(mock(org.eclipse.swt.widgets.List.class))))
		{
			UIUtils.InputAndListDialog dialog = new UIUtils.InputAndListDialog(null, "New style", "Style name", "orders", null, options,
				"default", "Template");

			dialog.createDialogArea(mock(Composite.class));

			verify(swt.labels.constructed().get(0)).setText("Template");
			ListViewer viewer = viewers.constructed().get(0);
			verify(viewer).setInput(options);
			verify(viewer).setSelection(new StructuredSelection("default"));
			assertEquals("default", dialog.getExtendedValue());

			ArgumentCaptor<ISelectionChangedListener> listener = ArgumentCaptor.forClass(ISelectionChangedListener.class);
			verify(viewer).addSelectionChangedListener(listener.capture());
			when(viewer.getSelection()).thenReturn(new StructuredSelection("bootstrap"));
			listener.getValue().selectionChanged(mock(SelectionChangedEvent.class));
			assertEquals("bootstrap", dialog.getExtendedValue());

			when(viewer.getSelection()).thenReturn(StructuredSelection.EMPTY);
			listener.getValue().selectionChanged(mock(SelectionChangedEvent.class));
			assertNull(dialog.getExtendedValue());
		}
	}

	@Test
	void theListDialogWithoutOptionsIsAPlainInputDialog()
	{
		try (MockedConstruction<ListViewer> viewers = mockConstruction(ListViewer.class))
		{
			UIUtils.InputAndListDialog dialog = new UIUtils.InputAndListDialog(null, "New style", "Style name", "orders", null, null, null,
				"Template");

			dialog.createDialogArea(mock(Composite.class));

			assertTrue(viewers.constructed().isEmpty());
			swt.labels.constructed().forEach(label -> verify(label, org.mockito.Mockito.never()).setText("Template"));
			assertNull(dialog.getExtendedValue());
		}
	}

	@Test
	void theCheckGroupDialogShowsTheOptionsCheckedAsGivenAndGivesTheCheckedOnesOnOk()
	{
		String[] options = { "crm", "orders", "invoices" };
		String[] checked = { "orders" };
		try (MockedConstruction<Table> tables = mockConstruction(Table.class);
			MockedConstruction<CheckboxTableViewer> viewers = mockConstruction(CheckboxTableViewer.class))
		{
			UIUtils.CheckGroupDialog dialog = new UIUtils.CheckGroupDialog(null, "Modules", "Choose the modules", options, checked);
			Shell shell = mock(Shell.class);

			dialog.configureShell(shell);
			dialog.createDialogArea(mock(Composite.class));

			verify(shell).setText("Modules");
			verify(swt.labels.constructed().get(0)).setText("Choose the modules");
			CheckboxTableViewer viewer = viewers.constructed().get(0);
			verify(viewer).setInput(options);
			verify(viewer).setCheckedElements(checked);
			assertNull(dialog.getSelected(), "nothing chosen before ok");

			when(viewer.getCheckedElements()).thenReturn(new Object[] { "crm", "invoices" });
			dialog.okPressed();
			assertArrayEquals(new Object[] { "crm", "invoices" }, dialog.getSelected());
			assertEquals(1, tables.constructed().size());
		}
	}

	@Test
	void radioButtonsShowTheFirstChoiceAndTheOthersAsAdvancedSettings()
	{
		try (MockedConstruction<org.eclipse.ui.forms.widgets.ExpandableComposite> expandables = mockConstruction(
			org.eclipse.ui.forms.widgets.ExpandableComposite.class))
		{
			RadioButtonsDialog dialog = new RadioButtonsDialog(null, java.util.List.of("Install sample data", "Empty database", "No database"),
				"Database");

			dialog.createDialogArea(mock(Composite.class));

			assertEquals(3, swt.buttons.constructed().size());
			Button first = swt.buttons.constructed().get(0);
			Button second = swt.buttons.constructed().get(1);
			Button third = swt.buttons.constructed().get(2);
			verify(first).setText("Install sample data");
			verify(first).setSelection(true);
			verify(second).setText("Empty database");
			verify(third).setText("No database");
			verify(expandables.constructed().get(0)).setText("Show advanced install database settings");
			assertNull(dialog.createButton(mock(Composite.class), org.eclipse.jface.dialogs.IDialogConstants.CANCEL_ID, "Cancel", false),
				"the choice cannot be cancelled");
			assertFalse(dialog.canHandleShellCloseEvent());

			// choosing the third one deselects the other selected one
			when(Boolean.valueOf(third.getSelection())).thenReturn(Boolean.TRUE);
			when(third.getText()).thenReturn("No database");
			when(Boolean.valueOf(first.getSelection())).thenReturn(Boolean.TRUE);
			when(first.getText()).thenReturn("Install sample data");
			dialog.selectionListener.widgetSelected(SwtWidgets.selectionOf(third));

			verify(first).setSelection(false);
			verify(third, org.mockito.Mockito.never()).setSelection(false);
			verify(second, org.mockito.Mockito.never()).setSelection(false);
			verify(first).addSelectionListener(any());
		}
	}
}
