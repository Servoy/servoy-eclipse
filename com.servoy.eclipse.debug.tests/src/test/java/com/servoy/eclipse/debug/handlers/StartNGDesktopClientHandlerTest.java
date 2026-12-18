/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 */
package com.servoy.eclipse.debug.handlers;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.eclipse.core.runtime.IProgressMonitor;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.debug.Activator;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.preferences.NGDesktopConfiguration;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Utils;

/**
 * The NGDesktop launcher's version, version file, config file and archive handling, on a state location in a temp dir and with
 * a download "server" that is a file: URL of a temp dir, so nothing goes to the network and no process is started.
 */
class StartNGDesktopClientHandlerTest
{
	@TempDir
	Path state;
	@TempDir
	Path server;

	private MockedStatic<Activator> activator;
	private MockedStatic<ServoyLog> log;

	private String localPath;
	private String downloadUrl;
	private String version;
	private String prefix;

	@BeforeEach
	void setUp()
	{
		Activator plugin = mock(Activator.class);
		doReturn(org.eclipse.core.runtime.Path.fromOSString(state.toString())).when(plugin).getStateLocation();
		activator = mockStatic(Activator.class);
		activator.when(Activator::getDefault).thenReturn(plugin);
		log = mockStatic(ServoyLog.class);
		localPath = StartNGDesktopClientHandler.LOCAL_PATH;
		downloadUrl = StartNGDesktopClientHandler.DOWNLOAD_URL;
		version = StartNGDesktopClientHandler.NGDESKTOP_VERSION;
		prefix = StartNGDesktopClientHandler.NGDESKTOP_PREFIX;
		StartNGDesktopClientHandler.LOCAL_PATH = state.toString() + File.separator;
		StartNGDesktopClientHandler.DOWNLOAD_URL = server.toUri().toString();
		StartNGDesktopClientHandler.NGDESKTOP_VERSION = "2025.3.0";
		StartNGDesktopClientHandler.NGDESKTOP_PREFIX = "servoyngdesktop-2025.3.0";
	}

	@AfterEach
	void tearDown()
	{
		try
		{
			log.close();
			activator.close();
		}
		finally
		{
			StartNGDesktopClientHandler.LOCAL_PATH = localPath;
			StartNGDesktopClientHandler.DOWNLOAD_URL = downloadUrl;
			StartNGDesktopClientHandler.NGDESKTOP_VERSION = version;
			StartNGDesktopClientHandler.NGDESKTOP_PREFIX = prefix;
		}
	}

	private Path localVersionFile()
	{
		return state.resolve("servoyngdesktop-2025.3.0-archive.version");
	}

	private Path remoteVersionFile() throws IOException
	{
		Path dir = Files.createDirectories(server.resolve("2025.3.0"));
		return dir.resolve("servoyngdesktop-2025.3.0-archive.version");
	}

	@Nested
	class Version
	{
		@ParameterizedTest
		@CsvSource({ "2024.12.1,2024.12.1", "2024.12,2024.12.0", "1;rm -rf,2025.3.0", "../2024.3.0,2025.3.0" })
		@DisplayName("a requested version gets three numbers; an unsafe one falls back to the default version")
		void requested(String requested, String expected)
		{
			assertEquals(expected, StartNGDesktopClientHandler.getNgDesktopVersion(requested));
		}

		@Test
		@DisplayName("latest is the last available version, or the default one when none is available")
		void latest()
		{
			try (MockedStatic<NGDesktopConfiguration> configuration = mockStatic(NGDesktopConfiguration.class))
			{
				configuration.when(NGDesktopConfiguration::getAvailableVersions).thenReturn(List.of("2024.3", "2024.12"));
				String last = StartNGDesktopClientHandler.getNgDesktopVersion("latest");
				configuration.when(NGDesktopConfiguration::getAvailableVersions).thenReturn(List.of());
				String none = StartNGDesktopClientHandler.getNgDesktopVersion("latest");
				assertAll(() -> assertEquals("2024.12.0", last), () -> assertEquals("2025.3.0", none));
			}
		}

		@Test
		@DisplayName("a null version is logged and falls back to the default version")
		void nullVersion()
		{
			assertEquals("2025.3.0", StartNGDesktopClientHandler.getNgDesktopVersion(null));
			log.verify(() -> ServoyLog.logInfo("Invalid NGDesktop version value 'null'. Falling back to default version."));
		}
	}

	@Nested
	class VersionFile
	{
		@Test
		@DisplayName("a path outside the base directory is refused, one inside is normalized")
		void pathWithinBase()
		{
			IOException outside = assertThrows(IOException.class,
				() -> StartNGDesktopClientHandler.validatePathWithinBase(state.resolve("../other"), state));
			assertAll(() -> assertTrue(outside.getMessage().startsWith("Path traversal detected: ")),
				() -> assertEquals(state.resolve("a").toAbsolutePath(), StartNGDesktopClientHandler.validatePathWithinBase(state.resolve("x/../a"), state)));
		}

		@Test
		@DisplayName("without a local version file the archive must be downloaded")
		void noLocalFile() throws IOException
		{
			assertTrue(new StartNGDesktopClientHandler().archiveUpdateNeeded());
		}

		@Test
		@DisplayName("the archive is up to date when the local version file equals the remote one, and must be downloaded when it differs")
		void compare() throws IOException
		{
			Files.writeString(remoteVersionFile(), "v1");
			Files.writeString(localVersionFile(), "v1");
			StartNGDesktopClientHandler handler = new StartNGDesktopClientHandler();
			boolean same = handler.archiveUpdateNeeded();
			Files.writeString(localVersionFile(), "v0");
			assertAll(() -> assertFalse(same), () -> assertTrue(handler.archiveUpdateNeeded()));
		}

		@Test
		@DisplayName("the remote version file replaces the local one; deleting it forces a new download")
		void downloadAndDelete() throws IOException
		{
			Files.writeString(remoteVersionFile(), "v2");
			Files.writeString(localVersionFile(), "old content");
			StartNGDesktopClientHandler handler = new StartNGDesktopClientHandler();

			handler.downloadVersionFile();
			String downloaded = Files.readString(localVersionFile());
			handler.deleteVersionFile();

			assertAll(() -> assertEquals("v2", downloaded), () -> assertFalse(Files.exists(localVersionFile())));
		}

		@Test
		@DisplayName("getBytes reads the stream and closes it; an empty stream gives null")
		void getBytes() throws IOException
		{
			StartNGDesktopClientHandler handler = new StartNGDesktopClientHandler();
			assertAll(
				() -> assertArrayEquals("abc".getBytes(StandardCharsets.UTF_8),
					handler.getBytes(new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8)))),
				() -> assertNull(handler.getBytes(new ByteArrayInputStream(new byte[0]))));
		}
	}

	@Nested
	class ConfigFile
	{
		@Test
		@DisplayName("the url and options go in the options section when there is one, otherwise at the top level")
		void jsonObject() throws IOException
		{
			Path withOptions = state.resolve("with.json");
			Files.writeString(withOptions, "{\"options\":{\"title\":\"t\"}}");
			Path without = state.resolve("without.json");
			Files.writeString(without, "{\"title\":\"t\"}");
			StartNGDesktopClientHandler handler = new StartNGDesktopClientHandler();

			JSONObject options = handler.getJsonObj(withOptions.toFile(), "http://x").getJSONObject("options");
			JSONObject top = handler.getJsonObj(without.toFile(), "http://y");

			assertAll(() -> assertEquals("http://x", options.getString("url")), () -> assertTrue(options.getBoolean("showMenu")),
				() -> assertTrue(options.getBoolean("useDefaultConfig")), () -> assertEquals("t", options.getString("title")),
				() -> assertEquals("http://y", top.getString("url")), () -> assertTrue(top.getBoolean("showMenu")), () -> assertFalse(top.has("options")));
		}

		@Test
		@DisplayName("servoy.json of the installed NGDesktop points at the solution on the local web server")
		void updateJsonFile() throws IOException
		{
			String resources = Utils.isAppleMacOS() ? "servoyngdesktop.app/Contents/Resources" : "resources";
			Path config = state.resolve("servoyngdesktop-2025.3.0" + StartNGDesktopClientHandler.PLATFORM + StartNGDesktopClientHandler.ARCHITECTURE)
				.resolve(resources).resolve("app.asar.unpacked").resolve("config").resolve("servoy.json");
			Files.createDirectories(config.getParent());
			Files.writeString(config, "{}");
			Solution solution = mock(Solution.class);
			doReturn("crm").when(solution).getName();
			IApplicationServerSingleton applicationServer = mock(IApplicationServerSingleton.class);
			doReturn(Integer.valueOf(8183)).when(applicationServer).getWebServerPort();

			try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class))
			{
				registry.when(ApplicationServerRegistry::get).thenReturn(applicationServer);
				new StartNGDesktopClientHandler().updateJsonFile(solution);
			}

			assertEquals("http://localhost:8183/solution/crm/index.html", new JSONObject(Files.readString(config)).getString("url"));
		}
	}

	@Nested
	class Run
	{
		@Test
		@DisplayName("without an installed NGDesktop no process is started and the missing executable is logged")
		void notInstalled()
		{
			IProgressMonitor monitor = mock(IProgressMonitor.class);
			new StartNGDesktopClientHandler().runNgDesktop(monitor);
			log.verify(() -> ServoyLog.logError(eq("Cannot find servoy NGDesktop executable"), any(IOException.class)));
			verify(monitor, never()).beginTask(anyString(), anyInt());
		}

		@Test
		@DisplayName("an invalid prefix falls back to the one of the version before the install directory is checked")
		void invalidPrefix()
		{
			StartNGDesktopClientHandler.NGDESKTOP_PREFIX = "../evil";
			new StartNGDesktopClientHandler().runNgDesktop(mock(IProgressMonitor.class));
			log.verify(() -> ServoyLog.logInfo("Invalid NGDesktop prefix value '../evil'. Falling back to default prefix."));
		}

		@Test
		@DisplayName("an install directory without the executable is refused")
		void missingExecutable() throws IOException
		{
			Files
				.createDirectories(state.resolve("servoyngdesktop-2025.3.0" + StartNGDesktopClientHandler.PLATFORM + StartNGDesktopClientHandler.ARCHITECTURE));
			new StartNGDesktopClientHandler().runNgDesktop(mock(IProgressMonitor.class));
			log.verify(() -> ServoyLog.logError(eq("Cannot find servoy NGDesktop executable"),
				org.mockito.ArgumentMatchers.argThat((IOException e) -> e.getMessage().startsWith("Executable does not exist: "))));
		}
	}

	@Nested
	class Download
	{
		private Path archive(String... entries) throws IOException
		{
			Path archive = server.resolve("ngdesktop.tar.gz");
			try (OutputStream out = Files.newOutputStream(archive);
				TarArchiveOutputStream tar = new TarArchiveOutputStream(new GzipCompressorOutputStream(out)))
			{
				for (String name : entries)
				{
					if (name.endsWith("/"))
					{
						TarArchiveEntry entry = new TarArchiveEntry(name);
						entry.setMode(0755);
						tar.putArchiveEntry(entry);
					}
					else
					{
						byte[] data = ("content of " + name).getBytes(StandardCharsets.UTF_8);
						TarArchiveEntry entry = new TarArchiveEntry(name);
						entry.setSize(data.length);
						entry.setMode(0644);
						tar.putArchiveEntry(entry);
						tar.write(data);
					}
					tar.closeArchiveEntry();
				}
			}
			return archive;
		}

		@Test
		@DisplayName("the archive is extracted into the state location after the previous NGDesktop is removed")
		void extract() throws Exception
		{
			Path previous = Files.writeString(state.resolve("old.txt"), "old");
			Path archive = archive("app/", "app/config/servoy.json");
			IProgressMonitor monitor = mock(IProgressMonitor.class);
			String savePath = Utils.isAppleMacOS() ? state.resolve("servoyngdesktop-2025.3.0-mac" + StartNGDesktopClientHandler.ARCHITECTURE).toString()
				: state.toString();

			new DownloadNgDesktop(archive.toUri().toURL(), savePath).run(monitor);

			Path base = Utils.isAppleMacOS() ? Path.of(savePath) : state;
			assertAll(() -> assertFalse(Files.exists(previous)), () -> assertTrue(Files.isDirectory(base.resolve("app"))),
				() -> assertEquals("content of app/config/servoy.json", Files.readString(base.resolve("app/config/servoy.json"))));
			verify(monitor).beginTask("Downloading NGDesktop executable", 0);
		}

		@Test
		@DisplayName("an archive entry outside the target directory stops the download")
		void traversal() throws Exception
		{
			Path archive = archive("../outside.txt");
			DownloadNgDesktop download = new DownloadNgDesktop(archive.toUri().toURL(), state.toString());
			assertThrows(InterruptedException.class, () -> download.run(mock(IProgressMonitor.class)));
			log.verify(() -> ServoyLog.logError(eq("Cannot find NgDesktop in download center"),
				argThat((IOException e) -> e.getMessage().startsWith("Path traversal detected in archive entry: "))));
			// the entry resolves next to the extraction directory: nothing may have been written there
			assertFalse(Files.exists(state.toAbsolutePath().normalize().resolve("../outside.txt").normalize()));
		}

		@Test
		@DisplayName("the posix permissions follow the mode bits of the entry")
		void permissions()
		{
			TarArchiveEntry entry = new TarArchiveEntry("x");
			entry.setMode(0754);
			assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
				PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_READ),
				new DownloadNgDesktop(null, null).getPosixFilePermissions(entry));
			TarArchiveEntry other = new TarArchiveEntry("y");
			other.setMode(0023);
			assertEquals(Set.of(PosixFilePermission.GROUP_WRITE, PosixFilePermission.OTHERS_WRITE, PosixFilePermission.OTHERS_EXECUTE),
				new DownloadNgDesktop(null, null).getPosixFilePermissions(other));
		}
	}

	@Nested
	class Monitor
	{
		@Test
		@DisplayName("every megabyte read is reported as work; a cancelled monitor stops the read")
		void progress() throws IOException
		{
			byte[] data = new byte[3 * 1024 * 1024];
			IProgressMonitor monitor = mock(IProgressMonitor.class);
			byte[] buffer = new byte[1024 * 1024];
			try (MonitorInputStream in = new MonitorInputStream(new ByteArrayInputStream(data), 16, monitor))
			{
				in.read(buffer, 0, buffer.length);
				in.read(buffer, 0, buffer.length);
				assertEquals(2, in.getCurrentStep());
				doReturn(Boolean.TRUE).when(monitor).isCanceled();
				assertThrows(CancellationException.class, () -> in.read(buffer, 0, buffer.length));
			}
			verify(monitor, org.mockito.Mockito.times(3)).worked(1);
		}

		@Test
		@DisplayName("less than half a megabyte reports no work")
		void small() throws IOException
		{
			IProgressMonitor monitor = mock(IProgressMonitor.class);
			try (MonitorInputStream in = new MonitorInputStream(new ByteArrayInputStream(new byte[100]), 16, monitor))
			{
				assertEquals(100, in.read(new byte[200], 0, 200));
				assertEquals(0, in.getCurrentStep());
			}
			verify(monitor, never()).worked(anyInt());
		}
	}
}
