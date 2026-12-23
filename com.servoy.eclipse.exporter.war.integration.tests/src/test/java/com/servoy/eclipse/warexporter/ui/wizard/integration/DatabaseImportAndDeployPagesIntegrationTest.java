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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The database import properties page (global allow-data-model-changes flag and the per-server table) and the deploy configuration page
 * (titanium mode, user home, Restore Defaults, the user home read from a selected servoy.properties).
 */
@DisplayName("WAR export wizard database import and deploy configuration pages")
public class DatabaseImportAndDeployPagesIntegrationTest extends AbstractExportWarWizardIntegrationTest
{
	private static final String ALLOW = "Allow data model changes";
	private static final String ALL = ALLOW + " (for all servers)";
	private static final String CHECKED = ALLOW + " (only for servers checked below)";

	@TempDir
	Path tmp;

	@Test
	@DisplayName("Next on the file page goes to the database import page, which shows 'false' as unchecked")
	public void disallowedDataModelChanges()
	{
		openWizard(tmp, s -> s.put("export.allowDataModelChanges", "false"));
		press(dialogButton("Next"));
		assertEquals(DB_IMPORT, dialog.getCurrentPage().getName(), "the database import page follows the file page");
		Button global = find(pageControl(DB_IMPORT), Button.class, 0);
		assertFalse(global.getSelection());
		assertEquals(ALLOW, global.getText());
		assertEquals(List.of(), checked(table()), "no server is checked");
	}

	@Test
	@DisplayName("a stored server list checks only those servers; the global flag checks or unchecks all")
	public void perServerDataModelChanges()
	{
		openWizard(tmp, s -> s.put("export.allowDataModelChanges", "cypress_test"));
		show(DB_IMPORT);
		Button global = find(pageControl(DB_IMPORT), Button.class, 0);
		assertTrue(global.getSelection());
		assertEquals(CHECKED, global.getText());

		click(global, true);
		assertEquals(ALL, global.getText());
		assertTrue(table().isEnabled());

		click(global, false);
		assertEquals(ALLOW, global.getText());
		assertEquals(List.of(), checked(table()), "clearing the global flag unchecks every server");
		assertFalse(table().isEnabled(), "the table is disabled without the global flag");
	}

	@Test
	@DisplayName("Restore Defaults on the database import page allows changes for all servers and clears the options")
	public void restoreDatabaseImportDefaults()
	{
		openWizard(tmp, s -> {
			s.put("export.allowDataModelChanges", "false");
			s.put("export.updateSequences", "true");
		});
		show(DB_IMPORT);
		Composite page = pageControl(DB_IMPORT);
		assertTrue(button(page, "Update sequences").getSelection(), "the stored update sequences flag");
		restoreDefaults();
		assertEquals(ALL, find(page, Button.class, 0).getText());
		assertEquals(table().getItemCount(), checked(table()).size());
		assertFalse(button(page, "Update sequences").getSelection());
		assertFalse(button(page, "Allow sql keywords").getSelection());
	}

	@Test
	@DisplayName("the deploy page shows the stored titanium mode and user home; Restore Defaults resets them")
	public void deployConfiguration()
	{
		openWizard(tmp, s -> {
			s.put("export.ng2", "dev");
			s.put("export.userHome", tmp.toString());
			s.put("export.precompress.gzip", "true");
		});
		show(DEPLOY);
		Composite page = pageControl(DEPLOY);
		Combo mode = after(page, "Titanium client compilation mode: ", Combo.class);
		assertEquals(2, mode.getSelectionIndex(), "'dev' is the development mode");
		assertEquals(tmp.toString(), after(page, "User home directory: ", Text.class).getText());
		assertTrue(button(page, "Create gzip (.gz) files").getSelection());
		assertTrue(button(page, "Overwrite changed DB servers properties").getSelection(), "overwriting DB server properties is the default");

		click(button(page, "Overwrite changed DB servers properties"), false);
		restoreDefaults();
		assertEquals(0, mode.getSelectionIndex(), "production mode");
		assertEquals("", after(page, "User home directory: ", Text.class).getText());
		assertFalse(button(page, "Create gzip (.gz) files").getSelection());
		assertTrue(button(page, "Overwrite changed DB servers properties").getSelection());
	}

	@Test
	@DisplayName("the deploy page takes the user home from the servoy.properties chosen on the properties page")
	public void userHomeFromSelectedProperties() throws Exception
	{
		Path props = write(tmp.resolve("servoy.properties"), "servoy.user.home=" + tmp.resolve("home").toString().replace("\\", "/") +
			"\nServerManager.numberOfServers=1\nserver.0.serverName=repository_server\n");
		openWizard(tmp, s -> s.put("export.userHome", "somewhere"));
		show(PROPERTIES);
		type(find(pageControl(PROPERTIES), Text.class, 0), props.toString());
		show(DEPLOY);
		assertEquals(tmp.resolve("home").toString().replace("\\", "/"), after(pageControl(DEPLOY), "User home directory: ", Text.class).getText());
	}

	private Table table()
	{
		return find(pageControl(DB_IMPORT), Table.class, 0);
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
		{
			if (item.getChecked()) names.add(item.getText());
		}
		return names;
	}
}
