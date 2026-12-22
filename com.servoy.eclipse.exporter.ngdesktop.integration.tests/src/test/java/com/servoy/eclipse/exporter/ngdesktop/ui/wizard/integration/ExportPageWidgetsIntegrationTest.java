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

import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The export page of the NG Desktop export wizard shows the values of the wizard's dialog settings, and its platform checkboxes drive the
 * "Include update" checkbox and the update location field.
 */
@DisplayName("NG Desktop export page widgets")
public class ExportPageWidgetsIntegrationTest extends AbstractExportNGDesktopWizardIntegrationTest
{
	@Test
	@DisplayName("the page shows the values of the dialog settings")
	public void showsDialogSettings() throws Exception
	{
		openWizard(AbstractExportNGDesktopWizardIntegrationTest::writeDefaults);

		assertEquals("http://localhost:8183/solution/ngd_it/index.html", after("Servoy application URL", Text.class).getText());
		assertTrue(platform("Windows").getSelection(), "Windows");
		assertFalse(platform("MacOS").getSelection(), "MacOS");
		assertFalse(platform("Linux").getSelection(), "Linux");
		assertEquals("", after("Icon path:", Text.class).getText());
		assertEquals("Copyright IT", after("Copyright:", Text.class).getText());
		Composite size = after("NG Desktop size:", Composite.class);
		assertEquals("800", child(size, Text.class, 0).getText());
		assertEquals("600", child(size, Text.class, 1).getText());
		Composite version = after("Version:", Composite.class);
		assertEquals("latest", child(version, Combo.class, 0).getText(), "an unknown stored version selects 'latest'");
		Button includeUpdate = child(version, Button.class, 0);
		assertTrue(includeUpdate.getVisible(), "include update is shown for Windows");
		assertEquals("Include update", includeUpdate.getText());
		assertTrue(includeUpdate.getSelection(), "include update keeps the stored selection");
		assertEquals("itapp", after("Application name:", Text.class).getText());
		Text updateUrl = after("Update location:", Text.class);
		assertEquals("http://example.com/updates", updateUrl.getText());
		assertTrue(updateUrl.getEnabled(), "the update location is editable for an updatable version");
		assertEquals("it@example.com", after("Email address:", Text.class).getText());
		assertTrue(after("Store artifacts for 7 days", Button.class).getSelection(), "store data");
	}

	@Test
	@DisplayName("without stored application name and update URL the page derives them")
	public void derivesDefaults() throws Exception
	{
		openWizard(s -> {
			writeDefaults(s);
			s.put("application_name", "");
			s.put("update_url", "");
			s.put("include_update", false);
		});

		assertEquals("ngdesktop", after("Application name:", Text.class).getText());
		assertEquals("http://localhost:8183/updates", after("Update location:", Text.class).getText(),
			"the update location is derived from the application URL");
		assertFalse(child(after("Version:", Composite.class), Button.class, 0).getSelection(), "include update not selected");
	}

	@Test
	@DisplayName("the platform checkboxes drive the include update checkbox and the update location field")
	public void platformsDriveIncludeUpdate() throws Exception
	{
		openWizard(AbstractExportNGDesktopWizardIntegrationTest::writeDefaults);
		Button includeUpdate = child(after("Version:", Composite.class), Button.class, 0);
		Text updateUrl = after("Update location:", Text.class);

		click(platform("MacOS"), true);
		assertTrue(includeUpdate.getVisible(), "Windows and MacOS: shown");
		assertEquals("Include update (Windows)", includeUpdate.getText());
		assertTrue(includeUpdate.getSelection(), "the selection is kept while the version stays updatable");

		click(platform("Windows"), false);
		assertFalse(includeUpdate.getVisible(), "MacOS only: hidden");
		assertTrue(updateUrl.getEnabled(), "MacOS only: the update location stays editable");

		click(platform("MacOS"), false);
		assertFalse(updateUrl.getEnabled(), "no platform: the update location is disabled");

		click(platform("Windows"), true);
		assertTrue(includeUpdate.getVisible(), "Windows only: shown again");
		assertEquals("Include update", includeUpdate.getText());
		assertTrue(updateUrl.getEnabled(), "Windows only: the update location is editable again");

		click(platform("Linux"), true);
		assertEquals("Include update (Windows)", includeUpdate.getText(), "Windows and Linux");
	}

	@Test
	@DisplayName("selecting a version updates the include update checkbox, the update location and the deprecated label")
	public void versionSelectionDrivesWidgets() throws Exception
	{
		openWizard(s -> {
			writeDefaults(s);
			s.put("win_export", false);
		});
		Composite version = after("Version:", Composite.class);
		Combo combo = child(version, Combo.class, 0);
		Button includeUpdate = child(version, Button.class, 0);
		Text updateUrl = after("Update location:", Text.class);
		assertFalse(updateUrl.getEnabled(), "no platform: the update location is disabled");

		click(platform("Windows"), true);
		combo.select(0);
		combo.notifyListeners(org.eclipse.swt.SWT.Selection, new org.eclipse.swt.widgets.Event());

		assertEquals("latest", combo.getText());
		assertTrue(includeUpdate.getVisible(), "'latest' on Windows can include the update");
		assertTrue(updateUrl.getEnabled(), "'latest' is an updatable version");
		assertFalse(child(version, org.eclipse.swt.widgets.Label.class, 0).getVisible(), "'latest' is not deprecated");
	}
}
