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

import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.errors;
import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.failureOf;
import static com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.failures;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.jsunit.runner.JSUnitRunnerTestSupport.RecordingListener;
import com.servoy.eclipse.jsunit.tests.utils.TestClientFixture;
import com.servoy.j2db.IServiceProvider;
import com.servoy.j2db.J2DBGlobals;
import com.servoy.j2db.scripting.IExecutingEnviroment;
import com.servoy.j2db.scripting.ScriptEngine;

import junit.framework.TestResult;

/**
 * {@link ApplicationJSTestSuite} builds the JSUnit suite of the solution loaded
 * in a (mocked) client and runs it on the client's thread.
 */
class ApplicationJSTestSuiteTest {
	private static final String GLOBALS = "{ testOk: function() { jsunit.assertEquals(1, 1); }, testWrong: function() { jsunit.assertEquals('x', 'y'); } }";

	private String disableCompile;
	private TestClientFixture client;

	@BeforeEach
	void setUp() throws Exception {
		disableCompile = System.getProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY);
		client = new TestClientFixture(GLOBALS, "testOk", "testWrong");
		ApplicationJSTestSuite.setTestTarget(client.application, null);
	}

	@AfterEach
	void tearDown() {
		ApplicationJSTestSuite.setTestTarget(null, null);
		if (disableCompile == null)
			System.clearProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY);
		else
			System.setProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY, disableCompile);
	}

	@Test
	void buildsTheSolutionSuiteAndMarksTheClientAsJSUnitClient() {
		System.clearProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY);
		ApplicationJSTestSuite suite = new ApplicationJSTestSuite(client.application, null, false);

		assertEquals("true", System.getProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY));
		assertEquals(Boolean.TRUE, client.runtimeProperties.get("JSUnit"));
		assertEquals("Solution 'sol' tests", suite.getName());
		// the suite code builder adds the scope methods in reverse order
		assertEquals(List.of("Solution 'sol' tests", "Scope tests", "globals", "testWrong", "testOk"),
				suite.testList.stream().map(JSUnitRunnerTestSupport::nameOf).toList());
		// the jsunit variable is defined in the solution scope, so solution code can
		// use jsunit.assertXxx
		assertNull(client.solutionScope.get(IExecutingEnviroment.TOPLEVEL_JSUNIT, client.solutionScope));
	}

	@Test
	void existingJSUnitValueInTheSolutionScopeIsKept() {
		Object failAfterTest = "error before the tests";
		client.solutionScope.put(IExecutingEnviroment.TOPLEVEL_JSUNIT, client.solutionScope, failAfterTest);
		new ApplicationJSTestSuite(client.application, null, false);
		assertSame(failAfterTest, client.solutionScope.get(IExecutingEnviroment.TOPLEVEL_JSUNIT, client.solutionScope));
	}

	@Test
	void runExecutesTheSolutionTestsOnTheClientThread() {
		ApplicationJSTestSuite suite = new ApplicationJSTestSuite(client.application, null, false);
		TestResult result = new TestResult();
		RecordingListener listener = new RecordingListener();
		result.addListener(listener);

		suite.run(result);

		org.mockito.Mockito.verify(client.application).invokeAndWait(org.mockito.ArgumentMatchers.any());
		assertEquals(List.of("start testWrong", "failure testWrong", "end testWrong", "start testOk", "end testOk"),
				listener.events);
		ServoyAssertionFailedError failure = assertInstanceOf(ServoyAssertionFailedError.class,
				failureOf(failures(result), "testWrong").thrownException());
		assertEquals("x", failure.getExpected());
		assertEquals("y", failure.getActual());
		// the solution file is the declaring class of the stack element
		// (useFileForJavaQualifiedNameInStack)
		assertEquals("sol..globals._js", failure.getStackTrace()[0].getClassName());
	}

	@Test
	void reinitializedScopeIsUsedForTheNextRun() {
		ApplicationJSTestSuite suite = new ApplicationJSTestSuite(client.application, null, false);
		suite.run(new TestResult());

		client.newSolutionScope("{ testOk: function() { jsunit.assertEquals(1, 2); }, testWrong: function() { } }");
		suite.reinitializeTestScope(client.application);
		TestResult second = new TestResult();
		suite.run(second);

		assertEquals(1, second.failureCount());
		// debug (interpreted) mode is on, so the message carries the location of the
		// failing assert
		assertEquals("AssertionFailedError: Expected:<1>, but was:<2> (JsUnit.js#691)",
				failureOf(failures(second), "testOk").thrownException().getMessage());
	}

	@Test
	void withoutClientTheSuiteHasOneFailingTestExplainingIt() {
		ApplicationJSTestSuite suite = new ApplicationJSTestSuite(null, null, false);
		assertEquals(List.of("CannotRunJSUnitTests", "testSystemInitFailed"),
				suite.testList.stream().map(JSUnitRunnerTestSupport::nameOf).toList());

		TestResult result = new TestResult();
		suite.run(result);

		assertEquals("AssertionFailedError: Cannot find the test client (JsUnit.js#691)",
				failureOf(failures(result), "testSystemInitFailed").thrownException().getMessage());
		assertEquals(0, errors(result).size());
	}

	@Test
	void solutionWithoutTestsHasOneFailingTest() throws Exception {
		TestClientFixture empty = new TestClientFixture("{}");
		ApplicationJSTestSuite suite = new ApplicationJSTestSuite(empty.application, null, false);
		ApplicationJSTestSuite.setTestTarget(empty.application, null);
		TestResult result = new TestResult();

		suite.run(result);

		// the suite is built outside of a Rhino context, so the builder uses its fixed
		// message
		assertEquals("AssertionFailedError: Error initializing jsunit (no solution?) (JsUnit.js#691)",
				failureOf(failures(result), "testSystemInitFailed").thrownException().getMessage());
	}

	@Test
	void failureWhileBuildingTheSuiteIsRethrown() {
		IllegalStateException broken = new IllegalStateException("no runtime properties");
		doThrow(broken).when(client.application).getRuntimeProperties();
		assertSame(broken, assertThrows(IllegalStateException.class,
				() -> new ApplicationJSTestSuite(client.application, null, false)));
	}

	@Test
	void staticSuiteUsesTheTestTargetClientAsServiceProviderWhileBuilding() {
		IServiceProvider[] during = new IServiceProvider[1];
		org.mockito.Mockito.doAnswer(invocation -> {
			during[0] = J2DBGlobals.getServiceProvider();
			return client.runtimeProperties;
		}).when(client.application).getRuntimeProperties();
		IServiceProvider before = J2DBGlobals.setSingletonServiceProvider(null);
		try {
			ApplicationJSTestSuite suite = assertInstanceOf(ApplicationJSTestSuite.class,
					ApplicationJSTestSuite.suite());

			assertEquals(2, suite.countTestCases());
			assertSame(client.application, during[0]);
			assertNull(J2DBGlobals.getServiceProvider());
		} finally {
			J2DBGlobals.setSingletonServiceProvider(before);
		}
	}

}
