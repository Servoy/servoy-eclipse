package com.servoy.eclipse.ngclient.ui.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ngclient.ui.RunPNPMCommand;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.AbstractRunCommandTest;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.FakeRuntime;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.ProcessStarter;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.ScriptedPnpmCommand;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.ScriptedProcess;
import com.servoy.eclipse.ngclient.ui.tests.plainjunit.utils.StartedProcess;

/**
 * The environment and the store-dir / import-method flags
 * {@link RunPNPMCommand} gives to the pnpm processes it starts (SVY-21456),
 * with the pnpm processes scripted so the volume layout of the machine does not
 * matter: the default store is the temp folder (same volume as the project).
 */
class RunPNPMCommandEnvironmentTest extends AbstractRunCommandTest {
	private static final String HARDLINK = "--config.package-import-method=hardlink";

	private final List<StartedProcess> started = new ArrayList<>();
	private String oldUserHome;

	@BeforeEach
	void pointTheDefaultStoreToTheTempFolder() {
		oldUserHome = System.getProperty("user.home");
		System.setProperty("user.home", root.toString());
	}

	@AfterEach
	void restoreUserHome() {
		System.setProperty("user.home", oldUserHome);
	}

	private static boolean isStoreQuery(ProcessBuilder builder) {
		List<String> command = builder.command();
		return command.size() == 3 && command.get(1).equals("store") && command.get(2).equals("path");
	}

	/**
	 * A folder that is on another volume than the temp folder (a drive that does
	 * not exist on windows).
	 */
	private static File otherVolumeStore() {
		if (FakeRuntime.isWindows()) {
			for (char drive = 'Z'; drive >= 'D'; drive--) {
				File driveRoot = new File(drive + ":\\");
				if (!driveRoot.exists())
					return new File(driveRoot, "store");
			}
			throw new IllegalStateException("no free drive letter");
		}
		return new File("/dev/pnpm-store");
	}

	/**
	 * Answers 'pnpm store path' with the given output / exit code and every other
	 * command with exit code 0.
	 */
	private ProcessStarter storeQueryAnswers(int queryExit, String queryOutput) {
		return recording(started, builder -> isStoreQuery(builder) ? ScriptedProcess.finished(queryExit, queryOutput)
				: ScriptedProcess.finished(0, "ok\n"));
	}

	private ScriptedPnpmCommand pnpmCommand(List<String> args, ProcessStarter starter) {
		ScriptedPnpmCommand command = new ScriptedPnpmCommand(pnpm, node, project.toFile(), args, starter);
		command.setOutputStream(console);
		return command;
	}

	private StartedProcess realRun() {
		return started.get(started.size() - 1);
	}

	@Test
	void runCommandStartsOnlyTheRunAndNeverQueriesTheStore() throws Exception {
		pnpmCommand(List.of("run", "build"), storeQueryAnswers(0, "x\n")).runCommand(monitor);

		assertAll(() -> assertEquals(1, started.size()), () -> assertEquals("run", realRun().command().get(1)),
				() -> assertEquals(project.toFile(), realRun().directory()));
	}

	@Test
	void installWithTheStoreOnTheSameVolumeGetsOnlyTheHardlinkFlag() throws Exception {
		Path store = Files.createDirectory(root.resolve("store"));
		ScriptedPnpmCommand command = pnpmCommand(List.of("install"), storeQueryAnswers(0, store + "\n"));

		command.runCommand(monitor);

		List<String> run = realRun().command();
		assertAll(() -> assertTrue(started.size() > 1, "the store was queried before the run"),
				() -> assertTrue(
						started.subList(0, started.size() - 1).stream().allMatch(s -> s.command().contains("store"))),
				() -> assertEquals(0, command.getExitCode()),
				() -> assertEquals(List.of("install", HARDLINK), run.subList(1, run.size())));
	}

	@Test
	void installWithTheStoreOnAnotherVolumeGetsAPerVolumeStoreAndTheHardlinkFlag() throws Exception {
		ScriptedPnpmCommand command = pnpmCommand(List.of("install"),
				storeQueryAnswers(0, otherVolumeStore().getPath() + "\n"));

		command.runCommand(monitor);

		File expectedStore = new File(project.toAbsolutePath().getRoot().toFile(), ".pnpm-store");
		List<String> run = realRun().command();
		assertAll(() -> assertEquals(0, command.getExitCode()),
				() -> assertEquals(
						List.of("install", "--config.store-dir=" + expectedStore.getAbsolutePath(), HARDLINK),
						run.subList(1, run.size())));
	}

	@Test
	void theLastNonBlankLineOfTheStoreQueryIsTheStore() throws Exception {
		Path store = Files.createDirectory(root.resolve("store"));
		String output = otherVolumeStore().getPath() + "\n  " + store + "  \n\n";

		pnpmCommand(List.of("install"), storeQueryAnswers(0, output)).runCommand(monitor);

		List<String> run = realRun().command();
		assertEquals(List.of("install", HARDLINK), run.subList(1, run.size()));
	}

	@Test
	void theStoreQueryRunsInTheNearestExistingFolderOfAProjectThatDoesNotExistYet() throws Exception {
		File notYetCreated = new File(project.toFile(), "not/yet/created");
		ScriptedPnpmCommand command = new ScriptedPnpmCommand(pnpm, node, notYetCreated, List.of("install"),
				storeQueryAnswers(0, root + "\n"));
		command.setOutputStream(console);

		command.runCommand(monitor);

		assertAll(() -> assertEquals(project.toFile(), started.get(0).directory()),
				() -> assertEquals(notYetCreated, realRun().directory()));
	}

	@Test
	void aFailingStoreQueryFallsBackToTheDefaultStoreUnderTheUserHome() throws Exception {
		// the failing query prints another volume: it must be ignored, the default
		// store (user.home) is on this volume
		ScriptedPnpmCommand command = pnpmCommand(List.of("install"),
				storeQueryAnswers(1, otherVolumeStore().getPath() + "\n"));

		command.runCommand(monitor);

		List<String> run = realRun().command();
		assertEquals(List.of("install", HARDLINK), run.subList(1, run.size()));
	}

	@Test
	void anEmptyStoreQueryFallsBackToTheDefaultStore() throws Exception {
		pnpmCommand(List.of("install"), storeQueryAnswers(0, "\n\n")).runCommand(monitor);

		List<String> run = realRun().command();
		assertEquals(List.of("install", HARDLINK), run.subList(1, run.size()));
	}

	@Test
	void aStoreQueryThatTimesOutIsKilledAndFallsBackToTheDefaultStore() throws Exception {
		Process hanging = ScriptedProcess.finished(0, otherVolumeStore().getPath() + "\n");
		when(hanging.waitFor(anyLong(), any(TimeUnit.class))).thenReturn(false);
		ScriptedPnpmCommand command = pnpmCommand(List.of("install"),
				recording(started, builder -> isStoreQuery(builder) ? hanging : ScriptedProcess.finished(0, "ok\n")));

		command.runCommand(monitor);

		List<String> run = realRun().command();
		assertAll(() -> verify(hanging, atLeastOnce()).destroyForcibly(),
				() -> assertEquals(List.of("install", HARDLINK), run.subList(1, run.size())));
	}

	@Test
	void aStoreQueryThatCannotBeStartedFallsBackToTheDefaultStore() throws Exception {
		ScriptedPnpmCommand command = pnpmCommand(List.of("install"), recording(started, builder -> {
			if (isStoreQuery(builder))
				throw new IOException("scripted: pnpm cannot start");
			return ScriptedProcess.finished(0, "ok\n");
		}));

		command.runCommand(monitor);

		List<String> run = realRun().command();
		assertAll(() -> assertEquals(0, command.getExitCode()),
				() -> assertEquals(List.of("install", HARDLINK), run.subList(1, run.size())));
	}

	@Test
	void anInterruptedStoreQueryKeepsTheInterruptAndFallsBackToTheDefaultStore() throws Exception {
		Process interrupted = ScriptedProcess.finished(0, otherVolumeStore().getPath() + "\n");
		when(interrupted.waitFor(anyLong(), any(TimeUnit.class))).thenThrow(new InterruptedException("scripted"));
		ScriptedPnpmCommand command = pnpmCommand(List.of("install"), recording(started,
				builder -> isStoreQuery(builder) ? interrupted : ScriptedProcess.finished(0, "ok\n")));

		command.runCommand(monitor);

		boolean interruptKept = Thread.interrupted();
		List<String> run = realRun().command();
		assertAll(() -> assertTrue(interruptKept, "the interrupt of the thread is restored"),
				() -> assertEquals(List.of("install", HARDLINK), run.subList(1, run.size())));
	}

	@Test
	void anUnexpectedFailureWhileDetectingTheStoreNeverBreaksTheRun() throws Exception {
		ScriptedPnpmCommand command = pnpmCommand(List.of("install"), recording(started, builder -> {
			if (isStoreQuery(builder))
				throw new IllegalStateException("scripted failure");
			return ScriptedProcess.finished(0, "ok\n");
		}));

		command.runCommand(monitor);

		List<String> run = realRun().command();
		assertAll(() -> assertEquals(0, command.getExitCode()),
				() -> assertEquals(List.of("install"), run.subList(1, run.size())));
	}

	@Test
	void theBundledNodeAndPnpmFoldersAreOnThePathOfTheRun() throws Exception {
		File otherPnpmFolder = Files.createDirectory(root.resolve("pnpmbin")).toFile();
		ScriptedPnpmCommand command = new ScriptedPnpmCommand(new File(otherPnpmFolder, "pnpm"), node, project.toFile(),
				List.of("run", "build"), recording(started, builder -> ScriptedProcess.finished(0, "ok\n")));
		command.setOutputStream(console);

		command.runCommand(monitor);

		String path = pathOf(realRun().environment());
		assertTrue(path.startsWith(otherPnpmFolder + File.pathSeparator + bin + File.pathSeparator), path);
	}

	@Test
	void whenPnpmAndNodeShareAFolderItIsOnThePathOnce() throws Exception {
		pnpmCommand(List.of("run", "build"), recording(started, builder -> ScriptedProcess.finished(0, "ok\n")))
				.runCommand(monitor);

		String path = pathOf(realRun().environment());
		assertAll(() -> assertTrue(path.startsWith(bin + File.pathSeparator), path),
				() -> assertFalse(path.startsWith(bin + File.pathSeparator + bin), path));
	}

	@Test
	void aPnpmWithoutAParentFolderAddsOnlyTheNodeFolderToThePath() throws Exception {
		ScriptedPnpmCommand command = new ScriptedPnpmCommand(new File("pnpm"), node, project.toFile(),
				List.of("run", "build"), recording(started, builder -> ScriptedProcess.finished(0, "ok\n")));
		command.setOutputStream(console);

		command.runCommand(monitor);

		String path = pathOf(realRun().environment());
		assertAll(() -> assertTrue(path.startsWith(bin + File.pathSeparator), path),
				() -> assertEquals("--max-old-space-size=4096", realRun().environment().get("NODE_OPTIONS")),
				() -> assertEquals("1", realRun().environment().get("NG_PERSISTENT_BUILD_CACHE")));
	}

	@Test
	void theStoreQueryAlsoGetsTheBundledFoldersOnItsPath() throws Exception {
		File otherPnpmFolder = Files.createDirectory(root.resolve("pnpmbin")).toFile();
		ScriptedPnpmCommand command = new ScriptedPnpmCommand(new File(otherPnpmFolder, "pnpm"), node, project.toFile(),
				List.of("install"), storeQueryAnswers(0, root + "\n"));
		command.setOutputStream(console);

		command.runCommand(monitor);

		assertTrue(pathOf(started.get(0).environment())
				.startsWith(otherPnpmFolder + File.pathSeparator + bin + File.pathSeparator));
	}

	private static String pathOf(Map<String, String> environment) {
		String path = environment.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase("path"))
				.map(Map.Entry::getValue).findFirst().orElse(null);
		assertNotNull(path, "the environment has a PATH");
		return path;
	}

	@Test
	void aStoreOnAnotherVolumeNeedsAPerVolumeStoreAndNoSameVolumeHardlink() {
		File target = project.toFile();
		File otherStore = otherVolumeStore();

		assertAll(
				() -> assertEquals("--config.store-dir="
						+ new File(project.toAbsolutePath().getRoot().toFile(), ".pnpm-store").getAbsolutePath(),
						RunPNPMCommand.computeStoreDirArgIfCrossVolume(target, otherStore)),
				() -> assertNull(RunPNPMCommand.computeHardlinkImportMethodArgIfSameVolume(target, null, otherStore)));
	}

	@Test
	void aFileThatFailsWhileResolvingNeverBreaksTheDetection() {
		File broken = new File("broken") {
			private static final long serialVersionUID = 1L;

			@Override
			public File getAbsoluteFile() {
				throw new IllegalStateException("scripted failure");
			}
		};

		assertAll(() -> assertNull(RunPNPMCommand.computeStoreDirArgIfCrossVolume(broken, root.toFile())),
				() -> assertNull(
						RunPNPMCommand.computeHardlinkImportMethodArgIfSameVolume(broken, null, root.toFile())));
	}

	@Test
	void theVolumeRootOfNothingIsNothingAndOfAFileIsItsFilesystemRoot() {
		assertAll(() -> assertNull(RunPNPMCommand.getVolumeRoot(null)),
				() -> assertEquals(project.toAbsolutePath().getRoot().toFile(),
						RunPNPMCommand.getVolumeRoot(project.toFile())));
	}

	@Test
	void withoutAUserHomeThereIsNoDefaultStore() {
		System.clearProperty("user.home");

		assertNull(RunPNPMCommand.getDefaultPnpmStoreDir());
	}
}
