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
package com.servoy.eclipse.jsunit.runner;

import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.TESTS;
import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.TEST_FILE;
import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.assertStack;
import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.errors;
import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.failureOf;
import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.failures;
import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.nameOf;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.EvaluatorException;

import com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.RecordingListener;

import junit.framework.TestFailure;
import junit.framework.TestResult;
import junit.framework.TestSuite;

/**
 * Runs real JSUnit code with Rhino through {@link JSUnitSuite} and checks what
 * is reported to the JUnit {@link TestResult}.
 */
class JSUnitSuiteTest {
	private static JSUnitSuite suite(boolean debug) {
		return new JSUnitSuite(TESTS, "MySuite", TEST_FILE, null, false, debug);
	}

	@Nested
	class TestTree {
		@Test
		void buildsTheJUnitTreeOfTheJSSuite() {
			JSUnitSuite suite = suite(false);

			assertEquals("MySuite", suite.getName());
			assertEquals(5, suite.countTestCases());
			assertEquals(1, suite.testCount());
			TestSuite testCase = assertInstanceOf(TestSuite.class, suite.testAt(0));
			assertEquals("MyTests", testCase.getName());
			assertEquals(List.of("MySuite", "MyTests", "testPass", "testCompare", "testNumbers", "testTypeError",
					"testNull"), suite.testList.stream().map(JSUnitRunnerTestSupport::nameOf).toList());
			assertTrue(suite.testList.subList(2, 7).stream().allMatch(DummyTestCase.class::isInstance));
		}

		@Test
		void javaScriptSyntaxErrorInTheTestCodeIsThrown() {
			EvaluatorException e = assertThrows(EvaluatorException.class,
					() -> new JSUnitSuite("function (", "MySuite", TEST_FILE, null, false, false));
			assertEquals(TEST_FILE, e.sourceName());
		}

		@Test
		void staticSuiteWithoutTheJsTestResourceIsEmpty() {
			junit.framework.Test suite = JSUnitSuite.suite();
			assertEquals(TestSuite.class, suite.getClass());
			assertEquals(0, suite.countTestCases());
		}
	}

	@Nested
	class Run {
		@Test
		void reportsEveryTestWithItsOutcome() {
			TestResult result = new TestResult();
			RecordingListener listener = new RecordingListener();
			result.addListener(listener);

			suite(false).run(result);

			assertEquals(List.of("start testPass", "end testPass", //
					"start testCompare", "failure testCompare", "end testCompare", //
					"start testNumbers", "failure testNumbers", "end testNumbers", //
					"start testTypeError", "error testTypeError", "end testTypeError", //
					"start testNull", "error testNull", "end testNull"), listener.events);
			assertEquals(5, result.runCount());
			assertEquals(2, result.failureCount());
			assertEquals(2, result.errorCount());
		}

		@Test
		void stringComparisonFailureCarriesExpectedAndActual() {
			TestResult result = new TestResult();
			suite(false).run(result);

			TestFailure failure = failureOf(failures(result), "testCompare");
			ServoyAssertionFailedError afe = assertInstanceOf(ServoyAssertionFailedError.class,
					failure.thrownException());
			assertAll(() -> assertEquals("ComparisonFailure: expected:<...c>, but was:<...d>", afe.getMessage()),
					() -> assertEquals("abc", afe.getExpected()), () -> assertEquals("abd", afe.getActual()));
			assertStack(new StackTraceElement("javascript", "method", TEST_FILE, 3), afe.getStackTrace()[0]);
			assertEquals(1, afe.getStackTrace().length);
		}

		@Test
		void otherFailureIsAPlainAssertionFailedError() {
			TestResult result = new TestResult();
			suite(false).run(result);

			Throwable afe = failureOf(failures(result), "testNumbers").thrownException();
			assertEquals(junit.framework.AssertionFailedError.class, afe.getClass());
			assertEquals("AssertionFailedError: Expected:<1>, but was:<2>", afe.getMessage());
			assertStack(new StackTraceElement("javascript", "method", TEST_FILE, 4), afe.getStackTrace()[0]);
		}

		@Test
		void errorsAreReportedAsJavaErrorsWithTheirJSMessage() {
			TestResult result = new TestResult();
			suite(false).run(result);

			Throwable typeError = failureOf(errors(result), "testTypeError").thrownException();
			assertEquals(Error.class, typeError.getClass());
			assertEquals("TypeError: bad type", typeError.getMessage());
			// a thrown NativeError without a rhino exception: one stack element from its
			// fileName/lineNumber properties
			assertEquals(1, typeError.getStackTrace().length);
			assertStack(new StackTraceElement("java", "script", "", 0), typeError.getStackTrace()[0]);

			Throwable nullError = failureOf(errors(result), "testNull").thrownException();
			assertEquals("TypeError: Cannot read property \"missing\" from null", nullError.getMessage());
			assertStack(new StackTraceElement("javascript", "method", TEST_FILE, 6), nullError.getStackTrace()[0]);
		}

		@Test
		void fileInQualifiedNameModePutsTheFileInTheDeclaringClass() {
			JSUnitSuite suite = suite(false);
			suite.setUseFileForJavaQualifiedNameInStack(true);
			TestResult result = new TestResult();
			suite.run(result);

			assertStack(new StackTraceElement("myTests._js", "method", "file", 3),
					failureOf(failures(result), "testCompare").thrownException().getStackTrace()[0]);
			assertStack(new StackTraceElement("", "javascript", "file", 0),
					failureOf(errors(result), "testTypeError").thrownException().getStackTrace()[0]);
		}

		@Test
		void stackElementFiltersHideMatchingFiles() {
			JSUnitSuite suite = suite(false);
			suite.setStackElementFilters(new String[] { "\\AmyTests.js\\z" });
			TestResult result = new TestResult();
			suite.run(result);

			assertEquals(0, failureOf(failures(result), "testCompare").thrownException().getStackTrace().length);
			assertEquals(0, failureOf(errors(result), "testNull").thrownException().getStackTrace().length);
		}

		@Test
		void debugModeReportsTheStackOfTheExceptionSeenByTheDebugger() {
			JSUnitSuite suite = suite(true);
			TestResult result = new TestResult();
			suite.run(result);

			Throwable typeError = failureOf(errors(result), "testTypeError").thrownException();
			assertEquals("TypeError: bad type (myTests.js#5)", typeError.getMessage());
			assertStack(new StackTraceElement("javascript", "method", TEST_FILE, 5), typeError.getStackTrace()[0]);
			assertEquals("ComparisonFailure: expected:<...c>, but was:<...d> (JsUnit.js#473)",
					failureOf(failures(result), "testCompare").thrownException().getMessage());
		}

		@Test
		void debugModeKeepsTheReachableLinesAfterTheScopesAreReleased() {
			JSUnitSuite suite = suite(true);
			assertFalse(suite.areScopesReleased());
			suite.run(new TestResult());

			assertTrue(suite.areScopesReleased());
			Map<String, Set<Integer>> testFile = suite.getReachableLines().get(TEST_FILE);
			assertEquals(Set.of(3), testFile.get("MyTests_testCompare"));
			assertEquals(Set.of(9), testFile.get("MySuite"));
			// the test code is not in a Servoy scope, so no line hits are recorded
			assertNull(suite.getLineNumbers());
		}

		@Test
		void withoutDebuggerNoCoverageIsCollected() {
			JSUnitSuite suite = suite(false);
			suite.run(new TestResult());
			assertNull(suite.getReachableLines());
			assertNull(suite.getLineNumbers());
		}

		@Test
		void changeScopeReloadsTheTestCodeSoTheSuiteCanRunAgain() {
			JSUnitSuite suite = suite(false);
			suite.run(new TestResult());
			suite.changeScope(null, new StringReader(TESTS));
			assertFalse(suite.areScopesReleased());
			assertNull(suite.getReachableLines());

			TestResult second = new TestResult();
			suite.run(second);
			assertEquals(5, second.runCount());
			assertEquals(2, second.failureCount());
		}
	}

	@Nested
	class Interruptions {
		@Test
		void userStopSkipsTheRemainingTestsAndReportsIt() {
			TestResult result = new TestResult();
			RecordingListener listener = new RecordingListener("testCompare", result::stop);
			result.addListener(listener);
			JSUnitSuite suite = suite(false);

			suite.run(result);

			assertEquals(List.of("start testPass", "end testPass", "start testCompare", "failure testCompare",
					"end testCompare", "error MySuite"), listener.events);
			TestFailure stopped = errors(result).get(0);
			assertSame(suite, stopped.failedTest());
			assertEquals("Unit tests stopped by user...", stopped.thrownException().getMessage());
		}

		@Test
		void scriptStoppedByTheEngineIsReportedAsAUserStop() {
			TestResult result = new TestResult();
			RecordingListener listener = new RecordingListener("testCompare", () -> {
				throw new EvaluatorException("Script execution stopped");
			});
			result.addListener(listener);

			suite(false).run(result);

			TestFailure stopped = errors(result).get(0);
			assertEquals("testCompare", nameOf(stopped.failedTest()));
			assertEquals("Unit tests stopped by user...", stopped.thrownException().getMessage());
			// the started suites are ended
			assertEquals(List.of("end MyTests", "end MySuite"),
					listener.events.subList(listener.events.size() - 2, listener.events.size()));
		}

		@Test
		void otherRuntimeExceptionIsReportedForTheRunningTest() {
			TestResult result = new TestResult();
			IllegalStateException cause = new IllegalStateException("plain");
			result.addListener(new RecordingListener("testCompare", () -> {
				throw cause;
			}));

			suite(false).run(result);

			TestFailure error = errors(result).get(0);
			assertEquals("testCompare", nameOf(error.failedTest()));
			assertSame(cause, error.thrownException().getCause());
		}

		@Test
		void throwableThatIsNoExceptionStopsTheFlowWithAnExplanation() {
			TestResult result = new TestResult();
			AssertionError cause = new AssertionError("listener broke");
			RecordingListener listener = new RecordingListener("testCompare", () -> {
				throw cause;
			});
			result.addListener(listener);

			suite(false).run(result);

			TestFailure error = errors(result).get(0);
			assertEquals("testCompare", nameOf(error.failedTest()));
			assertTrue(error.thrownException().getMessage()
					.startsWith("A throwable was caught that interrupted normal test flow;"));
			assertSame(cause, error.thrownException().getCause());
			assertEquals(List.of("end MyTests", "end MySuite"),
					listener.events.subList(listener.events.size() - 2, listener.events.size()));
		}

		@Test
		void suiteThatFailsToBuildAtRunTimeIsReportedOnTheRootSuite() {
			String brokenOnSecondCall = TESTS
					+ "\nvar calls = 0; MySuite.prototype.suite = function () { if (calls++ > 0) notDefined(); return new MySuite(); };";
			JSUnitSuite suite = new JSUnitSuite(brokenOnSecondCall, "MySuite", TEST_FILE, null, false, false);
			TestResult result = new TestResult();

			suite.run(result);

			TestFailure error = errors(result).get(0);
			assertSame(suite, error.failedTest());
			assertEquals("JavaScript error running/preparing tests", error.thrownException().getMessage());
			assertEquals(0, result.runCount());
		}
	}
}
