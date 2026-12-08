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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakeNodeFolderEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - the source-mode file watcher with a path filter, and a watcher
 * thread that gets interrupted.
 */
@Timeout(60)
class NodeFolderCreatorJobWatcherFilterTest {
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
		Files.createDirectories(new File(sourceNode, "other").toPath());
		nodeFolder = new File(tmp, "target/solution");
		env.bundleLocation = "reference:" + bundleDir.toURI();
	}

	@AfterEach
	void closeWatchers() throws IOException {
		env.closeWatchServices();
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
	void onlyTheFilteredFolderAndItsParentsAreWatched() throws Exception {
		NodeFolderCreatorJob.createFileWatcher(nodeFolder, "/sub", env);

		ProjectFiles.write(sourceNode, "other/ignored.txt", "ignored");
		ProjectFiles.write(sourceNode, "sub/seen.txt", "seen");
		ProjectFiles.write(sourceNode, "root.txt", "root");

		await("sub/seen.txt", () -> hasContent(new File(nodeFolder, "sub/seen.txt"), "seen"));
		await("root.txt", () -> hasContent(new File(nodeFolder, "root.txt"), "root"));
		assertFalse(new File(nodeFolder, "other/ignored.txt").exists(), "the other folder must not be watched");
	}

	@Test
	void anInterruptedWatcherThreadKeepsWatching() throws Exception {
		NodeFolderCreatorJob.createFileWatcher(nodeFolder, null, env);
		Thread watcher = null;
		long end = System.currentTimeMillis() + 20_000;
		while (watcher == null && System.currentTimeMillis() < end) {
			for (java.util.Map.Entry<Thread, StackTraceElement[]> thread : Thread.getAllStackTraces().entrySet()) {
				for (StackTraceElement frame : thread.getValue()) {
					if (frame.getClassName().startsWith(NodeFolderCreatorJob.class.getName() + "$")
							&& !frame.getClassName().contains("Environment")) {
						watcher = thread.getKey();
					}
				}
			}
			if (watcher == null)
				Thread.sleep(50);
		}
		if (watcher == null)
			throw new AssertionError("the watcher thread was not found");

		watcher.interrupt();
		ProjectFiles.write(sourceNode, "after.txt", "still alive");

		await("after.txt", () -> hasContent(new File(nodeFolder, "after.txt"), "still alive"));
		assertEquals(true, watcher.isAlive(), "the watcher thread must survive the interrupt");
	}
}
