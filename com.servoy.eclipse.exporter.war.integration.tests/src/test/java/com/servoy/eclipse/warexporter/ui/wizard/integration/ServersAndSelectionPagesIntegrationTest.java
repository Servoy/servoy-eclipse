/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
*/
package com.servoy.eclipse.warexporter.ui.wizard.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The non-active solutions page and its routing, the plugin and driver pages, the servers page and the server configuration pages (one per
 * selected server, chained with Next; the last one has no next page, so Finish is the only way on and is never pressed).
 */
@DisplayName("WAR export wizard solutions, directory, servers and server configuration pages")
public class ServersAndSelectionPagesIntegrationTest extends AbstractExportWarWizardIntegrationTest
{
	private static final String REPOSITORY = "repository_server (required)";

	@TempDir
	Path tmp;

	@Test
	@DisplayName("without non-active solutions the database import page is followed by the deploy page")
	public void skipsNonActiveSolutionsPage()
	{
		openWizard(tmp, s -> { });
		press(dialogButton("Next"));
		press(dialogButton("Next"));
		assertEquals(DEPLOY, dialog.getCurrentPage().getName(), "the non-active solutions page is skipped");
		press(dialogButton("Back"));
		assertEquals(DB_IMPORT, dialog.getCurrentPage().getName(), "Back returns to the database import page");
	}

	@Test
	@DisplayName("with non-active solutions the page lists the other solution of the resources project, unchecked")
	public void nonActiveSolutionsPage()
	{
		openWizard(tmp, s -> s.put("export.exportNoneActiveSolutions", "true"));
		assertTrue(button(pageControl(FILE), "Include some non-active solutions").getSelection());
		press(dialogButton("Next"));
		press(dialogButton("Next"));
		assertEquals(NON_ACTIVE, dialog.getCurrentPage().getName(), "the non-active solutions page follows the database import page");
		Table table = find(pageControl(NON_ACTIVE), Table.class, 0);
		assertEquals(List.of(OTHER_SOLUTION), items(table), "the other solution on the same resources project, not the active one");
		assertEquals(List.of(), checked(table));
		press(button(pageControl(NON_ACTIVE), "Select All"));
		assertEquals(List.of(OTHER_SOLUTION), checked(table), "Select All checks the solution");
		restoreDefaults();
		assertEquals(List.of(), checked(table), "Restore Defaults unchecks it");
	}

	@Test
	@DisplayName("Deselect All on the plugin and driver pages keeps only the required entries; Restore Defaults checks all")
	public void directoryPages()
	{
		openWizard(tmp, s -> { });
		for (String name : new String[] { PLUGINS, DRIVERS })
		{
			show(name);
			Table table = find(pageControl(name), Table.class, 0);
			assertEquals(items(table), checked(table), name + ": without stored settings every entry is checked");
			if (table.getItemCount() == 0) continue;
			press(button(pageControl(name), "Deselect All"));
			assertEquals(required(table), checked(table), name + ": only the required entries stay checked");
			restoreDefaults();
			assertEquals(items(table), checked(table), name + ": Restore Defaults checks every entry");
		}
	}

	@Test
	@DisplayName("the servers page always lists repository_server as required and chains one configuration page per selected server")
	public void serversAndConfigurationPages()
	{
		openWizard(tmp, s -> { });
		show(SERVERS);
		Table table = find(pageControl(SERVERS), Table.class, 0);
		assertEquals(REPOSITORY, items(table).get(0), "the required repository server comes first");
		assertEquals(items(table), checked(table), "without stored servers every server is checked");

		press(button(pageControl(SERVERS), "Deselect All"));
		assertEquals(List.of(REPOSITORY), checked(table), "the required server cannot be unchecked");
		press(dialogButton("Next"));
		assertEquals("serverconf:repository_server", dialog.getCurrentPage().getName(), "the repository server is configured");
		assertNull(dialog.getCurrentPage().getNextPage(), "the last server configuration page has no next page");
		assertFalse(dialogButton("Next").isEnabled());
		press(dialogButton("Back"));
		assertEquals(SERVERS, dialog.getCurrentPage().getName(), "Back returns to the servers page");
	}

	@Test
	@DisplayName("Restore Defaults on a server configuration page fills in the PostgreSQL defaults")
	public void serverConfigurationRestoreDefaults()
	{
		openWizard(tmp, s -> { });
		show("serverconf:repository_server");
		Composite page = pageControl("serverconf:repository_server");
		restoreDefaults();
		assertEquals("jdbc:postgresql://localhost:5432/repository_server", text(page, 7));
		assertEquals("org.postgresql.Driver", text(page, 6));
		assertEquals("DBA", text(page, 5));
		assertEquals("<none>", text(page, 4), "catalog");
		assertEquals("<none>", text(page, 3), "schema");
	}

	/** the server configuration page creates its Texts in the order statementsIdle, maxIdle, maxActive, schema, catalog, username, driver, url */
	private static String text(Composite page, int index)
	{
		return find(page, Text.class, index).getText();
	}

	private static List<String> items(Table table)
	{
		List<String> names = new ArrayList<>();
		for (TableItem item : table.getItems())
			names.add(item.getText());
		return names;
	}

	private static List<String> checked(Table table)
	{
		List<String> names = new ArrayList<>();
		for (TableItem item : table.getItems())
			if (item.getChecked()) names.add(item.getText());
		return names;
	}

	private static List<String> required(Table table)
	{
		List<String> names = new ArrayList<>();
		for (String name : items(table))
			if (name.endsWith(" (required)")) names.add(name);
		return names;
	}
}
