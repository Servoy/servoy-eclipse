/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
*/
package com.servoy.eclipse.core.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.dltk.compiler.problem.DefaultProblemIdentifier;
import org.eclipse.dltk.javascript.core.JavaScriptProblems;
import org.eclipse.dltk.testing.DLTKTestingPlugin;
import org.eclipse.dltk.testing.model.ITestCaseElement;
import org.eclipse.dltk.testing.model.ITestElement;
import org.eclipse.dltk.testing.model.ITestElementContainer;
import org.eclipse.dltk.testing.model.ITestRunSession;
import org.eclipse.swt.widgets.Display;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.integration.support.ServoyRunnerTestBase;
import com.servoy.eclipse.jsunit.actions.RunJSUnitHandler;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.test.TestTarget;
import com.servoy.eclipse.model.util.SerialRule;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.PersistHelper;
import com.servoy.j2db.util.UUID;

/**
 * SVY-21490: JSUnit tests in the {@code tests} folder of the solution under
 * test, as one flow on the real platform. The test scope {@code tests/x.js} is
 * loaded as a test scope of the solution, has no problems while the production
 * function it calls exists, is run by the JSUnit runner without switching the
 * active solution, and gets an "undefined method" problem marker from the
 * script validator once the production function is renamed.
 */
public class SolutionTestsFolderJSUnitFlowTest extends ServoyRunnerTestBase {
	private static final String TEST_SOLUTION = "test_svy21490_tests_folder";
	private static final String SERVOY_RESOURCES = "servoy_resources_svy21490";
	private static final String TEST_SCOPE = "x";
	private static final String TEST_SCOPE_FILE = SolutionSerializer.TESTS_DIR + "/" + TEST_SCOPE
			+ SolutionSerializer.JS_FILE_EXTENSION;
	private static final String PRODUCTION_SCOPE_FILE = "globals" + SolutionSerializer.JS_FILE_EXTENSION;
	/**
	 * the marker attribute DLTK writes the problem identifier to
	 * (PROBLEM_ID_ATTRIBUTE, deprecated)
	 */
	private static final String PROBLEM_ID_ATTRIBUTE = "id";
	private static final long WAIT_MS = 60_000;
	private static final long TEST_RUN_WAIT_MS = 50_000;

	private final String prodFnUUID = UUID.randomUUID().toString();
	private final String testXUUID = UUID.randomUUID().toString();

	public SolutionTestsFolderJSUnitFlowTest() {
		super(TEST_SOLUTION, SERVOY_RESOURCES);
	}

	@BeforeAll
	public static void deleteProjectsBeforeClass() throws Exception {
		deleteProjects(TEST_SOLUTION, SERVOY_RESOURCES);
		waitForWorkspaceBuildJobs();
	}

	/**
	 * Terminates the JSUnit launch and the JavaScript debug launch it started, waits
	 * until no job runs any more (the DLTK "Resume operation" job of the debug launch
	 * keeps running otherwise) and removes the solution, so the next test class
	 * starts with an idle job manager.
	 */
	@AfterAll
	public static void terminateLaunchesAfterClass() throws Exception {
		ILaunchManager manager = DebugPlugin.getDefault().getLaunchManager();
		for (ILaunch launch : manager.getLaunches()) {
			if (launch.canTerminate())
				launch.terminate();
			manager.removeLaunch(launch);
		}
		pumpEventsUntil(WAIT_MS, () -> assertTrue(Job.getJobManager().isIdle(), () -> "jobs still running: "
				+ Arrays.stream(Job.getJobManager().find(null)).filter(j -> j.getState() == Job.RUNNING)
						.map(Job::getName).toList()));
		// deactivate the solution before it is deleted
		ensureSolutionReadyAndOptionallyActive(null, true);
		deleteProjects(TEST_SOLUTION, SERVOY_RESOURCES);
		waitForWorkspaceBuildJobs();
	}

	private static String productionScope(String functionName, String uuid) {
		return "/**\n * @properties={typeid:24,uuid:\"" + uuid + "\"}\n */\nfunction " + functionName
				+ "() {\n\treturn 42;\n}\n";
	}

	private String testScope() {
		return "/**\n * @properties={typeid:24,uuid:\"" + testXUUID
				+ "\"}\n */\nfunction testX() {\n\tjsunit.assertEquals(42, scopes.globals.prodFn());\n}\n";
	}

	private static IProject project() {
		return ResourcesPlugin.getWorkspace().getRoot().getProject(TEST_SOLUTION);
	}

	private static ServoyProject activeProject() {
		return ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject();
	}

	private static IMarker[] problems(IResource resource) {
		try {
			return resource.findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE);
		} catch (CoreException e) {
			throw new AssertionError("cannot read the markers of " + resource, e);
		}
	}

	private static String describe(IMarker[] markers) {
		return Arrays.stream(markers).map(m -> {
			try {
				return m.getResource().getProjectRelativePath() + " [" + m.getType() + ", id="
						+ m.getAttribute(PROBLEM_ID_ATTRIBUTE, "") + ", severity="
						+ m.getAttribute(IMarker.SEVERITY, -1) + "] " + m.getAttribute(IMarker.MESSAGE, "");
			} catch (CoreException e) {
				return String.valueOf(m);
			}
		}).collect(Collectors.joining("\n"));
	}

	private static List<IMarker> errors(IResource resource) {
		return Arrays.stream(problems(resource))
				.filter(m -> m.getAttribute(IMarker.SEVERITY, -1) == IMarker.SEVERITY_ERROR).toList();
	}

	@Test
	@DisplayName("a test scope in tests/ is loaded as test scope, runs with the JSUnit runner without switching the active solution, and is marked when the production function it calls is renamed")
	public void testScopeInTestsFolderIsLoadedRunAndValidatedAgainstProductionCode() throws Exception {
		assertNotNull(Display.getDefault(), "No Display available - test requires a running Eclipse UI");
		waitForAppServer();

		// 1. a solution with a production scope and a test scope in tests/
		ensureTestSolutionInWorkspace(null, (solProject, monitor) -> {
			try {
				writeProjectFile(solProject, PRODUCTION_SCOPE_FILE, productionScope("prodFn", prodFnUUID), monitor);
				writeProjectFile(solProject, TEST_SCOPE_FILE, testScope(), monitor);
			} catch (CoreException e) {
				fail("cannot write the scope files: " + e.getMessage());
			}
		});

		// 2. activate and build: x is a test scope and has no problems
		ensureActiveProject();
		waitForWorkspaceBuildJobs();
		IFile testScopeFile = project().getFile(TEST_SCOPE_FILE);
		pumpEventsUntil(WAIT_MS, () -> {
			Solution solution = activeProject().getSolution();
			assertTrue(PersistHelper.isTestScope(solution, TEST_SCOPE), "x is a test scope of the active solution");
			assertFalse(PersistHelper.isTestScope(solution, "globals"), "globals is a production scope");
			assertNotNull(activeProject().getEditingFlattenedSolution().getScriptMethod(TEST_SCOPE, "testX"),
					"testX of tests/x.js is loaded into scope x");
		});
		assertTrue(errors(testScopeFile).isEmpty(),
				"no error markers on tests/x.js:\n" + describe(problems(testScopeFile)));
		// an error marker anywhere in the solution would make the launch ask "Errors in
		// project - launch anyway?"
		assertTrue(errors(project()).isEmpty(), "no error markers in the solution:\n" + describe(problems(project())));

		// 3. run the solution's JSUnit tests: testX runs and passes, the active
		// solution stays the same
		Solution activeSolution = activeProject().getSolution();
		String activeBefore = activeProject().getProject().getName();
		String result = runOnBackgroundThread(() -> runSolutionTests(activeSolution));
		assertEquals("testX=OK", result, "the JSUnit run reports testX as passed");
		assertEquals(activeBefore, activeProject().getProject().getName(),
				"running the tests did not switch the active solution");
		assertEquals(TEST_SOLUTION, activeBefore);

		// 4. rename the production function: the script validator marks the call in the
		// test scope
		// (scopes are a Java-kind type for DLTK, so the problem is
		// UNDEFINED_JAVA_METHOD)
		writeProjectFileInWorkspaceRun(project(), PRODUCTION_SCOPE_FILE, productionScope("prodFnRenamed", prodFnUUID));
		waitForWorkspaceBuildJobs();
		// the incremental build revalidates only the changed file (also for production
		// callers), so build the solution
		// in full, as Project > Clean does
		project().build(IncrementalProjectBuilder.FULL_BUILD, new NullProgressMonitor());
		waitForWorkspaceBuildJobs();
		String expectedId = DefaultProblemIdentifier.encode(JavaScriptProblems.UNDEFINED_JAVA_METHOD);
		pumpEventsUntil(WAIT_MS, () -> {
			IMarker[] markers = problems(testScopeFile);
			assertTrue(
					Arrays.stream(markers)
							.anyMatch(m -> expectedId.equals(m.getAttribute(PROBLEM_ID_ATTRIBUTE, ""))
									&& m.getAttribute(IMarker.MESSAGE, "")
											.startsWith("The method prodFn() is undefined for the type Scope<"
													+ TEST_SOLUTION + "/globals>")),
					"tests/x.js has an UNDEFINED_JAVA_METHOD marker for prodFn, markers:\n" + describe(markers));
		});
	}

	/**
	 * Launches the JSUnit tests of the whole solution the way the Script Unit Test
	 * view does, and waits until testX has a result. Runs on a background thread
	 * (see {@link #runOnBackgroundThread}).
	 *
	 * @return "testX=" + the result of testX
	 */
	private String runSolutionTests(Solution solution) throws Exception {
		ILaunchConfiguration config = new RunJSUnitHandler()
				.findSmartClientTestLaunchConfiguration(new TestTarget(solution));
		ILaunch launch = config.launch(ILaunchManager.RUN_MODE, null);
		String[] testXResult = new String[1];
		try {
			pumpEventsUntil(TEST_RUN_WAIT_MS, () -> {
				List<ITestCaseElement> testCases = new ArrayList<>();
				Display.getDefault().syncExec(() -> {
					ITestRunSession session = DLTKTestingPlugin.getModel().getTestRunSession(launch);
					if (session != null)
						collectTestCases(session.getChildren(), testCases);
				});
				ITestCaseElement testX = testCases.stream().filter(t -> "testX".equals(t.getTestName())).findFirst()
						.orElse(null);
				assertNotNull(testX, "testX is in the test run, found: "
						+ testCases.stream().map(ITestCaseElement::getTestName).toList());
				ITestElement.Result result = testX.getTestResult(false);
				assertFalse(result == ITestElement.Result.UNDEFINED, "testX has a result");
				testXResult[0] = "testX=" + result
						+ (testX.getFailureTrace() != null ? " " + testX.getFailureTrace().getTrace() : "");
			});
		} finally {
			if (!launch.isTerminated())
				launch.terminate();
			waitForTestClientClosed();
		}
		return testXResult[0];
	}

	private static void collectTestCases(ITestElement[] elements, List<ITestCaseElement> results) {
		if (elements == null)
			return;
		for (ITestElement element : elements) {
			if (element instanceof ITestElementContainer container)
				collectTestCases(container.getChildren(), results);
			else if (element instanceof ITestCaseElement testCase)
				results.add(testCase);
		}
	}

	/**
	 * Waits until the "Running unit tests" job (scheduled with
	 * {@link SerialRule#INSTANCE}) has finished closing the test client, by joining
	 * a no-op job with the same rule.
	 */
	private static void waitForTestClientClosed() throws InterruptedException {
		Job job = new Job("SVY-21490 test: wait for the JSUnit test client to close") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				return Status.OK_STATUS;
			}
		};
		job.setSystem(true);
		job.setRule(SerialRule.INSTANCE);
		job.schedule();
		if (!job.join(30_000L, null)) {
			job.cancel();
			fail("the JSUnit test client did not close within 30 s");
		}
	}
}
