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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.tests.utils.FakeNodeFolderEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - the source-mode file watcher NodeFolderCreatorJob starts when
 * createWatcher is on: it mirrors changes of the plugin's node folder into the
 * target node folder.
 */
@Timeout(60)
class NodeFolderCreatorJobWatcherTest {
	@TempDir
	File tmp;

	private final FakeNodeFolderEnvironment env = new FakeNodeFolderEnvironment();
	private File sourceNode;
	private File nodeFolder;

	@BeforeEach
	void setUp() throws IOException {
		File bundleDir = new File(tmp, "pluginbundle");
		sourceNode = new File(bundleDir, "node");
		Files.createDirectories(new File(sourceNode, "sub").toPath());
		nodeFolder = new File(tmp, "target/solution");
		env.serverDirectory = new File(tmp, "server").getPath();
		env.bundleLocation = "reference:" + bundleDir.toURI();
	}

	@AfterEach
	void closeWatchers() throws IOException {
		env.closeWatchServices();
	}

	private void startWatcher() throws InterruptedException {
		assertTrue(env.runJob(nodeFolder, true, false).isOK());
		assertEquals(1, env.watchServices.size(), "the watcher was not started");
	}

	private static void await(String what, BooleanSupplier condition) throws InterruptedException {
		long end = System.currentTimeMillis() + 20_000;
		while (!condition.getAsBoolean()) {
			if (System.currentTimeMillis() > end)
				throw new AssertionError("timed out waiting for " + what);
			Thread.sleep(50);
		}
	}

	private static boolean hasContent(File file, String content) {
		try {
			return file.isFile() && content.equals(Files.readString(file.toPath()));
		} catch (IOException e) {
			return false;
		}
	}

	@Test
	void aFileCreatedInTheWatchedFolderIsCopiedToTheTarget() throws Exception {
		startWatcher();

		ProjectFiles.write(sourceNode, "created.txt", "hello");

		await("created.txt", () -> hasContent(new File(nodeFolder, "created.txt"), "hello"));
	}

	@Test
	void aFileCreatedAndChangedInASubFolderIsCopiedWithItsLatestContent() throws Exception {
		startWatcher();
		ProjectFiles.write(sourceNode, "sub/mod.txt", "one");
		await("first version", () -> hasContent(new File(nodeFolder, "sub/mod.txt"), "one"));

		ProjectFiles.write(sourceNode, "sub/mod.txt", "two-changed");

		await("changed version", () -> hasContent(new File(nodeFolder, "sub/mod.txt"), "two-changed"));
	}

	@Test
	void aNewFolderIsMirroredAndWatchedItself() throws Exception {
		startWatcher();
		Files.createDirectories(new File(sourceNode, "newdir").toPath());
		await("newdir", () -> new File(nodeFolder, "newdir").isDirectory());

		ProjectFiles.write(sourceNode, "newdir/inside.txt", "deep");

		await("inside.txt", () -> hasContent(new File(nodeFolder, "newdir/inside.txt"), "deep"));
	}

	@Test
	void aDeletedFileDoesNotStopTheWatcher() throws Exception {
		startWatcher();
		File gone = ProjectFiles.write(sourceNode, "gone.txt", "bye");
		await("gone.txt", () -> hasContent(new File(nodeFolder, "gone.txt"), "bye"));
		await("the source file to be deletable", gone::delete);

		ProjectFiles.write(sourceNode, "after.txt", "still alive");

		await("after.txt", () -> hasContent(new File(nodeFolder, "after.txt"), "still alive"));
	}

	@Test
	void ignoredFoldersAreNotWatched() throws Exception {
		Files.createDirectories(new File(sourceNode, "node_modules/pkg").toPath());
		startWatcher();

		ProjectFiles.write(sourceNode, "node_modules/pkg/x.txt", "ignored");
		ProjectFiles.write(sourceNode, "sentinel.txt", "seen");

		await("sentinel", () -> hasContent(new File(nodeFolder, "sentinel.txt"), "seen"));
		assertFalse(new File(nodeFolder, "node_modules/pkg/x.txt").exists());
	}

	@Test
	void noWatcherIsStartedWithoutAFileLocation() throws Exception {
		env.bundleLocation = "reference:not-a-file";

		assertTrue(env.runJob(nodeFolder, true, false).isOK());

		assertTrue(env.watchServices.isEmpty());
	}

	@Test
	void noWatcherIsStartedWhenThePluginHasNoNodeFolder() throws Exception {
		env.bundleLocation = "reference:" + new File(tmp, "otherbundle").toURI();

		assertTrue(env.runJob(nodeFolder, true, false).isOK());

		assertTrue(env.watchServices.isEmpty());
	}

	@Test
	void anInvalidLocationIsLoggedAndTheJobStillSucceeds() throws Exception {
		env.bundleLocation = "reference:file:/bad location with spaces";

		assertAll(() -> assertTrue(env.runJob(nodeFolder, true, false).isOK()),
				() -> assertTrue(env.watchServices.isEmpty()));
		verify(env.log).error(argThat((String s) -> s.startsWith("Error creating a file watcher for location ")),
				any(Exception.class));
	}

	@Test
	void noWatcherIsStartedWhenNotRequested() throws Exception {
		assertTrue(env.runJob(nodeFolder, false, false).isOK());

		assertTrue(env.watchServices.isEmpty());
	}
}
