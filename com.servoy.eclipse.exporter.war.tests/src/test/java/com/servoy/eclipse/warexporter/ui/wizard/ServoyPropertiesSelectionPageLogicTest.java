package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InOrder;

import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.eclipse.warexporter.ui.wizard.ServoyPropertiesSelectionPageLogic.BrowseTarget;
import com.servoy.eclipse.warexporter.ui.wizard.ServoyPropertiesSelectionPageLogic.FileDialogStart;
import com.servoy.eclipse.warexporter.ui.wizard.ServoyPropertiesSelectionPageLogic.LicenseWarning;

class ServoyPropertiesSelectionPageLogicTest
{
	@TempDir
	Path tmp;

	private final ExportWarModel model = mock(ExportWarModel.class);

	private String writeProperties(String content) throws IOException
	{
		String file = Files.writeString(tmp.resolve("servoy.properties"), content).toString();
		when(model.getServoyPropertiesFileName()).thenReturn(file);
		return file;
	}

	@Test
	void typingThePropertiesFileStoresItAndResetsSocketFactoryOverwrite()
	{
		ServoyPropertiesSelectionPageLogic.propertiesFileTyped(model, "a.properties");
		InOrder order = inOrder(model);
		order.verify(model).setServoyPropertiesFileName("a.properties");
		order.verify(model).setOverwriteSocketFactoryProperties(false);
	}

	@Test
	void browseTargetsHaveTheirDefaultFileAndExtensions()
	{
		assertAll(() -> assertEquals("servoy.properties", BrowseTarget.SERVOY_PROPERTIES.defaultFileName),
			() -> assertArrayEquals(new String[] { "*.properties" }, BrowseTarget.SERVOY_PROPERTIES.extensions),
			() -> assertEquals("log4j.xml", BrowseTarget.LOG4J.defaultFileName),
			() -> assertArrayEquals(new String[] { "*.xml", "*.json", "*.jsn", "*.yaml", "*.yml", "*.properties" }, BrowseTarget.LOG4J.extensions),
			() -> assertEquals("web.xml", BrowseTarget.WEB_XML.defaultFileName),
			() -> assertArrayEquals(new String[] { "*.xml" }, BrowseTarget.WEB_XML.extensions));
	}

	@Test
	void withoutWarFileTheDialogGetsNoStart()
	{
		when(model.getServoyPropertiesFileName()).thenReturn("x.properties");
		assertNull(ServoyPropertiesSelectionPageLogic.browseStart(model, BrowseTarget.SERVOY_PROPERTIES));
	}

	@Test
	void browseStartsAtTheDefaultFileWhenNoneIsSet()
	{
		when(model.getWarFileName()).thenReturn("out.war");
		FileDialogStart start = ServoyPropertiesSelectionPageLogic.browseStart(model, BrowseTarget.WEB_XML);
		assertAll(() -> assertNull(start.filterPath()), () -> assertEquals("web.xml", start.fileName()));
	}

	@Test
	void browseStartsAtTheCurrentFileOfEachTarget()
	{
		when(model.getWarFileName()).thenReturn("out.war");
		String props = tmp.resolve("my.properties").toString();
		String log4j = tmp.resolve("my-log4j.xml").toString();
		when(model.getServoyPropertiesFileName()).thenReturn(props);
		when(model.getLog4jConfigurationFile()).thenReturn(log4j);
		FileDialogStart propsStart = ServoyPropertiesSelectionPageLogic.browseStart(model, BrowseTarget.SERVOY_PROPERTIES);
		FileDialogStart log4jStart = ServoyPropertiesSelectionPageLogic.browseStart(model, BrowseTarget.LOG4J);
		assertAll(() -> assertEquals(tmp.toString(), propsStart.filterPath()), () -> assertEquals("my.properties", propsStart.fileName()),
			() -> assertEquals(tmp.toString(), log4jStart.filterPath()), () -> assertEquals("my-log4j.xml", log4jStart.fileName()));
	}

	@Test
	void browseOnADirectoryStartsInsideItWithoutFileName()
	{
		FileDialogStart start = ServoyPropertiesSelectionPageLogic.fileDialogStart(tmp.toString());
		assertAll(() -> assertEquals(tmp.toFile().getAbsolutePath(), start.filterPath()), () -> assertNull(start.fileName()));
	}

	@Test
	void chosenFileIsStoredOnItsTarget()
	{
		ServoyPropertiesSelectionPageLogic.fileChosen(model, BrowseTarget.SERVOY_PROPERTIES, "p");
		ServoyPropertiesSelectionPageLogic.fileChosen(model, BrowseTarget.LOG4J, "l");
		ServoyPropertiesSelectionPageLogic.fileChosen(model, BrowseTarget.WEB_XML, "w");
		verify(model).setServoyPropertiesFileName("p");
		verify(model).setLog4jConfigurationFile("l");
		verify(model).setWebXMLFileName("w");
	}

	@Test
	void withoutPropertiesFileBlankLog4jAndWebXmlAreStoredAsNull()
	{
		assertNull(ServoyPropertiesSelectionPageLogic.checkPage(model, "  ", ""));
		verify(model).setLog4jConfigurationFile(null);
		verify(model).setWebXMLFileName(null);
		verify(model, never()).checkServoyPropertiesFileExists();
	}

	@Test
	void missingPropertiesFileMessageStopsTheChecks()
	{
		when(model.getServoyPropertiesFileName()).thenReturn("nope.properties");
		when(model.checkServoyPropertiesFileExists()).thenReturn("Specified servoy properties file doesn't exist.");
		assertEquals("Specified servoy properties file doesn't exist.", ServoyPropertiesSelectionPageLogic.checkPage(model, "l", "w"));
		verify(model, never()).setLog4jConfigurationFile("l");
		verify(model, never()).setStartRMI(false);
	}

	@Test
	void propertiesWithoutServerCountAreRejected() throws IOException
	{
		String file = writeProperties("a=b");
		assertEquals("File '" + file +
			"' doesn't look like a valid servoy properties file; no database servers are defined (ServerManager.numberOfServers is not defined).",
			ServoyPropertiesSelectionPageLogic.checkPage(model, "", ""));
		verify(model).setStartRMI(false);
	}

	@Test
	void propertiesWithoutRepositoryServerAreRejected() throws IOException
	{
		String file = writeProperties("ServerManager.numberOfServers= 1 \nserver.0.serverName=example_data\n");
		assertEquals("Servoy properties file '" + file + "' is not valid because it doesn't contain 'repository_server' database (which is required).",
			ServoyPropertiesSelectionPageLogic.checkPage(model, "", ""));
	}

	@Test
	void unreadablePropertiesFileReportsTheLoadError()
	{
		String dir = tmp.toString();
		when(model.getServoyPropertiesFileName()).thenReturn(dir);
		String message = ServoyPropertiesSelectionPageLogic.checkServoyPropertiesFile(model);
		assertTrue(message.startsWith("Couldn't load the servoy properties file: " + dir + ", error: "), message);
	}

	@Test
	void validPropertiesThenLog4jErrorIsReported() throws IOException
	{
		writeProperties("ServerManager.numberOfServers=2\nserver.0.serverName=example_data\nserver.1.serverName=repository_server\n");
		when(model.checkLog4jConfigurationFile()).thenReturn("log4j bad");
		assertEquals("log4j bad", ServoyPropertiesSelectionPageLogic.checkPage(model, "log4j.xml", "web.xml"));
		verify(model).setLog4jConfigurationFile("log4j.xml");
		verify(model, never()).setWebXMLFileName("web.xml");
	}

	@Test
	void webXmlErrorIsReportedLast() throws IOException
	{
		writeProperties("ServerManager.numberOfServers=1\nserver.0.serverName=repository_server\n");
		when(model.checkWebXML()).thenReturn("web.xml bad");
		assertEquals("web.xml bad", ServoyPropertiesSelectionPageLogic.checkPage(model, "", "web.xml"));
		verify(model).setWebXMLFileName("web.xml");
	}

	@Test
	void licenseWarningKinds()
	{
		assertAll(() -> assertEquals(LicenseWarning.NONE, ServoyPropertiesSelectionPageLogic.licenseWarning(null)),
			() -> assertEquals(LicenseWarning.NONE, ServoyPropertiesSelectionPageLogic.licenseWarning(new Object[] { Boolean.FALSE, "c" })),
			() -> assertEquals(LicenseWarning.INVALID, ServoyPropertiesSelectionPageLogic.licenseWarning(new Object[] { Boolean.FALSE, "c", null })),
			() -> assertEquals(LicenseWarning.UPGRADE_NOT_SAVED,
				ServoyPropertiesSelectionPageLogic.licenseWarning(new Object[] { Boolean.TRUE, "c", "n" })));
	}

	@Test
	void licenseMessages()
	{
		assertAll(
			() -> assertEquals("License code 'c' defined in the selected properties file is invalid.",
				ServoyPropertiesSelectionPageLogic.invalidLicenseMessage(new Object[] { Boolean.FALSE, "c", null })),
			() -> assertEquals("License code 'c' defined in the selected properties file is invalid. expired",
				ServoyPropertiesSelectionPageLogic.invalidLicenseMessage(new Object[] { Boolean.FALSE, "c", " expired" })),
			() -> assertEquals(
				"License code 'c' was auto upgraded to 'n' but the changes could not be written to the selected properties file. Please adjust the 's.properties' file manually.",
				ServoyPropertiesSelectionPageLogic.upgradeNotSavedMessage(new Object[] { Boolean.TRUE, "c", "n" }, "s.properties")));
	}

	@Test
	void wizardDecidesNextPageOnlyWithoutPropertiesFile()
	{
		assertAll(() -> assertTrue(ServoyPropertiesSelectionPageLogic.wizardDecidesNextPage(null)),
			() -> assertFalse(ServoyPropertiesSelectionPageLogic.wizardDecidesNextPage("s.properties")));
	}

	@Test
	void restoreDefaultsClearsTheThreeFiles()
	{
		ServoyPropertiesSelectionPageLogic.restoreDefaults(model);
		verify(model).setServoyPropertiesFileName(null);
		verify(model).setLog4jConfigurationFile(null);
		verify(model).setWebXMLFileName(null);
	}
}
