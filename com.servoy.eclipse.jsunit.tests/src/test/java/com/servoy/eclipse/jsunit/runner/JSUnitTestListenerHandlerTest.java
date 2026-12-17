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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.RecordingListener;

import junit.framework.AssertionFailedError;
import junit.framework.TestFailure;
import junit.framework.TestResult;
import junit.framework.TestSuite;

/**
 * The JS-engine independent part of the conversion of JSUnit events to JUnit
 * events, driven with a plain Java test subclass where the "JS test" is its
 * name and the "JS error" a Java throwable.
 */
class JSUnitTestListenerHandlerTest {
	private static class NamedHandler extends JSUnitTestListenerHandler<String, Throwable> {
		int stops;

		NamedHandler(TestResult result, List<junit.framework.Test> testList) {
			super(result, testList);
		}

		NamedHandler(TestResult result, List<junit.framework.Test> testList, String[] filters) {
			super(result, testList, filters);
		}

		@Override
		protected String getTestObjectName(String test) {
			return test;
		}

		@Override
		protected String getThrowableMsg(String testName, Throwable throwable) {
			return testName + ": " + throwable.getMessage();
		}

		@Override
		protected StackTraceElement[] getStackTrace(String testName, Throwable throwable) {
			return throwable.getStackTrace().length == 0 ? null : throwable.getStackTrace();
		}

		@Override
		protected void applyShouldStop() {
			stops++;
		}
	}

	private final TestResult result = new TestResult();
	private final RecordingListener listener = new RecordingListener();
	private final TestSuite suite = new TestSuite("root");
	private final DummyTestCase first = new DummyTestCase("first");
	private final List<junit.framework.Test> testList = new ArrayList<>(List.of(suite, first));

	private NamedHandler handler() {
		result.addListener(listener);
		suite.addTest(first);
		return new NamedHandler(result, testList);
	}

	@Test
	void suitesAreNotReportedAsStartedOrEndedOnlyTheirTests() {
		NamedHandler handler = handler();
		handler.startTest("root");
		handler.startTest("first");
		handler.endTest("first");
		handler.endTest("root");

		assertEquals(List.of("start first", "end first"), listener.events);
	}

	@Test
	void unexpectedTestIsReportedAsANewDummyTest() {
		NamedHandler handler = handler();
		handler.startTest("root");
		handler.startTest("other");

		junit.framework.Test started = handler.popLastStartedTest();
		DummyTestCase dummy = assertInstanceOf(DummyTestCase.class, started);
		assertEquals("other", dummy.getName());
		assertEquals(List.of("start other"), listener.events);
	}

	@Test
	void errorAndFailureGoToTheRunningTestWithoutStack() {
		NamedHandler handler = handler();
		handler.startTest("root");
		handler.startTest("first");
		RuntimeException error = new RuntimeException("bad");
		error.setStackTrace(new StackTraceElement[0]);
		AssertionFailedError failure = new AssertionFailedError("wrong");
		failure.setStackTrace(new StackTraceElement[0]);

		handler.addError("first", error);
		handler.addFailure("first", failure);

		TestFailure reportedError = result.errors().nextElement();
		assertSame(first, reportedError.failedTest());
		assertEquals(Error.class, reportedError.thrownException().getClass());
		assertEquals("first: bad", reportedError.thrownException().getMessage());
		assertEquals(0, reportedError.thrownException().getStackTrace().length);
		TestFailure reportedFailure = result.failures().nextElement();
		assertSame(first, reportedFailure.failedTest());
		assertEquals(AssertionFailedError.class, reportedFailure.thrownException().getClass());
		assertEquals("first: wrong", reportedFailure.thrownException().getMessage());
	}

	@Test
	void eventsForAnotherTestThanTheRunningOneStillGoToTheRunningOne() {
		NamedHandler handler = handler();
		handler.startTest("root");
		handler.startTest("first");
		RuntimeException error = new RuntimeException("late");

		handler.addError("other", error);
		handler.addFailure("other", new AssertionFailedError("late failure"));
		handler.endTest("other");

		assertSame(first, result.errors().nextElement().failedTest());
		assertSame(first, result.failures().nextElement().failedTest());
		assertEquals("end first", listener.events.get(listener.events.size() - 1));
		assertEquals(error.getStackTrace().length,
				result.errors().nextElement().thrownException().getStackTrace().length);
	}

	@Test
	void stopRequestIsPassedToTheJSSideOnEveryEvent() {
		NamedHandler handler = handler();
		handler.startTest("root");
		assertEquals(0, handler.stops);

		result.stop();
		handler.startTest("first");
		handler.endTest("first");

		assertTrue(handler.shouldStop());
		assertEquals(2, handler.stops);
	}

	@Test
	void stopAllStartedSuitesEndsEverythingStillRunning() {
		NamedHandler handler = handler();
		handler.startTest("root");
		handler.startTest("first");

		handler.stopAllStartedSuites();

		assertEquals(List.of("start first", "end first", "end root"), listener.events);
		assertNull(handler.popLastStartedTest());
	}

	@Test
	void defaultAndExtraStackFiltersMatchFileNames() {
		NamedHandler handler = new NamedHandler(result, testList, new String[] { "\\Ahelper.js\\z" });
		assertTrue(handler.isStackElementFilterMatch("JsUnit.js"));
		assertTrue(handler.isStackElementFilterMatch("JsUnitToJava.js"));
		assertTrue(handler.isStackElementFilterMatch("helper.js"));
		assertEquals(false, handler.isStackElementFilterMatch("myhelper.js"));
		assertEquals(false, new NamedHandler(result, testList).isStackElementFilterMatch("helper.js"));
	}

	@ParameterizedTest
	@CsvSource({ "C:\\ws\\sol\\globals.js, C...ws..sol..globals._js, C:/ws/sol/globals.js", //
			"/home/ws/sol/forms/f1.js, ..home..ws..sol..forms..f1._js, /home/ws/sol/forms/f1.js", //
			"globals.js, globals._js, globals.js" })
	void fileNamesAreEncodedAsJavaTypesAndBack(String file, String javaType, String decoded) {
		assertEquals(javaType, JSUnitTestListenerHandler.getFileNameAsJavaType(file));
		assertEquals(decoded, JSUnitTestListenerHandler.getFileNameFromJavaType(javaType));
	}
}
