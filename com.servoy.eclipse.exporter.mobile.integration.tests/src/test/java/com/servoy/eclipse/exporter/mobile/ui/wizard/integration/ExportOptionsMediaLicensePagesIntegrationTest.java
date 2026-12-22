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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;

import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.core.ServoyModelManager;

/**
 * The export options, media order and license pages of the mobile export wizard: the widgets show the dialog settings, editing them shows
 * the page errors and enables or disables Next and Finish, and the page order follows the solution's media.
 */
@DisplayName("mobile export wizard options, media order and license pages")
public class ExportOptionsMediaLicensePagesIntegrationTest extends AbstractExportMobileWizardIntegrationTest
{
	@TempDir
	Path tmp;

	@Test
	@DisplayName("the options page shows the dialog settings and the solution name")
	public void optionsShowDialogSettings()
	{
		openWizard(tmp.toString(), s -> { });
		Composite options = pageControl(OPTIONS);
		assertEquals("http://it-host:8080", after(options, "Application Server URL", Text.class).getText());
		assertEquals("45", after(options, "Sync Timeout (in seconds)", Text.class).getText());
		assertEquals(TEST_SOLUTION, after(options, "Solution", Label.class).getText());
		assertEquals("mob_it_service", after(options, "Service Solution Name", Text.class).getText());
		assertNull(page(OPTIONS).getErrorMessage(), "valid settings give no error");
		assertTrue(dialogButton("Next").isEnabled(), "Next is enabled on a valid options page");
		assertFalse(dialogButton("Finish").isEnabled(), "Finish is disabled before the last page when the export never finished");
	}

	@Test
	@DisplayName("an empty service solution is reported and disables Next")
	public void emptyServiceSolution()
	{
		openWizard(tmp.toString(), s -> { });
		after(pageControl(OPTIONS), "Service Solution Name", Text.class).setText("");
		assertEquals("No service solution specified", page(OPTIONS).getErrorMessage());
		assertEquals("No service solution specified", dialog.getErrorMessage(), "the dialog shows the page error");
		assertFalse(dialogButton("Next").isEnabled(), "Next is disabled");
		after(pageControl(OPTIONS), "Service Solution Name", Text.class).setText("svc");
		assertNull(dialog.getErrorMessage(), "the error goes away when the service solution is entered again");
		assertTrue(dialogButton("Next").isEnabled(), "Next is enabled again");
	}

	@Test
	@DisplayName("a timeout that is not a number is reported and disables Next")
	public void invalidTimeout()
	{
		openWizard(tmp.toString(), s -> { });
		Text timeout = after(pageControl(OPTIONS), "Sync Timeout (in seconds)", Text.class);
		setTextIgnoringParseError(timeout, "abc");
		assertEquals("No valid timeout specified", page(OPTIONS).getErrorMessage());
		assertEquals("No valid timeout specified", dialog.getErrorMessage(), "the dialog shows the page error");
		assertFalse(dialogButton("Next").isEnabled(), "Next is disabled");
		timeout.setText("60");
		assertNull(dialog.getErrorMessage(), "a numeric timeout clears the error");
	}

	@Test
	@DisplayName("Finish follows the stored 'finished before' flag and the page errors")
	public void finishEnabledAfterEarlierExport()
	{
		openWizard(tmp.toString(), s -> s.put(CAN_FINISH_KEY, true));
		assertTrue(dialogButton("Finish").isEnabled(), "an export finished before enables Finish on the first page");
		after(pageControl(OPTIONS), "Service Solution Name", Text.class).setText("");
		assertFalse(dialogButton("Finish").isEnabled(), "a page error disables Finish");
	}

	@Test
	@DisplayName("Next goes to the media order page, whose Up and Down buttons reorder and store the media")
	public void mediaOrderUpDown()
	{
		openWizard(tmp.toString(), s -> { });
		press(dialogButton("Next"));
		assertEquals(MEDIA_ORDER, dialog.getCurrentPage().getName(), "a solution with media shows the media order page after the options");
		Composite media = pageControl(MEDIA_ORDER);
		org.eclipse.swt.widgets.List list = child(child(media, ScrolledComposite.class, 0), org.eclipse.swt.widgets.List.class, 0);
		assertArrayEquals(MEDIA, list.getItems(), "the list shows the solution's media");

		list.setSelection(1);
		press(button(media, "Up"));
		assertArrayEquals(new String[] { "m2.txt", "m1.txt", "m3.txt" }, list.getItems(), "Up moves the selected media up");
		assertEquals(List.of("m2.txt", "m1.txt", "m3.txt"), storedMediaOrder(), "Up stores the order in the solution");

		list.setSelection(2);
		press(button(media, "Down"));
		assertArrayEquals(new String[] { "m2.txt", "m1.txt", "m3.txt" }, list.getItems(), "Down on the last media changes nothing");

		list.setSelection(0);
		press(button(media, "Down"));
		assertArrayEquals(MEDIA, list.getItems(), "Down moves the selected media down");
		assertEquals(List.of(MEDIA), storedMediaOrder(), "Down stores the order in the solution");
	}

	@Test
	@DisplayName("the license page reports an invalid license after Check License")
	public void invalidLicense()
	{
		openWizard(tmp.toString(), s -> { });
		press(dialogButton("Next"));
		press(dialogButton("Next"));
		assertEquals(LICENSE, dialog.getCurrentPage().getName(), "the license page follows the media order page");
		Composite license = pageControl(LICENSE);
		Label validation = child(license, Label.class, 2);
		assertEquals("No license key entered, mobile solution will run in trial mode.", validation.getText());
		child(license, Text.class, 0).setText("IT Company");
		child(license, Text.class, 1).setText("not-a-license");
		press(button(license, "Check License"));
		assertEquals("License invalid", validation.getText());
		press(dialogButton("Next"));
		assertEquals(OUTPUT, dialog.getCurrentPage().getName(), "the output page follows the license page");
	}

	private static List<?> storedMediaOrder()
	{
		Object order = ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject().getEditingSolution()
			.getCustomProperty(new String[] { "mobileexport", "mediaorder" });
		return (List<?>)order;
	}

	/** the timeout field's own listener parses the text with Integer.parseInt, which fails for a non-number after the page was updated */
	private static void setTextIgnoringParseError(Text text, String value)
	{
		try
		{
			text.setText(value);
		}
		catch (NumberFormatException e)
		{
			assertEquals("For input string: \"" + value + "\"", e.getMessage());
		}
	}
}
