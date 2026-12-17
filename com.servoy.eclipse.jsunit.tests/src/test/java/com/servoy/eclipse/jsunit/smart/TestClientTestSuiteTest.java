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
package com.servoy.eclipse.jsunit.smart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import org.eclipse.debug.core.ILaunch;
import org.eclipse.dltk.testing.DLTKTestingPlugin;
import org.eclipse.dltk.testing.ITestingClient;
import org.eclipse.dltk.testing.model.ITestRunSession;
import org.eclipse.dltk.testing.model.ITestingModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.jsunit.tests.utils.TestClientFixture;
import com.servoy.eclipse.model.test.TestTarget;
import com.servoy.j2db.J2DBGlobals;
import com.servoy.j2db.scripting.ScriptEngine;

import junit.framework.TestResult;

/**
 * {@link TestClientTestSuite} runs the solution tests of the JSUnit client and
 * reports them to the Script Unit view.
 */
class TestClientTestSuiteTest {
	private final ITestingClient testingClient = mock(ITestingClient.class);
	private final TestTarget target = mock(TestTarget.class);
	private MockedStatic<DLTKTestingPlugin> plugin;
	private TestClientFixture client;
	private String disableCompile;

	@BeforeEach
	void setUp() throws Exception {
		disableCompile = System.getProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY);
		ILaunch launch = mock(ILaunch.class);
		target.launch = launch;
		ITestRunSession session = mock(ITestRunSession.class);
		doReturn(testingClient).when(session).getTestRunnerClient();
		ITestingModel model = mock(ITestingModel.class);
		doReturn(session).when(model).getTestRunSession(launch);
		plugin = mockStatic(DLTKTestingPlugin.class);
		plugin.when(DLTKTestingPlugin::getModel).thenReturn(model);
		client = new TestClientFixture("{ testOk: function() { jsunit.assertTrue(true); } }", "testOk");
		doReturn(client.solution).when(target).getActiveSolution();
	}

	@AfterEach
	void tearDown() {
		plugin.close();
		if (disableCompile == null)
			System.clearProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY);
		else
			System.setProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY, disableCompile);
		TestClientTestSuite.setTestTarget(null, null);
	}

	@Test
	void suiteOfTheTestTargetIsRememberedAsLastRunSuite() {
		TestClientTestSuite.setTestTarget(client.application, target);

		TestClientTestSuite suite = assertInstanceOf(TestClientTestSuite.class, TestClientTestSuite.suite());

		assertSame(suite, TestClientTestSuite.getLastRunSuite());
		assertEquals(1, suite.countTestCases());
		assertSame(null, J2DBGlobals.getServiceProvider());
	}

	@Test
	void runReportsTheTestsToTheScriptUnitView() {
		// the run goes through the static test client (set by RunClientTests before the
		// JUnit run)
		TestClientTestSuite.setTestTarget(client.application, target);
		TestClientTestSuite suite = new TestClientTestSuite(client.application, target);
		TestResult result = new TestResult();

		suite.run(result);

		assertEquals(1, result.runCount());
		assertEquals(0, result.failureCount() + result.errorCount());
		verify(testingClient).testRunStart(1);
		verify(testingClient).testStarted(3, "testOk");
		verify(testingClient).testEnded(3, "testOk");
		verify(testingClient).testTerminated(anyInt());
	}
}
