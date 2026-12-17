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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.framework.AssertionFailedError;
import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestFailure;
import junit.framework.TestListener;
import junit.framework.TestResult;
import junit.framework.TestSuite;

/**
 * Shared JS test code and a JUnit 3 listener that records the events a JSUnit
 * run reports, for the runner tests.
 */
class JSUnitRunnerTestSupport {
	static final String TEST_FILE = "myTests.js";

	/**
	 * One test case class with a passing test, two failures and two errors, wrapped
	 * in the suite "MySuite".
	 */
	static final String TESTS = String.join("\n", //
			"function MyTests(name) { TestCase.call(this, name); }", // 1
			"function MyTests_testPass() { this.assertEquals(1, 1); }", // 2
			"function MyTests_testCompare() { this.assertEquals('abc', 'abd'); }", // 3
			"function MyTests_testNumbers() { this.assertEquals(1, 2); }", // 4
			"function MyTests_testTypeError() { throw new TypeError('bad type'); }", // 5
			"function MyTests_testNull() { var o = null; return o.missing; }", // 6
			"MyTests.prototype = new TestCase();", // 7
			"MyTests.glue(this);", // 8
			"function MySuite() { TestSuite.call(this, 'MySuite'); this.addTest(new TestSuite(MyTests)); }", // 9
			"MySuite.prototype = new TestSuite();", // 10
			"MySuite.prototype.suite = function () { return new MySuite(); };"); // 11

	static final List<String> TEST_NAMES = List.of("MyTests.testPass", "MyTests.testCompare", "MyTests.testNumbers",
			"MyTests.testTypeError", "MyTests.testNull");

	static String nameOf(Test test) {
		if (test instanceof TestCase testCase)
			return testCase.getName();
		if (test instanceof TestSuite testSuite)
			return testSuite.getName();
		return String.valueOf(test);
	}

	static TestFailure failureOf(List<TestFailure> failures, String testName) {
		for (TestFailure failure : failures) {
			if (testName.equals(nameOf(failure.failedTest())))
				return failure;
		}
		throw new AssertionFailedError("no failure/error for " + testName + " in " + failures);
	}

	static List<TestFailure> failures(TestResult result) {
		return Collections.list(result.failures());
	}

	static List<TestFailure> errors(TestResult result) {
		return Collections.list(result.errors());
	}

	static void assertStack(StackTraceElement expected, StackTraceElement actual) {
		assertEquals(expected.toString(), actual.toString());
	}

	/**
	 * Records start/end/failure/error events; an optional action runs when a given
	 * test starts.
	 */
	static class RecordingListener implements TestListener {
		final List<String> events = new ArrayList<>();
		private final String actionOnStartOf;
		private final Runnable action;

		RecordingListener() {
			this(null, null);
		}

		RecordingListener(String actionOnStartOf, Runnable action) {
			this.actionOnStartOf = actionOnStartOf;
			this.action = action;
		}

		@Override
		public void addError(Test test, Throwable e) {
			events.add("error " + nameOf(test));
		}

		@Override
		public void addFailure(Test test, AssertionFailedError e) {
			events.add("failure " + nameOf(test));
		}

		@Override
		public void endTest(Test test) {
			events.add("end " + nameOf(test));
		}

		@Override
		public void startTest(Test test) {
			events.add("start " + nameOf(test));
			if (action != null && actionOnStartOf.equals(nameOf(test)))
				action.run();
		}
	}
}
