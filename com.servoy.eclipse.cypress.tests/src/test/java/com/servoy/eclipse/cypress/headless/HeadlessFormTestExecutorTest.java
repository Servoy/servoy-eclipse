package com.servoy.eclipse.cypress.headless;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.servoy.eclipse.cypress.services.CypressTestDiscoveryService;
import com.servoy.eclipse.cypress.services.FormSpecGenerator;
import com.servoy.eclipse.cypress.services.FormSpecRunner;

class HeadlessFormTestExecutorTest
{
	private static class FakeRunner extends FormSpecRunner
	{
		final Map<String, String> outputs;
		final List<String> calls = new ArrayList<>();
		int timeout;
		String extraArgs;
		boolean cancelled;
		Runnable afterRun = () -> {
		};

		FakeRunner(Map<String, String> outputs)
		{
			this.outputs = outputs;
		}

		@Override
		public String runFormCypressTests(String formName, boolean headless, int timeoutSeconds, String extraCypressArgs)
		{
			calls.add(formName + "|" + headless);
			timeout = timeoutSeconds;
			extraArgs = extraCypressArgs;
			afterRun.run();
			return outputs.get(formName);
		}

		@Override
		public void cancel()
		{
			cancelled = true;
		}
	}

	private static class FakeDiscovery extends CypressTestDiscoveryService
	{
		final List<String> all;
		final List<String> withTest;

		FakeDiscovery(List<String> all, List<String> withTest)
		{
			this.all = all;
			this.withTest = withTest;
		}

		@Override
		public List<String> discoverAllTestForms()
		{
			return all;
		}

		@Override
		public boolean hasFormTest(String formName)
		{
			return withTest.contains(formName);
		}
	}

	private static class FakeGenerator extends FormSpecGenerator
	{
		final List<String> generated = new ArrayList<>();

		@Override
		public String generateSpec(String formName)
		{
			generated.add(formName);
			return null;
		}
	}

	private final List<String> out = new ArrayList<>();
	private final List<String> verbose = new ArrayList<>();
	private final FakeGenerator generator = new FakeGenerator();

	private HeadlessFormTestExecutor executor(FakeRunner runner, FakeDiscovery discovery, String... args)
	{
		return new HeadlessFormTestExecutor(new CypressFormTestArgumentChest(args), out::add, verbose::add, generator, runner, discovery);
	}

	@Test
	void execute_withNoForms_reportsNothingFound()
	{
		FakeRunner runner = new FakeRunner(Map.of());
		List<FormTestResult> results = executor(runner, new FakeDiscovery(List.of(), List.of()), "-o", "out").execute();
		assertTrue(results.isEmpty());
		assertEquals(List.of("No form tests found."), out);
		assertTrue(runner.calls.isEmpty());
	}

	@Test
	void execute_classifiesPassedFailedAndErroredRuns()
	{
		FakeRunner runner = new FakeRunner(
			Map.of("ok", "x\nAll tests passed!\n", "bad", "Some tests failed:\nboom", "err", "Error: No active Servoy project.\nmore"));
		List<FormTestResult> results = executor(runner, new FakeDiscovery(List.of(), List.of()), "-o", "out", "-forms", "ok, bad ,err", "-timeout", "30",
			"-cypressArgs", "--browser chrome").execute();

		assertEquals(3, results.size());
		FormTestResult ok = results.get(0);
		assertEquals("ok", ok.getFormName());
		assertTrue(ok.isPassed());
		assertFalse(ok.isError());
		assertEquals("All tests passed", ok.getSummary());
		FormTestResult bad = results.get(1);
		assertEquals("bad", bad.getFormName());
		assertFalse(bad.isPassed());
		assertFalse(bad.isError());
		assertEquals("Some tests failed for bad", bad.getSummary());
		FormTestResult err = results.get(2);
		assertFalse(err.isPassed());
		assertTrue(err.isError());
		assertEquals("Error: No active Servoy project.", err.getSummary());

		assertEquals(List.of("ok|true", "bad|true", "err|true"), runner.calls);
		assertEquals(30, runner.timeout);
		assertEquals("--browser chrome", runner.extraArgs);
		assertEquals("Discovered 3 form test(s) to run.", out.get(0));
		assertTrue(out.contains("  PASSED (" + ok.getDurationMs() + "ms)"));
		assertTrue(out.stream().anyMatch(l -> l.startsWith("  FAILED (")));
		assertTrue(out.stream().anyMatch(l -> l.startsWith("  ERROR (")));
	}

	@Test
	void execute_withoutExplicitForms_usesTheDiscoveredOnes()
	{
		FakeRunner runner = new FakeRunner(Map.of("d1", "All tests passed"));
		List<FormTestResult> results = executor(runner, new FakeDiscovery(List.of("d1"), List.of("d1")), "-o", "out").execute();
		assertEquals(1, results.size());
		assertEquals("d1", results.get(0).getFormName());
	}

	@Test
	void execute_withNullOutput_isNeitherPassedNorError()
	{
		FakeRunner runner = new FakeRunner(new java.util.HashMap<>());
		List<FormTestResult> results = executor(runner, new FakeDiscovery(List.of("n"), List.of("n")), "-o", "out").execute();
		assertFalse(results.get(0).isPassed());
		assertFalse(results.get(0).isError());
		assertEquals("No output", results.get(0).getSummary());
	}

	@Test
	void execute_withGenerateMissing_generatesOnlyFormsWithoutASpec()
	{
		FakeRunner runner = new FakeRunner(Map.of("has", "All tests passed", "lacks", "All tests passed"));
		executor(runner, new FakeDiscovery(List.of(), List.of("has")), "-o", "out", "-forms", "has,lacks", "-generateMissing").execute();
		assertEquals(List.of("lacks"), generator.generated);
		assertEquals(List.of("Generating spec for: lacks"), verbose);
	}

	@Test
	void execute_withoutGenerateMissing_generatesNothing()
	{
		FakeRunner runner = new FakeRunner(Map.of("lacks", "All tests passed"));
		executor(runner, new FakeDiscovery(List.of(), List.of()), "-o", "out", "-forms", "lacks").execute();
		assertTrue(generator.generated.isEmpty());
	}

	@Test
	void cancel_stopsTheRunnerAndTheRemainingForms()
	{
		FakeRunner runner = new FakeRunner(Map.of("a", "All tests passed", "b", "All tests passed"));
		HeadlessFormTestExecutor executor = executor(runner, new FakeDiscovery(List.of(), List.of()), "-o", "out", "-forms", "a,b");
		runner.afterRun = executor::cancel;
		List<FormTestResult> results = executor.execute();
		assertEquals(1, results.size());
		assertEquals(List.of("a|true"), runner.calls);
		assertTrue(runner.cancelled);
		assertTrue(out.contains("Test run cancelled."));
	}
}
