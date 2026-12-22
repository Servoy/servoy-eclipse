package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

class ServersSelectionPageLogicTest
{
	private static final String[] REQUIRED = { "repository_server" };

	@Test
	void requiredServersComeFirstWithTheirLabel()
	{
		assertArrayEquals(new String[] { "repository_server (required)", "crm", "example" },
			ServersSelectionPageLogic.appendRequiredLabel(new Object[] { "crm", "repository_server", "example" }, REQUIRED));
	}

	@Test
	void withoutRequiredServersTheNamesStay()
	{
		assertArrayEquals(new String[] { "crm", "repository_server" },
			ServersSelectionPageLogic.appendRequiredLabel(new Object[] { "crm", "repository_server" }, new String[0]));
	}

	@Test
	void withoutRequiredServersArrayTheNamesStay()
	{
		assertArrayEquals(new String[] { "crm" }, ServersSelectionPageLogic.appendRequiredLabel(new Object[] { "crm" }, null));
	}

	@Test
	void withEmptyRequiredServersTheLabelIsKept()
	{
		assertArrayEquals(new String[] { "crm (required)" }, ServersSelectionPageLogic.removeRequiredLabel(new Object[] { "crm (required)" }, new String[0]));
	}

	@Test
	void labelOfARequiredServerIsRemoved()
	{
		assertArrayEquals(new String[] { "repository_server", "crm", "other (required)" },
			ServersSelectionPageLogic.removeRequiredLabel(new Object[] { "repository_server (required)", "crm", "other (required)" }, REQUIRED));
	}

	@Test
	void withoutRequiredServersTheLabelIsKept()
	{
		assertArrayEquals(new String[] { "repository_server (required)" },
			ServersSelectionPageLogic.removeRequiredLabel(new Object[] { "repository_server (required)" }, null));
	}

	@Test
	void storedSelectionReplacesTheOldOneAndAlwaysHasTheRepositoryServer()
	{
		SortedSet<String> selected = new TreeSet<>(List.of("old"));
		ServersSelectionPageLogic.storeSelection(selected, new Object[] { "crm" }, null);
		assertEquals(new TreeSet<>(List.of("crm", "repository_server")), selected);
	}

	@Test
	void storedSelectionStripsTheRequiredLabel()
	{
		SortedSet<String> selected = new TreeSet<>();
		ServersSelectionPageLogic.storeSelection(selected, new Object[] { "repository_server (required)", "crm" }, REQUIRED);
		assertEquals(new TreeSet<>(List.of("crm", "repository_server")), selected);
	}

	@Test
	void firstServerIsTheFirstSorted()
	{
		assertEquals("crm", ServersSelectionPageLogic.firstServerName(new TreeSet<>(List.of("repository_server", "crm"))));
	}

	@Test
	void emptySelectionHasNoFirstServer()
	{
		assertNull(ServersSelectionPageLogic.firstServerName(new TreeSet<>()));
	}
}
