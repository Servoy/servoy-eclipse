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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.io.Reader;
import java.io.StringReader;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.EvaluatorException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;

import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.IServiceProvider;
import com.servoy.j2db.scripting.GlobalScope;

import de.berlios.jsunit.JsUnitRuntimeException;

/**
 * {@link JSUnitToJavaRunner} loads the JSUnit libraries and test code into
 * Rhino scopes.
 */
class JSUnitToJavaRunnerTest {
	private static Scriptable standardScope() {
		Context cx = Context.enter();
		try {
			return cx.initStandardObjects();
		} finally {
			Context.exit();
		}
	}

	@Test
	void withoutScopeTheLibrariesAndTheTestCodeShareANewScope() throws Exception {
		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(null, false, false);
		runner.evaluateString("var x = 41;", "x.js");
		assertEquals(42, ((Number) runner.evaluateString("x + 1", null)).intValue());
		assertEquals("function", runner.evaluateString("typeof TestCase", null));
	}

	@Test
	void separateTestScopeKeepsTheTestCodeOutOfTheGivenScope() throws Exception {
		Scriptable top = standardScope();
		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(top, true, false);
		runner.evaluateString("var x = 1;", "x.js");

		assertEquals(1, ((Number) runner.evaluateString("x", null)).intValue());
		assertFalse(ScriptableObject.hasProperty(top, "x"));
		// the libraries are loaded in the top level scope
		assertTrue(ScriptableObject.hasProperty(top, "TestCase"));
		JSUnitToJavaRunner.TestScope testScope = new JSUnitToJavaRunner.TestScope(top);
		assertEquals(JSUnitToJavaRunner.TestScope.class.getName(), testScope.getClassName());
	}

	@Test
	void sharedScopeReceivesTheTestCodeAndLibrariesGoToItsTopLevel() throws Exception {
		Scriptable top = standardScope();
		Scriptable child = new JSUnitToJavaRunner.TestScope(top);
		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(child, false, false);
		runner.evaluateString("var x = 1;", "x.js");

		assertTrue(ScriptableObject.hasProperty(child, "x"));
		assertFalse(ScriptableObject.hasProperty(top, "x"));
		assertTrue(ScriptableObject.hasProperty(top, "TestSuite"));
		assertFalse(((ScriptableObject) child).has("TestSuite", child));
	}

	@Test
	void nullCodeOrReaderIsRejected() {
		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(null, false, false);
		assertEquals("The code is null",
				assertThrows(IllegalArgumentException.class, () -> runner.evaluateString(null, "n")).getMessage());
		assertEquals("The reader is null",
				assertThrows(IllegalArgumentException.class, () -> runner.evaluateReader(null, "n")).getMessage());
	}

	@Test
	void unnamedCodeIsNamedAnonymous() {
		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(null, false, false);
		assertEquals("anonymous", assertThrows(EvaluatorException.class,
				() -> runner.evaluateReader(new StringReader("function ("), null)).sourceName());
	}

	@Test
	void thrownJavaScriptValueBecomesAJsUnitRuntimeExceptionNamingTheCode() {
		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(null, false, false);
		assertEquals("Cannot evaluate JavaScript code of anonymous",
				assertThrows(JsUnitRuntimeException.class, () -> runner.evaluateString("throw 'boom';", null))
						.getMessage());
		assertEquals("JavaScript error running/preparing tests",
				assertThrows(JsUnitRuntimeException.class, () -> runner.evaluateString("notDefined();", "x.js"))
						.getMessage());
	}

	@Test
	void readerIsClosedAfterEvaluation() throws Exception {
		boolean[] closed = { false };
		Reader reader = new StringReader("1 + 2") {
			@Override
			public void close() {
				closed[0] = true;
				super.close();
			}
		};
		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(null, false, false);

		assertEquals(3, ((Number) runner.evaluateReader(reader, "b.js")).intValue());
		assertTrue(closed[0]);
	}

	@Test
	void testTreeOfNoSuiteIsEmpty() throws Exception {
		assertEquals(List.of(), new JSUnitToJavaRunner(null, false, false).getTestTree(null));
	}

	@Test
	void testTreeListsTheSuiteHierarchyWithNullAsGroupSeparator() throws Exception {
		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(null, false, false);
		runner.evaluateString(JSUnitRunnerTestSupport.TESTS, JSUnitRunnerTestSupport.TEST_FILE);

		List<String> tree = runner.getTestTree("MySuite");

		assertEquals(java.util.Arrays.asList("MySuite", null, "MyTests", null, "testPass", "testCompare", "testNumbers",
				"testTypeError", "testNull", null, null, null, null, null, null), tree);
	}

	@Test
	void debugModeRecordsTheLineHitsOfCodeRunInAServoyScope() throws Exception {
		Scriptable top = standardScope();
		FlattenedSolution fs = mock(FlattenedSolution.class);
		doReturn(Collections.emptyIterator()).when(fs).getScriptMethods("utils", false);
		IServiceProvider application = mock(IServiceProvider.class);
		doReturn(fs).when(application).getFlattenedSolution();
		GlobalScope globalScope = new GlobalScope(top, "utils", null, application);

		JSUnitToJavaRunner runner = new JSUnitToJavaRunner(globalScope, false, true);
		assertNull(runner.getLineNumbers());
		Object result = runner.evaluateString("function f() {\n var a = 1;\n return a;\n}\nf();", "utils.js");

		assertEquals(1, ((Number) result).intValue());
		Map<Integer, Integer> hits = runner.getLineNumbers().get("scopes").get("utils").get("f");
		assertEquals(Integer.valueOf(1), hits.get(2), "all hits: " + hits);
		assertEquals(Integer.valueOf(1), hits.get(3), "all hits: " + hits);
		assertTrue(runner.getReachableLines().get("utils.js").get("f").containsAll(java.util.Set.of(2, 3)));
	}

	@Test
	void currentlyExecutingTestIsShared() {
		JSUnitToJavaRunner.setCurentlyExecutingTest("MyTests.testPass");
		try {
			assertEquals("MyTests.testPass", JSUnitToJavaRunner.getCurentlyExecutingTest());
		} finally {
			JSUnitToJavaRunner.setCurentlyExecutingTest(null);
		}
	}
}
