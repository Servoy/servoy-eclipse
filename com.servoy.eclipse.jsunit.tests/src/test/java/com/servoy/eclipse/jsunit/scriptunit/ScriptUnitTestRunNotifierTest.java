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
package com.servoy.eclipse.jsunit.scriptunit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.debug.core.ILaunch;
import org.eclipse.dltk.testing.DLTKTestingPlugin;
import org.eclipse.dltk.testing.ITestingClient;
import org.eclipse.dltk.testing.model.ITestRunSession;
import org.eclipse.dltk.testing.model.ITestingModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import com.servoy.eclipse.jsunit.runner.DummyTestCase;
import com.servoy.eclipse.jsunit.runner.ServoyAssertionFailedError;
import com.servoy.eclipse.model.test.TestTarget;

import junit.framework.AssertionFailedError;
import junit.framework.TestResult;
import junit.framework.TestSuite;

/**
 * {@link ScriptUnitTestRunNotifier} forwards the JUnit events of a run to the DLTK testing client of the launch.
 */
class ScriptUnitTestRunNotifierTest
{
	private final ILaunch launch = mock(ILaunch.class);
	private final TestTarget target = mock(TestTarget.class);
	private final TestResult result = new TestResult();
	private final List<junit.framework.Test> testList = new ArrayList<>();
	private TestSuite root;
	private TestSuite forms;
	private DummyTestCase first;
	private DummyTestCase second;
	private MockedStatic<DLTKTestingPlugin> plugin;
	private ITestRunSession session;

	@BeforeEach
	void setUp()
	{
		root = new TestSuite("Solution 'sol' tests");
		forms = new TestSuite("Form 'f1' tests");
		first = new DummyTestCase("testOne");
		second = new DummyTestCase("testTwo");
		forms.addTest(first);
		forms.addTest(second);
		root.addTest(forms);
		testList.addAll(List.of(root, forms, first, second));

		target.launch = launch;
		session = mock(ITestRunSession.class);
		ITestingModel model = mock(ITestingModel.class);
		doReturn(session).when(model).getTestRunSession(launch);
		plugin = mockStatic(DLTKTestingPlugin.class);
		plugin.when(DLTKTestingPlugin::getModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		plugin.close();
	}

	private ScriptUnitTestRunNotifier notifierFor(ITestingClient client)
	{
		doReturn(client).when(session).getTestRunnerClient();
		return new ScriptUnitTestRunNotifier(testList, result, target);
	}

	@Test
	void firstStartSendsTheRunStartAndTheWholeTreeOnce()
	{
		ITestingClient client = mock(ITestingClient.class);
		ScriptUnitTestRunNotifier notifier = notifierFor(client);

		notifier.startTest(first);
		notifier.endTest(first);
		notifier.startTest(second);

		InOrder order = inOrder(client);
		order.verify(client).testRunStart(2);
		order.verify(client).testTree(0, "Solution 'sol' tests", true, 1);
		order.verify(client).testTree(1, "Form 'f1' tests", true, 2);
		order.verify(client).testTree(2, "testOne", false, 1);
		order.verify(client).testTree(3, "testTwo", false, 1);
		order.verify(client).testStarted(2, "testOne");
		order.verify(client).testEnded(2, "testOne");
		order.verify(client).testStarted(3, "testTwo");
		verify(client).testRunStart(anyInt());
		verify(client, never()).testTerminated(anyInt());
	}

	@Test
	void endOfTheLastTestTerminatesTheRun()
	{
		ITestingClient client = mock(ITestingClient.class);
		ScriptUnitTestRunNotifier notifier = notifierFor(client);

		notifier.startTest(first);
		notifier.endTest(first);
		verify(client, never()).testTerminated(anyInt());
		notifier.startTest(second);
		notifier.endTest(second);

		verify(client).testEnded(3, "testTwo");
		verify(client).testTerminated(anyInt());
	}

	@Test
	void servoyAssertionFailureSendsExpectedActualAndTheTrace()
	{
		ITestingClient client = mock(ITestingClient.class);
		ScriptUnitTestRunNotifier notifier = notifierFor(client);
		ServoyAssertionFailedError failure = new ServoyAssertionFailedError("ComparisonFailure: expected:<...c>, but was:<...d>", "abd", "abc");
		failure.setStackTrace(new StackTraceElement[] { new StackTraceElement("C...Users..ws..sol..globals._js", "method", "file", 7) });

		notifier.addFailure(first, failure);

		InOrder order = inOrder(client);
		order.verify(client).testFailed(ITestingClient.FAILED, 2, "testOne");
		order.verify(client).testExpected("abc");
		order.verify(client).testActual("abd");
		order.verify(client).traceStart();
		order.verify(client).traceMessage("ComparisonFailure: expected:<...c>, but was:<...d>");
		order.verify(client).traceMessage("C:/Users/ws/sol/globals.js.method(file:7)");
		order.verify(client).traceEnd();
	}

	@Test
	void plainAssertionFailureParsesExpectedAndActualFromTheMessage()
	{
		ITestingClient client = mock(ITestingClient.class);
		ScriptUnitTestRunNotifier notifier = notifierFor(client);
		AssertionFailedError failure = new AssertionFailedError("AssertionFailedError: Expected:<1>, but was:<2>");
		failure.setStackTrace(new StackTraceElement[0]);

		notifier.addFailure(second, failure);

		verify(client).testFailed(ITestingClient.FAILED, 3, "testTwo");
		verify(client).testExpected("1");
		verify(client).testActual("2");
		verify(client, never()).testError(anyInt(), org.mockito.ArgumentMatchers.anyString());
	}

	@Test
	void errorIsSentAsTestErrorWithTheTrace()
	{
		ITestingClient client = mock(ITestingClient.class);
		ScriptUnitTestRunNotifier notifier = notifierFor(client);
		Error error = new Error("TypeError: bad type");
		error.setStackTrace(new StackTraceElement[] { new StackTraceElement("javascript", "method", "myTests.js", 5) });

		notifier.addError(first, error);

		InOrder order = inOrder(client);
		order.verify(client).testError(2, "testOne");
		order.verify(client).traceStart();
		order.verify(client).traceMessage("TypeError: bad type");
		order.verify(client).traceMessage("javascript.method(myTests.js:5)");
		order.verify(client).traceEnd();
		verify(client, never()).testFailed(anyInt(), anyInt(), org.mockito.ArgumentMatchers.anyString());
	}

	@Test
	void stopRequestedInTheScriptUnitViewStopsTheResultAndTerminatesTheRun()
	{
		RemoteScriptUnitRunnerClient client = mock(RemoteScriptUnitRunnerClient.class);
		ScriptUnitTestRunNotifier notifier = notifierFor(client);

		notifier.startTest(first);
		assertFalse(result.shouldStop());

		doReturn(Boolean.TRUE).when(client).isStopRequested();
		notifier.endTest(first);

		assertTrue(result.shouldStop());
		verify(client).testTerminated(anyInt());
	}
}
