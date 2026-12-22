package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.jface.dialogs.DialogSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.exporter.mobile.ui.wizard.PhoneGapApplicationPageLogic.PageProperties;
import com.servoy.eclipse.exporter.mobile.ui.wizard.PhoneGapApplicationPageLogic.PhoneGapFields;

class PhoneGapApplicationPageLogicTest
{
	private final DialogSettings settings = new DialogSettings("test");

	@TempDir
	Path tempDir;

	private File config(String xml) throws IOException
	{
		return Files.writeString(tempDir.resolve("config.xml"), xml).toFile();
	}

	@Test
	void configXmlIsTheDefaultPerSolution()
	{
		boolean unset = PhoneGapApplicationPageLogic.hasConfigXml(settings, "sol");
		settings.put(PhoneGapApplicationPage.HAS_CONFIG_FILE_KEY + "sol", false);
		assertAll(() -> assertTrue(unset), () -> assertFalse(PhoneGapApplicationPageLogic.hasConfigXml(settings, "sol")),
			() -> assertTrue(PhoneGapApplicationPageLogic.hasConfigXml(settings, "other")));
	}

	@Test
	void phoneGapFieldsDefaultToEmpty()
	{
		assertEquals(new PhoneGapFields("", "", "", false, ""), PhoneGapApplicationPageLogic.phoneGapFields(settings, "sol"));
	}

	@Test
	void phoneGapFieldsAreReadForTheSolution()
	{
		settings.put(PhoneGapApplicationPage.APPLICATION_NAME_KEY + "sol", "App");
		settings.put(PhoneGapApplicationPage.APPLICATION_DESCRIPTION_KEY + "sol", "Desc");
		settings.put(PhoneGapApplicationPage.APPLICATION_VERSION_KEY + "sol", "1.0");
		settings.put(PhoneGapApplicationPage.IS_APPLICATION_PUBLIC_KEY + "sol", true);
		settings.put(PhoneGapApplicationPage.APPLICATION_ICON_KEY + "sol", "icon.png");
		assertEquals(new PhoneGapFields("App", "Desc", "1.0", true, "icon.png"), PhoneGapApplicationPageLogic.phoneGapFields(settings, "sol"));
	}

	@Test
	void selectedCertificatesAreSplitOnComma()
	{
		String[] none = PhoneGapApplicationPageLogic.selectedCertificates(settings, "sol");
		settings.put(PhoneGapApplicationPage.CERTIFICATES_KEY + "sol", "ios,android");
		assertAll(() -> assertNull(none),
			() -> assertArrayEquals(new String[] { "ios", "android" }, PhoneGapApplicationPageLogic.selectedCertificates(settings, "sol")),
			() -> assertArrayEquals(new String[0], PhoneGapApplicationPageLogic.certificatesOrEmpty(null)),
			() -> assertArrayEquals(new String[] { "a" }, PhoneGapApplicationPageLogic.certificatesOrEmpty(new String[] { "a" })));
	}

	@Test
	void phoneGapApplicationUsesTheFormFields() throws Exception
	{
		PhoneGapApplication app = PhoneGapApplicationPageLogic.application(true, "App", "1.0", "Desc", "icon.png", null, new String[] { "ios" }, true);
		assertAll(() -> assertEquals("App", app.getTitle()), () -> assertEquals("1.0", app.getVersion()), () -> assertEquals("Desc", app.getDescription()),
			() -> assertEquals("icon.png", app.getIconPath()), () -> assertTrue(app.isPublicApplication()),
			() -> assertArrayEquals(new String[] { "ios" }, app.getCertificates()));
	}

	@Test
	void configXmlApplicationUsesOnlyTheConfigName() throws Exception
	{
		File file = config("<widget><name>Cfg App</name></widget>");
		PhoneGapApplication app = PhoneGapApplicationPageLogic.application(false, "App", "1.0", "Desc", "icon.png", file, new String[0], false);
		assertAll(() -> assertEquals("Cfg App", app.getTitle()), () -> assertNull(app.getVersion()), () -> assertNull(app.getDescription()),
			() -> assertNull(app.getIconPath()), () -> assertFalse(app.isPublicApplication()));
	}

	@Test
	void configNameErrors() throws IOException
	{
		File empty = config("<widget><name></name></widget>");
		Exception noName = assertThrows(Exception.class, () -> PhoneGapApplicationPageLogic.configApplicationName(empty));
		File broken = config("<widget>");
		Exception unparsable = assertThrows(Exception.class, () -> PhoneGapApplicationPageLogic.configApplicationName(broken));
		assertAll(() -> assertEquals("The XML configuration file does not specify the application name.", noName.getMessage()),
			() -> assertTrue(unparsable.getMessage().startsWith("The XML configuration file cannot be parsed: ")));
	}

	@Test
	void errorMessagesInOrder()
	{
		assertAll(() -> assertNull(PhoneGapApplicationPageLogic.errorMessage(true, true, "", true, "")),
			() -> assertEquals("No PhoneGap application name specified.", PhoneGapApplicationPageLogic.errorMessage(false, true, "", true, "")),
			() -> assertEquals("No PhoneGap application name specified.", PhoneGapApplicationPageLogic.errorMessage(false, true, null, false, null)),
			() -> assertEquals("No config.xml file specified.", PhoneGapApplicationPageLogic.errorMessage(false, false, "", true, "")),
			() -> assertEquals("No config.xml file specified.", PhoneGapApplicationPageLogic.errorMessage(false, true, "App", true, null)),
			() -> assertNull(PhoneGapApplicationPageLogic.errorMessage(false, true, "App", false, "")),
			() -> assertNull(PhoneGapApplicationPageLogic.errorMessage(false, false, "", true, "c.xml")));
	}

	@Test
	void configFileIsNullOnlyForAnEmptyConfigXmlPath()
	{
		assertAll(() -> assertNull(PhoneGapApplicationPageLogic.configFile(true, "")),
			() -> assertEquals(new File(""), PhoneGapApplicationPageLogic.configFile(false, "")),
			() -> assertEquals(new File("c.xml"), PhoneGapApplicationPageLogic.configFile(true, "c.xml")));
	}

	@Test
	void allPropertiesAreSavedPerSolution()
	{
		PhoneGapApplicationPageLogic.saveProperties(settings, "sol",
			new PageProperties(true, "c.xml", "App", "Desc", "1.0", true, "icon.png", new String[] { "ios", "android" }, true));
		assertAll(() -> assertEquals("true", settings.get(PhoneGapApplicationPage.HAS_CONFIG_FILE_KEY + "sol")),
			() -> assertEquals("c.xml", settings.get(PhoneGapApplicationPage.CONFIG_FILE_PATH_KEY + "sol")),
			() -> assertEquals("App", settings.get(PhoneGapApplicationPage.APPLICATION_NAME_KEY + "sol")),
			() -> assertEquals("Desc", settings.get(PhoneGapApplicationPage.APPLICATION_DESCRIPTION_KEY + "sol")),
			() -> assertEquals("1.0", settings.get(PhoneGapApplicationPage.APPLICATION_VERSION_KEY + "sol")),
			() -> assertEquals("true", settings.get(PhoneGapApplicationPage.IS_APPLICATION_PUBLIC_KEY + "sol")),
			() -> assertEquals("icon.png", settings.get(PhoneGapApplicationPage.APPLICATION_ICON_KEY + "sol")),
			() -> assertEquals("ios,android", settings.get(PhoneGapApplicationPage.CERTIFICATES_KEY + "sol")),
			() -> assertEquals("true", settings.get(PhoneGapApplicationPage.OPEN_PHONEGAP_BUILD_PAGE_KEY)));
	}

	@Test
	void noSelectedCertificateKeepsThePreviousSelection()
	{
		settings.put(PhoneGapApplicationPage.CERTIFICATES_KEY + "sol", "ios");
		PhoneGapApplicationPageLogic.saveProperties(settings, "sol", new PageProperties(false, "", "", "", "", false, "", new String[0], false));
		assertAll(() -> assertEquals("ios", settings.get(PhoneGapApplicationPage.CERTIFICATES_KEY + "sol")),
			() -> assertEquals("false", settings.get(PhoneGapApplicationPage.HAS_CONFIG_FILE_KEY + "sol")));
	}
}
