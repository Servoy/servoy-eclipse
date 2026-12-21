package com.servoy.eclipse.cypress.actions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.actions.CypressTestResult.TestStatus;
import com.servoy.eclipse.cypress.actions.CypressTestResult.TestType;
import com.servoy.eclipse.cypress.services.CypressTestDiscoveryService;
import com.servoy.eclipse.cypress.services.FormSpecRunner;

/** The run loops of the Cypress run handlers, which their Eclipse jobs call with the console as output. */
class CypressRunHandlersRunTest
{
	private static final String PASSED = "**Spec Results**\n\nAll tests passed!\n";

	@TempDir
	static Path mediaDir;

	private static Path video;
	private static Path screenshot;
	private static String FAILED;

	@BeforeAll
	static void createPreservedMedia() throws IOException
	{
		// the parser only reports a preserved video/screenshot that exists on disk
		video = Files.writeString(mediaDir.resolve("video.mp4"), "v");
		screenshot = Files.writeString(mediaDir.resolve("screenshot.png"), "s");
		FAILED = "**Spec Results**\n\nSome tests failed:\nAssertionError: boom\n" + FormSpecRunner.PRESERVED_VIDEO_MARKER + video + "\n" +
			FormSpecRunner.PRESERVED_SCREENSHOT_MARKER + screenshot;
	}

	private final CypressTestSessionManager session = CypressTestSessionManager.createForTesting();
	private final List<String> output = new ArrayList<>();

	/** A runner that answers with fixed outputs and records which method ran with which arguments. */
	private static final class FakeRunner extends FormSpecRunner
	{
		final Map<String, String> outputs;
		final List<String> calls = new ArrayList<>();
		Runnable afterRun = () -> {
		};

		FakeRunner(Map<String, String> outputs)
		{
			this.outputs = outputs;
		}

		@Override
		public String runE2ECypressTests(String targetForm, boolean headless)
		{
			calls.add("e2e " + targetForm + " " + headless);
			afterRun.run();
			return outputs.get(targetForm);
		}

		@Override
		public String runFormCypressTests(String formName, boolean headless)
		{
			calls.add("form " + formName + " " + headless);
			afterRun.run();
			return outputs.get(formName);
		}
	}

	private static final class CancellingMonitor extends NullProgressMonitor
	{
		int worked;
		final List<String> subTasks = new ArrayList<>();

		@Override
		public void worked(int work)
		{
			worked += work;
		}

		@Override
		public void subTask(String name)
		{
			subTasks.add(name);
		}
	}

	private CypressTestResult resultOf(String name)
	{
		return session.getResults().stream().filter(r -> r.testName().equals(name)).findFirst().orElseThrow();
	}

	@Test
	void e2eRun_recordsEveryResultAndWritesTheOutput()
	{
		List<String> names = List.of("login", "orders");
		session.startSession(names, TestType.E2E);
		FakeRunner runner = new FakeRunner(Map.of("login", PASSED, "orders", FAILED));
		CancellingMonitor monitor = new CancellingMonitor();

		IStatus status = new RunAllE2ETestsHandler(names).runTests(names, session, runner, output::add, monitor);

		assertSame(Status.OK_STATUS, status);
		assertEquals(List.of("e2e login true", "e2e orders true"), runner.calls);
		assertEquals(TestStatus.PASSED, resultOf("login").status());
		CypressTestResult orders = resultOf("orders");
		assertEquals(TestStatus.FAILED, orders.status());
		assertEquals(video.toString(), orders.videoPath());
		assertEquals(screenshot.toString(), orders.screenshotPath());
		assertEquals(TestType.E2E, orders.testType());
		assertEquals(List.of("Running 2 Cypress E2E test(s)...\n", PASSED, "---\n", FAILED, "---\n"), output);
		assertEquals(List.of("Testing: login", "Testing: orders"), monitor.subTasks);
		assertEquals(2, monitor.worked);
		assertFalse(session.isRunning(), "the session ends when every test has a result");
	}

	@Test
	void e2eRun_stopsWhenTheMonitorIsCancelled()
	{
		List<String> names = List.of("a", "b");
		session.startSession(names, TestType.E2E);
		NullProgressMonitor monitor = new NullProgressMonitor();
		FakeRunner runner = new FakeRunner(Map.of("a", PASSED, "b", PASSED));
		runner.afterRun = () -> monitor.setCanceled(true);

		IStatus status = new RunAllE2ETestsHandler(names).runTests(names, session, runner, output::add, monitor);

		assertSame(Status.CANCEL_STATUS, status);
		assertEquals(List.of("e2e a true"), runner.calls);
		assertEquals("\nTest run cancelled.", output.get(output.size() - 1));
	}

	@Test
	void e2eRun_stopsWhenTheSessionWasStopped()
	{
		List<String> names = List.of("a", "b");
		session.startSession(names, TestType.E2E);
		FakeRunner runner = new FakeRunner(Map.of("a", PASSED, "b", PASSED));
		runner.afterRun = session::stop;

		IStatus status = new RunAllE2ETestsHandler(names).runTests(names, session, runner, output::add, new NullProgressMonitor());

		assertSame(Status.CANCEL_STATUS, status);
		assertEquals(List.of("e2e a true"), runner.calls);
	}

	private static final class FakeDiscovery extends CypressTestDiscoveryService
	{
		@Override
		public List<String> discoverAllE2ETests()
		{
			return List.of("all1", "all2");
		}

		@Override
		public List<String> discoverSolutionE2ETests()
		{
			return List.of("sol1");
		}
	}

	@Test
	void e2eHandler_resolvesExplicitSolutionOrAllTestNames()
	{
		FakeDiscovery discovery = new FakeDiscovery();
		assertEquals(List.of("x"), new RunAllE2ETestsHandler(discovery, true, List.of("x")).resolveTestNames());
		assertEquals(List.of("sol1"), new RunAllE2ETestsHandler(discovery, true, null).resolveTestNames());
		assertEquals(List.of("all1", "all2"), new RunAllE2ETestsHandler(discovery, false, null).resolveTestNames());
	}

	@Test
	void singleTest_runsAFormTestWithTheFormRunner()
	{
		session.startSession(List.of("orders"), TestType.FORM);
		FakeRunner runner = new FakeRunner(Map.of("orders", FAILED));

		new RunSingleTestHandler().runTest("orders", TestType.FORM, session, runner, output::add);

		assertEquals(List.of("form orders true"), runner.calls);
		CypressTestResult result = resultOf("orders");
		assertEquals(TestStatus.FAILED, result.status());
		assertEquals(TestType.FORM, result.testType());
		assertEquals(video.toString(), result.videoPath());
		assertEquals(List.of("Running Cypress test: orders\n", FAILED), output);
	}

	@Test
	void singleTest_runsAnE2ETestWithTheE2ERunner()
	{
		session.startSession(List.of("login"), TestType.E2E);
		FakeRunner runner = new FakeRunner(Map.of("login", PASSED));

		new RunSingleTestHandler().runTest("login", TestType.E2E, session, runner, output::add);

		assertEquals(List.of("e2e login true"), runner.calls);
		assertEquals(TestStatus.PASSED, resultOf("login").status());
		assertNull(resultOf("login").errorSummary());
	}

	@Test
	void formTests_reportEachResultAndTheAggregate()
	{
		List<String> forms = List.of("a", "b", "c");
		session.startSession(forms, TestType.FORM);
		RunAllCypressFormTestsHandler handler = new RunAllCypressFormTestsHandler();
		handler.setSessionManager(session);
		FakeRunner runner = new FakeRunner(Map.of("a", PASSED, "b", FAILED, "c", PASSED));

		RunAllCypressFormTestsHandler.TestRunResult result = handler.runAndReport(forms, runner, output::add, new NullProgressMonitor());

		assertFalse(result.cancelled);
		assertEquals(List.of("Running 3 Cypress form test(s)...\n", PASSED, "---\n", FAILED, "---\n", PASSED, "---\n", "\n=== Aggregate Results ===",
			"Total: 3 | Passed: 2 | Failed: 1"), output);
	}

	@Test
	void formTests_reportACancelledRunWithoutTheAggregate()
	{
		List<String> forms = List.of("a", "b");
		session.startSession(forms, TestType.FORM);
		RunAllCypressFormTestsHandler handler = new RunAllCypressFormTestsHandler();
		handler.setSessionManager(session);
		NullProgressMonitor monitor = new NullProgressMonitor();
		FakeRunner runner = new FakeRunner(Map.of("a", PASSED, "b", PASSED));
		runner.afterRun = () -> monitor.setCanceled(true);

		RunAllCypressFormTestsHandler.TestRunResult result = handler.runAndReport(forms, runner, output::add, monitor);

		assertTrue(result.cancelled);
		assertEquals(List.of("Running 2 Cypress form test(s)...\n", PASSED, "---\n", "\nTest run cancelled."), output);
	}

	private static final class TypeDiscovery extends CypressTestDiscoveryService
	{
		final Set<String> e2e;

		TypeDiscovery(Set<String> e2e)
		{
			this.e2e = e2e;
		}

		@Override
		public boolean hasFormTest(String formName)
		{
			return false;
		}

		@Override
		public boolean hasE2ETest(String formName)
		{
			return e2e.contains(formName);
		}
	}

	@Test
	void formTestHandler_runAndRecord_recordsTheResultUnderTheSessionType()
	{
		session.startSession(List.of("orders"), TestType.FORM);
		FakeRunner runner = new FakeRunner(Map.of("orders", FAILED));
		RunCypressFormTestHandler handler = new RunCypressFormTestHandler(new TypeDiscovery(Set.of()));

		String result = handler.runAndRecord("orders", TestType.FORM, session, runner);

		assertEquals(FAILED, result);
		assertEquals(List.of("form orders false"), runner.calls);
		CypressTestResult recorded = resultOf("orders");
		assertEquals(TestStatus.FAILED, recorded.status());
		assertEquals(TestType.FORM, recorded.testType());
		assertEquals(FAILED, recorded.rawOutput());
	}
}
