package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.IRunNPMCommand;
import com.servoy.eclipse.ngclient.ui.PnpmBuildApprovals;
import com.servoy.eclipse.ngclient.ui.PnpmBuildScriptConfig;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestConsole;

class PnpmBuildScriptConfigErrorPathsTest {
	@TempDir
	Path root;

	private File projectFolder;
	private BooleanSupplier originalPnpmMode;
	private ILog log;
	private Activator activator;
	private MockedStatic<Activator> activatorStatics;

	@BeforeEach
	void setUp() throws Exception {
		originalPnpmMode = Activator.pnpmModeSupplier;
		Activator.pnpmModeSupplier = () -> true;
		projectFolder = Files.createDirectory(root.resolve("target-solution")).toFile();
		log = mock(ILog.class);
		activator = mock(Activator.class);
		when(activator.getLog()).thenReturn(log);
		activatorStatics = mockStatic(Activator.class, CALLS_REAL_METHODS);
		activatorStatics.when(Activator::getInstance).thenReturn(activator);
	}

	@AfterEach
	void tearDown() {
		activatorStatics.close();
		Activator.pnpmModeSupplier = originalPnpmMode;
		Thread.interrupted();
	}

	private IFolder webPackagesFolder(File webPackages, IProject project) {
		IPath location = mock(IPath.class);
		when(location.toFile()).thenReturn(webPackages);
		IFolder folder = mock(IFolder.class);
		when(folder.getLocation()).thenReturn(location);
		when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(folder);
		return folder;
	}

	@Test
	void entriesWithoutAtSignAreWrittenAsPlainKeysAndQuotesAreEscaped() throws Exception {
		PnpmBuildApprovals approvals = new PnpmBuildApprovals();
		approvals.allow("esbuild");
		approvals.deny("it's@1");

		PnpmBuildScriptConfig.writeWorkspaceYaml(projectFolder, approvals, null);

		String yaml = Files.readString(new File(projectFolder, "pnpm-workspace.yaml").toPath());
		assertAll(() -> assertTrue(yaml.contains("\n  esbuild: true\n"), yaml),
				() -> assertTrue(yaml.contains("\n  'it''s@1': false\n"), yaml));
	}

	@Test
	void unwritableWorkspaceYamlIsLoggedAndNothingIsReportedToTheConsole() throws Exception {
		File notAFolder = Files.writeString(root.resolve("plain-file"), "x").toFile();
		TestConsole console = new TestConsole();

		PnpmBuildScriptConfig.writeWorkspaceYaml(notAFolder, new PnpmBuildApprovals(), console);

		assertAll(() -> verify(log).error(eq("Error writing generated pnpm-workspace.yaml in " + notAFolder),
				any(IOException.class)), () -> assertEquals("", console.text()));
	}

	@Test
	void failingConsoleDoesNotPreventTheWorkspaceYamlFromBeingWritten() throws Exception {
		StringOutputStream failing = mock(StringOutputStream.class);
		doThrow(new IOException("console closed")).when(failing).write(any(CharSequence.class));

		assertDoesNotThrow(
				() -> PnpmBuildScriptConfig.writeWorkspaceYaml(projectFolder, new PnpmBuildApprovals(), failing));

		assertTrue(new File(projectFolder, "pnpm-workspace.yaml").exists());
	}

	@Test
	void unreadableModulesYamlIsLoggedAndNothingIsDiscovered() throws Exception {
		Files.createDirectories(new File(projectFolder, "node_modules/.modules.yaml").toPath());

		Set<String> found = PnpmBuildScriptConfig.discoverPendingBuildScripts(projectFolder, null, null);

		assertAll(() -> assertTrue(found.isEmpty()),
				() -> verify(log).error(eq("Error running pnpm build-script discovery query in " + projectFolder),
						any(IOException.class)));
	}

	@Test
	void rebuildRunsPnpmRebuildInTheProjectFolderAndStaysQuietOnSuccess() throws Exception {
		IRunNPMCommand rebuild = mock(IRunNPMCommand.class);
		when(rebuild.getExitCode()).thenReturn(0);
		when(activator.createNPMCommand(projectFolder, List.of("rebuild"))).thenReturn(rebuild);
		IProgressMonitor monitor = new NullProgressMonitor();
		TestConsole console = new TestConsole();

		PnpmBuildScriptConfig.rebuildApprovedBuildScripts(projectFolder, monitor, console);

		assertAll(() -> verify(rebuild).runCommand(monitor),
				() -> assertTrue(console.text().contains("running 'pnpm rebuild'"), console.text()),
				() -> assertFalse(console.text().contains("exit code"), console.text()));
	}

	@Test
	void rebuildWithoutAMonitorStillRunsTheCommandWithAMonitor() throws Exception {
		IRunNPMCommand rebuild = mock(IRunNPMCommand.class);
		when(activator.createNPMCommand(projectFolder, List.of("rebuild"))).thenReturn(rebuild);

		PnpmBuildScriptConfig.rebuildApprovedBuildScripts(projectFolder, null, null);

		verify(rebuild).runCommand(any(IProgressMonitor.class));
	}

	@Test
	void rebuildWithANonZeroExitCodeIsReportedButNotThrown() throws Exception {
		IRunNPMCommand rebuild = mock(IRunNPMCommand.class);
		when(rebuild.getExitCode()).thenReturn(3);
		when(activator.createNPMCommand(projectFolder, List.of("rebuild"))).thenReturn(rebuild);
		TestConsole console = new TestConsole();

		PnpmBuildScriptConfig.rebuildApprovedBuildScripts(projectFolder, null, console);

		assertTrue(console.text().contains("'pnpm rebuild' exit code was 3 (continuing)"), console.text());
	}

	@Test
	void rebuildIOFailureIsLoggedWithoutInterruptingTheThread() throws Exception {
		IRunNPMCommand rebuild = mock(IRunNPMCommand.class);
		IOException failure = new IOException("no pnpm");
		doThrow(failure).when(rebuild).runCommand(any(IProgressMonitor.class));
		when(activator.createNPMCommand(projectFolder, List.of("rebuild"))).thenReturn(rebuild);

		PnpmBuildScriptConfig.rebuildApprovedBuildScripts(projectFolder, null, null);

		assertAll(() -> verify(log).error("Error running 'pnpm rebuild' in " + projectFolder, failure),
				() -> assertFalse(Thread.currentThread().isInterrupted()));
	}

	@Test
	void rebuildInterruptionIsLoggedAndTheInterruptFlagIsRestored() throws Exception {
		IRunNPMCommand rebuild = mock(IRunNPMCommand.class);
		InterruptedException failure = new InterruptedException("stop");
		doThrow(failure).when(rebuild).runCommand(any(IProgressMonitor.class));
		when(activator.createNPMCommand(projectFolder, List.of("rebuild"))).thenReturn(rebuild);

		PnpmBuildScriptConfig.rebuildApprovedBuildScripts(projectFolder, null, null);

		assertAll(() -> verify(log).error("Error running 'pnpm rebuild' in " + projectFolder, failure),
				() -> assertTrue(Thread.currentThread().isInterrupted()));
	}

	@Test
	void rebuildDoesNothingWithoutAFolderOrOutsidePnpmMode() throws Exception {
		PnpmBuildScriptConfig.rebuildApprovedBuildScripts(null, null, null);
		Activator.pnpmModeSupplier = () -> false;
		PnpmBuildScriptConfig.rebuildApprovedBuildScripts(projectFolder, null, null);

		verify(activator, never()).createNPMCommand(any(File.class), any());
	}

	@Test
	void blankLinesInsideABlockListDoNotEndTheSection() {
		Set<String> parsed = PnpmBuildScriptConfig
				.parseModulesYamlIgnoredBuilds("ignoredBuilds:\n  - a@1\n\n  - b@2\nother: x\n  - c@3\n");
		assertEquals(Set.of("a@1", "b@2"), parsed);
	}

	@Test
	void errorLineParsingSkipsNullLinesAndAcceptsTheErrorCodeMarker() {
		Set<String> parsed = PnpmBuildScriptConfig
				.parseIgnoredBuildsErrorLine(Arrays.asList(null, "ERR_PNPM_IGNORED_BUILDS: a@1, b@2"));
		assertEquals(Set.of("a@1", "b@2"), parsed);
	}

	@Test
	void seedFailureIsLoggedAndTheBuildFolderIsLeftWithoutTheLockfile() throws Exception {
		File webPackages = Files.createDirectory(root.resolve("ng_web_packages")).toFile();
		Files.writeString(new File(webPackages, "pnpm-lock.yaml").toPath(), "lock");
		Files.createDirectory(new File(projectFolder, "pnpm-lock.yaml").toPath());
		IProject project = mock(IProject.class);
		webPackagesFolder(webPackages, project);

		assertDoesNotThrow(() -> PnpmBuildScriptConfig.seedLockfileFromCommitted(project, projectFolder, null));

		verify(log).error(anyString(), any(IllegalArgumentException.class));
	}

	@Test
	void commitBackIntoAnExistingFolderWithoutAGeneratedPackageJsonOnlyCopiesTheLockfile() throws Exception {
		File webPackages = Files.createDirectory(root.resolve("ng_web_packages")).toFile();
		Files.writeString(new File(projectFolder, "pnpm-lock.yaml").toPath(), "generated-lock");
		IProject project = mock(IProject.class);
		IFolder folder = webPackagesFolder(webPackages, project);

		PnpmBuildScriptConfig.commitLockfileBack(project, projectFolder, null);

		assertAll(
				() -> assertEquals("generated-lock",
						Files.readString(new File(webPackages, "pnpm-lock.yaml").toPath())),
				() -> assertFalse(new File(webPackages, "package.json").exists()),
				() -> verify(folder).refreshLocal(eq(IResource.DEPTH_ONE), any()));
	}

	@Test
	void commitBackRefreshFailureIsLoggedAndTheFilesStayCommitted() throws Exception {
		File webPackages = Files.createDirectory(root.resolve("ng_web_packages")).toFile();
		Files.writeString(new File(projectFolder, "pnpm-lock.yaml").toPath(), "generated-lock");
		IProject project = mock(IProject.class);
		IFolder folder = webPackagesFolder(webPackages, project);
		CoreException failure = new CoreException(Status.error("refresh failed"));
		doThrow(failure).when(folder).refreshLocal(eq(IResource.DEPTH_ONE), any());

		PnpmBuildScriptConfig.commitLockfileBack(project, projectFolder, null);

		assertAll(
				() -> assertEquals("generated-lock",
						Files.readString(new File(webPackages, "pnpm-lock.yaml").toPath())),
				() -> verify(log).error(
						"Error refreshing ng_web_packages after committing back package.json/pnpm-lock.yaml", failure));
	}

	@Test
	void commitBackCopyFailureIsLogged() throws Exception {
		File webPackages = Files.createDirectory(root.resolve("ng_web_packages")).toFile();
		Files.createDirectory(new File(webPackages, "pnpm-lock.yaml").toPath());
		Files.writeString(new File(projectFolder, "pnpm-lock.yaml").toPath(), "generated-lock");
		IProject project = mock(IProject.class);
		webPackagesFolder(webPackages, project);

		assertDoesNotThrow(() -> PnpmBuildScriptConfig.commitLockfileBack(project, projectFolder, null));

		verify(log).error(
				eq("Error committing package.json/pnpm-lock.yaml back to ng_web_packages in " + projectFolder),
				any(IllegalArgumentException.class));
	}

	@Test
	void commitBackWithoutAProjectFolderDoesNothing() {
		IProject project = mock(IProject.class);
		PnpmBuildScriptConfig.commitLockfileBack(project, null, null);
		org.mockito.Mockito.verifyNoInteractions(project);
	}
}
