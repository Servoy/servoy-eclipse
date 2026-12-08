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
import java.util.List;

import org.eclipse.core.runtime.IStatus;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakeNodeFolderEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - the install step of NodeFolderCreatorJob.run(): npm mode seeds
 * the parent root folder, pnpm mode does not, and every failure maps to its
 * status.
 */
class NodeFolderCreatorJobInstallTest {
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

	private IStatus run() throws InterruptedException {
		return env.runJob(nodeFolder, false, false);
	}

	private void assertWarning(IStatus status, String message) {
		assertAll(() -> assertEquals(IStatus.WARNING, status.getSeverity()),
				() -> assertEquals(message, status.getMessage()),
				() -> assertEquals(NodeFolderCreatorJob.class.getName(), status.getPlugin()));
	}

	@Test
	void aFailingUninstallIsAWarningAndSkipsTheInstall() throws Exception {
		env.exitCode = args -> Integer.valueOf(3);

		IStatus status = run();

		assertWarning(status, "Unexpected EXIT_CODE calling uninstall on @servoy/public: 3");
		assertAll(() -> assertEquals(List.of("uninstall @servoy/public"), env.commands),
				() -> assertFalse(new File(parent, ".fullygenerated").exists()),
				() -> assertTrue(
						env.consoleText().contains("Unexpected EXIT_CODE calling uninstall on @servoy/public: 3"),
						env.consoleText()));
	}

	@Test
	void aFailingInstallIsAWarningAndDoesNotMarkTheGenerationComplete() throws Exception {
		env.exitCode = args -> Integer.valueOf(args.contains("install") ? 2 : 0);

		IStatus status = run();

		assertWarning(status, "Unexpected EXIT_CODE calling install on the parent root folder: 2");
		assertAll(() -> assertEquals(List.of("uninstall @servoy/public", "install"), env.commands),
				() -> assertFalse(new File(parent, ".fullygenerated").exists()),
				() -> assertTrue(
						env.consoleText().contains("Unexpected EXIT_CODE calling install on the parent root folder: 2"),
						env.consoleText()));
	}

	@Test
	void aCommandThatCannotBeRunIsAWarningAndIsLogged() throws Exception {
		env.failure = args -> new IOException("boom");

		IStatus status = run();

		assertWarning(status, "Exception when calling install on the parent root folder: boom");
		verify(env.log).error(
				argThat((String s) -> s.equals("Exception when calling install on the parent root folder: ")),
				any(IOException.class));
		assertTrue(env.consoleText().contains("Exception when calling install on the parent root folder: boom"),
				env.consoleText());
	}

	@Test
	void pnpmModeRunsNoCommandAndMarksTheGenerationComplete() throws Exception {
		env.pnpmMode = true;

		IStatus status = run();

		assertAll(() -> assertTrue(status.isOK()), () -> assertTrue(env.commands.isEmpty()),
				() -> assertTrue(new File(parent, ".fullygenerated").exists()));
	}

	@Test
	void pnpmModeKeepsTheFullPackageJsonWithoutThePublicFileDependency() throws Exception {
		env.pnpmMode = true;

		run();

		JSONObject dependencies = new JSONObject(ProjectFiles.read(nodeFolder, "package.json"))
				.getJSONObject("dependencies");
		assertAll(() -> assertFalse(dependencies.has("@servoy/public")),
				() -> assertEquals("7", dependencies.getString("rxjs")),
				() -> assertEquals("root",
						new JSONObject(ProjectFiles.read(nodeFolder, "package.json")).getString("name")),
				() -> assertTrue(env.consoleText().contains("pnpm mode: removed '@servoy/public: file:dist-public'"),
						env.consoleText()));
	}
}
