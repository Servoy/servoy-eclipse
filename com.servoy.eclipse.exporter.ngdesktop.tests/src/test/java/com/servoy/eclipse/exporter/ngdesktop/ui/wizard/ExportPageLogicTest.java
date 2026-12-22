package com.servoy.eclipse.exporter.ngdesktop.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.dialogs.DialogSettings;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ExportPageLogicTest
{
	@TempDir
	Path tempDir;

	private static List<String> platforms(String... names)
	{
		return new ArrayList<>(List.of(names));
	}

	@Nested
	class Versions
	{
		@Test
		void starPrefixIsDeprecated()
		{
			assertAll(
				() -> assertTrue(ExportPageLogic.isDeprecatedVersion("* 2021.3")),
				() -> assertFalse(ExportPageLogic.isDeprecatedVersion("2024.3")));
		}

		@Test
		void noPlatformIsNeverUpdatable()
		{
			assertFalse(ExportPageLogic.isUpdatableVersion(platforms(), "2024.3"));
		}

		@Test
		void firstSupportedVersionAndLaterAreUpdatable()
		{
			assertAll(
				() -> assertTrue(ExportPageLogic.isUpdatableVersion(platforms("linux"), "2020.12")),
				() -> assertTrue(ExportPageLogic.isUpdatableVersion(platforms("linux"), "2024.3")),
				() -> assertFalse(ExportPageLogic.isUpdatableVersion(platforms("linux"), "2020.9")));
		}

		@Test
		void versionIndexIsFoundOrMinusOne()
		{
			List<String> versions = platforms("2024.3", "2023.9");
			assertAll(
				() -> assertEquals(1, ExportPageLogic.versionIndex(versions, "2023.9")),
				() -> assertEquals(-1, ExportPageLogic.versionIndex(versions, "2019.3")),
				() -> assertEquals(-1, ExportPageLogic.versionIndex(versions, null)));
		}
	}

	@Nested
	class Platforms
	{
		@Test
		void unselectedPlatformIsAdded()
		{
			List<String> selected = platforms("win");
			ExportPageLogic.togglePlatform(selected, "mac");
			assertEquals(List.of("win", "mac"), selected);
		}

		@Test
		void selectedPlatformIsRemoved()
		{
			List<String> selected = platforms("win", "mac");
			ExportPageLogic.togglePlatform(selected, "win");
			assertEquals(List.of("mac"), selected);
		}
	}

	@Nested
	class IncludeUpdate
	{
		@Test
		void withoutWindowsTheButtonIsHidden()
		{
			assertEquals(new ExportPageLogic.IncludeUpdateState(false, null, false),
				ExportPageLogic.includeUpdateState(platforms("mac"), "2024.3", true));
		}

		@Test
		void oldVersionHidesTheButton()
		{
			assertEquals(new ExportPageLogic.IncludeUpdateState(false, null, false),
				ExportPageLogic.includeUpdateState(platforms("win"), "2020.9", true));
		}

		@Test
		void onlyWindowsShowsPlainTextAndKeepsSelection()
		{
			assertEquals(new ExportPageLogic.IncludeUpdateState(true, "Include update", false),
				ExportPageLogic.includeUpdateState(platforms("win"), "2024.3", true));
		}

		@Test
		void severalPlatformsMentionWindowsAndClearAnUnselectedButton()
		{
			assertEquals(new ExportPageLogic.IncludeUpdateState(true, "Include update (Windows)", true),
				ExportPageLogic.includeUpdateState(platforms("win", "linux"), "2024.3", false));
		}
	}

	@Nested
	class UpdateUrl
	{
		@Test
		void storedUrlIsKept()
		{
			assertEquals("https://upd.example.com/x",
				ExportPageLogic.updateUrl("https://upd.example.com/x", "http://ignored", () -> "unused"));
		}

		@ParameterizedTest
		@NullAndEmptySource
		@ValueSource(strings = { "  " })
		void withoutStoredUrlTheApplicationHostIsUsed(String stored)
		{
			assertEquals("https://apps.example.com:8443/updates",
				ExportPageLogic.updateUrl(stored, " https://apps.example.com:8443/solution/crm/index.html ", () -> "unused"));
		}

		@Test
		void malformedApplicationTextFallsBackToTheDefaultUrl()
		{
			assertEquals("http://localhost:8183/updates",
				ExportPageLogic.updateUrl(null, "not a url", () -> "http://localhost:8183/solution/crm/index.html"));
		}

		@Test
		void malformedDefaultUrlIsReturnedAsIs()
		{
			assertEquals("also bad", ExportPageLogic.updateUrl(null, "not a url", () -> "also bad"));
		}
	}

	@Nested
	class Paths
	{
		@ParameterizedTest
		@NullAndEmptySource
		@ValueSource(strings = { "  " })
		void missingAppNameGivesDefault(String name)
		{
			assertEquals("ngdesktop", ExportPageLogic.appName(name));
		}

		@Test
		void storedAppNameIsKept()
		{
			assertEquals("MyApp", ExportPageLogic.appName("MyApp"));
		}

		@Test
		void existingPathIsKept()
		{
			assertEquals(tempDir.toString(), ExportPageLogic.dlgInitPath(tempDir.toString(), "home", () -> "import"));
		}

		@Test
		void missingPathGivesUserHome()
		{
			assertEquals("home", ExportPageLogic.dlgInitPath(tempDir.resolve("missing").toString(), "home", () -> "import"));
		}

		@Test
		void withoutUserHomeTheImportPathIsUsed()
		{
			assertEquals("import", ExportPageLogic.dlgInitPath(null, null, () -> "import"));
		}

		@Test
		void directoryIsItsOwnFilterPath()
		{
			assertEquals(tempDir.toFile().getAbsolutePath(), ExportPageLogic.browseFilterPath(tempDir.toString()));
		}

		@Test
		void fileGivesItsParentAsFilterPath() throws Exception
		{
			Path file = Files.createFile(tempDir.resolve("logo.png"));
			assertEquals(tempDir.toString(), ExportPageLogic.browseFilterPath(file.toString()));
		}
	}

	@Nested
	class SaveState
	{
		private ExportPageLogic.PageValues values(String version, boolean visible, boolean selected)
		{
			return new ExportPageLogic.PageValues(" http://app ", version, visible, selected, " icon.png ", " img.bmp ", " (c) ", " 600 ",
				" 800 ", " MyApp ", " http://upd ", " dev@servoy.com ", true);
		}

		@Test
		void allValuesAreStoredTrimmedExceptCopyright()
		{
			DialogSettings settings = new DialogSettings("s");
			ExportPageLogic.saveState(settings, platforms("win", "linux"), values("2024.3", true, true));
			assertAll(
				() -> assertTrue(settings.getBoolean("win_export")),
				() -> assertFalse(settings.getBoolean("osx_export")),
				() -> assertTrue(settings.getBoolean("linux_export")),
				() -> assertEquals("http://app", settings.get("app_url")),
				() -> assertEquals("2024.3", settings.get("ngdesktop_version")),
				() -> assertTrue(settings.getBoolean("include_update")),
				() -> assertEquals("icon.png", settings.get("icon_path")),
				() -> assertEquals("img.bmp", settings.get("image_path")),
				() -> assertEquals(" (c) ", settings.get("copyright")),
				() -> assertEquals("600", settings.get("ngdesktop_height")),
				() -> assertEquals("800", settings.get("ngdesktop_width")),
				() -> assertEquals("MyApp", settings.get("application_name")),
				() -> assertEquals("http://upd", settings.get("update_url")),
				() -> assertEquals("dev@servoy.com", settings.get("email_address")),
				() -> assertTrue(settings.getBoolean("store_data")));
		}

		@Test
		void deprecatedMarkerIsStrippedFromTheVersion()
		{
			DialogSettings settings = new DialogSettings("s");
			ExportPageLogic.saveState(settings, platforms("mac"), values("* 2021.3", true, true));
			assertEquals("2021.3", settings.get("ngdesktop_version"));
		}

		@Test
		void unselectedIncludeUpdateIsStoredAsFalse()
		{
			DialogSettings settings = new DialogSettings("s");
			settings.put("include_update", true);
			ExportPageLogic.saveState(settings, platforms("win"), values("2024.3", true, false));
			assertFalse(settings.getBoolean("include_update"));
		}

		@Test
		void hiddenIncludeUpdateIsStoredAsFalse()
		{
			DialogSettings settings = new DialogSettings("s");
			ExportPageLogic.saveState(settings, platforms("mac"), values("2024.3", false, true));
			assertFalse(settings.getBoolean("include_update"));
		}
	}
}
