package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.RunNPMCommand;
import com.servoy.eclipse.ngclient.ui.RunPNPMCommand;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.FakeRuntime;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.FakeRuntime.RecordingConsole;

/**
 * Runs {@link RunPNPMCommand#runCommand} and {@link RunNPMCommand#runCommand}
 * against fake executables.
 * <p>
 * The {@code RunNPMCommand}/{@code RunPNPMCommand} constructors extend
 * {@code WorkspaceJob}, whose constructor asks {@code ResourcesPlugin} for the
 * workspace and casts it to the internal {@code Workspace} class. The workspace
 * is mocked here, so no Eclipse workspace or OSGi container is needed.
 */
class RunCommandTest {
	private MockedStatic<ResourcesPlugin> resourcesPlugin;

	@TempDir
	Path root;

	private Path project;
	private Path bin;
	private RecordingConsole console;
	private IProgressMonitor monitor;

	@BeforeEach
	@SuppressWarnings("restriction")
	void setUp() throws IOException {
		// WorkspaceJob's constructor casts the workspace to the internal Workspace
		// class, so an IWorkspace mock is not enough
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(mock(Workspace.class));
		project = Files.createDirectory(root.resolve("project"));
		bin = Files.createDirectory(root.resolve("bin"));
		console = new RecordingConsole();
		monitor = mock(IProgressMonitor.class);
	}

	@AfterEach
	void tearDown() {
		resourcesPlugin.close();
	}

	@Nested
	class Pnpm {
		private RunPNPMCommand command(List<String> args) throws IOException {
			Path pnpm = FakeRuntime.create(bin, "pnpm");
			Path node = FakeRuntime.create(bin, "node");
			RunPNPMCommand cmd = new RunPNPMCommand(pnpm.toFile(), node.toFile(), project.toFile(), args);
			cmd.setOutputStream(console);
			return cmd;
		}

		@Test
		void exitCodeIsMinusOneBeforeTheCommandRan() throws Exception {
			assertEquals(-1, command(List.of("run", "build")).getExitCode());
		}

		@Test
		void runTranslatesVerbCapturesOutputAndReturnsExitCodeZero() throws Exception {
			RunPNPMCommand cmd = command(List.of("run-script", "build_debug"));
			cmd.runCommand(monitor);
			assertAll(() -> assertEquals(0, cmd.getExitCode()),
					() -> assertTrue(console.text().contains("ARGS:run build_debug"), console.text()),
					() -> assertTrue(console.text().contains("Finished running"), console.text()),
					() -> assertTrue(console.isClosed(), "console is closed at the end"));
		}

		@Test
		void runCommandDoesNotGetStoreOrImportMethodFlags() throws Exception {
			RunPNPMCommand cmd = command(List.of("run", "build"));
			cmd.runCommand(monitor);
			assertFalse(console.text().contains("--config."), console.text());
		}

		@Test
		void nonZeroExitCodeIsPropagatedAndReported() throws Exception {
			RunPNPMCommand cmd = command(List.of("run", "build"));
			cmd.setExtraEnvironment(Map.of("SVY_EXIT", "3"));
			cmd.runCommand(monitor);
			assertAll(() -> assertEquals(3, cmd.getExitCode()),
					() -> assertTrue(console.text().contains("EXIT_CODE was NOT zero but: 3"), console.text()));
		}

		@Test
		void extraEnvironmentIsPassedToTheProcess() throws Exception {
			RunPNPMCommand cmd = command(List.of("run", "build"));
			cmd.setExtraEnvironment(Map.of("SVY_EXTRA", "hello-env"));
			cmd.runCommand(monitor);
			assertTrue(console.text().contains("EXTRA:hello-env"), console.text());
		}

		@Test
		void discoveryDemotionWindowSetsStrictDepBuildsFalseOnlyWhileOpen() throws Exception {
			RunPNPMCommand.beginBuildScriptDiscoveryDemotion();
			try {
				RunPNPMCommand inWindow = command(List.of("run", "build"));
				inWindow.runCommand(monitor);
				assertTrue(console.text().contains("DEMOTION:false"), console.text());
			} finally {
				RunPNPMCommand.endBuildScriptDiscoveryDemotion();
			}
			RecordingConsole second = new RecordingConsole();
			RunPNPMCommand afterWindow = command(List.of("run", "build"));
			afterWindow.setOutputStream(second);
			afterWindow.runCommand(monitor);
			assertFalse(second.text().contains("DEMOTION:false"),
					"demotion must be off after the window: " + second.text());
		}

		@Test
		void dedupIsSkippedWithoutStartingAProcess() throws Exception {
			RunPNPMCommand cmd = command(List.of("dedup"));
			cmd.runCommand(monitor);
			assertAll(() -> assertEquals(0, cmd.getExitCode()),
					() -> assertTrue(console.text().contains("Skipping 'dedup ' in pnpm mode (no-op)."),
							console.text()),
					() -> assertNull(cmd.getProcess()));
		}

		@Test
		void alreadyCancelledMonitorSkipsTheCommand() throws Exception {
			when(monitor.isCanceled()).thenReturn(true);
			RunPNPMCommand cmd = command(List.of("run", "build"));
			cmd.runCommand(monitor);
			assertAll(() -> assertEquals(RunPNPMCommand.EXIT_CODE_CANCELLED, cmd.getExitCode()),
					() -> assertTrue(console.text().contains("Cancel was requested; skipping command"), console.text()),
					() -> assertNull(cmd.getProcess()));
		}
	}

	@Nested
	class Npm {
		private RunNPMCommand command(List<String> args) throws IOException {
			Path node = FakeRuntime.create(bin, "node");
			File npm = Files.writeString(bin.resolve("npm-cli.js"), "// fake").toFile();
			RunNPMCommand cmd = new RunNPMCommand(node.toFile(), npm, project.toFile(), args);
			cmd.setOutputStream(console);
			return cmd;
		}

		@Test
		void passesTheNpmScriptAndTheArgumentsToNode() throws Exception {
			RunNPMCommand cmd = command(List.of("run", "build_debug"));
			cmd.runCommand(monitor);
			assertAll(() -> assertEquals(0, cmd.getExitCode()),
					() -> assertTrue(console.text().contains("npm-cli.js run build_debug"), console.text()),
					() -> assertTrue(console.isClosed()));
		}

		@Test
		void nonZeroExitCodeIsPropagated() throws Exception {
			RunNPMCommand cmd = command(List.of("install"));
			cmd.setExtraEnvironment(Map.of("SVY_EXIT", "7"));
			cmd.runCommand(monitor);
			assertAll(() -> assertEquals(7, cmd.getExitCode()),
					() -> assertTrue(console.text().contains("EXIT_CODE was NOT zero but: 7"), console.text()));
		}

		@Test
		void extraEnvironmentIsPassedToTheProcess() throws Exception {
			RunNPMCommand cmd = command(List.of("install"));
			cmd.setExtraEnvironment(Map.of("SVY_EXTRA", "npm-env"));
			cmd.runCommand(monitor);
			assertTrue(console.text().contains("EXTRA:npm-env"), console.text());
		}

		@Test
		void alreadyCancelledMonitorSkipsTheCommand() throws Exception {
			when(monitor.isCanceled()).thenReturn(true);
			RunNPMCommand cmd = command(List.of("install"));
			cmd.runCommand(monitor);
			assertAll(() -> assertEquals(RunNPMCommand.EXIT_CODE_CANCELLED, cmd.getExitCode()),
					() -> assertNull(cmd.getProcess()));
		}

		@Test
		void commandArgsToStringQuotesArgumentsWithSpaces() {
			assertEquals("run \"a b\" ", RunNPMCommand.commandArgsToString(List.of("run", "a b")));
		}
	}
}
