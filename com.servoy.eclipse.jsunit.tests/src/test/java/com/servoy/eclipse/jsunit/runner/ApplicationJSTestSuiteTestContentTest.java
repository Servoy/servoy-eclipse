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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.jsunit.tests.utils.TestClientFixture;
import com.servoy.eclipse.model.test.SolutionJSUnitSuiteCodeBuilder;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Table;
import com.servoy.j2db.scripting.ScriptEngine;

/**
 * SVY-21490: the JSUnit suite of the active solution finds the test* methods
 * (and setUp/tearDown) of its test scopes and test forms by method name,
 * exactly as for production scopes and forms: the test markers play no part in
 * test discovery.
 */
class ApplicationJSTestSuiteTestContentTest {
	private String disableCompile;
	private TestClientFixture client;

	@BeforeEach
	void setUp() throws Exception {
		disableCompile = System.getProperty(ScriptEngine.SERVOY_DISABLE_SCRIPT_COMPILE_PROPERTY);
		client = new TestClientFixture("{}");
		// a test scope "mytests" (tests/mytests.js) and a test form "tf"
		// (tests/forms/tf.frm) of solution "sol"
		doReturn(new String[] { "mytests" }).when(client.solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
		doReturn(List.of("globals", "mytests")).when(client.solution).getScopeNames();
		List<ScriptMethod> scopeMethods = List.of(scopeMethod("testScopeThing"), scopeMethod("helper"));
		doAnswer(invocation -> new ArrayList<>(scopeMethods).iterator()).when(client.solution)
				.getScriptMethods("mytests", true);

		Form testForm = mock(Form.class);
		doReturn("tf").when(testForm).getName();
		doReturn(Boolean.TRUE).when(testForm).getRuntimeProperty(Form.TEST_FORM);
		List<ScriptMethod> formMethods = List.of(formMethod("setUp", testForm), formMethod("testFormThing", testForm),
				formMethod("onShow", testForm));
		doAnswer(invocation -> new ArrayList<>(formMethods).iterator()).when(testForm).getScriptMethods(true);
		doAnswer(invocation -> List.of(testForm).iterator()).when(client.solution).getForms((Table) null, true);
		doReturn(testForm).when(client.flattenedSolution).getFlattenedForm(testForm);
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

	private ScriptMethod scopeMethod(String name) {
		ScriptMethod method = mock(ScriptMethod.class);
		doReturn(name).when(method).getName();
		doReturn("mytests").when(method).getScopeName();
		doReturn(client.solution).when(method).getParent();
		return method;
	}

	private static ScriptMethod formMethod(String name, Form form) {
		ScriptMethod method = mock(ScriptMethod.class);
		doReturn(name).when(method).getName();
		doReturn(form).when(method).getParent();
		return method;
	}

	@Test
	@DisplayName("the test* methods of a test scope and a test form are suites and tests of the solution suite; other methods are not")
	void findsTestsOfTestScopeAndTestForm() {
		ApplicationJSTestSuite suite = new ApplicationJSTestSuite(client.application, null, false);

		List<String> names = suite.testList.stream().map(JSUnitRunnerTestSupport::nameOf).toList();

		assertEquals(List.of("Solution 'sol' tests", "Scope tests", "mytests", "testScopeThing", "Form 'tf' tests",
				"testFormThing"), names);

		// the same builder the suite uses: the tests call the test scope and the test
		// form by their normal script names
		SolutionJSUnitSuiteCodeBuilder builder = new SolutionJSUnitSuiteCodeBuilder();
		builder.initializeWithSolution(client.solution, client.flattenedSolution, null, false);
		String code = builder.getCode();
		assertAll(() -> assertTrue(code.contains("scopes.mytests.testScopeThing()"), code),
				() -> assertTrue(code.contains("forms.tf.testFormThing()"), code),
				() -> assertTrue(code.contains("forms.tf.setUp()"),
						"setUp of the test form is called around its tests"),
				() -> assertFalse(code.contains("helper()"), code), () -> assertFalse(code.contains("onShow()"), code));
	}
}
