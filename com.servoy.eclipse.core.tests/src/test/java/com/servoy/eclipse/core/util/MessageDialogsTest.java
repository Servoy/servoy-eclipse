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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.core.tests.utils.SwtWidgets;

/**
 * The message dialogs with an extra field (a text, an option combo, a check box): what they show and what they give back after they are
 * closed. The SWT widgets are mocks, so the dialogs are not opened; their custom areas are built and the widgets driven.
 */
class MessageDialogsTest
{
	private static final String[] OK_CANCEL = { "OK", "Cancel" };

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
	void theButtonsOfAServoyMessageDialogFollowItsKind()
	{
		assertArrayEquals(new String[] { IDialogConstants.OK_LABEL }, ServoyMessageDialog.getButtonLabels(MessageDialog.ERROR));
		assertArrayEquals(new String[] { IDialogConstants.OK_LABEL }, ServoyMessageDialog.getButtonLabels(MessageDialog.INFORMATION));
		assertArrayEquals(new String[] { IDialogConstants.OK_LABEL }, ServoyMessageDialog.getButtonLabels(MessageDialog.WARNING));
		assertArrayEquals(new String[] { IDialogConstants.OK_LABEL, IDialogConstants.CANCEL_LABEL },
			ServoyMessageDialog.getButtonLabels(MessageDialog.CONFIRM));
		assertArrayEquals(new String[] { IDialogConstants.YES_LABEL, IDialogConstants.NO_LABEL },
			ServoyMessageDialog.getButtonLabels(MessageDialog.QUESTION));
		assertArrayEquals(new String[] { IDialogConstants.YES_LABEL, IDialogConstants.NO_LABEL, IDialogConstants.CANCEL_LABEL },
			ServoyMessageDialog.getButtonLabels(MessageDialog.QUESTION_WITH_CANCEL));
		assertThrows(IllegalArgumentException.class, () -> ServoyMessageDialog.getButtonLabels(MessageDialog.NONE));
	}

	@Test
	void aTextFieldDialogShowsTheDefaultTextSelectedAndGivesTheTypedText()
	{
		TextFieldDialog dialog = new TextFieldDialog(null, "Name", null, "The name", MessageDialog.NONE, OK_CANCEL, "orders");

		Object area = dialog.createCustomArea(mock(Composite.class));
		Text text = swt.texts.constructed().get(0);
		assertSame(text, area);
		verify(text).setText("orders");
		verify(text).selectAll();
		when(text.getText()).thenReturn("customers");
		dialog.close();

		assertEquals("customers", dialog.getSelectedText());
	}

	@Test
	void aTextAreaIsHigherAndAnEmptyDefaultIsNotSelected()
	{
		TextFieldDialog dialog = new TextFieldDialog(null, "Notes", null, "The notes", MessageDialog.NONE, OK_CANCEL, "", true);

		dialog.createCustomArea(mock(Composite.class));

		Text text = swt.texts.constructed().get(0);
		verify(text, never()).selectAll();
		ArgumentCaptor<Object> layoutData = ArgumentCaptor.forClass(Object.class);
		verify(text).setLayoutData(layoutData.capture());
		assertEquals(300, ((GridData)layoutData.getValue()).heightHint);
	}

	@Test
	void aTextFieldDialogThatWasNeverShownGivesNoText()
	{
		TextFieldDialog dialog = new TextFieldDialog(null, "Name", null, "The name", MessageDialog.NONE, OK_CANCEL);

		dialog.close();

		assertNull(dialog.getSelectedText());
	}

	@Test
	void anOptionDialogShowsTheOptionsAndGivesTheChosenOne()
	{
		String[] options = { "crm", "orders", "invoices" };
		OptionDialog dialog = new OptionDialog(null, "Solution", null, "Choose", MessageDialog.NONE, OK_CANCEL, 0, options, 1);

		dialog.createCustomArea(mock(Composite.class));
		Combo combo = swt.combos.constructed().get(0);
		verify(combo).setItems(options);
		verify(combo).select(1);
		verify(combo).setVisibleItemCount(UIUtils.COMBO_VISIBLE_ITEM_COUNT);
		assertEquals(-1, dialog.getSelectedOption(), "nothing chosen while the dialog is open");
		when(Integer.valueOf(combo.getSelectionIndex())).thenReturn(Integer.valueOf(2));
		when(combo.getText()).thenReturn("invoices");
		dialog.close();

		assertEquals(2, dialog.getSelectedOption());
		assertEquals("invoices", dialog.getSelectedText());
	}

	@Test
	void anOptionDialogWithoutItsAreaGivesNoOption()
	{
		OptionDialog dialog = new OptionDialog(null, "Solution", null, "Choose", MessageDialog.NONE, OK_CANCEL, 0, new String[] { "crm" }, 0,
			SWT.DROP_DOWN);

		dialog.close();

		assertEquals(-1, dialog.getSelectedOption());
		assertNull(dialog.getSelectedText());
	}

	@Test
	void theCheckBoxOfAMessageDialogStartsAsGivenAndFollowsTheUser()
	{
		UIUtils.MessageAndCheckBoxDialog dialog = new UIUtils.MessageAndCheckBoxDialog(null, "Warning", null, "Shared with another provider",
			"Do not show again", true, MessageDialog.NONE, new String[] { "Change", "Ignore" }, 0);
		Composite parent = mock(Composite.class);

		assertSame(parent, dialog.createCustomArea(parent));
		Button checkBox = swt.buttons.constructed().get(0);
		verify(checkBox).setText("Do not show again");
		verify(checkBox).setSelection(true);
		assertTrue(dialog.isChecked());

		when(Boolean.valueOf(checkBox.getSelection())).thenReturn(Boolean.FALSE);
		SwtWidgets.selectionListener(checkBox).widgetSelected(SwtWidgets.selectionOf(checkBox));
		assertFalse(dialog.isChecked());

		when(Boolean.valueOf(checkBox.getSelection())).thenReturn(Boolean.TRUE);
		SwtWidgets.selectionListener(checkBox).widgetDefaultSelected(SwtWidgets.selectionOf(checkBox));
		assertTrue(dialog.isChecked());
		verify(swt.labels.constructed().get(0)).setBackground(any());
	}
}
