package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import com.servoy.j2db.persistence.IServerManagerInternal;

class ServersSelectionPageTest
{
	private ServersSelectionPage page(String[] required)
	{
		return new ServersSelectionPage("serverspage", "Choose servers", "Select the servers", new TreeSet<>(), required, new HashMap<>());
	}

	@Test
	void constructorSetsTitleAndDescription()
	{
		ServersSelectionPage page = page(null);
		assertAll(
			() -> assertEquals("serverspage", page.getName()),
			() -> assertEquals("Choose servers", page.getTitle()),
			() -> assertEquals("Select the servers", page.getDescription()));
	}

	@Test
	void requiredServersComeFirstWithTheLabel()
	{
		assertArrayEquals(new String[] { "repository_server (required)", "crm", "example" },
			page(new String[] { "repository_server" }).appendRequiredLabel(new Object[] { "crm", "repository_server", "example" }));
	}

	@Test
	void withoutRequiredServersNamesAreUnchanged()
	{
		assertArrayEquals(new String[] { "crm", "example" }, page(new String[0]).appendRequiredLabel(new Object[] { "crm", "example" }));
	}

	@Test
	void requiredLabelIsRemovedOnlyFromRequiredServers()
	{
		assertArrayEquals(new String[] { "repository_server", "crm", "other (required)" },
			page(new String[] { "repository_server" }).removeRequiredLabel(new Object[] { "repository_server (required)", "crm", "other (required)" }));
	}

	@Test
	void withoutRequiredServersTheLabelIsKept()
	{
		assertArrayEquals(new String[] { "repository_server (required)" }, page(null).removeRequiredLabel(new Object[] { "repository_server (required)" }));
	}

	@Test
	void contentProviderListsTheServerManagerNames()
	{
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		when(serverManager.getServerNames(true, true, true, false)).thenReturn(new String[] { "crm", "repository_server" });
		ServersSelectionPage page = page(new String[] { "repository_server" });
		assertArrayEquals(new Object[] { "repository_server (required)", "crm" }, page.new ServersContentProvider().getElements(serverManager));
	}

	@Test
	void contentProviderIgnoresOtherInput()
	{
		assertNull(page(null).new ServersContentProvider().getElements("not a server manager"));
	}
}
