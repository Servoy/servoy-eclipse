package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileVisitor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.IJobChangeListener;
import org.eclipse.core.runtime.jobs.IJobManager;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.CopySourceFolderAction;
import com.servoy.eclipse.ngclient.ui.CopySourceFolderAction.DeleteTargetFolderJob;
import com.servoy.eclipse.ngclient.ui.IConsole;
import com.servoy.eclipse.ngclient.ui.NodeFolderCreatorJob;
import com.servoy.eclipse.ngclient.ui.StringOutputStream;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.eclipse.ngclient.ui.tests.utils.TestConsole;

class CopySourceFolderActionTest {
	@TempDir
	File temp;

	private MockedStatic<Activator> activator;
	private MockedStatic<WebPackagesListener> listener;
	private MockedStatic<ServoyLog> log;
	private MockedStatic<Display> display;
	private MockedStatic<MessageDialog> messageDialog;
	private MockedStatic<Job> jobs;
	private Activator instance;
	private IJobManager jobManager;
	private ILog ilog;
	private Shell shell;
	private int dialogChoice;
	private final List<List<Object>> dialogCalls = new ArrayList<>();

	@BeforeEach
	void setUp() {
		instance = mock(Activator.class);
		ilog = mock(ILog.class);
		when(instance.getLog()).thenReturn(ilog);
		activator = mockStatic(Activator.class);
		activator.when(Activator::getInstance).thenReturn(instance);
		listener = mockStatic(WebPackagesListener.class);
		log = mockStatic(ServoyLog.class);
		shell = mock(Shell.class);
		Display current = mock(Display.class);
		when(current.getActiveShell()).thenReturn(shell);
		display = mockStatic(Display.class);
		display.when(Display::getCurrent).thenReturn(current);
		messageDialog = mockStatic(MessageDialog.class, inv -> {
			dialogCalls.add(new ArrayList<>(List.of(inv.getMethod().getName())));
			dialogCalls.get(dialogCalls.size() - 1).addAll(java.util.Arrays.asList(inv.getRawArguments()));
			return "open".equals(inv.getMethod().getName()) ? Integer.valueOf(dialogChoice) : null;
		});
		jobManager = mock(IJobManager.class);
		when(jobManager.find(CopySourceFolderAction.JOB_FAMILY)).thenReturn(new Job[0]);
		jobs = mockStatic(Job.class);
		jobs.when(Job::getJobManager).thenReturn(jobManager);
	}

	@AfterEach
	void tearDown() {
		jobs.close();
		messageDialog.close();
		display.close();
		log.close();
		listener.close();
		activator.close();
	}

	private void buildRunning() {
		when(jobManager.find(CopySourceFolderAction.JOB_FAMILY)).thenReturn(new Job[] { mock(Job.class) });
	}

	private static IJobChangeListener[] captured(List<IJobChangeListener> listeners) {
		return listeners.toArray(new IJobChangeListener[0]);
	}

	private MockedConstruction<NodeFolderCreatorJob> copyJobs(List<IJobChangeListener> listeners, List<List<?>> args) {
		return mockConstruction(NodeFolderCreatorJob.class, (job, ctx) -> {
			args.add(new ArrayList<>(ctx.arguments()));
			doAnswer(inv -> listeners.add(inv.getArgument(0))).when(job).addJobChangeListener(any());
		});
	}

	@Test
	void actionHasTextAndToolTip() {
		CopySourceFolderAction action = new CopySourceFolderAction();
		assertEquals("Copy the Titanium NGClient sources", action.getText());
		assertEquals(
				"Copies the ngclient sources to the workspace/.metadata/.plugins/com.servoy.eclipse.ngclient.ui/target/ folder",
				action.getToolTipText());
	}

	@Test
	void actionIsEnabledOnlyWhileNoBuildRuns() {
		CopySourceFolderAction action = new CopySourceFolderAction();
		assertTrue(CopySourceFolderAction.isTitaniumNGBuildRunning() == false && action.isEnabled());

		buildRunning();

		assertTrue(CopySourceFolderAction.isTitaniumNGBuildRunning());
		assertFalse(action.isEnabled());
	}

	@Test
	void explicitlyDisabledActionStaysDisabledEvenWithoutARunningBuild()
	{
		CopySourceFolderAction action = new CopySourceFolderAction();
		action.setEnabled(false);

		assertFalse(action.isEnabled());
	}

	@Test
	void runWhileABuildRunsOnlyInformsTheUser() {
		buildRunning();
		when(instance.getSolutionProjectFolder()).thenReturn(temp);
		List<IJobChangeListener> listeners = new ArrayList<>();
		List<List<?>> args = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> copy = copyJobs(listeners, args)) {
			new CopySourceFolderAction().run();

			assertEquals(List.of("openInformation", shell, "Copy and Build TiNG",
					"Build is already running, wait for that one to finish"), dialogCalls.get(0));
			assertEquals(1, dialogCalls.size());
			assertEquals(0, copy.constructed().size());
		}
	}

	@Test
	void runWithoutSolutionFolderAsksNothing() {
		new CopySourceFolderAction().run();

		assertEquals(0, dialogCalls.size());
	}

	@Test
	void runAsksForTheBuildTypeAndCancelStartsNothing() {
		when(instance.getSolutionProjectFolder()).thenReturn(temp);
		List<IJobChangeListener> listeners = new ArrayList<>();
		List<List<?>> args = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> copy = copyJobs(listeners, args)) {
			for (int cancel : new int[] { -1, 2 }) {
				dialogChoice = cancel;
				new CopySourceFolderAction().run();
			}

			assertEquals(2, dialogCalls.size());
			assertEquals("open", dialogCalls.get(0).get(0));
			assertSame(shell, dialogCalls.get(0).get(2));
			assertEquals("Copy the Titanium NGClient sources", dialogCalls.get(0).get(3));
			assertEquals(0, copy.constructed().size());
		}
	}

	@Test
	void runWithNormalChoiceSchedulesTheSourceCopy() {
		when(instance.getSolutionProjectFolder()).thenReturn(temp);
		dialogChoice = 0;
		List<IJobChangeListener> listeners = new ArrayList<>();
		List<List<?>> args = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> copy = copyJobs(listeners, args)) {
			new CopySourceFolderAction().run();

			assertEquals(1, copy.constructed().size());
			assertEquals(List.of(temp, false, true), args.get(0));
			verify(copy.constructed().get(0)).setUser(true);
			verify(copy.constructed().get(0)).schedule();
		}
	}

	@Test
	void runWithCleanChoiceStartsACleanBuild() {
		when(instance.getSolutionProjectFolder()).thenReturn(temp);
		dialogChoice = CopySourceFolderAction.CLEAN_BUILD;
		List<IJobChangeListener> listeners = new ArrayList<>();
		List<List<?>> args = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> copy = copyJobs(listeners, args);
				MockedConstruction<DeleteTargetFolderJob> delete = mockConstruction(DeleteTargetFolderJob.class)) {
			new CopySourceFolderAction().run();

			verify(delete.constructed().get(0)).schedule();
			verify(copy.constructed().get(0), never()).schedule();
		}
	}

	@Test
	void disabledBuildStartsNothing() {
		activator.when(Activator::isNodeExtractionAndTitaniumBuildDisabled).thenReturn(true);
		when(instance.getSolutionProjectFolder()).thenReturn(temp);
		List<IJobChangeListener> listeners = new ArrayList<>();
		List<List<?>> args = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> copy = copyJobs(listeners, args)) {
			CopySourceFolderAction.startTitaniumNGBuild(CopySourceFolderAction.NORMAL_BUILD);

			assertEquals(0, copy.constructed().size());
		}
	}

	@Test
	void missingSolutionFolderIsLoggedAndStartsNothing() {
		List<IJobChangeListener> listeners = new ArrayList<>();
		List<List<?>> args = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> copy = copyJobs(listeners, args)) {
			CopySourceFolderAction.startTitaniumNGBuild(CopySourceFolderAction.NORMAL_BUILD);

			assertEquals(0, copy.constructed().size());
			log.verify(() -> ServoyLog
					.logError("Cannot start a Titanium NG Build because the solution target folder is null.", null));
		}
	}

	@Test
	void normalBuildChecksThePackagesWhenTheCopyIsDone() {
		when(instance.getSolutionProjectFolder()).thenReturn(temp);
		List<IJobChangeListener> listeners = new ArrayList<>();
		List<List<?>> args = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> copy = copyJobs(listeners, args)) {
			CopySourceFolderAction.startTitaniumNGBuild(CopySourceFolderAction.NORMAL_BUILD);

			verify(copy.constructed().get(0)).schedule();
			captured(listeners)[0].done(mock(IJobChangeEvent.class));
			listener.verify(() -> WebPackagesListener.checkPackages(false));
			listener.verify(() -> WebPackagesListener.setIgnoreAndCheck(false, false), never());
		}
	}

	@Test
	void cleanBuildDeletesFirstThenCopiesThenChecksWithCleanInstall() {
		when(instance.getSolutionProjectFolder()).thenReturn(temp);
		List<IJobChangeListener> copyListeners = new ArrayList<>();
		List<IJobChangeListener> deleteListeners = new ArrayList<>();
		List<List<?>> args = new ArrayList<>();
		try (MockedConstruction<NodeFolderCreatorJob> copy = copyJobs(copyListeners, args);
				MockedConstruction<DeleteTargetFolderJob> delete = mockConstruction(DeleteTargetFolderJob.class,
						(job, ctx) -> doAnswer(inv -> deleteListeners.add(inv.getArgument(0))).when(job)
								.addJobChangeListener(any()))) {
			CopySourceFolderAction.startTitaniumNGBuild(CopySourceFolderAction.CLEAN_BUILD);

			verify(delete.constructed().get(0)).schedule();
			verify(copy.constructed().get(0), never()).schedule();

			deleteListeners.get(0).done(mock(IJobChangeEvent.class));
			verify(copy.constructed().get(0)).schedule();

			copyListeners.get(0).done(mock(IJobChangeEvent.class));
			listener.verify(() -> WebPackagesListener.setIgnoreAndCheck(false, false));
			listener.verify(() -> WebPackagesListener.checkPackages(true));
		}
	}

	@Test
	void deleteJobBelongsToTheCopyFamilyAndDeletesTheTargetFolder() throws IOException {
		File target = new File(temp, "target");
		new File(target, "sub").mkdirs();
		Files.writeString(new File(target, "sub/file.txt").toPath(), "x");
		TestConsole out = new TestConsole();
		IConsole console = mock(IConsole.class);
		when(console.outputStream()).thenReturn(out);
		when(instance.getConsole()).thenReturn(console);
		when(instance.getMainTargetFolder()).thenReturn(target);

		DeleteTargetFolderJob job = new DeleteTargetFolderJob();

		assertTrue(job.belongsTo(CopySourceFolderAction.JOB_FAMILY));
		assertFalse(job.belongsTo("other"));
		assertSame(org.eclipse.core.runtime.Status.OK_STATUS, job.run(null));
		assertFalse(target.exists(), "the main target folder must be deleted");
		assertTrue(out.text().startsWith("Starting to delete the main target folder: " + target));
		assertTrue(out.text().contains("Done deleting the main target folder: "));
		listener.verify(() -> WebPackagesListener.setIgnore(true));
	}

	@Test
	void deletionIsRetriedAndStillEndsWithTheConsoleClosed() throws IOException {
		File target = new File(temp, "target");
		target.mkdirs();
		TestConsole out = new TestConsole();
		IConsole console = mock(IConsole.class);
		when(console.outputStream()).thenReturn(out);
		when(instance.getConsole()).thenReturn(console);
		when(instance.getMainTargetFolder()).thenReturn(target);
		try (MockedStatic<Files> files = mockStatic(Files.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
			files.when(() -> Files.walkFileTree(any(Path.class), any(FileVisitor.class)))
					.thenThrow(new IOException("locked"));

			IStatus status = CopySourceFolderAction.deleteMainTargetFolder();

			assertSame(org.eclipse.core.runtime.Status.OK_STATUS, status);
			files.verify(() -> Files.walkFileTree(any(Path.class), any(FileVisitor.class)), times(4));
		}
		assertTrue(out.text().contains("Done deleting the main target folder: "));
	}

	@Test
	void errorMessageIsWrittenToTheConsoleWhenOnlyTheFirstWriteFails() throws IOException
	{
		File target = new File(temp, "target");
		StringOutputStream flaky = mock(StringOutputStream.class);
		IOException failure = new IOException("first write failed");
		doAnswer(inv -> {
			throw failure;
		}).doNothing().when(flaky).write(any(CharSequence.class));
		IConsole console = mock(IConsole.class);
		when(console.outputStream()).thenReturn(flaky);
		when(instance.getConsole()).thenReturn(console);
		when(instance.getMainTargetFolder()).thenReturn(target);

		CopySourceFolderAction.deleteMainTargetFolder();

		verify(ilog).error("Error deleting the main target folder " + target.toPath() + ": ", failure);
		verify(flaky).write("\r\nError deleting the main target folder " + target.toPath() + ": first write failed\r\n");
		verify(flaky).close();
	}

	@Test
	void consoleWriteFailureIsLoggedAndTheConsoleStillClosed() throws IOException {
		File target = new File(temp, "target");
		StringOutputStream failing = mock(StringOutputStream.class);
		IOException failure = new IOException("console gone");
		doAnswer(inv -> {
			throw failure;
		}).when(failing).write(any(CharSequence.class));
		doAnswer(inv -> {
			throw new IOException("close failed");
		}).when(failing).close();
		IConsole console = mock(IConsole.class);
		when(console.outputStream()).thenReturn(failing);
		when(instance.getConsole()).thenReturn(console);
		when(instance.getMainTargetFolder()).thenReturn(target);

		IStatus status = CopySourceFolderAction.deleteMainTargetFolder();

		assertSame(org.eclipse.core.runtime.Status.OK_STATUS, status);
		verify(ilog).error("Error deleting the main target folder " + target.toPath() + ": ", failure);
		verify(failing).close();
		verify(failing, times(2)).write(any(CharSequence.class));
		verify(failing).write("\r\nError deleting the main target folder " + target.toPath() + ": console gone\r\n");
	}
}
