package com.servoy.eclipse.ngclient.ui;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.jobs.Job;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.MockedStatic;

import com.servoy.eclipse.ngclient.ui.utils.NGClientConstants;
import com.servoy.eclipse.ngclient.ui.tests.utils.AbstractRunCommandTest;
import com.servoy.eclipse.ngclient.ui.tests.utils.ProcessStarter;
import com.servoy.eclipse.ngclient.ui.tests.utils.ScriptedCommand;
import com.servoy.eclipse.ngclient.ui.tests.utils.ScriptedProcess;

/**
 * Scenarios of the run commands that are the same for RunNPMCommand and
 * RunPNPMCommand: cancelling, interruption, job scheduling and the NG build
 * flag. The process is a scripted mock, so nothing depends on timing.
 */
public abstract class AbstractRunCommandScenarios extends AbstractRunCommandTest {
	protected static final List<String> RUN_ARGS = List.of("run", "build");

	/**
	 * @param family the family of the job, or {@code null} for the constructor
	 *               without family
	 */
	protected abstract ScriptedCommand create(String family, List<String> args, ProcessStarter starter);

	/** Whether the current NG build flag of the command class is set. */
	protected abstract boolean ngBuildRunning();

	private ScriptedCommand create(ProcessStarter starter) {
		ScriptedCommand command = create(null, RUN_ARGS, starter);
		command.setOutputStream(console);
		return command;
	}

	private static Process blockingProcess(CountDownLatch outputReleased) {
		Process process = mock(Process.class);
		when(process.getInputStream()).thenReturn(ScriptedProcess.blockingUntil(outputReleased));
		doAnswer(invocation -> {
			outputReleased.countDown();
			return null;
		}).when(process).destroy();
		return process;
	}

	@Test
	@Timeout(60)
	void cancellingTheMonitorWhileTheProcessRunsDestroysItAndMarksTheJobCancelled() throws Exception {
		Process process = blockingProcess(new CountDownLatch(1));
		// the first question (before the start) is answered with false, afterwards the
		// user cancelled
		when(monitor.isCanceled()).thenReturn(false, true);
		ScriptedCommand command = create(builder -> process);

		command.runCommand(monitor);

		assertAll(() -> assertEquals(RunNPMCommand.EXIT_CODE_CANCELLED, command.getExitCode()),
				() -> verify(process).destroy(),
				() -> assertTrue(console.text().contains("Cancel requested by user"), console.text()),
				() -> assertNull(command.getProcess(), "the process is released by the cancel"),
				() -> assertTrue(console.isClosed()));
	}

	@Test
	void cancelAfterTheOutputEndedDestroysTheProcessOnce() throws Exception {
		Process process = ScriptedProcess.finished(0, "done\n");
		ScriptedCommand command = create(builder -> process);
		command.runCommand(monitor);
		assertEquals(0, command.getExitCode());

		command.cancelNow();
		command.cancelNow();

		assertAll(() -> verify(process, times(1)).destroy(), () -> verify(process, never()).destroyForcibly(),
				() -> assertEquals(RunNPMCommand.EXIT_CODE_CANCELLED, command.getExitCode()),
				() -> assertNull(command.getProcess()));
	}

	@Test
	void cancelWaitsAsLongAsTheProcessIsAliveAndDoesNotKillItForciblyWhenItStops() throws Exception {
		Process process = ScriptedProcess.finished(0, "done\n");
		when(process.isAlive()).thenReturn(true, true, false);
		ScriptedCommand command = create(builder -> process);
		command.runCommand(monitor);

		command.cancelNow();

		assertAll(() -> assertTrue(console.text().contains("Waiting 10 sec for"), console.text()),
				() -> verify(process, never()).destroyForcibly(), () -> assertNull(command.getProcess()));
	}

	@Test
	void interruptedWhileWaitingForAProcessThatStaysAliveKillsItForcibly() throws Exception {
		Process process = ScriptedProcess.finished(0, "done\n");
		when(process.isAlive()).thenReturn(true);
		ScriptedCommand command = create(builder -> process);
		command.runCommand(monitor);

		Thread.currentThread().interrupt();
		command.cancelNow();

		assertAll(() -> verify(process).destroy(), () -> verify(process).destroyForcibly(),
				() -> assertTrue(console.text().contains("did not stop nicely in 10 seconds"), console.text()),
				() -> assertNull(command.getProcess()));
	}

	@Test
	void cancelWithoutARunningProcessDoesNothing() {
		ScriptedCommand command = create(builder -> {
			throw new IllegalStateException("no process may be started");
		});

		command.cancelNow();

		assertAll(() -> assertEquals("", console.text()), () -> assertEquals(-1, command.getExitCode()));
	}

	@Test
	void interruptedAfterTheUserCancelledIsReportedAsCancelled() throws Exception {
		Thread testThread = Thread.currentThread();
		AtomicBoolean interrupted = new AtomicBoolean();
		// only the thread running the command sees the cancel, the watcher thread of
		// the command does not
		when(monitor.isCanceled()).thenAnswer(invocation -> Thread.currentThread() == testThread && interrupted.get());
		Process process = ScriptedProcess.finished(0, "");
		when(process.waitFor()).thenAnswer(invocation -> {
			interrupted.set(true);
			throw new InterruptedException("scripted");
		});
		ScriptedCommand command = create(builder -> process);

		command.runCommand(monitor);

		assertAll(() -> assertEquals(RunNPMCommand.EXIT_CODE_CANCELLED, command.getExitCode()),
				() -> assertTrue(console.text().contains("operation was cancelled by the user"), console.text()),
				() -> assertTrue(console.isClosed()));
	}

	@Test
	void interruptedWithoutACancelIsRethrown() throws Exception {
		Process process = ScriptedProcess.finished(0, "");
		when(process.waitFor()).thenThrow(new InterruptedException("scripted"));
		ScriptedCommand command = create(builder -> process);

		assertThrows(InterruptedException.class, () -> command.runCommand(monitor));

		assertTrue(console.isClosed(), "the console is closed even if the run fails");
	}

	@Test
	void aProcessThatCannotBeStartedFailsTheRunButClosesTheConsole() {
		ScriptedCommand command = create(builder -> {
			throw new IOException("scripted start failure");
		});

		assertThrows(IOException.class, () -> command.runCommand(monitor));

		assertAll(() -> assertTrue(console.isClosed()), () -> assertNull(command.getProcess()));
	}

	@Test
	void theNgBuildFlagStaysSetUntilTheBuildSummaryLineIsPrinted() throws Exception {
		ScriptedCommand running = create(null, NGClientConstants.NG_BUILD_COMMAND,
				builder -> ScriptedProcess.finished(0, "compiling\n"));
		running.setOutputStream(console);
		running.runCommand(monitor);
		boolean afterRunWithoutSummary = ngBuildRunning();

		ScriptedCommand finishing = create(null, NGClientConstants.NG_BUILD_COMMAND,
				builder -> ScriptedProcess.finished(0, "compiling\nDate: today - Hash: abc - Time: 5ms\n"));
		finishing.setOutputStream(console);
		finishing.runCommand(monitor);

		assertAll(() -> assertTrue(afterRunWithoutSummary, "no summary line yet: the build is still running"),
				() -> assertFalse(ngBuildRunning(), "the summary line ends the NG build"));
	}

	@Test
	void aSuccessfulJobRunSchedulesTheNextJob() throws Exception {
		Job next = mock(Job.class);
		ScriptedCommand command = create(builder -> ScriptedProcess.finished(0, "done\n"));
		command.setNextJob(next);

		IStatus status = command.runInWorkspace(monitor);

		assertAll(() -> assertEquals(IStatus.OK, status.getSeverity()), () -> verify(next).schedule());
	}

	@Test
	void aSuccessfulJobRunWithoutNextJobIsOk() throws Exception {
		ScriptedCommand command = create(builder -> ScriptedProcess.finished(0, "done\n"));

		assertEquals(IStatus.OK, command.runInWorkspace(monitor).getSeverity());
	}

	@Test
	void aFailingJobRunIsCancelledAndDoesNotScheduleTheNextJob() throws Exception {
		Job next = mock(Job.class);
		ScriptedCommand command = create(builder -> {
			throw new IOException("scripted start failure");
		});
		command.setNextJob(next);

		IStatus status = command.runInWorkspace(monitor);

		assertAll(() -> assertEquals(IStatus.CANCEL, status.getSeverity()), () -> verify(next, never()).schedule());
	}

	@Test
	void theJobBelongsOnlyToItsFamily() {
		ScriptedCommand command = create("ng-family", RUN_ARGS, builder -> null);
		ScriptedCommand withoutFamily = create(null, RUN_ARGS, builder -> null);

		assertAll(() -> assertTrue(command.belongsTo("ng-family")), () -> assertFalse(command.belongsTo("other")),
				() -> assertTrue(withoutFamily.belongsTo("")), () -> assertFalse(withoutFamily.belongsTo("ng-family")));
	}

	@Test
	void withoutACustomOutputStreamTheConsoleOfTheActivatorIsUsed() throws Exception {
		Activator activator = mock(Activator.class);
		IConsole activatorConsole = mock(IConsole.class);
		when(activator.getConsole()).thenReturn(activatorConsole);
		when(activatorConsole.outputStream()).thenReturn(console);
		try (MockedStatic<Activator> activatorStatic = mockStatic(Activator.class)) {
			activatorStatic.when(Activator::getInstance).thenReturn(activator);
			Process process = ScriptedProcess.finished(0, "done\n");
			ScriptedCommand command = create(null, RUN_ARGS, builder -> process);

			command.runCommand(monitor);
			command.cancelNow();

			assertAll(() -> assertTrue(console.text().contains("Running"), console.text()),
					() -> assertTrue(console.text().contains("Cancel requested by user"), console.text()),
					() -> assertNull(command.getProcess()), () -> verify(process).destroy(),
					() -> verify(activatorConsole, times(2)).outputStream());
		}
	}
}
