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

import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The default admin page (user and repeated password validation, Restore Defaults) and the license page (the Save and Delete buttons follow
 * the fields; Restore Defaults clears them). Save license is never pressed: an unknown code makes the application server contact the Servoy
 * license server to upgrade it.
 */
@DisplayName("WAR export wizard default admin and license pages")
public class AdminAndLicensePagesIntegrationTest extends AbstractExportWarWizardIntegrationTest
{
	@TempDir
	Path tmp;

	private Text admin(String label)
	{
		return after(pageControl(ADMIN), label, Text.class);
	}

	@Test
	@DisplayName("the admin page needs a user and a password: without them it is incomplete without an error")
	public void adminNeedsUserAndPassword()
	{
		openWizard(tmp, s -> { });
		show(ADMIN);
		assertEquals("", admin("Default Admin user ").getText());
		assertFalse(page(ADMIN).isPageComplete(), "no default admin user");
		assertNull(page(ADMIN).getErrorMessage(), "a missing user is not an error");
		assertFalse(dialogButton("Next").isEnabled(), "Next is disabled");
		type(admin("Default Admin user "), "admin");
		type(admin("Default Admin password "), "secret");
		assertFalse(page(ADMIN).isPageComplete(), "the repeated password is still missing");
		type(admin("Repeat Admin password "), "secret");
		assertTrue(page(ADMIN).isPageComplete(), "user and equal passwords complete the page");
		assertTrue(dialogButton("Next").isEnabled());
	}

	@Test
	@DisplayName("different passwords are reported and disable Next")
	public void differentPasswords()
	{
		openWizard(tmp, s -> { });
		show(ADMIN);
		type(admin("Default Admin user "), "admin");
		type(admin("Default Admin password "), "secret");
		type(admin("Repeat Admin password "), "other");
		assertEquals("Passwords are not the same", page(ADMIN).getErrorMessage());
		assertEquals("Passwords are not the same", dialog.getErrorMessage());
		assertFalse(dialogButton("Next").isEnabled());
		type(admin("Repeat Admin password "), "secret");
		assertNull(dialog.getErrorMessage(), "equal passwords clear the error");
	}

	@Test
	@DisplayName("the stored admin user is shown and Restore Defaults clears the fields and the 'real admin' flag")
	public void adminRestoreDefaults()
	{
		openWizard(tmp, s -> s.put("export.defaultAdminUser", "stored_admin"));
		show(ADMIN);
		Composite page = pageControl(ADMIN);
		assertEquals("stored_admin", admin("Default Admin user ").getText());
		click(button(page, "Use as a real admin user"), true);
		type(admin("Default Admin password "), "x");
		restoreDefaults();
		assertEquals("", admin("Default Admin user ").getText());
		assertEquals("", admin("Default Admin password ").getText());
		assertFalse(button(page, "Use as a real admin user").getSelection());
		assertFalse(dialogButton("Next").isEnabled(), "the cleared page is incomplete");
	}

	@Test
	@DisplayName("Next on a complete admin page goes to the properties page")
	public void adminToProperties()
	{
		openWizard(tmp, s -> { });
		show(ADMIN);
		type(admin("Default Admin user "), "admin");
		type(admin("Default Admin password "), "secret");
		type(admin("Repeat Admin password "), "secret");
		press(dialogButton("Next"));
		assertEquals(PROPERTIES, dialog.getCurrentPage().getName());
	}

	@Test
	@DisplayName("the license buttons are enabled only when company, number and code are filled; Restore Defaults clears them")
	public void licenseButtons()
	{
		openWizard(tmp, s -> { });
		show(LICENSE);
		Composite page = pageControl(LICENSE);
		Text company = find(page, Text.class, 0);
		Text number = find(page, Text.class, 1);
		Text code = find(page, Text.class, 2);
		assertFalse(button(page, "Save license").isEnabled(), "empty fields");
		assertFalse(button(page, "Delete license").isEnabled());
		company.setText("IT Company");
		number.setText("5");
		assertFalse(button(page, "Save license").isEnabled(), "the code is missing");
		code.setText("not-a-license");
		assertTrue(button(page, "Save license").isEnabled(), "all fields filled");
		assertTrue(button(page, "Delete license").isEnabled());
		number.setText("  ");
		assertFalse(button(page, "Save license").isEnabled(), "a blank number of licenses");

		number.setText("5");
		restoreDefaults();
		assertEquals("", company.getText());
		assertEquals("", code.getText());
		assertFalse(button(page, "Save license").isEnabled(), "Restore Defaults clears the fields");
		press(dialogButton("Next"));
		assertEquals(SERVERS, dialog.getCurrentPage().getName(), "the servers page follows the license page");
	}
}
