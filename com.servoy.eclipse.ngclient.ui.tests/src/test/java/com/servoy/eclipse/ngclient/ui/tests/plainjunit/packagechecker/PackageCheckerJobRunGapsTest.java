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

package com.servoy.eclipse.ngclient.ui.tests.plainjunit.packagechecker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.jobs.Job;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.sablo.specification.SpecProviderState;

import com.servoy.eclipse.model.war.exporter.ITiNGExportModel;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.GeneratedProject;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProjectFiles;
import com.servoy.eclipse.ngclient.ui.tests.utils.SpecMocks;
import com.servoy.j2db.util.Utils;

/**
 * SVY-21834 - run level behaviour of PackageCheckerJob that the end to end run
 * tests do not reach: the npm script a build runs per export mode, the disabled
 * build, a cancelled / crashing run, the Angular locales copy and a console
 * that cannot be written to.
 */
class PackageCheckerJobRunGapsTest {
	private static final String SERVICE_JSON = "{\"packageName\":\"@test/svc\",\"serviceName\":\"SvcA\",\"entryPoint\":\"projects/svc\"}";

	@TempDir
	File tmp;

	private File projectFolder;
	private final FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();

	@BeforeEach
	void createProject() throws IOException {
		assertFalse(Activator.isNodeExtractionAndTitaniumBuildDisabled(), "the job body is switched off");
		projectFolder = new File(tmp, "proj");
		GeneratedProject.create(projectFolder, true, "{\"dependencies\":{}}");
	}

	private String angularBuildCommand(ITiNGExportModel war) {
		PackageCheckerJob job = new PackageCheckerJob("test", projectFolder, war, null, env);
		assertNull(job.runAngularBuild(new NullProgressMonitor(), env.console()));
		return env.commandLines().get(env.commandLines().size() - 1);
	}

	private static ITiNGExportModel war(String mode) {
		return SpecMocks.war(mode, java.util.Set.of(), java.util.Set.of(), java.util.Set.of());
	}

	private IStatus runJob(FakePackageCheckerEnvironment environment, AtomicReference<Job> reference)
			throws InterruptedException {
		PackageCheckerJob job = new PackageCheckerJob("test", projectFolder, null, null, environment);
		if (reference != null)
			reference.set(job);
		job.schedule();
		job.join();
		return job.getResult();
	}

	@ParameterizedTest
	@CsvSource({ "sourcemaps,run build_sourcemap", "dev,run build_debug_nowatch", "custom_script,run custom_script",
			"true,run build", "'',run build" })
	void aWarExportRunsTheNpmScriptOfItsExportMode(String mode, String command) {
		assertEquals(command, angularBuildCommand(war(mode)));
	}

	@Test
	void aWarExportWithoutAnExportModeRunsTheProductionBuild() {
		assertEquals("run build", angularBuildCommand(war(null)));
	}

	@Test
	void aDeveloperBuildInTestingModeBuildsWithSourcemaps() {
		try (MockedStatic<Utils> utils = mockStatic(Utils.class, CALLS_REAL_METHODS)) {
			utils.when(() -> Utils.isInTestingMode(null)).thenReturn(Boolean.TRUE);

			assertEquals("run build_sourcemap", angularBuildCommand(null));
		}
	}

	@Test
	void aDeveloperBuildOutsideTestingModeBuildsWithDebugInfoWithoutWatching() {
		try (MockedStatic<Utils> utils = mockStatic(Utils.class, CALLS_REAL_METHODS)) {
			utils.when(() -> Utils.isInTestingMode(null)).thenReturn(Boolean.FALSE);

			assertEquals("run build_debug_nowatch", angularBuildCommand(null));
		}
	}

	@Test
	void aDisabledBuildReturnsCancelWithoutTouchingTheConsoleOrTheCounter() throws Exception {
		Activator.setNodeExtractionAndTitaniumBuildDisabled(true);
		IStatus status;
		try {
			status = runJob(env, null);
		} finally {
			// switching back to enabled would extract node through the plugin singleton:
			// mock it for this call
			try (MockedStatic<Activator> activator = mockStatic(Activator.class, CALLS_REAL_METHODS)) {
				activator.when(Activator::getInstance).thenReturn(mock(Activator.class));
				Activator.setNodeExtractionAndTitaniumBuildDisabled(false);
			}
		}

		assertEquals(IStatus.CANCEL, status.getSeverity());
		assertTrue(env.commands.isEmpty());
		assertEquals("", env.consoleText());
		assertFalse(env.consoleClosed, "the body (and its finally) never ran");
		assertFalse(WebPackagesListener.isBuildRunning());
	}

	@Test
	void aRunCancelledWhileCollectingTheSpecsReturnsCancelAndWritesNothing() throws Exception {
		AtomicReference<Job> job = new AtomicReference<>();
		FakePackageCheckerEnvironment cancelling = new FakePackageCheckerEnvironment() {
			@Override
			public SpecProviderState serviceSpecProviderState() {
				job.get().cancel();
				return super.serviceSpecProviderState();
			}
		};
		cancelling.serviceState = SpecMocks.state(Map.of(), Map.of(),
				List.of(SpecMocks.spec("svcpkg-a", "svcpkg", SERVICE_JSON)),
				List.of(SpecMocks.reader("svcpkg", "1.0")));

		IStatus status = runJob(cancelling, job);

		assertEquals(IStatus.CANCEL, status.getSeverity());
		assertTrue(cancelling.commands.isEmpty());
		assertEquals(GeneratedProject.SERVICES_MARKERS, ProjectFiles.read(projectFolder, GeneratedProject.SERVICES));
		assertTrue(cancelling.consoleClosed, "the console is closed also for a cancelled run");
		assertFalse(WebPackagesListener.isBuildRunning());
	}

	@Test
	void aRunCancelledWhileCollectingTheCssAndAssetsReturnsCancel() throws Exception {
		AtomicReference<Job> job = new AtomicReference<>();
		int[] calls = new int[1];
		SpecProviderState withComponent = SpecMocks.state(Map.of(), Map.of(),
				List.of(SpecMocks.spec("comp-a", "comppkg", SERVICE_JSON)), List.of());
		FakePackageCheckerEnvironment cancelling = new FakePackageCheckerEnvironment() {
			@Override
			public SpecProviderState specProviderState() {
				// the first call is the spec collection, the second one the css and assets
				// collection
				if (++calls[0] == 2)
					job.get().cancel();
				return withComponent;
			}
		};

		IStatus status = runJob(cancelling, job);

		assertEquals(2, calls[0]);
		assertEquals(IStatus.CANCEL, status.getSeverity());
		assertTrue(cancelling.commands.isEmpty());
		assertTrue(cancelling.consoleClosed);
	}

	@Test
	void aCrashingRunStillClosesTheConsoleAndReleasesTheBuildCounter() throws Exception {
		IllegalStateException crash = new IllegalStateException("boom");
		FakePackageCheckerEnvironment crashing = new FakePackageCheckerEnvironment() {
			@Override
			public SpecProviderState serviceSpecProviderState() {
				throw crash;
			}
		};

		IStatus status = runJob(crashing, null);

		assertEquals(IStatus.ERROR, status.getSeverity());
		assertSame(crash, status.getException());
		assertTrue(crashing.consoleClosed);
		assertFalse(WebPackagesListener.isBuildRunning());
	}

	@Test
	void anApprovalsHookWithoutAStatusLetsTheInstallBlockSucceedInPnpmMode() {
		env.pnpmMode = true;
		env.approvalsResult = null;
		PackageCheckerJob job = new PackageCheckerJob("test", projectFolder, null, null, env);

		assertNull(job.runInstallBlock(new NullProgressMonitor(), env.console(), new LinkedHashSet<>(), false,
				new File(projectFolder, ".tarballs/servoy-public-1.0.0.tgz")));

		assertTrue(env.events.contains("resolve"));
	}

	@Test
	void theAngularLocalesOfTheRootNodeModulesAreCopiedBeforeTheBuildAndOnlyJsFiles() throws IOException {
		File locales = new File(tmp, "node_modules/@angular/common/locales");
		ProjectFiles.write(locales, "nl.js", "export default 'nl';");
		ProjectFiles.write(locales, "readme.txt", "not a locale");

		String command = angularBuildCommand(null);

		assertEquals("export default 'nl';", ProjectFiles.read(projectFolder, "locales/angular/nl.js"));
		assertFalse(new File(projectFolder, "locales/angular/readme.txt").exists());
		assertTrue(env.consoleText().contains("- copying Angular locale files to locales/angular"), env.consoleText());
		assertTrue(command.startsWith("run build"), command);
	}

	@Test
	void withoutAngularLocalesTheBuildWarnsAndStillRuns() {
		String command = angularBuildCommand(null);

		assertTrue(env.consoleText().contains("- WARNING: Angular locale files not found or copy failed, skipping"),
				env.consoleText());
		assertTrue(command.startsWith("run build"), command);
	}

	@Test
	void theLocalesCopyFailsWhenTheTargetFolderCannotBeCreated() throws IOException {
		ProjectFiles.write(tmp, "node_modules/@angular/common/locales/nl.js", "x");
		ProjectFiles.write(projectFolder, "locales", "a file where the locales folder should be");

		assertFalse(WebPackagesListener.copyAngularLocales(projectFolder));
	}

	@Test
	void aConsoleThatCannotBeWrittenToDoesNotStopTheRuntimeCheck() {
		env.pnpmMode = true;
		StringOutputStream broken = new StringOutputStream() {
			@Override
			public void write(CharSequence chars) throws IOException {
				throw new IOException("closed");
			}

			@Override
			public void close() throws IOException {
			}
		};

		IStatus status = new PackageCheckerJob("test", projectFolder, null, null, env).checkRuntimeAvailable(broken);

		assertNotNull(status);
		assertEquals(IStatus.WARNING, status.getSeverity());
		verify(env.log).error(any(String.class));
	}
}
