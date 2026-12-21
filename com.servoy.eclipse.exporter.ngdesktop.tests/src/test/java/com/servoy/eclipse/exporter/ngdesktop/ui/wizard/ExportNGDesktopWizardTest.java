package com.servoy.eclipse.exporter.ngdesktop.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import javax.imageio.ImageIO;

import org.eclipse.jface.dialogs.DialogSettings;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.resource.ImageRegistry;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.wizard.IWizardPage;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.exporter.ngdesktop.Activator;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.ClientVersion;
import com.servoy.j2db.persistence.Solution;

class ExportNGDesktopWizardTest
{
	@TempDir
	Path tempDir;

	private final DialogSettings workbenchSettings = new DialogSettings("workbench");
	private final List<String> confirmedUrls = new ArrayList<>();
	private boolean confirmAnswer;
	private ExportNGDesktopWizard wizard;

	private class TestWizard extends ExportNGDesktopWizard
	{
		@Override
		boolean confirmUnvalidatedUrl(String url)
		{
			confirmedUrls.add(url);
			return confirmAnswer;
		}

		@Override
		String getNgDesktopVersion(String selectedVersion)
		{
			return "resolved-" + selectedVersion;
		}
	}

	private ExportNGDesktopWizard createWizard(ServoyProject activeProject)
	{
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		when(model.getActiveProject()).thenReturn(activeProject);
		ServoyModelManager.setModelForTests(model);
		Activator activator = mock(Activator.class);
		when(activator.getDialogSettings()).thenReturn(workbenchSettings);
		try (MockedStatic<Activator> activatorStatic = mockStatic(Activator.class);
			MockedStatic<JFaceResources> jface = mockStatic(JFaceResources.class))
		{
			activatorStatic.when(Activator::getDefault).thenReturn(activator);
			jface.when(JFaceResources::getImageRegistry).thenReturn(mock(ImageRegistry.class));
			return new TestWizard();
		}
	}

	private static ServoyProject projectWithSolution(String solutionName)
	{
		ServoyProject project = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		doReturn(solutionName).when(solution).getName();
		doReturn(solution).when(project).getSolution();
		return project;
	}

	@BeforeEach
	void setUp()
	{
		wizard = createWizard(null);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	private static DialogSettings validSettings()
	{
		DialogSettings settings = new DialogSettings("export");
		settings.put("win_export", true);
		settings.put("application_name", "MyApp");
		settings.put("email_address", "dev@servoy.com");
		return settings;
	}

	private String validate(IDialogSettings settings)
	{
		return wizard.validate(settings).toString();
	}

	private Path png(String name, int width, int height) throws IOException
	{
		Path file = tempDir.resolve(name);
		ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", file.toFile());
		return file;
	}

	private Path fileOfSize(String name, int bytes) throws IOException
	{
		Path file = tempDir.resolve(name);
		Files.write(file, new byte[bytes]);
		return file;
	}

	@Nested
	class Constructor
	{
		@Test
		void withActiveProjectUsesSolutionSpecificSection()
		{
			ExportNGDesktopWizard projectWizard = createWizard(projectWithSolution("crm"));

			IDialogSettings section = workbenchSettings.getSection("NGDesktopExportWizard:crm");
			assertAll(
				() -> assertSame(section, projectWizard.getDialogSettings(), "solution section is the wizard's settings"),
				() -> assertEquals("NG Desktop Export", projectWizard.getWindowTitle()),
				() -> assertTrue(projectWizard.needsProgressMonitor()));
		}

		@Test
		void withActiveProjectReusesExistingSection()
		{
			IDialogSettings existing = workbenchSettings.addNewSection("NGDesktopExportWizard:crm");
			existing.put("application_name", "Kept");

			ExportNGDesktopWizard projectWizard = createWizard(projectWithSolution("crm"));

			assertSame(existing, projectWizard.getDialogSettings());
			assertEquals("Kept", projectWizard.getDialogSettings().get("application_name"));
		}

		@Test
		void withoutActiveProjectUsesGenericSection()
		{
			assertSame(workbenchSettings.getSection("NGDesktopExportWizard"), wizard.getDialogSettings());
			assertEquals(1, workbenchSettings.getSections().length, "only the generic section is created");
		}
	}

	@Test
	void addPagesAddsTheExportPage()
	{
		wizard.addPages();

		IWizardPage[] pages = wizard.getPages();
		assertEquals(1, pages.length);
		ExportPage page = assertInstanceOf(ExportPage.class, pages[0]);
		assertAll(
			() -> assertSame(wizard, page.getWizard()),
			() -> assertEquals("page1", page.getName()),
			() -> assertSame(page, wizard.getStartingPage()));
	}

	@Nested
	class Validate
	{
		@Test
		void validSettingsGiveNoError()
		{
			assertEquals("", validate(validSettings()));
		}

		@Test
		void noPlatformSelectedIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("win_export", false);

			assertEquals("At least one platform must be selected\n", validate(settings));
		}

		@ParameterizedTest
		@ValueSource(strings = { "win_export", "osx_export", "linux_export" })
		void anySinglePlatformIsEnough(String platformKey)
		{
			DialogSettings settings = validSettings();
			settings.put("win_export", false);
			settings.put(platformKey, true);

			assertEquals("", validate(settings));
		}

		@Test
		void missingIconIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("icon_path", tempDir.resolve("missing.png").toString());

			assertEquals("missing.png doesn't exist. Is a directory?\n", validate(settings));
		}

		@Test
		void iconThatIsADirectoryIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("icon_path", tempDir.toString());

			assertEquals(tempDir.getFileName() + " doesn't exist. Is a directory?\n", validate(settings));
		}

		@Test
		void iconOverTheSizeLimitIsReported() throws IOException
		{
			DialogSettings settings = validSettings();
			settings.put("icon_path", fileOfSize("big.png", ExportNGDesktopWizard.LOGO_SIZE * 1024 + 1).toString());

			assertEquals("Logo file exceeds the maximum allowed limit (262144 KB): 262145\n", validate(settings));
		}

		@Test
		void iconSmallerThan512IsReported() throws IOException
		{
			DialogSettings settings = validSettings();
			settings.put("icon_path", png("small.png", 512, 300).toString());

			assertEquals("Image size too small (512.0 : 300.0)\n", validate(settings));
		}

		@Test
		void iconNarrowerThan512IsReported() throws IOException
		{
			DialogSettings settings = validSettings();
			settings.put("icon_path", png("narrow.png", 100, 512).toString());

			assertEquals("Image size too small (100.0 : 512.0)\n", validate(settings));
		}

		@Test
		void icon512By512IsAccepted() throws IOException
		{
			DialogSettings settings = validSettings();
			settings.put("icon_path", png("logo.png", 512, 512).toString());

			assertEquals("", validate(settings));
		}

		@Test
		void blankIconPathIsIgnored()
		{
			DialogSettings settings = validSettings();
			settings.put("icon_path", "   ");

			assertEquals("", validate(settings));
		}

		@Test
		void missingImageIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("image_path", tempDir.resolve("missing.bmp").toString());

			assertEquals("missing.bmp  doesn't exist. Is a directory?\n", validate(settings));
		}

		@Test
		void imageOverTheSizeLimitIsReported() throws IOException
		{
			DialogSettings settings = validSettings();
			settings.put("image_path", fileOfSize("big.bmp", ExportNGDesktopWizard.IMG_SIZE * 1024 + 1).toString());

			assertEquals("Image file exceeds the maximum allowed limit (524288 KB): 524289\n", validate(settings));
		}

		@Test
		void imageAtTheSizeLimitIsAccepted() throws IOException
		{
			DialogSettings settings = validSettings();
			settings.put("image_path", fileOfSize("installer.bmp", ExportNGDesktopWizard.IMG_SIZE * 1024).toString());

			assertEquals("", validate(settings));
		}

		@Test
		void copyrightOverTheLimitIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("copyright", "c".repeat(ExportNGDesktopWizard.COPYRIGHT_LENGTH + 1));

			assertEquals("Copyright string exceeds the maximum allowed limit (128 chars): 129\n", validate(settings));
		}

		@Test
		void copyrightAtTheLimitIsAccepted()
		{
			DialogSettings settings = validSettings();
			settings.put("copyright", "c".repeat(ExportNGDesktopWizard.COPYRIGHT_LENGTH));

			assertEquals("", validate(settings));
		}

		@ParameterizedTest
		@ValueSource(strings = { "0", "-10" })
		void nonPositiveWidthIsReported(String width)
		{
			DialogSettings settings = validSettings();
			settings.put("ngdesktop_width", width);

			assertEquals("Invalid width size: " + width + "\n", validate(settings));
		}

		@ParameterizedTest
		@ValueSource(strings = { "0", "-10" })
		void nonPositiveHeightIsReported(String height)
		{
			DialogSettings settings = validSettings();
			settings.put("ngdesktop_width", "800");
			settings.put("ngdesktop_height", height);

			assertEquals("Invalid height size: " + height + "\n", validate(settings));
		}

		@Test
		void nonNumericWidthIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("ngdesktop_width", "wide");

			assertEquals("NumberFormatException: For input string: \"wide\"\n", validate(settings));
		}

		@Test
		void nonNumericHeightIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("ngdesktop_height", "tall");

			assertEquals("NumberFormatException: For input string: \"tall\"\n", validate(settings));
		}

		@Test
		void positiveSizeIsAccepted()
		{
			DialogSettings settings = validSettings();
			settings.put("ngdesktop_width", "800");
			settings.put("ngdesktop_height", "600");

			assertEquals("", validate(settings));
		}

		@ParameterizedTest
		@NullAndEmptySource
		@ValueSource(strings = { "   " })
		void includeUpdateWithoutUrlIsReported(String updateUrl)
		{
			DialogSettings settings = validSettings();
			settings.put("include_update", true);
			settings.put("update_url", updateUrl);

			assertEquals("Please provide server address for the update packages\n", validate(settings));
		}

		@Test
		void includeUpdateWithValidUrlIsAcceptedWithoutConfirmation()
		{
			DialogSettings settings = validSettings();
			settings.put("include_update", true);
			settings.put("update_url", "https://updates.example.com/updates");

			assertEquals("", validate(settings));
			assertTrue(confirmedUrls.isEmpty(), "a valid URL needs no confirmation");
		}

		@Test
		void unvalidatedUrlRejectedByTheUserIsReported()
		{
			confirmAnswer = false;
			DialogSettings settings = validSettings();
			settings.put("update_url", "not a url");

			assertEquals("Invalid URL: not a url\n", validate(settings));
			assertEquals(List.of("not a url"), confirmedUrls);
		}

		@Test
		void unvalidatedUrlAcceptedByTheUserPasses()
		{
			confirmAnswer = true;
			DialogSettings settings = validSettings();
			settings.put("include_update", true);
			settings.put("update_url", "not a url");

			assertEquals("", validate(settings));
			assertEquals(List.of("not a url"), confirmedUrls);
		}

		@ParameterizedTest
		@NullAndEmptySource
		@ValueSource(strings = { "   " })
		void missingApplicationNameIsReported(String name)
		{
			DialogSettings settings = validSettings();
			settings.put("application_name", name);

			assertEquals("Provide a name for the application ...\n", validate(settings));
		}

		@Test
		void applicationNameOverTheLimitIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("application_name", "a".repeat(ExportNGDesktopWizard.APP_NAME_LENGTH + 1));

			assertEquals("Application name string exceeds the maximum allowed limit (20 chars): 21\n", validate(settings));
		}

		@Test
		void applicationNameAtTheLimitIsAccepted()
		{
			DialogSettings settings = validSettings();
			settings.put("application_name", "a".repeat(ExportNGDesktopWizard.APP_NAME_LENGTH));

			assertEquals("", validate(settings));
		}

		@ParameterizedTest
		@NullAndEmptySource
		@ValueSource(strings = { "   " })
		void missingEmailIsReported(String email)
		{
			DialogSettings settings = validSettings();
			settings.put("email_address", email);

			assertEquals("Email address is missing ...\n", validate(settings));
		}

		@Test
		void emailWithoutAtSignIsReported()
		{
			DialogSettings settings = validSettings();
			settings.put("email_address", "nobody");

			assertEquals("Email address is not valid: nobody\n", validate(settings));
		}
	}

	@Nested
	class FormatRequest
	{
		private DialogSettings minimalSettings()
		{
			DialogSettings settings = new DialogSettings("export");
			settings.put("platform", "win");
			settings.put("login_token", "token-1");
			settings.put("application_name", "MyApp");
			settings.put("email_address", "dev@servoy.com");
			return settings;
		}

		@Test
		void minimalSettingsGiveOnlyTheMandatoryFields()
		{
			JSONObject json = new JSONObject(wizard.formatRequest(minimalSettings()));

			assertAll(
				() -> assertEquals(Set.of("platform", "includeUpdate", "loginToken", "applicationName", "devVersion", "emailAddress", "storageTimeout"),
					json.keySet()),
				() -> assertEquals("win", json.getString("platform")),
				() -> assertFalse(json.getBoolean("includeUpdate")),
				() -> assertEquals("token-1", json.getString("loginToken")),
				() -> assertEquals("MyApp", json.getString("applicationName")),
				() -> assertEquals(ClientVersion.getVersion(), json.getString("devVersion")),
				() -> assertEquals("dev@servoy.com", json.getString("emailAddress")),
				() -> assertEquals(0, json.getInt("storageTimeout")));
		}

		@Test
		void allOptionalFieldsAreSent() throws IOException
		{
			Path icon = png("logo.png", 16, 16);
			Path image = fileOfSize("installer.bmp", 32);
			DialogSettings settings = minimalSettings();
			settings.put("icon_path", icon.toString());
			settings.put("image_path", image.toString());
			settings.put("copyright", "(c) Servoy");
			settings.put("app_url", "http://localhost:8183/solution/crm/index.html");
			settings.put("ngdesktop_width", "800");
			settings.put("ngdesktop_height", "600");
			settings.put("ngdesktop_version", "2024.3");
			settings.put("include_update", true);
			settings.put("update_url", "https://updates.example.com/updates");
			settings.put("store_data", true);

			JSONObject json = new JSONObject(wizard.formatRequest(settings));

			assertAll(
				() -> assertEquals(Base64.getEncoder().encodeToString(Files.readAllBytes(icon)), json.getString("icon")),
				() -> assertEquals(Base64.getEncoder().encodeToString(Files.readAllBytes(image)), json.getString("image")),
				() -> assertEquals("(c) Servoy", json.getString("copyright")),
				() -> assertEquals("http://localhost:8183/solution/crm/index.html", json.getString("url")),
				() -> assertEquals("800", json.getString("width")),
				() -> assertEquals("600", json.getString("height")),
				() -> assertEquals("resolved-2024.3", json.getString("version")),
				() -> assertTrue(json.getBoolean("includeUpdate")),
				() -> assertEquals("https://updates.example.com/updates", json.getString("updateUrl")),
				() -> assertEquals(ExportNGDesktopWizard.STORE_TIMEOUT * 24, json.getInt("storageTimeout")));
		}

		@Test
		void emptyOptionalFieldsAreLeftOut()
		{
			DialogSettings settings = minimalSettings();
			for (String key : new String[] { "icon_path", "image_path", "copyright", "app_url", "ngdesktop_width", "ngdesktop_height", "ngdesktop_version", "update_url" })
			{
				settings.put(key, "");
			}

			JSONObject json = new JSONObject(wizard.formatRequest(settings));

			assertEquals(Set.of("platform", "includeUpdate", "loginToken", "applicationName", "devVersion", "emailAddress", "storageTimeout"), json.keySet());
		}

		@Test
		void unreadableIconGivesNoRequest()
		{
			DialogSettings settings = minimalSettings();
			settings.put("icon_path", tempDir.resolve("missing.png").toString());

			assertNull(wizard.formatRequest(settings));
		}
	}

	@Nested
	class ReasonPhrase
	{
		@Test
		void statusMessageIsReturned()
		{
			assertEquals("Quota exceeded", wizard.getReasonPhrase("{\"statusMessage\":\"Quota exceeded\"}"));
		}

		@Test
		void missingStatusMessageGivesDefault()
		{
			assertEquals("Unexpected error", wizard.getReasonPhrase("{\"status\":500}"));
		}

		@Test
		void invalidJsonGivesInternalServerError()
		{
			String parseError = assertThrows(JSONException.class, () -> new JSONObject("<html>")).getMessage();

			assertEquals("Internal server error: " + parseError, wizard.getReasonPhrase("<html>"));
		}
	}

	@Nested
	class EncodedData
	{
		@Test
		void nullPathGivesNull() throws IOException
		{
			assertNull(wizard.getEncodedData(null));
		}

		@Test
		void fileIsBase64Encoded() throws IOException
		{
			Path file = tempDir.resolve("data.bin");
			Files.write(file, new byte[] { 0, 1, 2, (byte)255 });

			assertEquals("AAEC/w==", wizard.getEncodedData(file.toString()));
		}

		@Test
		void missingFileThrows()
		{
			String path = tempDir.resolve("missing.bin").toString();

			assertThrows(FileNotFoundException.class, () -> wizard.getEncodedData(path));
		}
	}

	@Nested
	class ValidUrl
	{
		@Test
		void wellFormedUrlIsValid()
		{
			assertTrue(wizard.isValidUrl("https://ngdesktop-builder.servoy.com/build"));
		}

		@Test
		void urlWithoutProtocolIsInvalid()
		{
			assertFalse(wizard.isValidUrl("ngdesktop-builder.servoy.com"));
		}

		@Test
		void urlWithIllegalCharacterIsInvalid()
		{
			assertFalse(wizard.isValidUrl("http://exa mple.com/updates"));
		}
	}
}
