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
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The servoy.properties / log4j / web.xml page of the WAR export wizard: each typed file is validated with the exact page message, an error
 * disables Next, a valid properties file ends the page routing (the servers come from the file) and Restore Defaults clears the fields.
 */
@DisplayName("WAR export wizard servoy properties page")
public class ServoyPropertiesSelectionPageIntegrationTest extends AbstractExportWarWizardIntegrationTest
{
	@TempDir
	Path tmp;

	private Text field(int index)
	{
		return find(pageControl(PROPERTIES), Text.class, index);
	}

	private IMessageProvider messages()
	{
		return (IMessageProvider)page(PROPERTIES);
	}

	private void assertError(String message)
	{
		assertEquals(message, messages().getMessage());
		assertEquals(IMessageProvider.ERROR, messages().getMessageType());
		assertFalse(page(PROPERTIES).isPageComplete(), "an error makes the page incomplete");
		assertFalse(dialogButton("Next").isEnabled(), "an error disables Next");
	}

	@Test
	@DisplayName("empty fields need no file: the page is complete and Next goes to the license page")
	public void emptyFields()
	{
		openWizard(tmp, s -> { });
		show(PROPERTIES);
		assertEquals("", field(0).getText());
		assertNull(messages().getMessage());
		assertTrue(dialogButton("Next").isEnabled());
		press(dialogButton("Next"));
		assertEquals(LICENSE, dialog.getCurrentPage().getName(), "without a properties file the license page follows");
	}

	@Test
	@DisplayName("a servoy.properties file that does not exist is reported")
	public void missingPropertiesFile()
	{
		openWizard(tmp, s -> { });
		show(PROPERTIES);
		type(field(0), tmp.resolve("missing.properties").toString());
		assertError("Specified servoy properties file doesn't exist.");
	}

	@Test
	@DisplayName("a folder as servoy.properties is reported")
	public void propertiesFolder() throws Exception
	{
		Path folder = Files.createDirectory(tmp.resolve("props"));
		openWizard(tmp, s -> { });
		show(PROPERTIES);
		type(field(0), folder.toString());
		assertError("Specified servoy properties file is a folder.");
	}

	@Test
	@DisplayName("a properties file without ServerManager.numberOfServers is reported")
	public void noNumberOfServers() throws Exception
	{
		Path props = write(tmp.resolve("a.properties"), "a=b\n");
		openWizard(tmp, s -> { });
		show(PROPERTIES);
		type(field(0), props.toString());
		assertError("File '" + props + "' doesn't look like a valid servoy properties file; no database servers are defined " +
			"(ServerManager.numberOfServers is not defined).");
	}

	@Test
	@DisplayName("a properties file without repository_server is reported")
	public void noRepositoryServer() throws Exception
	{
		Path props = write(tmp.resolve("b.properties"), "ServerManager.numberOfServers=1\nserver.0.serverName=other\n");
		openWizard(tmp, s -> { });
		show(PROPERTIES);
		type(field(0), props.toString());
		assertError("Servoy properties file '" + props + "' is not valid because it doesn't contain 'repository_server' database (which is required).");
	}

	@Test
	@DisplayName("a valid properties file is accepted and is the last page: the servers come from the file")
	public void validPropertiesFile() throws Exception
	{
		Path props = write(tmp.resolve("c.properties"), "ServerManager.numberOfServers=1\nserver.0.serverName=repository_server\n");
		openWizard(tmp, s -> { });
		show(PROPERTIES);
		type(field(0), props.toString());
		assertNull(messages().getMessage(), "a valid file gives no message");
		assertTrue(page(PROPERTIES).isPageComplete());
		assertNull(page(PROPERTIES).getNextPage(), "with a properties file the wizard has no next page");
		assertFalse(dialogButton("Next").isEnabled(), "Next is disabled on the last page");
	}

	@Test
	@DisplayName("a missing or empty log4j configuration file is reported")
	public void log4jFile() throws Exception
	{
		Path empty = write(tmp.resolve("log4j.xml"), "  ");
		openWizard(tmp, s -> { });
		show(PROPERTIES);
		type(field(1), tmp.resolve("nolog4j.xml").toString());
		assertError("Specified log4j configuration file doesn't exist.");
		type(field(1), empty.toString());
		assertError("Specified log4j configuration file has no content");
		type(field(1), "");
		assertNull(messages().getMessage(), "an empty field clears the error");
		assertTrue(dialogButton("Next").isEnabled());
	}

	@Test
	@DisplayName("a missing web.xml or one without the servoy version comment is reported")
	public void webXmlFile() throws Exception
	{
		Path notServoy = write(tmp.resolve("web.xml"), "<web-app/>");
		openWizard(tmp, s -> { });
		show(PROPERTIES);
		type(field(2), tmp.resolve("noweb.xml").toString());
		assertError("Specified web.xml file doesn't exist.");
		type(field(2), notServoy.toString());
		assertError("Specified web.xml file is not a valid servoy web.xml file (doesn't contain he servoy version comment)");
	}

	@Test
	@DisplayName("the stored files are shown and Restore Defaults clears them and the error")
	public void restoreDefaultsClears()
	{
		String missing = tmp.resolve("gone.properties").toString();
		openWizard(tmp, s -> s.put("export.servoyPropertiesFileName", missing));
		show(PROPERTIES);
		Composite page = pageControl(PROPERTIES);
		assertEquals(missing, field(0).getText(), "the stored properties file");
		assertError("Specified servoy properties file doesn't exist.");
		press(button(page, "Restore Defaults"));
		assertEquals("", field(0).getText());
		assertNull(messages().getMessage(), "Restore Defaults clears the error");
		assertTrue(dialogButton("Next").isEnabled());
	}
}
