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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.io.FileUtils;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.ILog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestArchives.TarItem;

/**
 * SVY-21834 - the remaining archive formats of the node / pnpm extraction, old
 * directories that cannot be removed and the pnpm version token fallback.
 */
class ActivatorExtractionFailuresTest {
	@TempDir
	Path root;

	private File baseDir;
	private ILog log;
	private final Map<String, URL> archives = new HashMap<>();

	@BeforeEach
	void setUp() throws IOException {
		baseDir = Files.createDirectory(root.resolve("state")).toFile();
		log = mock(ILog.class);
	}

	/**
	 * Deleting a directory that holds an open file only fails on Windows, so make the delete fail on every platform
	 * and run all the other FileUtils methods for real.
	 */
	private static MockedStatic<FileUtils> failingDeleteDirectory() {
		return mockStatic(FileUtils.class, invocation -> {
			if ("deleteDirectory".equals(invocation.getMethod().getName())) {
				throw new IOException("locked");
			}
			return invocation.callRealMethod();
		});
	}

	private URL archive(String name, byte[] content) throws IOException {
		Path file = Files.write(root.resolve(name), content);
		return file.toUri().toURL();
	}

	@Test
	void nodeIsExtractedFromATarXzArchive() throws Exception {
		URL archive = archive("node.tar.xz",
				TestArchives.xz(TestArchives.tar(TarItem.file("node-v1/bin/node", "binary", 0755))));

		File result = Activator.extractPath(baseDir, archive, "node-v1/bin/node", true, log);

		assertAll(() -> assertEquals("binary", Files.readString(result.toPath())),
				() -> assertTrue(new File(baseDir, ".fullygenerated").exists()));
	}

	@Test
	void pnpmIsExtractedFromATarGzArchive() throws Exception {
		URL archive = archive("pnpm.tar.gz",
				TestArchives.gzip(TestArchives.tar(TarItem.file("bin/pnpm", "pnpm-binary", 0755))));

		File result = Activator.extractPnpmPath(baseDir, archive, "bin/pnpm", "1.0.0", log);

		assertAll(() -> assertEquals(new File(new File(baseDir, "pnpm-1.0.0"), "bin/pnpm"), result),
				() -> assertEquals("pnpm-binary", Files.readString(result.toPath())),
				() -> assertEquals("1.0.0", Files.readString(new File(baseDir, ".pnpmgenerated").toPath())));
	}

	@Test
	void pnpmIsExtractedFromATarXzArchive() throws Exception {
		URL archive = archive("pnpm.tar.xz",
				TestArchives.xz(TestArchives.tar(TarItem.file("bin/pnpm", "pnpm-binary", 0755))));

		File result = Activator.extractPnpmPath(baseDir, archive, "bin/pnpm", "1.0.0", log);

		assertEquals("pnpm-binary", Files.readString(result.toPath()));
	}

	@Test
	void anOldNodeDirectoryThatCannotBeDeletedIsLoggedAndTheExtractionContinues() throws Exception {
		File oldNode = new File(baseDir, "node-old");
		File locked = new File(oldNode, "locked.txt");
		Files.createDirectories(oldNode.toPath());
		Files.writeString(locked.toPath(), "x");
		URL archive = archive("node.zip", TestArchives.zip("node-new/node.exe", "binary"));

		try (MockedStatic<FileUtils> files = failingDeleteDirectory()) {
			File result = Activator.extractPath(baseDir, archive, "node-new/node.exe", true, log);
			assertAll(() -> assertEquals("binary", Files.readString(result.toPath())),
					() -> verify(log).error(contains("Error deleting old node install path:"), any(Throwable.class)));
		}
	}

	@Test
	void anOldPnpmDirectoryThatCannotBeDeletedIsLoggedAndTheExtractionContinues() throws Exception {
		File oldPnpm = new File(baseDir, "pnpm-0.9.0");
		File locked = new File(oldPnpm, "locked.txt");
		Files.createDirectories(oldPnpm.toPath());
		Files.writeString(locked.toPath(), "x");
		URL archive = archive("pnpm.zip", TestArchives.zip("pnpm.exe", "pnpm"));

		try (MockedStatic<FileUtils> files = failingDeleteDirectory()) {
			File result = Activator.extractPnpmPath(baseDir, archive, "pnpm.exe", "1.0.0", log);
			assertAll(() -> assertEquals("pnpm", Files.readString(result.toPath())),
					() -> verify(log).error(contains("Error deleting old pnpm dir:"), any(Throwable.class)));
		}
	}

	@Test
	void aBlankPnpmVersionAttributeFallsBackToTheBundleVersion() throws Exception {
		Path pnpmZip = Files.write(root.resolve("pnpm.zip"), TestArchives.zip("pnpm.exe", "pnpm"));
		Path nodeZip = Files.write(root.resolve("node.zip"),
				TestArchives.zip("node-v1/node.exe", "node", "node-v1/npm.js", "npm"));
		archives.put("p:pnpm.zip", pnpmZip.toUri().toURL());
		archives.put("p:node.zip", nodeZip.toUri().toURL());
		IConfigurationElement element = mock(IConfigurationElement.class);
		when(element.getNamespaceIdentifier()).thenReturn("p");
		when(element.getAttribute("nodePath")).thenReturn("node-v1/node.exe");
		when(element.getAttribute("npmPath")).thenReturn("node-v1/npm.js");
		when(element.getAttribute("archive")).thenReturn("node.zip");
		when(element.getAttribute("pnpmPath")).thenReturn("pnpm.exe");
		when(element.getAttribute("pnpmArchive")).thenReturn("pnpm.zip");
		when(element.getAttribute("pnpmVersion")).thenReturn("  ");
		var originalState = Activator.stateLocationDirSupplier;
		var originalLookup = Activator.bundleResourceLookup;
		var originalVersion = Activator.bundleVersionLookup;
		var originalLog = Activator.extractionLogSupplier;
		try {
			Activator.stateLocationDirSupplier = () -> baseDir;
			Activator.bundleResourceLookup = (pluginId, archive) -> archives.get(pluginId + ":" + archive);
			Activator.bundleVersionLookup = pluginId -> "4.5.6";
			Activator.extractionLogSupplier = () -> log;

			File[] selected = Activator.selectAndExtractRuntime(new IConfigurationElement[] { element }, true, null);

			assertEquals(new File(new File(baseDir, "pnpm-4.5.6"), "pnpm.exe"), selected[2]);
		} finally {
			Activator.stateLocationDirSupplier = originalState;
			Activator.bundleResourceLookup = originalLookup;
			Activator.bundleVersionLookup = originalVersion;
			Activator.extractionLogSupplier = originalLog;
		}
	}
}
