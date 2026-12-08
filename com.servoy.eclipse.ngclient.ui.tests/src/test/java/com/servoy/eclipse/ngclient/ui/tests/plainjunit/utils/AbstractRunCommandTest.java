package com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;

import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.FakeRuntime.RecordingConsole;

/**
 * Common setup for tests of the run commands: the {@code WorkspaceJob}
 * constructor needs a workspace (mocked here), and the commands get scripted
 * processes through a {@link ProcessStarter}.
 */
public abstract class AbstractRunCommandTest {
	private MockedStatic<ResourcesPlugin> resourcesPlugin;

	@TempDir
	protected Path root;

	protected Path project;
	protected Path bin;
	protected File node;
	protected File pnpm;
	protected File npmCli;
	protected RecordingConsole console;
	protected IProgressMonitor monitor;

	@BeforeEach
	@SuppressWarnings("restriction")
	protected void setUpRunCommand() throws IOException {
		// WorkspaceJob's constructor casts the workspace to the internal Workspace
		// class
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(mock(Workspace.class));
		project = Files.createDirectory(root.resolve("project"));
		bin = Files.createDirectory(root.resolve("bin"));
		node = bin.resolve("node").toFile();
		pnpm = bin.resolve("pnpm").toFile();
		npmCli = bin.resolve("npm-cli.js").toFile();
		console = new RecordingConsole();
		monitor = mock(IProgressMonitor.class);
	}

	@AfterEach
	protected void tearDownRunCommand() {
		resourcesPlugin.close();
	}

	/**
	 * A starter that records what it was asked to start and then delegates to
	 * {@code script}.
	 */
	protected static ProcessStarter recording(List<StartedProcess> log, ProcessStarter script) {
		return builder -> {
			log.add(new StartedProcess(List.copyOf(builder.command()), new HashMap<>(builder.environment()),
					builder.directory()));
			return script.start(builder);
		};
	}
}
