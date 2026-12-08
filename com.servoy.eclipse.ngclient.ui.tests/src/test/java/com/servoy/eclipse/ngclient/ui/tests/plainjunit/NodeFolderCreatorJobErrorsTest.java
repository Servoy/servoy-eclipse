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
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

import org.eclipse.core.runtime.IStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.CopySourceFolderAction;
import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestConsole;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakeNodeFolderEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;
import com.servoy.eclipse.ngclient.ui.tests.utils.StartedActivator;

/**
 * SVY-21834 - the error paths of NodeFolderCreatorJob.run(): failing deletes,
 * unreadable bundle entries, bundle entries reported without a leading slash,
 * the failing generation marker in pnpm mode and the default environment.
 */
class NodeFolderCreatorJobErrorsTest {
	@TempDir
	File tmp;

	private final FakeNodeFolderEnvironment env = new FakeNodeFolderEnvironment();
	private File parent;
	private File nodeFolder;

	NodeFolderCreatorJobErrorsTest() {
	}

	private void layout() {
		parent = new File(tmp, "target");
		nodeFolder = new File(parent, "solution");
		env.serverDirectory = new File(tmp, "server").getPath();
	}

	private IStatus run() throws InterruptedException {
		layout();
		return env.runJob(nodeFolder, false, false);
	}

	private void errorLogged(String messageStart) {
		verify(env.log).error(argThat((String s) -> s != null && s.startsWith(messageStart)), any(Throwable.class));
	}

	private static void deleteRecursively(File dir) throws IOException {
		try (Stream<Path> paths = Files.walk(dir.toPath())) {
			paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
		}
	}

	@Test
	void aFailingDeleteOfTheExistingTargetParentIsReportedAndTheSourcesAreStillCopied() throws Exception {
		layout();
		ProjectFiles.write(parent, "src/old.txt", "old");
		env.deleteFailure = path -> new IOException("locked");

		IStatus status = env.runJob(nodeFolder, false, false);

		assertAll(() -> assertTrue(status.isOK()),
				() -> errorLogged("Exception while deleting node folder for replacement: "),
				() -> assertTrue(env.consoleText().contains("locked"), env.consoleText()),
				() -> assertEquals("app-component", ProjectFiles.read(nodeFolder, "src/app/app.component.ts")));
	}

	@Test
	void aFailingDeleteOfTheWholeTargetAfterAChangedRootPackageJsonIsReported() throws Exception {
		run();
		env.bundle.put("/node/package.json", "{\"name\":\"root2\"}");
		env.deleteFailure = path -> new IOException("locked");

		IStatus status = run();

		// KNOWN DEFECT: the message has the typo "targe dir"; pinned as is, not fixed
		// here
		assertAll(() -> assertTrue(status.isOK()),
				() -> errorLogged("Exception while deleting full node parent targe dir: "),
				() -> assertEquals(parent.toPath(), env.deletedTrees.get(env.deletedTrees.size() - 1)));
	}

	@Test
	void failingDeletesOfTheSourceAndProjectsFoldersAreReportedAndTheCopyContinues() throws Exception {
		run();
		long future = System.currentTimeMillis() + 3_600_000L;
		env.bundle.put("/node/src/app/app.component.ts", "app-component-v2", future);
		env.deleteFailure = path -> new IOException("locked");

		IStatus status = run();

		// KNOWN DEFECT: the projects message names the src folder (wrong variable);
		// pinned as is, not fixed here
		assertAll(() -> assertTrue(status.isOK()),
				() -> errorLogged(
						"Exception while deleting src dir " + new File(nodeFolder, "src") + " due to changes: "),
				() -> errorLogged(
						"Exception while deleting projects dir " + new File(nodeFolder, "src") + " due to changes: "),
				() -> assertEquals("app-component-v2", ProjectFiles.read(nodeFolder, "src/app/app.component.ts")));
	}

	@Test
	void theNewestFileOfTheSourcesDecidesWhetherTheBundleIsNewer() throws Exception {
		env.bundle.put("/node/src/app/b.ts", "b").put("/node/src/app/c.ts", "c").put("/node/projects/lib/other.ts",
				"o");
		run();
		File marker = ProjectFiles.write(nodeFolder, "src/marker.txt", "mine");
		marker.setLastModified(10_000L);
		new File(nodeFolder, "src/app/app.component.ts").setLastModified(1_000_000L);
		new File(nodeFolder, "src/app/b.ts").setLastModified(2_000_000L);
		new File(nodeFolder, "src/app/c.ts").setLastModified(2_000_000L);
		new File(nodeFolder, "projects/lib/index.ts").setLastModified(3_000_000L);
		new File(nodeFolder, "projects/lib/other.ts").setLastModified(500L);
		env.consoleText.setLength(0);

		// the bundle entries are all older (1000) than the newest project file
		// (3000000)
		IStatus status = run();

		assertAll(() -> assertTrue(status.isOK()), () -> assertTrue(marker.exists(), "the sources were wiped"),
				() -> assertFalse(env.consoleText().contains("core source changed"), env.consoleText()));
	}

	@Test
	void aSourceFileOlderThanOneBundleEntryTriggersTheCopyEvenWhenOtherFilesAreNewer() throws Exception {
		env.bundle.put("/node/src/app/b.ts", "b", 5_000_000L);
		run();
		File marker = ProjectFiles.write(nodeFolder, "src/marker.txt", "mine");
		marker.setLastModified(10_000L);
		new File(nodeFolder, "src/app/app.component.ts").setLastModified(1_000_000L);
		new File(nodeFolder, "src/app/b.ts").setLastModified(2_000_000L);
		new File(nodeFolder, "projects/lib/index.ts").setLastModified(3_000_000L);
		env.consoleText.setLength(0);

		run();

		assertAll(() -> assertFalse(marker.exists(), "the sources must be replaced"),
				() -> assertTrue(env.consoleText().contains("core source changed: /node/src/app/b.ts"),
						env.consoleText()));
	}

	@Test
	void bundleEntriesWithoutALeadingSlashAreCopiedAndCheckedForNewerContent() throws Exception {
		env.bundle.relativeUrls();
		run();
		assertEquals("app-component", ProjectFiles.read(nodeFolder, "src/app/app.component.ts"));
		long future = System.currentTimeMillis() + 3_600_000L;
		env.bundle.put("/node/src/app/app.component.ts", "app-component-v2", future);
		env.consoleText.setLength(0);

		run();

		assertAll(() -> assertEquals("app-component-v2", ProjectFiles.read(nodeFolder, "src/app/app.component.ts")),
				() -> assertTrue(env.consoleText().contains("core source changed: node/src/app/app.component.ts"),
						env.consoleText()));
	}

	@Test
	void anEntryThatCannotBeReadWhileCopyingIsLoggedAndTheOthersAreStillCopied() throws Exception {
		env.bundle.breakEntry("/node/src/app/app.component.ts");

		IStatus status = run();

		assertAll(() -> assertTrue(status.isOK()), () -> errorLogged("Error copy file /src/app/app.component.ts"),
				() -> assertEquals("lib-index", ProjectFiles.read(nodeFolder, "projects/lib/index.ts")));
	}

	@Test
	void anEntryThatCannotBeReadWhileCheckingForChangesIsLoggedAndNothingIsCopied() throws Exception {
		run();
		File marker = ProjectFiles.write(nodeFolder, "src/marker.txt", "mine");
		env.bundle.breakEntry("/node/src/app/app.component.ts");

		IStatus status = run();

		assertAll(() -> assertTrue(status.isOK()),
				() -> errorLogged("Error checking timestamp for  file /src/app/app.component.ts"),
				() -> assertTrue(marker.exists(), "nothing may be copied when the check failed"));
	}

	@Test
	void aTargetFolderThatVanishesBeforeTheGenerationMarkerIsWrittenIsReportedInPnpmMode() throws Exception {
		env.pnpmMode = true;
		layout();
		// the second pnpm-mode question is the one of the final block; the folder
		// disappears right before the marker
		env.pnpmModeQueryHook = count -> {
			if (count == 2) {
				try {
					deleteRecursively(parent);
				} catch (IOException e) {
					throw new IllegalStateException(e);
				}
			}
		};

		IStatus status = env.runJob(nodeFolder, false, false);

		assertAll(() -> assertTrue(status.isOK()),
				() -> errorLogged("Exception when marking node folder generation complete: "),
				() -> assertFalse(new File(parent, ".fullygenerated").exists()));
	}

	@Test
	void anUnparsablePackageJsonIsLoggedOnTheActivatorLogAndOnTheConsole() throws Exception {
		File packageJson = ProjectFiles.write(tmp, "package.json", "this is not json");
		TestConsole console = new TestConsole();
		try (StartedActivator started = new StartedActivator(Files.createDirectory(tmp.toPath().resolve("state")),
				null)) {
			NodeFolderCreatorJob.removePublicFileDependency(packageJson, console);

			verify(started.log).error(
					argThat((String s) -> s != null && s.startsWith(
							"Exception while removing @servoy/public file dependency from solution package.json: ")),
					any(Throwable.class));
		}
		assertTrue(console.text().contains("Exception while removing @servoy/public file dependency"), console.text());
	}

	@Test
	void theJobIsPartOfTheCopySourcesFamilyOnly() throws Exception {
		NodeFolderCreatorJob job = new NodeFolderCreatorJob(new File(tmp, "n"), false, false);

		assertAll(() -> assertTrue(job.belongsTo(CopySourceFolderAction.JOB_FAMILY)),
				() -> assertFalse(job.belongsTo("another family")), () -> assertFalse(job.belongsTo(null)));
	}

	@Test
	void theJobDoesNothingWhileTheNodeExtractionGuardIsOn() throws Exception {
		File target = new File(tmp, "n");
		try (StartedActivator started = new StartedActivator(Files.createDirectory(tmp.toPath().resolve("state")),
				null)) {
			started.disableExtraction();
			NodeFolderCreatorJob job = new NodeFolderCreatorJob(target, false, false);

			job.schedule();
			job.join();

			assertAll(() -> assertEquals(IStatus.CANCEL, job.getResult().getSeverity()),
					() -> assertFalse(target.exists()));
		}
	}

}
