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
import java.util.List;

import org.eclipse.core.runtime.IStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.tests.utils.FakeNodeFolderEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - drives NodeFolderCreatorJob.run() with a fake environment and an
 * in-memory bundle: what is copied, when the target is (partially) deleted and
 * when nothing is done.
 */
class NodeFolderCreatorJobRunTest {
	private static final String ROOT_PACKAGE_JSON = "{\"name\":\"root\",\"dependencies\":{\"@servoy/public\":\"file:dist-public\",\"rxjs\":\"7\"}}";
	private static final List<String> NPM_COMMANDS = List.of("uninstall @servoy/public", "install");

	@TempDir
	File tmp;

	private final FakeNodeFolderEnvironment env = new FakeNodeFolderEnvironment();
	private File parent;
	private File nodeFolder;

	@BeforeEach
	void setUp() {
		parent = new File(tmp, "target");
		nodeFolder = new File(parent, "solution");
		env.serverDirectory = new File(tmp, "server").getPath();
	}

	private IStatus run(boolean force) throws InterruptedException {
		return env.runJob(nodeFolder, false, force);
	}

	private String read(File root, String path) throws IOException {
		return ProjectFiles.read(root, path);
	}

	private File fullyGenerated() {
		return new File(parent, ".fullygenerated");
	}

	@Test
	void firstRunCopiesTheSourcesIntoAnEmptyTarget() throws Exception {
		IStatus status = run(false);

		assertAll(() -> assertTrue(status.isOK()),
				() -> assertEquals("app-component", read(nodeFolder, "src/app/app.component.ts")),
				() -> assertEquals("lib-index", read(nodeFolder, "projects/lib/index.ts")),
				() -> assertEquals(1, env.consolesOpened), () -> assertTrue(env.consoleClosed),
				() -> assertTrue(env.consoleText().contains("Started to check for changes"), env.consoleText()),
				() -> assertTrue(env.consoleText().contains("the new sources were copied"), env.consoleText()),
				() -> assertTrue(env.consoleText().contains("Total time"), env.consoleText()));
	}

	@Test
	void resourcesOfTheIgnoredKindsAreNotCopied() throws Exception {
		run(false);

		assertAll(() -> assertFalse(new File(nodeFolder, "node_modules").exists()),
				() -> assertFalse(new File(nodeFolder, "dist").exists()),
				() -> assertFalse(new File(nodeFolder, "scripts").exists()),
				() -> assertFalse(new File(nodeFolder, "src/app/app.component.spec.ts").exists()));
	}

	@Test
	void packageJsonFilesAreCopiedAndTheSolutionOneReplacesTheNodeFolderOne() throws Exception {
		run(false);

		assertAll(() -> assertEquals(ROOT_PACKAGE_JSON, read(parent, "package.json")),
				() -> assertEquals(ROOT_PACKAGE_JSON, read(parent, "package_copy.json")),
				() -> assertEquals("{\"name\":\"solution\"}", read(nodeFolder, "package.json")));
	}

	@Test
	void npmModeInstallsOnTheParentFolderAndMarksTheGenerationComplete() throws Exception {
		run(false);

		assertAll(() -> assertEquals(NPM_COMMANDS, env.commands),
				() -> assertEquals(List.of(parent, parent), env.commandFolders),
				() -> assertTrue(fullyGenerated().exists()));
	}

	@Test
	void faviconOfTheServerIsCopiedIntoTheSources() throws Exception {
		ProjectFiles.write(tmp, "server/server/webapps/ROOT/favicon.ico", "icon-bytes");

		run(false);

		assertEquals("icon-bytes", read(nodeFolder, "src/favicon.ico"));
	}

	@Test
	void withoutAServerFaviconNoneIsCreated() throws Exception {
		run(false);

		assertFalse(new File(nodeFolder, "src/favicon.ico").exists());
	}

	@Test
	void unchangedSourcesAreNotCopiedAgain() throws Exception {
		run(false);
		File marker = ProjectFiles.write(nodeFolder, "src/marker.txt", "mine");
		env.consoleText.setLength(0);

		IStatus status = run(false);

		assertAll(() -> assertTrue(status.isOK()), () -> assertTrue(marker.exists(), "the sources were wiped"),
				() -> assertEquals(NPM_COMMANDS, env.commands),
				() -> assertFalse(env.consoleText().contains("the new sources were copied"), env.consoleText()),
				() -> assertTrue(env.consoleText().contains("Total time"), env.consoleText()));
	}

	@Test
	void newerLockfileAndNewerIgnoredResourcesDoNotTriggerACopy() throws Exception {
		run(false);
		File marker = ProjectFiles.write(nodeFolder, "src/marker.txt", "mine");
		long future = System.currentTimeMillis() + 3_600_000L;
		env.bundle.put("/node/package-lock.json", "{}", future).touch("/node/dist/main.js", future)
				.touch("/node/src/app/app.component.spec.ts", future);

		run(false);

		assertAll(() -> assertTrue(marker.exists(), "the sources were wiped"),
				() -> assertEquals(NPM_COMMANDS, env.commands));
	}

	@Test
	void aNewerBundleEntryRecopiesTheSourcesButKeepsTheInstalledRoot() throws Exception {
		run(false);
		File keep = ProjectFiles.write(parent, "node_modules/keep.txt", "installed");
		File stale = ProjectFiles.write(nodeFolder, "src/stale.txt", "stale");
		long future = System.currentTimeMillis() + 3_600_000L;
		env.bundle.put("/node/src/app/app.component.ts", "app-component-v2", future);

		IStatus status = run(false);

		assertAll(() -> assertTrue(status.isOK()),
				() -> assertEquals("app-component-v2", read(nodeFolder, "src/app/app.component.ts")),
				() -> assertFalse(stale.exists(), "old sources must be deleted"),
				() -> assertTrue(keep.exists(), "the root install must stay"),
				() -> assertTrue(env.consoleText().contains("core source changed: /node/src/app/app.component.ts"),
						env.consoleText()),
				() -> assertTrue(env.consoleText().contains("the solution's sources were changed"), env.consoleText()),
				() -> assertEquals(4, env.commands.size()), () -> assertTrue(fullyGenerated().exists()));
	}

	@Test
	void aNewerTopLevelBundleEntryRecopiesTheSources() throws Exception {
		run(false);
		File stale = ProjectFiles.write(nodeFolder, "projects/stale.txt", "stale");
		long future = System.currentTimeMillis() + 3_600_000L;
		env.bundle.put("/node/tsconfig.json", "{}", future);

		run(false);

		assertAll(() -> assertFalse(stale.exists(), "old projects must be deleted"),
				() -> assertEquals("{}", read(nodeFolder, "tsconfig.json")),
				() -> assertTrue(env.consoleText().contains("core source changed: /node/tsconfig.json"),
						env.consoleText()));
	}

	@Test
	void aChangedRootPackageJsonDeletesTheWholeTargetFolder() throws Exception {
		run(false);
		File keep = ProjectFiles.write(parent, "node_modules/keep.txt", "installed");
		env.bundle.put("/node/package.json", "{\"name\":\"root2\"}");

		run(false);

		assertAll(() -> assertFalse(keep.exists(), "the root install must be deleted"),
				() -> assertEquals("{\"name\":\"root2\"}", read(parent, "package.json")),
				() -> assertEquals("app-component", read(nodeFolder, "src/app/app.component.ts")),
				() -> assertTrue(env.consoleText().contains("deleted main target folder"), env.consoleText()),
				() -> assertEquals(4, env.commands.size()));
	}

	@Test
	void aMissingFullyGeneratedMarkerForcesAFullRebuild() throws Exception {
		env.exitCode = args -> Integer.valueOf(args.contains("install") ? 1 : 0);
		IStatus first = run(false);
		File keep = ProjectFiles.write(parent, "node_modules/keep.txt", "installed");
		env.exitCode = args -> Integer.valueOf(0);

		IStatus second = run(false);

		assertAll(() -> assertEquals(IStatus.WARNING, first.getSeverity()), () -> assertTrue(second.isOK()),
				() -> assertFalse(keep.exists(), "the root install must be deleted"),
				() -> assertTrue(fullyGenerated().exists()));
	}

	@Test
	void forceRecopiesTheSourcesButKeepsTheRootInstall() throws Exception {
		run(false);
		File keep = ProjectFiles.write(parent, "node_modules/keep.txt", "installed");
		File stale = ProjectFiles.write(nodeFolder, "src/stale.txt", "stale");

		run(true);

		assertAll(() -> assertTrue(keep.exists(), "the root install must stay"), () -> assertFalse(stale.exists()),
				() -> assertEquals("app-component", read(nodeFolder, "src/app/app.component.ts")),
				() -> assertTrue(env.consoleText().contains("the solution's sources were changed"), env.consoleText()),
				() -> assertEquals(4, env.commands.size()));
	}

	@Test
	void aMissingSourceFolderIsCopiedAgainEvenWhenTheRootPackageJsonIsUnchanged() throws Exception {
		run(false);
		File keep = ProjectFiles.write(parent, "node_modules/keep.txt", "installed");
		Files.walkFileTree(new File(nodeFolder, "src").toPath(), com.servoy.j2db.util.DeletePathVisitor.INSTANCE);

		run(false);

		assertAll(() -> assertEquals("app-component", read(nodeFolder, "src/app/app.component.ts")),
				() -> assertTrue(keep.exists()),
				() -> assertTrue(env.consoleText().contains("the solution's sources were changed"), env.consoleText()));
	}

	@Test
	void anExistingSourceFolderInTheTargetParentIsDeletedBeforeTheCheck() throws Exception {
		File old = ProjectFiles.write(parent, "src/old.txt", "old");

		run(false);

		assertAll(() -> assertFalse(old.exists()),
				() -> assertEquals("app-component", read(nodeFolder, "src/app/app.component.ts")));
	}

	@Test
	void anUnreadablePackageCopyIsLoggedAndTheSourcesAreCopiedAgain() throws Exception {
		run(false);
		File packageCopy = new File(parent, "package_copy.json");
		assertTrue(packageCopy.delete());
		assertTrue(packageCopy.mkdir());
		File stale = ProjectFiles.write(nodeFolder, "src/stale.txt", "stale");

		run(false);

		verify(env.log).error(argThat((String s) -> s.startsWith("Error reading ")), any(IOException.class));
		assertAll(() -> assertFalse(stale.exists()),
				() -> assertEquals("app-component", read(nodeFolder, "src/app/app.component.ts")),
				() -> assertTrue(
						env.consoleText()
								.contains("Exception when creating node/ng folder: Parameter 'destFile' is not a file"),
						env.consoleText()));
	}

	@Test
	void failingToMoveThePackageJsonFilesIsReportedAndSkipsTheInstall() throws Exception {
		env.bundle.remove("/node/package_solution.json");

		IStatus status = run(false);

		assertAll(() -> assertTrue(status.isOK()), () -> assertTrue(env.commands.isEmpty()),
				() -> assertFalse(fullyGenerated().exists()),
				() -> assertTrue(
						env.consoleText()
								.contains("Exception when creating node/ng folder and moving the package json files: "),
						env.consoleText()),
				() -> assertTrue(Files.exists(new File(nodeFolder, "src/app/app.component.ts").toPath())));
	}

	@Test
	void aRuntimeExceptionWhileCopyingIsReportedAndLogged() throws Exception {
		env.findEntriesFailure = new IllegalStateException("bundle gone");

		IStatus status = run(false);

		verify(env.log).error(argThat((String s) -> s.equals("Exception when creating node/ng folder: ")),
				any(IllegalStateException.class));
		assertAll(() -> assertTrue(status.isOK()), () -> assertTrue(env.commands.isEmpty()),
				() -> assertTrue(env.consoleText().contains("Exception when creating node/ng folder: bundle gone"),
						env.consoleText()),
				() -> assertTrue(env.consoleClosed));
	}

	@Test
	void aFailingConsoleDoesNotStopTheCopy() throws Exception {
		env.writeFailure = new IOException("console broken");

		IStatus status = run(false);

		assertAll(() -> assertTrue(status.isOK()),
				() -> assertEquals("app-component", read(nodeFolder, "src/app/app.component.ts")),
				() -> assertEquals(NPM_COMMANDS, env.commands));
	}

	@Test
	void aConsoleThatFailsToCloseDoesNotChangeTheResult() throws Exception {
		env.closeFailure = new IOException("close broken");

		IStatus status = run(false);

		assertAll(() -> assertTrue(status.isOK()), () -> assertTrue(env.consoleClosed));
	}
}
