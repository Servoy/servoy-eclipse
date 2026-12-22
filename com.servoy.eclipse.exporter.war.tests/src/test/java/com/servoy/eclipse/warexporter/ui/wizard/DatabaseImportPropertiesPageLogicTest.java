package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.eclipse.warexporter.ui.wizard.DatabaseImportPropertiesPageLogic.CheckAction;
import com.servoy.eclipse.warexporter.ui.wizard.DatabaseImportPropertiesPageLogic.InitialState;

class DatabaseImportPropertiesPageLogicTest
{
	private final ExportWarModel model = mock(ExportWarModel.class);

	@Test
	void allowAllShowsAllServersChecked()
	{
		InitialState state = DatabaseImportPropertiesPageLogic.initialState("true");
		assertAll(() -> assertTrue(state.allowSelected()), () -> assertEquals("Allow data model changes (for all servers)", state.label()),
			() -> assertTrue(state.allChecked()), () -> assertNull(state.checkedServers()));
	}

	@Test
	void disallowShowsNothingChecked()
	{
		InitialState state = DatabaseImportPropertiesPageLogic.initialState("false");
		assertAll(() -> assertFalse(state.allowSelected()), () -> assertEquals("Allow data model changes", state.label()),
			() -> assertFalse(state.allChecked()), () -> assertNull(state.checkedServers()));
	}

	@Test
	void serverListChecksOnlyThoseServers()
	{
		InitialState state = DatabaseImportPropertiesPageLogic.initialState("a,b");
		assertAll(() -> assertTrue(state.allowSelected()), () -> assertEquals("Allow data model changes (only for servers checked below)", state.label()),
			() -> assertArrayEquals(new String[] { "a", "b" }, state.checkedServers()));
	}

	@Test
	void globalLabel()
	{
		assertAll(() -> assertEquals("Allow data model changes (for all servers)", DatabaseImportPropertiesPageLogic.globalLabel(true)),
			() -> assertEquals("Allow data model changes", DatabaseImportPropertiesPageLogic.globalLabel(false)));
	}

	@Test
	void checkingIgnoredWhileGloballyDisallowed()
	{
		assertEquals(CheckAction.NONE, DatabaseImportPropertiesPageLogic.serversChecked(model, false, new Object[] { "a" }, 2));
		verifyNoInteractions(model);
	}

	@Test
	void noServerCheckedDisallowsAll()
	{
		assertEquals(CheckAction.DISALLOW_ALL, DatabaseImportPropertiesPageLogic.serversChecked(model, true, new Object[0], 2));
		verifyNoInteractions(model);
	}

	@Test
	void everyServerCheckedAllowsAll()
	{
		assertEquals(CheckAction.ALLOW_ALL, DatabaseImportPropertiesPageLogic.serversChecked(model, true, new Object[] { "a", "b" }, 2));
		verifyNoInteractions(model);
	}

	@Test
	void someServersCheckedStoresTheList()
	{
		assertEquals(CheckAction.ALLOW_CHECKED, DatabaseImportPropertiesPageLogic.serversChecked(model, true, new Object[] { "a", "c" }, 3));
		verify(model).setAllowDataModelChanges("a,c");
	}

	@Test
	void restoreDefaults()
	{
		DatabaseImportPropertiesPageLogic.restoreDefaults(model);
		verify(model).setAllowDataModelChanges("true");
		verify(model).setSkipDatabaseViewsUpdate(false);
		verify(model).setAllowSQLKeywords(false);
		verify(model).setUpdateSequences(false);
		verify(model).setOverrideSequenceTypes(false);
		verify(model).setOverwriteGroups(false);
	}
}
