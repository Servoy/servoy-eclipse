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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The components and services pages of the WAR export wizard, reached with Next from the driver page once the export model's search job
 * has finished: the move buttons follow the list selections, move the web objects between the lists, and Restore Defaults moves them back.
 */
@DisplayName("WAR export wizard components and services pages")
public class WebObjectSelectionPagesIntegrationTest extends AbstractExportWarWizardIntegrationTest
{
	@TempDir
	Path tmp;

	/** the page creates the exported list first and the available list second */
	private static List exported(Composite page)
	{
		return find(page, List.class, 0);
	}

	private static List available(Composite page)
	{
		return find(page, List.class, 1);
	}

	private static void select(List list, int index)
	{
		list.setSelection(index);
		list.notifyListeners(SWT.Selection, new Event());
	}

	@Test
	@DisplayName("a component moves to the exported list with '>' and back with '<'; '>>' exports all; Restore Defaults resets")
	public void componentsPage()
	{
		openWizard(tmp, s -> { });
		show(DRIVERS);
		waitForSearchJob();
		press(dialogButton("Next"));
		assertEquals(COMPONENTS, dialog.getCurrentPage().getName(), "the components page follows the driver page");
		Composite page = pageControl(COMPONENTS);
		List exported = exported(page);
		List available = available(page);
		assertEquals(0, exported.getItemCount(), "an empty solution uses no component explicitly");
		assertTrue(available.getItemCount() > 0, "the default packages offer components");
		assertTrue(button(page, ">>").isEnabled(), "'>>' is enabled while components are available");
		assertFalse(button(page, ">").isEnabled(), "'>' needs a selection");

		String first = available.getItem(0);
		select(available, 0);
		assertTrue(button(page, ">").isEnabled(), "selecting an available component enables '>'");
		press(button(page, ">"));
		assertArrayEquals(new String[] { first }, exported.getItems(), "'>' exports the selected component");
		assertFalse(Arrays.asList(available.getItems()).contains(first));

		select(exported, 0);
		assertTrue(button(page, "<").isEnabled(), "a component the solution does not use can be removed");
		press(button(page, "<"));
		assertEquals(0, exported.getItemCount(), "'<' removes it");
		assertEquals(first, available.getItem(0), "the available list stays sorted");

		int all = available.getItemCount();
		press(button(page, ">>"));
		assertEquals(all, exported.getItemCount(), "'>>' exports every available component");
		assertEquals(0, available.getItemCount());
		assertFalse(button(page, ">>").isEnabled());

		restoreDefaults();
		assertEquals(0, exported.getItemCount(), "Restore Defaults keeps only the components the solution uses");
		assertEquals(all, available.getItemCount());
	}

	@Test
	@DisplayName("Next on the components page shows the services page with its own lists")
	public void servicesPage()
	{
		openWizard(tmp, s -> { });
		show(DRIVERS);
		waitForSearchJob();
		press(dialogButton("Next"));
		press(dialogButton("Next"));
		assertEquals(SERVICES, dialog.getCurrentPage().getName(), "the services page follows the components page");
		Composite page = pageControl(SERVICES);
		assertTrue(available(page).getItemCount() > 0, "the default packages offer services");
		String first = available(page).getItem(0);
		select(available(page), 0);
		press(button(page, ">"));
		assertTrue(Arrays.asList(exported(page).getItems()).contains(first), "'>' exports the selected service");
		press(dialogButton("Next"));
		assertEquals(ADMIN, dialog.getCurrentPage().getName(), "the default admin page follows the services page");
	}
}
