/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.editors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.resource.PersistEditorInput;
import com.servoy.eclipse.ui.tests.utils.EditorHarness;
import com.servoy.eclipse.ui.tests.utils.UiTestFixture;
import com.servoy.eclipse.ui.tests.utils.UiTestSolution;
import com.servoy.base.persistence.constants.IValueListConstants;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.persistence.ValueList;
import com.servoy.j2db.util.UUID;

/**
 * {@link ValueListEditor} (and its base {@link PersistEditor}) opened on a real SWT display through the {@link EditorHarness}, on a real
 * value list of an in-memory solution.
 */
class ValueListEditorTest
{
	private UiTestFixture ui;
	private UiTestSolution sol;
	private EditorHarness<ValueListEditor> harness;
	private ValueList valueList;

	@BeforeEach
	void createSolution() throws Exception
	{
		ui = new UiTestFixture();
		sol = new UiTestSolution(ui, "shop");
		valueList = sol.solution().createNewValueList(sol.nameValidator(), "countries");
		valueList.setValueListType(IValueListConstants.CUSTOM_VALUES);
		valueList.setCustomValues("Netherlands|NL\nBelgium|BE");
		valueList.clearChanged();
	}

	@AfterEach
	void close()
	{
		if (harness != null) harness.close();
		sol.close();
		ui.close();
	}

	private ValueListEditor open() throws Exception
	{
		harness = new EditorHarness<>(ui, new ValueListEditor(), new PersistEditorInput("countries", "shop", valueList.getUUID()));
		return harness.editor();
	}

	private List<Text> texts()
	{
		return UiTestFixture.findAll(harness.shell(), Text.class);
	}

	private Button button(String text)
	{
		return UiTestFixture.findAll(harness.shell(), Button.class).stream().filter(b -> text.equals(b.getText())).findFirst()
			.orElseThrow(() -> new AssertionError("no button " + text));
	}

	@Test
	void showsTheValueList() throws Exception
	{
		ValueListEditor editor = open();

		assertSame(valueList, editor.getValueList());
		assertEquals("countries", editor.getPartName());
		assertEquals("shop.countries", editor.getTitleToolTip());
		assertEquals("countries", texts().get(0).getText());
		assertEquals("Netherlands|NL\nBelgium|BE", texts().get(1).getText().replace("\r\n", "\n"));
		assertTrue(button("Custom Values").getSelection());
		assertFalse(button("Table Values").getSelection());
		assertFalse(button("Related Values").getSelection());
		assertFalse(button("Global method").getSelection());
	}

	@Test
	void customValuesWithoutTypesGetTextTypesAndMakeTheEditorDirty() throws Exception
	{
		ValueListEditor editor = open();

		assertEquals(IColumnTypes.TEXT, valueList.getDisplayValueType());
		assertEquals(IColumnTypes.TEXT, valueList.getRealValueType());
		assertTrue(editor.isDirty());
		assertTrue(ui.dialogTitles().isEmpty(), "a valid valuelist shows no warning: " + ui.dialogTitles());
	}

	@Test
	void aValueListWithTypesIsNotDirty() throws Exception
	{
		withTypes();

		assertFalse(open().isDirty());
	}

	private void withTypes()
	{
		valueList.setDisplayValueType(IColumnTypes.TEXT);
		valueList.setRealValueType(IColumnTypes.TEXT);
		valueList.clearChanged();
	}

	private void select(Button radio)
	{
		harness.inRealm(() -> {
			radio.setSelection(true);
			radio.notifyListeners(SWT.Selection, new Event());
		});
		harness.pump();
	}

	@Test
	void choosingTableValuesMakesItADatabaseValueList() throws Exception
	{
		withTypes();
		ValueListEditor editor = open();

		select(button("Table Values"));

		assertEquals(IValueListConstants.DATABASE_VALUES, valueList.getValueListType());
		assertEquals(null, valueList.getCustomValues());
		assertTrue(editor.isDirty());
		assertTrue(button("Table Values").getSelection());
		assertFalse(button("Custom Values").getSelection());
	}

	@Test
	void choosingGlobalMethodClearsTheCustomValues() throws Exception
	{
		withTypes();
		open();

		select(button("Global method"));

		assertEquals(IValueListConstants.GLOBAL_METHOD_VALUES, valueList.getValueListType());
		assertEquals(null, valueList.getCustomValues());
		assertTrue(button("Global method").getSelection());
	}

	@Test
	void choosingCustomValuesAgainTurnsLazyLoadingOff() throws Exception
	{
		valueList.setValueListType(IValueListConstants.GLOBAL_METHOD_VALUES);
		valueList.setLazyLoading(true);
		withTypes();
		open();

		select(button("Custom Values"));

		assertEquals(IValueListConstants.CUSTOM_VALUES, valueList.getValueListType());
		assertFalse(valueList.getLazyLoading());
	}

	@Test
	void savingStoresTheValueListInTheProject() throws Exception
	{
		ValueListEditor editor = open();

		harness.inRealm(() -> editor.doSave(null));

		verify(sol.project()).saveEditingSolutionNodes(new IPersist[] { valueList }, true);
		assertTrue(ui.dialogTitles().isEmpty(), "saving a valid valuelist shows no dialog: " + ui.dialogTitles());
	}

	@Test
	void savingWithoutANameIsRefused() throws Exception
	{
		ValueListEditor editor = open();
		harness.inRealm(() -> texts().get(0).setText(""));
		IProgressMonitor monitor = mock(IProgressMonitor.class);

		harness.inRealm(() -> editor.doSave(monitor));

		assertEquals(List.of("Error while saving"), ui.dialogTitles());
		verify(monitor).setCanceled(true);
		verify(sol.project(), never()).saveEditingSolutionNodes(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean());
	}

	@Test
	void aMobileSolutionOnlyAllowsCustomValues() throws Exception
	{
		sol.solution().getSolutionMetaData().setSolutionType(SolutionMetaData.MOBILE);
		doReturn(Boolean.TRUE).when(ui.model()).isActiveSolutionMobile();
		valueList.setValueListType(IValueListConstants.GLOBAL_METHOD_VALUES);
		withTypes();

		open();

		assertEquals(IValueListConstants.CUSTOM_VALUES, valueList.getValueListType());
		assertFalse(button("Table Values").isEnabled());
		assertFalse(button("Related Values").isEnabled());
		assertFalse(button("Global method").isEnabled());
		assertTrue(button("Custom Values").isEnabled());
	}

	@Test
	void theEditorRegistersAsPersistListenerAndUnregistersOnClose() throws Exception
	{
		ValueListEditor editor = open();
		verify(ui.model()).addPersistChangeListener(false, editor);

		harness.close();

		verify(ui.model()).removePersistChangeListener(false, editor);
	}

	@Test
	void anInputOfAnotherSolutionIsRejected()
	{
		PersistEditorInput input = new PersistEditorInput("countries", "other", valueList.getUUID());

		assertThrows(IllegalArgumentException.class, () -> new EditorHarness<>(ui, new ValueListEditor(), input));
	}

	@Test
	void anInputOfAnUnknownPersistIsRejected()
	{
		PersistEditorInput input = new PersistEditorInput("countries", "shop", UUID.randomUUID());

		assertThrows(IllegalArgumentException.class, () -> new EditorHarness<>(ui, new ValueListEditor(), input));
	}
}
