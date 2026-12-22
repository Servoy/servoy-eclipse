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
package com.servoy.eclipse.exporter.mobile.ui.wizard.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The output page (WAR or PhoneGap) and the PhoneGap application page of the mobile export wizard. Next on the output page is never
 * pressed: for WAR it starts the export, for PhoneGap it logs in to build.phonegap.com. The PhoneGap page is shown with
 * {@link org.eclipse.jface.wizard.WizardDialog#showPage}.
 */
@DisplayName("mobile export wizard output and PhoneGap pages")
public class ExportOutputPagesIntegrationTest extends AbstractExportMobileWizardIntegrationTest
{
	@TempDir
	Path tmp;

	@Test
	@DisplayName("the WAR output page shows the dialog settings and reports missing or invalid output folders")
	public void warOutputFolderErrors() throws IOException
	{
		Composite output = openOutputPage(s -> { });
		Text folder = after(output, "Output directory", Text.class);
		assertEquals(tmp.toString(), folder.getText(), "the output folder comes from the dialog settings");
		assertTrue(button(output, "Export as War").getSelection(), "WAR export is selected");
		assertTrue(folder.isEnabled(), "the output folder is enabled for a WAR export");
		assertFalse(child(output, Combo.class, 0).isEnabled(), "the PhoneGap email is disabled for a WAR export");
		assertNull(dialog.getErrorMessage(), "an existing folder gives no error");
		assertTrue(dialogButton("Next").isEnabled(), "Next is enabled");

		folder.setText("");
		assertEquals("No output directory specified", dialog.getErrorMessage());
		assertFalse(dialogButton("Next").isEnabled(), "Next is disabled without an output folder");

		folder.setText(tmp.resolve("missing").toString());
		assertEquals("Output folder doesn't exist.", dialog.getErrorMessage());

		Path file = Files.writeString(tmp.resolve("a_file.txt"), "x");
		folder.setText(file.toString());
		assertEquals("Output path is not a folder.", dialog.getErrorMessage());
		assertFalse(dialogButton("Next").isEnabled(), "Next is disabled for a file");

		folder.setText(tmp.toString());
		assertNull(dialog.getErrorMessage(), "the valid folder clears the error");
	}

	@Test
	@DisplayName("choosing PhoneGap enables the account fields, requires email and password and is stored in the dialog settings")
	public void phoneGapChoice()
	{
		Composite output = openOutputPage(s -> s.put("phonegapEmail", "it@example.com"));
		Combo email = child(output, Combo.class, 0);
		assertEquals("it@example.com", email.getText(), "the email comes from the dialog settings");
		Button war = button(output, "Export as War");
		Button phoneGap = child(output, Button.class, 2);
		assertEquals(org.eclipse.swt.SWT.RADIO, phoneGap.getStyle() & org.eclipse.swt.SWT.RADIO, "the PhoneGap choice is the second radio");

		war.setSelection(false);
		click(phoneGap, true);
		assertFalse(wizard.getDialogSettings().getBoolean("isWarExport"), "the choice is stored in the dialog settings");
		assertFalse(after(output, "Output directory", Text.class).isEnabled(), "the output folder is disabled for PhoneGap");
		assertTrue(email.isEnabled(), "the email is enabled for PhoneGap");
		Text password = after(output, "Password", Text.class);
		assertTrue(password.isEnabled(), "the password is enabled for PhoneGap");
		password.setText("");
		assertEquals("No PhoneGap password specified.", dialog.getErrorMessage());
		email.setText("");
		assertEquals("No PhoneGap username specified.", dialog.getErrorMessage());
		assertFalse(dialogButton("Next").isEnabled(), "Next is disabled without an account");
		email.setText("it@example.com");
		password.setText("secret");
		assertNull(dialog.getErrorMessage(), "email and password clear the error");
		assertTrue(dialogButton("Next").isEnabled(), "Next is enabled with an account");

		phoneGap.setSelection(false);
		click(war, true);
		assertTrue(wizard.getDialogSettings().getBoolean("isWarExport"), "switching back to WAR is stored too");
	}

	@Test
	@DisplayName("the PhoneGap page requires a config.xml or an application name, and only for a PhoneGap export")
	public void phoneGapApplicationPage()
	{
		Composite output = openOutputPage(s -> { });
		dialog.showPage(page(PHONEGAP));
		Composite pg = pageControl(PHONEGAP);
		Button useConfig = button(pg, "Use config.xml");
		assertTrue(useConfig.getSelection(), "config.xml is the default configuration type");
		assertNull(page(PHONEGAP).getErrorMessage(), "a WAR export ignores the PhoneGap page errors");
		assertTrue(dialogButton("Finish").isEnabled(), "Finish is enabled on the PhoneGap page of a valid WAR export");
		assertFalse(dialogButton("Next").isEnabled(), "the PhoneGap page has no next page");

		button(output, "Export as War").setSelection(false);
		Button phoneGap = child(output, Button.class, 2);
		phoneGap.setSelection(true);
		assertEquals("No config.xml file specified.", page(PHONEGAP).getErrorMessage());

		useConfig.setSelection(false);
		click(button(pg, "Load existing settings from PhoneGap"), true);
		Combo name = after(pg, "Application Title", Combo.class);
		assertTrue(name.isEnabled(), "the application title is enabled when loading from PhoneGap");
		assertEquals("No PhoneGap application name specified.", page(PHONEGAP).getErrorMessage());
		name.setText("itapp");
		assertNull(page(PHONEGAP).getErrorMessage(), "an application title clears the error");
	}

	private Composite openOutputPage(java.util.function.Consumer<org.eclipse.jface.dialogs.IDialogSettings> settings)
	{
		openWizard(tmp.toString(), settings);
		press(dialogButton("Next"));
		press(dialogButton("Next"));
		press(dialogButton("Next"));
		assertEquals(OUTPUT, dialog.getCurrentPage().getName(), "options, media order and license lead to the output page");
		return pageControl(OUTPUT);
	}
}
