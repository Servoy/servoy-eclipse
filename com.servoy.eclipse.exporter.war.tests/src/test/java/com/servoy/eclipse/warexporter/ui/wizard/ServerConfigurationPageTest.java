package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

import java.util.HashMap;
import java.util.SortedSet;
import java.util.TreeSet;

import org.eclipse.jface.wizard.IWizardPage;
import org.eclipse.jface.wizard.Wizard;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.war.exporter.ServerConfiguration;

class ServerConfigurationPageTest
{
	private final HashMap<String, IWizardPage> pages = new HashMap<>();
	private final SortedSet<String> selected = new TreeSet<>();

	private ServerConfigurationPage page(String serverName)
	{
		ServerConfigurationPage page = new ServerConfigurationPage("serverconf:" + serverName, new ServerConfiguration(serverName), selected, pages,
			mock(Wizard.class));
		pages.put(serverName, page);
		return page;
	}

	@Test
	void repositoryServerIsMarkedRequired()
	{
		ServerConfigurationPage page = page("repository_server");
		assertAll(
			() -> assertEquals("Database server configuration for: repository_server (required)", page.getTitle()),
			() -> assertEquals(
				"Specify the configuration for the database server 'repository_server' as it is used on the application server. This server configuration is required",
				page.getDescription()));
	}

	@Test
	void otherServerIsNotMarkedRequired()
	{
		ServerConfigurationPage page = page("crm");
		assertAll(
			() -> assertEquals("Database server configuration for: crm", page.getTitle()),
			() -> assertEquals("Specify the configuration for the database server 'crm' as it is used on the application server", page.getDescription()));
	}

	@Test
	void nextPageIsTheNextSelectedServer()
	{
		ServerConfigurationPage crm = page("crm");
		page("example");
		ServerConfigurationPage repository = page("repository_server");
		selected.add("crm");
		selected.add("repository_server");
		assertSame(repository, crm.getNextPage());
	}

	@Test
	void lastSelectedServerHasNoNextPage()
	{
		ServerConfigurationPage repository = page("repository_server");
		page("crm");
		selected.add("crm");
		selected.add("repository_server");
		assertNull(repository.getNextPage());
	}

	@Test
	void unselectedServerHasNoNextPage()
	{
		ServerConfigurationPage example = page("example");
		page("crm");
		selected.add("crm");
		assertNull(example.getNextPage());
	}
}
