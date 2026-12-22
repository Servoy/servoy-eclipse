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
package com.servoy.eclipse.exporter.ngdesktop.ui.wizard.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.integration.support.DialogExpectation;
import com.servoy.eclipse.integration.support.TestDialogInterceptor;

/**
 * Finish on the NG Desktop export wizard with invalid values: the page writes what was entered into the dialog settings, the validation shows
 * the "NG Desktop Export" error dialog and the wizard stays open. Every case stops in the validation, before the login and the HTTP request.
 */
@DisplayName("NG Desktop export wizard finish with invalid values")
public class ExportNGDesktopWizardFinishIntegrationTest extends AbstractExportNGDesktopWizardIntegrationTest
{
	@Test
	@DisplayName("finish without a platform saves the entered values and reports the missing platform")
	public void noPlatformSavesEnteredValues() throws Exception
	{
		openWizard(AbstractExportNGDesktopWizardIntegrationTest::writeDefaults);
		after("Servoy application URL", Text.class).setText("  http://myhost:8080/solution/x/index.html ");
		after("Copyright:", Text.class).setText("New copyright");
		Composite size = after("NG Desktop size:", Composite.class);
		child(size, Text.class, 0).setText("1024");
		child(size, Text.class, 1).setText("768");
		after("Application name:", Text.class).setText(" newapp ");
		after("Update location:", Text.class).setText("http://myhost/updates");
		after("Email address:", Text.class).setText("me@example.com");
		click(after("Store artifacts for 7 days", org.eclipse.swt.widgets.Button.class), false);
		click(platform("Windows"), false);

		TestDialogInterceptor.expect(DialogExpectation.withTitleContaining(TITLE)
			.messageContains("At least one platform must be selected").clickButtonContains("OK"));
		assertEquals(1, pressFinishCountingErrorDialogs(), "one validation error dialog");

		assertFalse(dialog.getShell().isDisposed(), "the wizard stays open after a validation error");
		IDialogSettings s = wizard.getDialogSettings();
		assertFalse(s.getBoolean("win_export"), "win_export");
		assertFalse(s.getBoolean("osx_export"), "osx_export");
		assertFalse(s.getBoolean("linux_export"), "linux_export");
		assertEquals("http://myhost:8080/solution/x/index.html", s.get("app_url"), "app_url is trimmed");
		assertEquals("latest", s.get("ngdesktop_version"));
		assertFalse(s.getBoolean("include_update"), "include update is hidden without Windows, so it is saved as false");
		assertEquals("New copyright", s.get("copyright"));
		assertEquals("1024", s.get("ngdesktop_width"));
		assertEquals("768", s.get("ngdesktop_height"));
		assertEquals("newapp", s.get("application_name"), "application_name is trimmed");
		assertEquals("http://myhost/updates", s.get("update_url"));
		assertEquals("me@example.com", s.get("email_address"));
		assertFalse(s.getBoolean("store_data"), "store_data");
	}

	@Test
	@DisplayName("finish with an invalid email address reports it")
	public void invalidEmail() throws Exception
	{
		finishExpectingError(s -> s.put("email_address", "not-an-email"), "Email address is not valid: not-an-email");
	}

	@Test
	@DisplayName("finish with a width that is not a number reports it")
	public void invalidWidth() throws Exception
	{
		finishExpectingError(s -> s.put("ngdesktop_width", "abc"), "NumberFormatException");
	}

	@Test
	@DisplayName("finish with a too long application name reports it")
	public void tooLongApplicationName() throws Exception
	{
		finishExpectingError(s -> s.put("application_name", "a_much_too_long_application_name"), "Application name string exceeds");
	}

	@Test
	@DisplayName("finish with an icon path that does not exist reports it")
	public void missingIcon() throws Exception
	{
		finishExpectingError(s -> s.put("icon_path", "C:/does/not/exist/ngd_it_icon.png"), "ngd_it_icon.png doesn't exist");
	}

	@Test
	@DisplayName("an update location that is not a URL is refused when the user does not confirm it")
	public void unconfirmedUpdateUrl() throws Exception
	{
		openWizard(AbstractExportNGDesktopWizardIntegrationTest::writeDefaults);
		after("Update location:", Text.class).setText("not a url");

		TestDialogInterceptor.expect(DialogExpectation.withTitleContaining(TITLE)
			.messageContains("URL can't be validated").clickButtonContains("No"));
		TestDialogInterceptor.expect(DialogExpectation.withTitleContaining(TITLE)
			.messageContains("Invalid URL: not a url").clickButtonContains("OK"));
		assertEquals(2, pressFinishCountingErrorDialogs(), "the confirmation and then the validation error");
		assertTrue(!dialog.getShell().isDisposed(), "the wizard stays open");
		assertEquals("not a url", wizard.getDialogSettings().get("update_url"));
	}

	private void finishExpectingError(java.util.function.Consumer<IDialogSettings> invalid, String message) throws Exception
	{
		openWizard(s -> {
			writeDefaults(s);
			invalid.accept(s);
		});
		TestDialogInterceptor.expect(DialogExpectation.withTitleContaining(TITLE).messageContains(message).clickButtonContains("OK"));
		assertEquals(1, pressFinishCountingErrorDialogs(), "one validation error dialog");
		assertFalse(dialog.getShell().isDisposed(), "the wizard stays open after a validation error");
	}
}
