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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.eclipse.model.war.exporter.ITiNGExportModel;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.IRunNPMCommand;
import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovalPrompt;
import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovals;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob.Environment;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - the pnpm build script approvals of the PackageCheckerJob
 * environment (WebPackagesListener.applyKnownPnpmBuildApprovals /
 * resolvePnpmBuildScriptApprovals / resolveApprovalsProject): the committed
 * lists in ng_web_packages, the headless WAR failures and the developer prompt.
 */
class WebPackagesListenerPnpmApprovalsTest {
	@TempDir
	File tmp;

	private File projectFolder;
	private File committed;
	private Activator activator;
	private ILog log;
	private IProject solution;
	private IFolder ngPackages;
	private ServoyProject servoyProject;
	private IServoyModel model;
	private IRunNPMCommand rebuild;
	private final FakePackageCheckerEnvironment fake = new FakePackageCheckerEnvironment();
	private final Environment env = new Environment() {
	};
	private final IProgressMonitor monitor = new NullProgressMonitor();
	private MockedStatic<Activator> activatorStatic;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<ModelUtils> modelUtils;

	@BeforeEach
	void mocks() {
		projectFolder = new File(tmp, "target/sol");
		committed = new File(tmp, "ws/sol/ng_web_packages");
		assertTrue(projectFolder.mkdirs());
		assertTrue(committed.mkdirs());
		log = mock(ILog.class);
		rebuild = mock(IRunNPMCommand.class);
		activator = mock(Activator.class);
		when(activator.getLog()).thenReturn(log);
		doReturn(rebuild).when(activator).createNPMCommand(projectFolder, List.of("rebuild"));
		activatorStatic = mockStatic(Activator.class);
		activatorStatic.when(Activator::getInstance).thenReturn(activator);
		activatorStatic.when(Activator::isPnpmMode).thenReturn(Boolean.TRUE);
		IPath location = mock(IPath.class);
		when(location.toFile()).thenReturn(committed);
		ngPackages = mock(IFolder.class);
		when(ngPackages.getLocation()).thenReturn(location);
		solution = mock(IProject.class);
		when(solution.getFolder("ng_web_packages")).thenReturn(ngPackages);
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(solution);
		model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(servoyProject);
		when(model.getServoyProject("sol")).thenReturn(servoyProject);
		finderStatic = mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		modelUtils = mockStatic(ModelUtils.class);
		modelUtils.when(ModelUtils::isTestRunning).thenReturn(Boolean.TRUE);
	}

	@AfterEach
	void close() {
		modelUtils.close();
		finderStatic.close();
		activatorStatic.close();
	}

	private ITiNGExportModel war() {
		return mock(ITiNGExportModel.class);
	}

	private void committedApprovals(String allowed, String denied) throws IOException {
		ProjectFiles.write(committed, "pnpm-build-approvals.json",
				"{\"version\":1,\"allowed\":[" + allowed + "],\"denied\":[" + denied + "]}");
	}

	private void installed(String ignoredBuilds) throws IOException {
		ProjectFiles.write(projectFolder, "node_modules/.modules.yaml", "ignoredBuilds: [" + ignoredBuilds + "]\n");
	}

	private String workspaceYaml() throws IOException {
		return ProjectFiles.read(projectFolder, "pnpm-workspace.yaml");
	}

	private IStatus resolve(ITiNGExportModel war, String solutionName) {
		return env.resolvePnpmBuildScriptApprovals(projectFolder, war, solutionName, monitor, fake.console());
	}

	// ---- applyKnownPnpmBuildApprovals

	@Test
	void aWarExportSeedsTheCommittedLockfileAndWritesTheKnownListsIntoTheWorkspaceYaml() throws IOException {
		committedApprovals("\"esbuild@0.28.1\"", "\"evil@1.0.0\"");
		ProjectFiles.write(committed, "pnpm-lock.yaml", "lock");
		ProjectFiles.write(committed, "package.json", "{\"name\":\"committed\"}");

		env.applyKnownPnpmBuildApprovals(projectFolder, war(), "sol", fake.console());

		assertEquals("lock", ProjectFiles.read(projectFolder, "pnpm-lock.yaml"));
		assertEquals("{\"name\":\"committed\"}", ProjectFiles.read(projectFolder, "package.json"));
		String yaml = workspaceYaml();
		assertTrue(yaml.contains("'esbuild@0.28.1': true"), yaml);
		assertTrue(yaml.contains("'evil@1.0.0': false"), yaml);
	}

	@Test
	void aDeveloperBuildNeverSeedsTheLockfileAndUsesTheActiveSolution() throws IOException {
		committedApprovals("\"lmdb@3.5.6\"", "");
		ProjectFiles.write(committed, "pnpm-lock.yaml", "lock");

		env.applyKnownPnpmBuildApprovals(projectFolder, null, null, fake.console());

		assertFalse(new File(projectFolder, "pnpm-lock.yaml").exists(), "a developer build regenerates the lockfile");
		assertTrue(workspaceYaml().contains("'lmdb@3.5.6': true"), workspaceYaml());
	}

	@Test
	void anUnresolvableSolutionLogsTheErrorAndStillWritesTheDefaultWorkspaceYaml() throws IOException {
		RuntimeException failure = new IllegalStateException("no model");
		finderStatic.when(ServoyModelFinder::getServoyModel).thenThrow(failure);

		env.applyKnownPnpmBuildApprovals(projectFolder, null, null, fake.console());

		verify(log).error("Error resolving solution project for pnpm build approvals", failure);
		assertFalse(workspaceYaml().contains("allowBuilds"), workspaceYaml());
	}

	@Test
	void withoutAnActiveSolutionOrAnUnknownNamedSolutionNoApprovalsAreLoaded() throws IOException {
		committedApprovals("\"lmdb@3.5.6\"", "");
		when(model.getActiveProject()).thenReturn(null);

		env.applyKnownPnpmBuildApprovals(projectFolder, null, null, fake.console());
		assertFalse(workspaceYaml().contains("allowBuilds"), "no active solution");

		env.applyKnownPnpmBuildApprovals(projectFolder, war(), "unknown", fake.console());
		assertFalse(workspaceYaml().contains("allowBuilds"), "the named solution does not exist");
	}

	// ---- resolvePnpmBuildScriptApprovals: headless WAR export

	@Test
	void aWarExportWithAnUnreadableInstallStateFailsLoud() throws IOException {
		ProjectFiles.write(projectFolder, "node_modules/some/index.js", "x");

		IStatus status = resolve(war(), "sol");

		assertEquals(IStatus.ERROR, status.getSeverity());
		assertTrue(
				status.getMessage().startsWith("pnpm build-script discovery could not read node_modules/.modules.yaml"),
				status.getMessage());
		assertTrue(fake.consoleText().contains("- pnpm mode: ERROR - " + status.getMessage()), fake.consoleText());
		verify(rebuild, never()).getExitCode();
	}

	@Test
	void aWarExportWithAnUndecidedBuildScriptFailsLoudAndNamesIt() throws IOException {
		committedApprovals("\"esbuild@0.28.1\"", "\"evil@1.0.0\"");
		installed("\"esbuild@0.28.1\", \"evil@1.0.0\", \"lmdb@3.5.6\"");

		IStatus status = resolve(war(), "sol");

		assertEquals(IStatus.ERROR, status.getSeverity());
		assertTrue(status.getMessage().contains("reached 1 dependency build script(s)"), status.getMessage());
		assertTrue(status.getMessage().contains("[lmdb@3.5.6]"), status.getMessage());
		assertFalse(status.getMessage().contains("evil@1.0.0"), "a denied version is decided");
		assertTrue(fake.consoleText().contains("- pnpm mode: ERROR - "), fake.consoleText());
	}

	@Test
	void aWarExportWithOnlyDecidedBuildScriptsRebuildsTheAllowedOnesAndLeavesTheCommittedFilesAlone() throws Exception {
		committedApprovals("\"esbuild@0.28.1\"", "");
		installed("\"esbuild@0.28.1\"");
		ProjectFiles.write(projectFolder, "pnpm-lock.yaml", "generated");

		IStatus status = resolve(war(), "sol");

		assertSame(Status.OK_STATUS, status);
		verify(rebuild).runCommand(monitor);
		assertFalse(new File(committed, "pnpm-lock.yaml").exists(), "a WAR export never mutates the committed sources");
	}

	// ---- resolvePnpmBuildScriptApprovals: developer

	@Test
	void aDeveloperRunWithNothingPendingAndNothingAllowedOnlyCommitsTheLockfileBack() throws Exception {
		installed("");
		ProjectFiles.write(projectFolder, "pnpm-lock.yaml", "generated");
		ProjectFiles.write(projectFolder, "package.json", "{\"name\":\"generated\"}");

		IStatus status = resolve(null, null);

		assertSame(Status.OK_STATUS, status);
		verify(rebuild, never()).runCommand(any());
		assertEquals("generated", ProjectFiles.read(committed, "pnpm-lock.yaml"));
		assertEquals("{\"name\":\"generated\"}", ProjectFiles.read(committed, "package.json"));
	}

	@Test
	void withoutAUiThePendingBuildScriptsStayUndecidedAndTheBuildProceeds() throws IOException {
		installed("\"lmdb@3.5.6\"");

		IStatus status = resolve(null, null);

		assertSame(Status.OK_STATUS, status);
		assertTrue(
				fake.consoleText().contains(
						"- pnpm mode: 1 package(s) have pending build scripts but no UI is available to decide;"),
				fake.consoleText());
		assertFalse(new File(committed, "pnpm-build-approvals.json").exists());
	}

	@Test
	void aMissingConsoleIsToleratedWhenReportingPendingBuildScripts() throws IOException {
		installed("\"lmdb@3.5.6\"");

		assertSame(Status.OK_STATUS, env.resolvePnpmBuildScriptApprovals(projectFolder, null, null, monitor, null));
	}

	@Test
	void aConsoleThatCannotBeWrittenToDoesNotStopTheApprovals() throws IOException {
		installed("\"lmdb@3.5.6\"");
		StringOutputStream broken = new StringOutputStream() {
			@Override
			public void write(CharSequence chars) throws IOException {
				throw new IOException("closed");
			}

			@Override
			public void close() throws IOException {
			}
		};

		assertSame(Status.OK_STATUS, env.resolvePnpmBuildScriptApprovals(projectFolder, null, null, monitor, broken));
	}

	@Test
	void aDisabledBuildNeverPromptsEvenWithAWorkbench() throws Exception {
		installed("\"lmdb@3.5.6\"");
		modelUtils.when(ModelUtils::isTestRunning).thenReturn(Boolean.FALSE);
		activatorStatic.when(Activator::isNodeExtractionAndTitaniumBuildDisabled).thenReturn(Boolean.TRUE);
		try (MockedStatic<PlatformUI> ui = mockStatic(PlatformUI.class)) {
			ui.when(PlatformUI::isWorkbenchRunning).thenReturn(Boolean.TRUE);

			assertSame(Status.OK_STATUS, resolve(null, null));
		}

		assertTrue(fake.consoleText().contains("no UI is available to decide"), fake.consoleText());
	}

	@Test
	void withoutARunningWorkbenchThePendingBuildScriptsStayUndecided() throws Exception {
		installed("\"lmdb@3.5.6\"");
		modelUtils.when(ModelUtils::isTestRunning).thenReturn(Boolean.FALSE);
		try (MockedStatic<PlatformUI> ui = mockStatic(PlatformUI.class)) {
			ui.when(PlatformUI::isWorkbenchRunning).thenReturn(Boolean.FALSE);

			assertSame(Status.OK_STATUS, resolve(null, null));
		}

		assertTrue(fake.consoleText().contains("no UI is available to decide"), fake.consoleText());
	}

	@Test
	void withoutASolutionProjectThePromptIsSkipped() throws Exception {
		installed("\"lmdb@3.5.6\"");
		when(model.getActiveProject()).thenReturn(null);
		MockedStatic<PnpmBuildApprovalPrompt> prompt = developerUi(true, true);
		try {
			assertSame(Status.OK_STATUS, resolve(null, null));

			prompt.verify(() -> PnpmBuildApprovalPrompt.promptForPending(any(), any(), any()), never());
		} finally {
			closeUi();
		}
		assertTrue(fake.consoleText().contains("no UI is available to decide"), fake.consoleText());
	}

	@Test
	void aDeveloperRunOfANamedSolutionUsesItsCommittedApprovals() throws Exception {
		committedApprovals("\"esbuild@0.28.1\"", "");
		installed("\"esbuild@0.28.1\"");

		assertSame(Status.OK_STATUS, resolve(null, "sol"));

		verify(rebuild).runCommand(monitor);
	}

	private MockedStatic<PnpmBuildApprovalPrompt> developerUi(boolean decided, boolean allow) {
		modelUtils.when(ModelUtils::isTestRunning).thenReturn(Boolean.FALSE);
		Display display = mock(Display.class);
		doAnswer(inv -> {
			((Runnable) inv.getArgument(0)).run();
			return null;
		}).when(display).syncExec(any(Runnable.class));
		MockedStatic<Display> displayStatic = mockStatic(Display.class);
		displayStatic.when(Display::getDefault).thenReturn(display);
		MockedStatic<PlatformUI> ui = mockStatic(PlatformUI.class);
		ui.when(PlatformUI::isWorkbenchRunning).thenReturn(Boolean.TRUE);
		MockedStatic<PnpmBuildApprovalPrompt> prompt = mockStatic(PnpmBuildApprovalPrompt.class);
		prompt.when(() -> PnpmBuildApprovalPrompt.promptForPending(any(), any(), any())).thenAnswer(inv -> {
			if (decided) {
				Set<String> pending = inv.getArgument(1);
				PnpmBuildApprovals approvals = inv.getArgument(2);
				pending.forEach(name -> {
					if (allow)
						approvals.allow(name);
					else
						approvals.deny(name);
				});
			}
			return Boolean.valueOf(decided);
		});
		uiMocks = new AutoCloseable[] { displayStatic, ui, prompt };
		return prompt;
	}

	private AutoCloseable[] uiMocks = {};

	private void closeUi() throws Exception {
		for (AutoCloseable mock : uiMocks)
			mock.close();
	}

	@Test
	void theDeveloperDecisionsArePersistedTheYamlRegeneratedAndTheAllowedScriptsRebuilt() throws Exception {
		installed("\"lmdb@3.5.6\", \"esbuild@0.28.1\"");
		ProjectFiles.write(projectFolder, "pnpm-lock.yaml", "generated");
		developerUi(true, true);
		try {
			IStatus status = resolve(null, null);

			assertSame(Status.OK_STATUS, status);
			String saved = ProjectFiles.read(committed, "pnpm-build-approvals.json");
			assertTrue(saved.contains("lmdb@3.5.6") && saved.contains("esbuild@0.28.1"), saved);
			assertTrue(workspaceYaml().contains("'lmdb@3.5.6': true"), workspaceYaml());
			// once after saving the decisions, once after committing the lockfile back
			verify(ngPackages, times(2)).refreshLocal(anyInt(), any());
			verify(rebuild).runCommand(monitor);
			assertEquals("generated", ProjectFiles.read(committed, "pnpm-lock.yaml"));
		} finally {
			closeUi();
		}
	}

	@Test
	void aCancelledPromptPersistsNothingAndRunsNoRebuild() throws Exception {
		installed("\"lmdb@3.5.6\"");
		developerUi(false, false);
		try {
			IStatus status = resolve(null, null);

			assertSame(Status.OK_STATUS, status);
			assertFalse(new File(committed, "pnpm-build-approvals.json").exists());
			verify(rebuild, never()).runCommand(any());
		} finally {
			closeUi();
		}
	}

	@Test
	void aFailedRefreshOfTheCommittedFolderIsLoggedAndTheDecisionsStayPersisted() throws Exception {
		installed("\"lmdb@3.5.6\"");
		CoreException failure = new CoreException(new Status(IStatus.ERROR, "test", "refresh"));
		doThrow(failure).when(ngPackages).refreshLocal(anyInt(), any());
		developerUi(true, false);
		try {
			resolve(null, null);

			verify(log).error("Error refreshing ng_web_packages after writing pnpm build approvals", failure);
			assertTrue(ProjectFiles.read(committed, "pnpm-build-approvals.json").contains("lmdb@3.5.6"));
			assertTrue(workspaceYaml().contains("'lmdb@3.5.6': false"), workspaceYaml());
		} finally {
			closeUi();
		}
	}

	@Test
	void anApprovalsFileThatCannotBeWrittenIsReportedOnTheConsoleAndLogged() throws Exception {
		installed("\"lmdb@3.5.6\"");
		File blocked = new File(tmp, "ws/blocked");
		ProjectFiles.write(tmp, "ws/blocked", "a file where the folder should be");
		IPath location = mock(IPath.class);
		when(location.toFile()).thenReturn(blocked);
		when(ngPackages.getLocation()).thenReturn(location);
		developerUi(true, true);
		try {
			IStatus status = resolve(null, null);

			assertSame(Status.OK_STATUS, status);
			verify(log).error(org.mockito.ArgumentMatchers.eq("Exception while saving pnpm build approvals: "),
					any(IOException.class));
			assertTrue(fake.consoleText().contains("Exception while saving pnpm build approvals: "),
					fake.consoleText());
			assertTrue(workspaceYaml().contains("'lmdb@3.5.6': true"),
					"the yaml is regenerated from the decisions anyway");
		} finally {
			closeUi();
		}
	}
}
