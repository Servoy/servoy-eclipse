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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;

import com.servoy.eclipse.model.ING2WarExportModel;
import com.servoy.eclipse.model.war.exporter.ITiNGExportModel;
import com.servoy.eclipse.model.war.exporter.IWarPrecompressModel;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.RunNPMCommand;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;

/**
 * SVY-21834 - WebPackagesListener.exportNG2ToWar (the production build and the
 * copy of its output into the WAR layout) and precompressWar (the bundled node
 * script), with the Activator as a static mock and the build jobs / the npm
 * command as construction mocks.
 */
class WebPackagesListenerExportTest {
	@TempDir
	File tmp;

	private Activator activator;
	private MockedStatic<Activator> activatorStatic;
	private File exportLocation;
	private final IProgressMonitor monitor = mock(IProgressMonitor.class);

	@BeforeEach
	void mockActivator() {
		activator = mock(Activator.class);
		when(activator.getMainTargetFolder()).thenReturn(tmp);
		activatorStatic = mockStatic(Activator.class);
		activatorStatic.when(Activator::getInstance).thenReturn(activator);
		exportLocation = new File(tmp, "war");
	}

	@AfterEach
	void closeMocks() {
		activatorStatic.close();
	}

	private ING2WarExportModel exportModel() {
		ING2WarExportModel model = mock(ING2WarExportModel.class);
		when(model.getSolutionName()).thenReturn("sol");
		when(model.getModel()).thenReturn(mock(ITiNGExportModel.class));
		when(model.getProgressMonitor()).thenReturn(monitor);
		when(model.getExportLocation()).thenReturn(exportLocation);
		return model;
	}

	private File distFolder() {
		return new File(tmp, "sol_dist/dist/app/browser");
	}

	/** runs the export with a production build job that returns the given status */
	private List<List<Object>> export(ING2WarExportModel model, IStatus buildStatus) {
		List<List<Object>> constructed = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> nodeJobs = mockConstruction(NodeFolderCreatorJob.class,
				(mock, ctx) -> constructed.add(new ArrayList<Object>(ctx.arguments())));
				MockedConstruction<PackageCheckerJob> buildJobs = mockConstruction(PackageCheckerJob.class,
						withSettings().defaultAnswer(inv -> "run".equals(inv.getMethod().getName()) ? buildStatus
								: RETURNS_DEFAULTS.answer(inv)),
						(mock, ctx) -> constructed.add(new ArrayList<Object>(ctx.arguments())))) {
			WebPackagesListener.exportNG2ToWar(model);
		}
		return constructed;
	}

	@Test
	void theDistributionFolderIsCreatedAndBuiltForTheSolutionBeforeTheOutputIsCopied() throws IOException {
		ProjectFiles.write(distFolder(), "index.html", "<html>index</html>");
		ProjectFiles.write(distFolder(), "favicon.ico", "icon");
		ProjectFiles.write(distFolder(), "main.js", "main");
		ProjectFiles.write(distFolder(), "assets/a.txt", "asset");
		ING2WarExportModel model = exportModel();

		List<List<Object>> constructed = export(model, Status.OK_STATUS);

		File dist = new File(tmp, "sol_dist");
		assertEquals(List.of(List.of(dist, Boolean.FALSE, Boolean.FALSE),
				List.of("production_build", dist, model.getModel(), "sol")), constructed);
		assertEquals("main", ProjectFiles.read(exportLocation, "main.js"));
		assertEquals("asset", ProjectFiles.read(exportLocation, "assets/a.txt"));
		assertEquals("<html>index</html>", ProjectFiles.read(exportLocation, "WEB-INF/angular-index.html"));
		assertFalse(new File(exportLocation, "index.html").exists(), "index.html only goes to WEB-INF");
		assertFalse(new File(exportLocation, "favicon.ico").exists(), "the favicon is not copied");
	}

	@Test
	void anUnfinishedBuildFailsTheExportWithTheMessageOfTheBuild() {
		RuntimeException e = assertThrows(RuntimeException.class,
				() -> export(exportModel(), new Status(IStatus.WARNING, "test", "npm run build EXIT_CODE was: 1")));

		assertEquals("npm run build EXIT_CODE was: 1", e.getMessage());
	}

	@Test
	void aFailedBuildWithoutMessageFailsTheExportWithTheStatusSeverity() {
		RuntimeException e = assertThrows(RuntimeException.class,
				() -> export(exportModel(), new Status(IStatus.ERROR, "test", " ")));

		assertEquals(
				"The Titanium NGClient production build did not complete (status: 4), see the Titanium NGClient build console",
				e.getMessage());
	}

	@Test
	void aCancelledBuildWithACancelledMonitorFailsTheExport() {
		when(monitor.isCanceled()).thenReturn(Boolean.TRUE);

		RuntimeException e = assertThrows(RuntimeException.class, () -> export(exportModel(), Status.CANCEL_STATUS));

		assertEquals(
				"The Titanium NGClient production build did not complete (status: 8), see the Titanium NGClient build console",
				e.getMessage());
	}

	@Test
	void aCancelStatusOfADisabledBuildIsNotAnAbortAndFallsThroughToTheOutputCheck() {
		RuntimeException e = assertThrows(RuntimeException.class, () -> export(exportModel(), Status.CANCEL_STATUS));

		assertEquals("NGClient2 production resources not generated, see the log or the Titanium NGClient build console",
				e.getMessage());
	}

	@Test
	void aBuildWithoutAStatusIsNotAFailureAndTheOutputIsCopied() throws IOException {
		ProjectFiles.write(distFolder(), "index.html", "<html>index</html>");

		export(exportModel(), null);

		assertEquals("<html>index</html>", ProjectFiles.read(exportLocation, "WEB-INF/angular-index.html"));
	}

	@Test
	void aCancelStatusWithoutAProgressMonitorIsNotAnAbort() {
		ING2WarExportModel model = exportModel();
		when(model.getProgressMonitor()).thenReturn(null);

		RuntimeException e = assertThrows(RuntimeException.class, () -> export(model, Status.CANCEL_STATUS));

		assertEquals("NGClient2 production resources not generated, see the log or the Titanium NGClient build console",
				e.getMessage());
	}

	@Test
	void aFailedBuildStatusWithoutAMessageFailsTheExportWithTheStatusSeverity() {
		IStatus failed = mock(IStatus.class);
		when(failed.getSeverity()).thenReturn(Integer.valueOf(IStatus.WARNING));

		RuntimeException e = assertThrows(RuntimeException.class, () -> export(exportModel(), failed));

		assertEquals(
				"The Titanium NGClient production build did not complete (status: 2), see the Titanium NGClient build console",
				e.getMessage());
	}

	@Test
	void aMissingBuildOutputFailsTheExport() {
		RuntimeException e = assertThrows(RuntimeException.class, () -> export(exportModel(), Status.OK_STATUS));

		assertEquals("NGClient2 production resources not generated, see the log or the Titanium NGClient build console",
				e.getMessage());
	}

	@Test
	void anOutputWithoutIndexHtmlFailsTheExportWithTheIoCause() throws IOException {
		ProjectFiles.write(distFolder(), "main.js", "main");

		RuntimeException e = assertThrows(RuntimeException.class, () -> export(exportModel(), Status.OK_STATUS));

		assertEquals("Error generating NGClient2 production resources", e.getMessage());
		assertTrue(e.getCause() instanceof IOException, String.valueOf(e.getCause()));
	}

	// ---- precompressWar

	private File script;
	private File warDir;

	private IWarPrecompressModel precompressModel(boolean brotli, boolean gzip) {
		warDir = new File(tmp, "warout");
		IWarPrecompressModel model = mock(IWarPrecompressModel.class);
		when(model.getWarDirectory()).thenReturn(warDir);
		when(model.isBrotli()).thenReturn(Boolean.valueOf(brotli));
		when(model.isGzip()).thenReturn(Boolean.valueOf(gzip));
		when(model.getProgressMonitor()).thenReturn(monitor);
		return model;
	}

	private void nodeAndScript() throws IOException {
		File node = Files.createFile(new File(tmp, "node").toPath()).toFile();
		when(activator.getNodePath()).thenReturn(node);
		script = ProjectFiles.write(tmp, "precompress-war.mjs", "console.log('script');");
		Bundle bundle = mock(Bundle.class);
		when(bundle.getEntry("/resources/precompress-war.mjs")).thenReturn(script.toURI().toURL());
		when(activator.getBundle()).thenReturn(bundle);
	}

	private record Run(List<Object> arguments, AtomicReference<String> scriptContentWhileRunning, boolean[] ran) {
	}

	/**
	 * runs precompressWar with the npm command mocked: exit code and what
	 * runCommand throws are given
	 */
	private Run precompress(IWarPrecompressModel model, int exitCode, Throwable runFailure, URL toFileUrl,
			IOException toFileFailure) throws Exception {
		AtomicReference<String> content = new AtomicReference<>();
		List<Object> arguments = new ArrayList<>();
		boolean[] ran = new boolean[1];
		try (MockedStatic<FileLocator> locator = mockStatic(FileLocator.class);
				MockedConstruction<RunNPMCommand> commands = mockConstruction(RunNPMCommand.class, (mock, ctx) -> {
					arguments.addAll(ctx.arguments());
					when(mock.getExitCode()).thenReturn(Integer.valueOf(exitCode));
					doAnswer(inv -> {
						ran[0] = true;
						File used = (File) ctx.arguments().get(1);
						content.set(Files.readString(used.toPath(), StandardCharsets.UTF_8));
						if (runFailure != null)
							throw runFailure;
						return null;
					}).when(mock).runCommand(any());
				})) {
			if (toFileFailure != null)
				locator.when(() -> FileLocator.toFileURL(any(URL.class))).thenThrow(toFileFailure);
			else
				locator.when(() -> FileLocator.toFileURL(any(URL.class))).thenReturn(toFileUrl);
			WebPackagesListener.precompressWar(model);
			if (ran[0])
				verify(commands.constructed().get(0)).runCommand(monitor);
		}
		return new Run(arguments, content, ran);
	}

	@Test
	void theBundledScriptIsRunWithNodeOnTheWarDirectoryAndTheRequestedFormats() throws Exception {
		nodeAndScript();
		IWarPrecompressModel model = precompressModel(true, true);

		Run run = precompress(model, 0, null, script.toURI().toURL(), null);

		assertEquals(List.of(activator.getNodePath(), script, warDir,
				List.of(warDir.getCanonicalPath(), "--brotli", "--gzip")), run.arguments());
	}

	@Test
	void aMissingNodeFailsThePrecompression() {
		RuntimeException e = assertThrows(RuntimeException.class,
				() -> WebPackagesListener.precompressWar(precompressModel(true, false)));

		assertEquals("Node.js is not available, cannot precompress the WAR resources", e.getMessage());
	}

	@Test
	void aScriptMissingFromTheBundleFailsThePrecompression() throws IOException {
		nodeAndScript();
		when(activator.getBundle().getEntry("/resources/precompress-war.mjs")).thenReturn(null);

		RuntimeException e = assertThrows(RuntimeException.class,
				() -> WebPackagesListener.precompressWar(precompressModel(true, false)));

		assertEquals("The precompress-war.mjs script was not found in the bundle", e.getMessage());
	}

	@Test
	void aNonZeroExitCodeFailsThePrecompression() throws Exception {
		nodeAndScript();

		RuntimeException e = assertThrows(RuntimeException.class,
				() -> precompress(precompressModel(false, true), 3, null, script.toURI().toURL(), null));

		assertEquals("The precompression script failed with exit code 3, see the Titanium NG Build Console",
				e.getMessage());
	}

	@Test
	void aCancelledCommandEndsThePrecompressionQuietly() throws Exception {
		nodeAndScript();

		Run run = precompress(precompressModel(false, true), RunNPMCommand.EXIT_CODE_CANCELLED, null,
				script.toURI().toURL(), null);

		assertTrue(run.ran()[0]);
	}

	@Test
	void anIoErrorOfTheCommandFailsThePrecompressionWithTheCause() throws Exception {
		nodeAndScript();
		IOException failure = new IOException("no process");

		RuntimeException e = assertThrows(RuntimeException.class,
				() -> precompress(precompressModel(true, true), 0, failure, script.toURI().toURL(), null));

		assertEquals("Error precompressing the WAR resources", e.getMessage());
		assertEquals(failure, e.getCause());
	}

	@Test
	void anInterruptedCommandFailsThePrecompressionAndKeepsTheInterruptFlag() throws Exception {
		nodeAndScript();
		InterruptedException failure = new InterruptedException("stop");

		try {
			RuntimeException e = assertThrows(RuntimeException.class,
					() -> precompress(precompressModel(true, true), 0, failure, script.toURI().toURL(), null));

			assertEquals("Interrupted while precompressing the WAR resources", e.getMessage());
			assertEquals(failure, e.getCause());
			assertTrue(Thread.currentThread().isInterrupted());
		} finally {
			Thread.interrupted();
		}
	}

	@Test
	void aScriptThatCannotBeResolvedToAFileIsRunFromATemporaryCopyThatIsDeletedAfterwards() throws Exception {
		nodeAndScript();
		List<URL> unusable = List.of(new URL("jar:file:/bundle.jar!/resources/precompress-war.mjs"),
				new File(tmp, "missing.mjs").toURI().toURL(), new URL("file:/a b/script.mjs"));
		for (URL fileUrl : unusable) {
			Run run = precompress(precompressModel(true, false), 0, null, fileUrl, null);

			File used = (File) run.arguments().get(1);
			assertEquals("console.log('script');", run.scriptContentWhileRunning().get(), fileUrl.toString());
			assertFalse(used.equals(script), "a copy is run: " + fileUrl);
			assertFalse(used.exists(), "the temporary copy is deleted: " + fileUrl);
		}
	}

	@Test
	void aFailingFileUrlConversionAlsoFallsBackToATemporaryCopy() throws Exception {
		nodeAndScript();

		Run run = precompress(precompressModel(true, false), 0, null, null, new IOException("no file url"));

		File used = (File) run.arguments().get(1);
		assertEquals("console.log('script');", run.scriptContentWhileRunning().get());
		assertFalse(used.exists());
	}

	@Test
	void aScriptThatCannotBeReadFailsThePrecompressionAndLeavesNoTemporaryCopy() throws Exception {
		nodeAndScript();
		URL unreadable = new URL(null, "test://script", new URLStreamHandler() {
			@Override
			protected URLConnection openConnection(URL u) throws IOException {
				throw new IOException("cannot open");
			}
		});
		when(activator.getBundle().getEntry("/resources/precompress-war.mjs")).thenReturn(unreadable);

		RuntimeException e = assertThrows(RuntimeException.class,
				() -> precompress(precompressModel(true, false), 0, null, unreadable, null));

		assertEquals("Error precompressing the WAR resources", e.getMessage());
		assertEquals("cannot open", e.getCause().getMessage());
	}

	@Test
	void theArgumentsFallBackToTheAbsolutePathWhenTheCanonicalPathCannotBeResolved() {
		File dir = new File(tmp, "war") {
			private static final long serialVersionUID = 1L;

			@Override
			public String getCanonicalPath() throws IOException {
				throw new IOException("no canonical path");
			}
		};

		assertEquals(List.of(dir.getAbsolutePath(), "--gzip"),
				WebPackagesListener.buildPrecompressArgs(dir, false, true));
	}
}
