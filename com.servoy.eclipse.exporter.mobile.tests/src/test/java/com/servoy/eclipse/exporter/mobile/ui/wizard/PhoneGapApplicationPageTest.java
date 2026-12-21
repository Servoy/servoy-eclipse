package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;

/**
 * The widget-free parts of the PhoneGap application page: reading the application name from a config.xml in a temporary folder, and the
 * page state when the export is a WAR export (the WAR export page is a mock). No control is created.
 */
class PhoneGapApplicationPageTest
{
	@TempDir
	File tmp;

	private final PhoneGapApplicationPage page = new PhoneGapApplicationPage("PhoneGap Application", mock(MobileExporter.class));

	private File config(String content) throws IOException
	{
		File file = new File(tmp, "config.xml");
		Files.writeString(file.toPath(), content);
		return file;
	}

	@Test
	void applicationNameIsReadFromTheWidgetName() throws Exception
	{
		File file = config("<?xml version=\"1.0\"?><widget id=\"com.example\"><name>My App</name><description>d</description></widget>");

		assertEquals("My App", page.getConfigApplicationName(file));
	}

	@Test
	void emptyApplicationNameIsRejected() throws IOException
	{
		File file = config("<widget><name></name></widget>");

		Exception e = assertThrows(Exception.class, () -> page.getConfigApplicationName(file));
		assertEquals("The XML configuration file does not specify the application name.", e.getMessage());
	}

	@Test
	void missingApplicationNameIsRejected() throws IOException
	{
		File file = config("<widget><description>no name</description></widget>");

		Exception e = assertThrows(Exception.class, () -> page.getConfigApplicationName(file));
		assertEquals("The XML configuration file does not specify the application name.", e.getMessage());
	}

	@Test
	void nameOutsideTheWidgetRootIsNotUsed() throws IOException
	{
		File file = config("<config><name>Wrong</name></config>");

		Exception e = assertThrows(Exception.class, () -> page.getConfigApplicationName(file));
		assertEquals("The XML configuration file does not specify the application name.", e.getMessage());
	}

	@Test
	void unparsableConfigIsReported() throws IOException
	{
		File file = config("<widget><name>broken</widget>");

		Exception e = assertThrows(Exception.class, () -> page.getConfigApplicationName(file));
		assertTrue(e.getMessage().startsWith("The XML configuration file cannot be parsed: "), e.getMessage());
	}

	@Test
	void newPageHasTitleAndConnectorAndCannotFlip()
	{
		assertAll(() -> assertEquals("PhoneGap Application", page.getTitle()), () -> assertNotNull(page.getConnector()),
			() -> assertFalse(page.canFlipToNextPage()));
	}

	@Test
	void warExportIgnoresThePhoneGapErrorsAndCompletesThePage()
	{
		WarExportPage warExportPage = mock(WarExportPage.class);
		doReturn(Boolean.TRUE).when(warExportPage).isWarExport();
		page.setWarExportPage(warExportPage);

		assertAll(() -> assertNull(page.getErrorMessage()), () -> assertTrue(page.isPageComplete()));
	}
}
