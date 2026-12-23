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

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.jface.dialogs.IMessageProvider;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The first page of the WAR export wizard: the WAR file field and the export options show the dialog settings, the file name validation
 * shows its messages and enables or disables Next, the options enable each other and Restore Defaults resets them.
 */
@DisplayName("WAR export wizard file selection page")
public class FileSelectionPageIntegrationTest extends AbstractExportWarWizardIntegrationTest
{
	private static final String ACTIVE = "Include active solution and modules";
	private static final String NON_ACTIVE_OPTION = "Include some non-active solutions";

	@TempDir
	Path tmp;

	private Text fileName()
	{
		return find(pageControl(FILE), Text.class, 0);
	}

	private IMessageProvider messages()
	{
		return (IMessageProvider)page(FILE);
	}

	@Test
	@DisplayName("the page shows the stored WAR file and options and allows Next")
	public void showsDialogSettings()
	{
		openWizard(tmp, s -> s.put("export.exportI18NData", "true"));
		Composite file = pageControl(FILE);
		assertEquals(tmp.resolve("war_it.war").toString(), fileName().getText());
		assertTrue(button(file, ACTIVE).getSelection(), "the active solution is exported");
		assertFalse(button(file, NON_ACTIVE_OPTION).getSelection(), "no non-active solutions");
		assertTrue(button(file, "Export i18n data").getSelection(), "the stored i18n flag");
		assertTrue(button(file, "Insert new keys only").isEnabled(), "i18n export enables 'insert new keys only'");
		assertFalse(button(file, "Export users").getSelection(), "import user policy 0 means no users");
		assertNull(page(FILE).getErrorMessage());
		assertNull(messages().getMessage(), "a WAR file that does not exist gives no message");
		assertTrue(dialogButton("Next").isEnabled(), "Next is enabled");
	}

	@Test
	@DisplayName("a file name without .war is reported and disables Next")
	public void fileNameWithoutWarExtension()
	{
		openWizard(tmp, s -> { });
		type(fileName(), tmp.resolve("war_it.zip").toString());
		assertEquals("Path must be a war file.", page(FILE).getErrorMessage());
		assertEquals("Path must be a war file.", dialog.getErrorMessage(), "the dialog shows the page error");
		assertFalse(page(FILE).isPageComplete(), "the page is incomplete");
		type(fileName(), tmp.resolve("other.war").toString());
		assertNull(dialog.getErrorMessage(), "a .war name clears the error");
		assertTrue(page(FILE).isPageComplete(), "the page is complete again");
	}

	@Test
	@DisplayName("a path to an existing folder is a warning that disables Next")
	public void existingFolder() throws Exception
	{
		Path folder = Files.createDirectory(tmp.resolve("folder.war"));
		openWizard(tmp, s -> { });
		type(fileName(), folder.toString());
		assertNull(page(FILE).getErrorMessage(), "the name itself is valid");
		assertEquals("Specified path points to an existing folder.", messages().getMessage());
		assertEquals(IMessageProvider.WARNING, messages().getMessageType());
		assertFalse(dialogButton("Next").isEnabled(), "Next is disabled for a folder");
	}

	@Test
	@DisplayName("a path to an existing file is an information that keeps Next enabled")
	public void existingFile() throws Exception
	{
		Path existing = write(tmp.resolve("existing.war"), "x");
		openWizard(tmp, s -> { });
		type(fileName(), existing.toString());
		assertEquals("Specified path points to an existing file.", messages().getMessage());
		assertEquals(IMessageProvider.INFORMATION, messages().getMessageType());
		assertTrue(dialogButton("Next").isEnabled(), "an existing file may be overwritten");
	}

	@Test
	@DisplayName("not exporting the active solution disables the solution options")
	public void activeSolutionOptions()
	{
		openWizard(tmp, s -> { });
		Composite file = pageControl(FILE);
		click(button(file, ACTIVE), false);
		assertFalse(button(file, NON_ACTIVE_OPTION).isEnabled(), "non-active solutions need the active solution");
		assertFalse(button(file, "Export all tables from referenced servers").isEnabled());
		assertFalse(button(file, "Export i18n data").isEnabled());
		assertFalse(button(file, "Export users").isEnabled());
		assertFalse(button(file, "Export solution sample data").isEnabled());
		click(button(file, ACTIVE), true);
		assertTrue(button(file, NON_ACTIVE_OPTION).isEnabled(), "the options are enabled again");
		assertTrue(button(file, "Export i18n data").isEnabled());
	}

	@Test
	@DisplayName("sample data enables the row choice and users enable the user policies")
	public void sampleDataAndUsers()
	{
		openWizard(tmp, s -> { });
		Composite file = pageControl(FILE);
		Spinner rows = find(file, Spinner.class, 0);
		assertFalse(rows.isEnabled(), "the row count is disabled without sample data");
		click(button(file, "Export solution sample data"), true);
		assertTrue(rows.isEnabled(), "sample data enables the row count");
		assertEquals(5000, rows.getSelection(), "the default number of sample rows");

		click(button(file, "Export users"), true);
		assertTrue(button(file, "Create nonexisting users").getSelection(), "exporting users selects the create policy");
		assertTrue(button(file, "Overwrite existing users completely").isEnabled());
		assertTrue(button(file, "Allow users to be added to the Administrators").isEnabled());
		click(button(file, "Overwrite existing users completely"), true);
		assertFalse(button(file, "Create nonexisting users").getSelection(), "the two user policies exclude each other");
	}

	@Test
	@DisplayName("Restore Defaults clears the file name and resets the options")
	public void restoreDefaultsResets()
	{
		openWizard(tmp, s -> {
			s.put("export.exportI18NData", "true");
			s.put("export.exportSampleData", "true");
		});
		Composite file = pageControl(FILE);
		restoreDefaults();
		assertEquals("", fileName().getText());
		assertTrue(button(file, ACTIVE).getSelection());
		assertFalse(button(file, "Export i18n data").getSelection());
		assertFalse(button(file, "Insert new keys only").isEnabled(), "without i18n 'insert new keys only' is disabled");
		assertFalse(button(file, "Export solution sample data").getSelection());
		assertFalse(dialogButton("Next").isEnabled(), "an empty file name disables Next");
	}
}
