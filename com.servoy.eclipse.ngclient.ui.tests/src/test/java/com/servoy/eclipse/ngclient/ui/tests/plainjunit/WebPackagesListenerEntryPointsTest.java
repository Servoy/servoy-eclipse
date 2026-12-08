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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.IJobChangeListener;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.ngpackages.ILoadedNGPackagesListener.CHANGE_REASON;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.ConsoleFactory;
import com.servoy.eclipse.ngclient.ui.CopySourceFolderAction;
import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener.PackageCheckerJob;
import com.servoy.eclipse.ngclient.ui.tests.utils.FakePackageCheckerEnvironment;
import com.servoy.eclipse.ngclient.ui.tests.utils.GeneratedProject;
import com.servoy.eclipse.ngclient.ui.tests.utils.SpecMocks;

/**
 * SVY-21834 - the listener callbacks and static entry points of
 * WebPackagesListener that schedule the node folder creation and the package
 * check, with the Developer singletons (Activator, ServoyModelFinder,
 * ModelUtils) replaced by static mocks and the jobs by construction mocks.
 */
class WebPackagesListenerEntryPointsTest {
	private static final String JOB_NAME = "Checking/Installing Titanium NG Components and Services";

	@TempDir
	File tmp;

	private File solutionFolder;
	private Activator activator;
	private ServoyProject activeProject;
	private IProject eclipseProject;
	private IServoyModel model;
	private MockedStatic<Activator> activatorStatic;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<ModelUtils> modelUtils;

	@BeforeEach
	void mockSingletons() {
		solutionFolder = new File(tmp, "sol");
		activator = mock(Activator.class);
		when(activator.getMainTargetFolder()).thenReturn(tmp);
		when(activator.getSolutionProjectFolder()).thenReturn(solutionFolder);
		activatorStatic = mockStatic(Activator.class);
		activatorStatic.when(Activator::getInstance).thenReturn(activator);
		eclipseProject = mock(IProject.class);
		when(eclipseProject.getName()).thenReturn("sol");
		activeProject = mock(ServoyProject.class);
		when(activeProject.getProject()).thenReturn(eclipseProject);
		model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(activeProject);
		finderStatic = mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		modelUtils = mockStatic(ModelUtils.class);
		modelUtils.when(ModelUtils::isTestRunning).thenReturn(Boolean.TRUE);
	}

	/**
	 * the ignore flag, the scheduled counter and the clean install flag of the
	 * listener are static: run a real job and the install block to get them back to
	 * their initial state for the next test
	 */
	@AfterEach
	void restoreStaticState() throws Exception {
		WebPackagesListener.setIgnoreAndCheck(false, false);
		modelUtils.close();
		finderStatic.close();
		activatorStatic.close();
		FakePackageCheckerEnvironment env = new FakePackageCheckerEnvironment();
		File folder = new File(tmp, "reset");
		GeneratedProject.create(folder, true, "{\"dependencies\":{}}");
		PackageCheckerJob job = new PackageCheckerJob("reset", folder, null, null, env);
		job.schedule();
		job.join();
		job.runInstallBlock(new NullProgressMonitor(), env.console(), new LinkedHashSet<>(), false, null);
	}

	private static IJobChangeEvent finished(IStatus result) {
		IJobChangeEvent event = mock(IJobChangeEvent.class);
		when(event.getResult()).thenReturn(result);
		return event;
	}

	private static IJobChangeListener listenerOf(Job job) {
		ArgumentCaptor<IJobChangeListener> captor = ArgumentCaptor.forClass(IJobChangeListener.class);
		verify(job).addJobChangeListener(captor.capture());
		return captor.getValue();
	}

	private static boolean invoked(Object mock, String method, Object... arguments) {
		return mockingDetails(mock).getInvocations().stream().anyMatch(i -> i.getMethod().getName().equals(method)
				&& Arrays.asList(i.getArguments()).equals(Arrays.asList(arguments)));
	}

	@Test
	void theConstructorCreatesTheNodeFolderOnlyWhenTheServicesAreLoadedAndASolutionIsActive() {
		List<List<Object>> arguments = new ArrayList<>();
		try (MockedStatic<WebServiceSpecProvider> specs = mockStatic(WebServiceSpecProvider.class);
				MockedConstruction<NodeFolderCreatorJob> jobs = mockConstruction(NodeFolderCreatorJob.class,
						(mock, ctx) -> arguments.add(new ArrayList<Object>(ctx.arguments())))) {
			specs.when(WebServiceSpecProvider::isLoaded).thenReturn(Boolean.FALSE);
			new WebPackagesListener();
			assertTrue(jobs.constructed().isEmpty(), "the services are not loaded yet");

			specs.when(WebServiceSpecProvider::isLoaded).thenReturn(Boolean.TRUE);
			when(model.getActiveProject()).thenReturn(null);
			new WebPackagesListener();
			assertTrue(jobs.constructed().isEmpty(), "no active solution");

			when(model.getActiveProject()).thenReturn(activeProject);
			new WebPackagesListener();

			assertEquals(1, jobs.constructed().size());
			assertEquals(List.of(List.of(new File(tmp, "sol"), Boolean.TRUE, Boolean.FALSE)), arguments);
			verify(jobs.constructed().get(0)).setUser(false);
			verify(jobs.constructed().get(0)).schedule();
			assertTrue(invoked(activator, "setActiveSolution", (Object) null),
					"the active solution is reset until the node folder exists");
		}
	}

	@Test
	void anActiveSolutionChangeCreatesTheNodeFolderUnlessTheBuildIsDisabled() {
		try (MockedConstruction<NodeFolderCreatorJob> jobs = mockConstruction(NodeFolderCreatorJob.class)) {
			activatorStatic.when(Activator::isNodeExtractionAndTitaniumBuildDisabled).thenReturn(Boolean.TRUE);
			new WebPackagesListener().ngPackagesChanged(CHANGE_REASON.ACTIVE_PROJECT_CHANGED, false);
			assertTrue(jobs.constructed().isEmpty(), "disabled for automated test runs");

			activatorStatic.when(Activator::isNodeExtractionAndTitaniumBuildDisabled).thenReturn(Boolean.FALSE);
			new WebPackagesListener().ngPackagesChanged(CHANGE_REASON.ACTIVE_PROJECT_CHANGED, false);
			assertEquals(1, jobs.constructed().size());
		}
	}

	@Test
	void aFinishedNodeFolderJobForTheStillActiveSolutionActivatesItAndChecksThePackages() {
		try (MockedConstruction<NodeFolderCreatorJob> nodeJobs = mockConstruction(NodeFolderCreatorJob.class);
				MockedConstruction<PackageCheckerJob> checkJobs = mockConstruction(PackageCheckerJob.class)) {
			new WebPackagesListener().ngPackagesChanged(CHANGE_REASON.ACTIVE_PROJECT_CHANGED, false);

			listenerOf(nodeJobs.constructed().get(0)).done(finished(Status.OK_STATUS));

			assertTrue(invoked(activator, "setActiveSolution", "sol"));
			assertEquals(1, checkJobs.constructed().size(), "the package check is scheduled");
		}
	}

	@Test
	void aFinishedNodeFolderJobOfASolutionThatIsNoLongerActiveIsIgnored() {
		try (MockedConstruction<NodeFolderCreatorJob> nodeJobs = mockConstruction(NodeFolderCreatorJob.class);
				MockedConstruction<PackageCheckerJob> checkJobs = mockConstruction(PackageCheckerJob.class)) {
			new WebPackagesListener().ngPackagesChanged(CHANGE_REASON.ACTIVE_PROJECT_CHANGED, false);
			when(eclipseProject.getName()).thenReturn("other");

			listenerOf(nodeJobs.constructed().get(0)).done(finished(new Status(IStatus.ERROR, "test", "failed")));

			assertFalse(invoked(activator, "setActiveSolution", "sol"));
			assertTrue(checkJobs.constructed().isEmpty());
			modelUtils.verify(ModelUtils::isTestRunning, never());
		}
	}

	private record Outcome(List<String> calls, List<Object[]> dialogs) {
	}

	/**
	 * a failed node folder job: what the build failure handling shows and starts
	 */
	private Outcome failedBuild(boolean testRunning, int choice, boolean titaniumBuildRunning) {
		modelUtils.when(ModelUtils::isTestRunning).thenReturn(Boolean.valueOf(testRunning));
		List<String> calls = new ArrayList<>();
		List<Object[]> dialogs = new ArrayList<>();
		Display display = mock(Display.class);
		doAnswer(inv -> {
			((Runnable) inv.getArgument(0)).run();
			return null;
		}).when(display).asyncExec(any(Runnable.class));
		doAnswer(inv -> {
			((Runnable) inv.getArgument(1)).run();
			return null;
		}).when(display).timerExec(anyInt(), any(Runnable.class));
		try (MockedConstruction<NodeFolderCreatorJob> jobs = mockConstruction(NodeFolderCreatorJob.class);
				MockedStatic<Display> displayStatic = mockStatic(Display.class);
				MockedStatic<CopySourceFolderAction> copy = mockStatic(CopySourceFolderAction.class, inv -> {
					calls.add(inv.getMethod().getName());
					return "isTitaniumNGBuildRunning".equals(inv.getMethod().getName())
							? Boolean.valueOf(titaniumBuildRunning)
							: null;
				});
				MockedStatic<ConsoleFactory> console = mockStatic(ConsoleFactory.class, inv -> {
					calls.add("openTiNGBuildConsole");
					return null;
				});
				MockedStatic<MessageDialog> dialog = mockStatic(MessageDialog.class, inv -> {
					dialogs.add(inv.getArguments());
					return Integer.valueOf(choice);
				})) {
			displayStatic.when(Display::getDefault).thenReturn(display);
			new WebPackagesListener().ngPackagesChanged(CHANGE_REASON.ACTIVE_PROJECT_CHANGED, false);

			listenerOf(jobs.constructed().get(0)).done(finished(new Status(IStatus.ERROR, "test", "npm failed")));
		}
		return new Outcome(calls, dialogs);
	}

	@Test
	void aFailedBuildShowsNoDialogWhileTestsAreRunning() {
		Outcome outcome = failedBuild(true, 0, false);

		assertTrue(outcome.calls().isEmpty(), outcome.calls().toString());
		assertTrue(outcome.dialogs().isEmpty());
	}

	@Test
	void aFailedBuildOffersTheBuildConsoleAndOpensItOnTheFirstChoice() {
		Outcome outcome = failedBuild(false, 0, false);

		assertEquals(List.of("isTitaniumNGBuildRunning", "openTiNGBuildConsole"), outcome.calls());
		assertEquals(1, outcome.dialogs().size());
		Object[] dialog = outcome.dialogs().get(0);
		assertEquals("Titanium NG Client build failed", dialog[2]);
		assertEquals("Show 'Titanium NG Build Console'", dialog[5]);
		assertEquals("Retry; start a full/clean build", dialog[6]);
	}

	@Test
	void aClosedDialogOpensTheBuildConsoleToo() {
		assertEquals(List.of("isTitaniumNGBuildRunning", "openTiNGBuildConsole"),
				failedBuild(false, -1, false).calls());
	}

	@Test
	void theSecondChoiceStartsACleanBuild() {
		assertEquals(List.of("isTitaniumNGBuildRunning", "startTitaniumNGBuild"), failedBuild(false, 1, false).calls());
	}

	@Test
	void aFailedBuildIsIgnoredWhenANewBuildIsAlreadyRunning() {
		Outcome outcome = failedBuild(false, 1, true);

		assertEquals(List.of("isTitaniumNGBuildRunning"), outcome.calls());
		assertTrue(outcome.dialogs().isEmpty());
	}

	@Test
	void aPackageChangeSchedulesOnePackageCheckOfTheSolutionFolderAfterAShortDelay() {
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class,
				(mock, ctx) -> assertEquals(Arrays.asList(JOB_NAME, solutionFolder, null),
						new ArrayList<Object>(ctx.arguments())))) {
			new WebPackagesListener().ngPackagesChanged(CHANGE_REASON.RELOAD, false);
			new WebPackagesListener().ngPackagesChanged(CHANGE_REASON.MODULES_UPDATED, true);

			assertEquals(1, jobs.constructed().size(), "a second request while one is scheduled is dropped");
			PackageCheckerJob job = jobs.constructed().get(0);
			verify(job).setUser(false);
			verify(job).schedule(5000L);
		}
	}

	@Test
	void aSuccessfulPackageCheckDoesNotReportAFailureButAFailedOneDoes() {
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class)) {
			WebPackagesListener.checkPackages(false);
			IJobChangeListener listener = listenerOf(jobs.constructed().get(0));

			listener.done(finished(Status.OK_STATUS));
			modelUtils.verify(ModelUtils::isTestRunning, never());

			listener.done(finished(new Status(IStatus.WARNING, "test", "failed")));
			modelUtils.verify(ModelUtils::isTestRunning);
		}
	}

	@Test
	void aCleanInstallRequestMakesTheNextBuildRun() throws IOException {
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class)) {
			WebPackagesListener.checkPackages(true);
			assertEquals(1, jobs.constructed().size());
		}
		File folder = new File(tmp, "clean");
		GeneratedProject.create(folder, true, "{}");

		assertTrue(
				new PackageCheckerJob("test", folder, null, null, new FakePackageCheckerEnvironment())
						.needsInstallOrBuild(new LinkedHashSet<>(), false),
				"the build output exists, only the clean install flag asks");
	}

	@Test
	void noPackageCheckIsScheduledWithoutAnActiveSolutionOrSolutionFolder() {
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class)) {
			when(model.getActiveProject()).thenReturn(null);
			WebPackagesListener.checkPackages(false);
			when(model.getActiveProject()).thenReturn(activeProject);
			when(activator.getSolutionProjectFolder()).thenReturn(null);
			WebPackagesListener.checkPackages(false);

			assertTrue(jobs.constructed().isEmpty());
		}
	}

	@Test
	void whileIgnoredNoPackageCheckIsScheduledAndEndingTheIgnoreChecksOnce() {
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class)) {
			WebPackagesListener.setIgnore(true);
			WebPackagesListener.checkPackages(false);
			assertTrue(jobs.constructed().isEmpty());

			WebPackagesListener.setIgnore(false);
			assertEquals(1, jobs.constructed().size());
		}
	}

	@Test
	void setIgnoreAndCheckOnlyChecksWhenTheIgnoreEndsAndACheckWasAsked() {
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class)) {
			WebPackagesListener.setIgnoreAndCheck(true, true);
			WebPackagesListener.setIgnoreAndCheck(false, false);
			assertTrue(jobs.constructed().isEmpty());

			WebPackagesListener.setIgnoreAndCheck(false, true);
			assertEquals(1, jobs.constructed().size());
		}
	}

	@Test
	void anActiveSolutionChangeWithoutAnActiveSolutionOnlyChecksThePackages() {
		when(model.getActiveProject()).thenReturn(null);
		try (MockedConstruction<NodeFolderCreatorJob> nodeJobs = mockConstruction(NodeFolderCreatorJob.class);
				MockedConstruction<PackageCheckerJob> checkJobs = mockConstruction(PackageCheckerJob.class)) {
			new WebPackagesListener().ngPackagesChanged(CHANGE_REASON.ACTIVE_PROJECT_CHANGED, false);

			assertTrue(nodeJobs.constructed().isEmpty());
			assertTrue(checkJobs.constructed().isEmpty(), "no active solution: nothing to check");
		}
	}

	@Test
	@Timeout(60)
	void aCleanInstallRequestIsDroppedWhileAnotherBuildJobIsWaitingAndACheckIsAlreadyScheduled() throws Exception {
		File folder = new File(tmp, "waiting");
		GeneratedProject.create(folder, true, "{\"dependencies\":{}}");
		PackageCheckerJob waiting = new PackageCheckerJob("waiting", folder, null, null,
				new FakePackageCheckerEnvironment());
		waiting.schedule(60000);
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class)) {
			WebPackagesListener.checkPackages(false);
			WebPackagesListener.checkPackages(true);

			assertEquals(1, jobs.constructed().size());
			assertFalse(waiting.needsInstallOrBuild(new LinkedHashSet<>(), false),
					"the clean install flag was not set");
		} finally {
			waiting.cancel();
			waiting.join();
		}
	}

	@Test
	void aPackageWithoutAngularModuleOrComponentsAddsNothingToTheGeneratedModule() {
		PackageSpecification<WebObjectSpecification> plain = SpecMocks.pkg("plain", "@test/plain", null, null, "e",
				null, Map.of());
		PackageSpecification<WebObjectSpecification> withModule = SpecMocks.pkg("m", "@test/m", "MModule", null, "e",
				null, Map.of());

		String content = WebPackagesListener
				.generateAllComponentsModuleContent(List.<PackageSpecification<?>>of(plain, withModule));

		assertFalse(content.contains("@test/plain"), content);
		assertTrue(content.contains("import { MModule } from '@test/m';"), content);
	}

	/** parks the job, after it counted itself as running, until released */
	private static final class ParkingEnvironment extends FakePackageCheckerEnvironment {
		private final CountDownLatch arrived = new CountDownLatch(1);
		private final CountDownLatch release = new CountDownLatch(1);

		@Override
		public SpecProviderState serviceSpecProviderState() {
			arrived.countDown();
			try {
				assertTrue(release.await(30, TimeUnit.SECONDS), "not released");
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			return super.serviceSpecProviderState();
		}
	}

	@Test
	@Timeout(60)
	void aPackageCheckRequestedWhileTheCheckIsRunningRunsItAgainAfterwards() throws Exception {
		ParkingEnvironment env = new ParkingEnvironment();
		File folder = new File(tmp, "running");
		GeneratedProject.create(folder, true, "{\"dependencies\":{}}");
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class)) {
			WebPackagesListener.checkPackages(false); // counts one scheduled check; its job never runs
			assertEquals(1, jobs.constructed().size());
		}
		PackageCheckerJob running = new PackageCheckerJob("running", folder, null, null, env);
		running.schedule();
		assertTrue(env.arrived.await(30, TimeUnit.SECONDS));
		try (MockedConstruction<PackageCheckerJob> jobs = mockConstruction(PackageCheckerJob.class)) {
			WebPackagesListener.checkPackages(false);

			assertTrue(jobs.constructed().isEmpty(), "no second job: the running one is asked to run again");
		}

		env.release.countDown();
		running.join();

		assertEquals(List.of(Boolean.FALSE), env.checkPackagesRequests);
	}
}
