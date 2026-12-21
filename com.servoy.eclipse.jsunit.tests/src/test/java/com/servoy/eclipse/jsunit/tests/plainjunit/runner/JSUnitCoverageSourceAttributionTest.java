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

package com.servoy.eclipse.jsunit.tests.plainjunit.runner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.JavaScriptException;
import org.mozilla.javascript.Scriptable;

import com.servoy.eclipse.jsunit.runner.JSUnitCoverageWriter;
import com.servoy.eclipse.jsunit.runner.JSUnitDebugger;
import com.servoy.eclipse.jsunit.runner.JSUnitToJavaRunner;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.IServiceProvider;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.scripting.GlobalScope;

/**
 * SVY-21638 review findings: the coverage of a function is attributed to the solution whose source it was compiled
 * from. Runs real JavaScript with Rhino (interpreted, with debug info) in a real {@link GlobalScope} with a
 * {@link JSUnitDebugger} attached, over a real {@link FlattenedSolution} of an active solution and a module. Mockito free,
 * so it also runs on a Java 25 JRE.
 */
public class JSUnitCoverageSourceAttributionTest
{
	private static final String ACTIVE = "ActiveSol";
	private static final String MODULE = "ModB";
	private static final IValidateName NO_NAME_VALIDATION = (name, skip, searchContext, sqlRelated) -> {
		// no name validation needed
	};

	// "var cb = function(flag) {...}" as ScriptVariableScope evaluates it, starting on line 5 of its file
	private static final String ANON_FUNCTION = "(function(flag) {\n" + //  5
		"    var r = 1;\n" + //  6
		"    if (flag) {\n" + //  7
		"        r = 2;\n" + //  8
		"    }\n" + //  9
		"    return r;\n" + // 10
		"})"; // 11

	private Solution active;
	private Solution module;
	private FlattenedSolution flattened;
	private Context cx;
	private JSUnitDebugger debugger;
	private Scriptable topLevel;
	private String previouslyExecutingTest;

	@BeforeEach
	public void setUp() throws Exception
	{
		// the currently executing test is static: a test that ran a suite before (in the same JVM) can leave it set, and
		// then exceptions are stored under that name instead of the function name
		previouslyExecutingTest = JSUnitToJavaRunner.getCurentlyExecutingTest();
		JSUnitToJavaRunner.setCurentlyExecutingTest(null);

		active = JSUnitCoverageWriterAnonGlobalAttributionProofTest.newSolution(ACTIVE);
		module = JSUnitCoverageWriterAnonGlobalAttributionProofTest.newSolution(MODULE);
		active.setModulesNames(MODULE);
		Solution[] solutions = new Solution[] { active, module };
		flattened = new FlattenedSolution()
		{
			{
				setSolutionAndModules(ACTIVE, solutions);
			}
		};

		cx = Context.enter();
		cx.setInterpretedMode(true);
		cx.setGeneratingDebug(true);
		debugger = new JSUnitDebugger(null);
		cx.setDebugger(debugger, null);
		topLevel = cx.initStandardObjects();
	}

	@AfterEach
	public void tearDown()
	{
		Context.exit();
		JSUnitToJavaRunner.setCurentlyExecutingTest(previouslyExecutingTest);
	}

	/** the application of a scope: only gives the flattened solution (no mocking library) */
	private IServiceProvider application()
	{
		return (IServiceProvider)Proxy.newProxyInstance(IServiceProvider.class.getClassLoader(), new Class< ? >[] { IServiceProvider.class },
			(proxy, method, args) -> {
				switch (method.getName())
				{
					case "getFlattenedSolution" :
						return flattened;
					case "toString" :
						return "test application";
					case "hashCode" :
						return Integer.valueOf(System.identityHashCode(proxy));
					case "equals" :
						return Boolean.valueOf(proxy == args[0]);
					default :
						Class< ? > type = method.getReturnType();
						if (type == boolean.class) return Boolean.FALSE;
						if (type == int.class) return Integer.valueOf(0);
						if (type == long.class) return Long.valueOf(0);
						if (type == double.class) return Double.valueOf(0);
						return null;
				}
			});
	}

	private GlobalScope scope(String scopeName)
	{
		return new GlobalScope(topLevel, scopeName, null, application());
	}

	private String buildJson()
	{
		return JSUnitCoverageWriter.buildJson(debugger.getLineNumbers(), debugger.getLineNumbersBySource(), debugger.getReachableLines(), ACTIVE,
			flattened);
	}

	@Test
	@DisplayName("two unnamed functions on the same line of the globals of the active solution and of a module are reported per solution")
	public void sameAnonymousLineInTheGlobalsOfTwoSolutionsIsReportedPerSolution()
	{
		GlobalScope globals = scope(ScriptVariable.GLOBAL_SCOPE);
		// both are named "(anon:5)"; the source is the path of the globals.js they were read from
		Function activeCb = (Function)cx.evaluateString(globals, ANON_FUNCTION, "/ws/" + ACTIVE + "/globals.js", 5, null);
		Function moduleCb = (Function)cx.evaluateString(globals, ANON_FUNCTION, "/ws/" + MODULE + "/globals.js", 5, null);
		activeCb.call(cx, globals, globals, new Object[] { Boolean.FALSE }); // line 8 not run
		moduleCb.call(cx, globals, globals, new Object[] { Boolean.TRUE }); // all lines run

		String json = buildJson();
		List<List<Integer>> activeLines = functionLines(json, ScriptVariable.GLOBAL_SCOPE, ACTIVE, "(anon:5)");
		List<List<Integer>> moduleLines = functionLines(json, ScriptVariable.GLOBAL_SCOPE, MODULE, "(anon:5)");
		assertEquals(List.of(8), activeLines.get(1), "uncovered lines of the function of " + ACTIVE + "\n" + json);
		assertTrue(!activeLines.get(0).contains(Integer.valueOf(8)), "line 8 of " + ACTIVE + " did not run\n" + json);
		assertTrue(moduleLines.get(0).contains(Integer.valueOf(8)), "line 8 of " + MODULE + " ran\n" + json);
		assertEquals(List.of(), moduleLines.get(1), "uncovered lines of the function of " + MODULE + "\n" + json);
	}

	@Test
	@DisplayName("methods with the same scope and name in two solutions use the reachable lines of their own source")
	public void sameMethodInTwoSolutionsUsesItsOwnReachableLines()
	{
		GlobalScope utils = scope("utils");
		// ScriptEngine.compileFunction names a method <solution>/scopes/<scope>/<method>
		Function activeFoo = cx.compileFunction(utils, "function foo() {\n" + //  1
			"    var a = 1;\n" + //  2
			"    return a;\n" + //  3
			"}", ACTIVE + "/scopes/utils/foo", 1, null);
		cx.compileFunction(utils, "function foo(flag) {\n" + // 20
			"    var b = 1;\n" + // 21
			"    if (flag) {\n" + // 22
			"        b = 2;\n" + // 23
			"    }\n" + // 24
			"    return b;\n" + // 25
			"}", MODULE + "/scopes/utils/foo", 20, null);
		activeFoo.call(cx, utils, utils, new Object[0]);

		String json = buildJson();
		List<List<Integer>> lines = functionLines(json, "utils", ACTIVE, "foo");
		assertEquals(List.of(), lines.get(1), "the lines of foo of " + ACTIVE + " all ran; lines of the foo of " + MODULE +
			" (20-25) must not be reported as its uncovered lines\n" + json);
		assertTrue(lines.get(0).stream().allMatch(line -> line.intValue() < 20), "covered lines of foo of " + ACTIVE + "\n" + json);
		assertTrue(!json.contains("\"solution\": \"" + MODULE + "\""), "the foo of " + MODULE + " did not run\n" + json);
	}

	@Test
	@DisplayName("an unnamed function of an imported module (source = the variable name) is attributed to the module")
	public void anonymousFunctionOfImportedModuleIsAttributedByVariableName() throws Exception
	{
		// a solution that was not read from files (like the solutions the jsunit test runner imports) has no file
		// name: ScriptVariableScope then compiles the value with the variable name as source
		module.createNewScriptVariable(NO_NAME_VALIDATION, ScriptVariable.GLOBAL_SCOPE, "modCb", IColumnTypes.MEDIA);
		GlobalScope globals = scope(ScriptVariable.GLOBAL_SCOPE);
		Function moduleCb = (Function)cx.evaluateString(globals, ANON_FUNCTION, "modCb", 5, null);
		moduleCb.call(cx, globals, globals, new Object[] { Boolean.TRUE });

		String json = buildJson();
		// (the evaluation of the variable value itself is recorded under an empty name, as before)
		List<String> moduleFunctions = JSUnitCoverageWriterAnonGlobalAttributionProofTest.globalsBySolution(json).get(MODULE);
		assertTrue(moduleFunctions != null && moduleFunctions.contains("(anon:5)"), json);
		assertNull(JSUnitCoverageWriterAnonGlobalAttributionProofTest.globalsBySolution(json).get(ACTIVE), json);
	}

	@Test
	@DisplayName("an exception thrown in a callback is stored under the name of the callback, as before SVY-21638")
	public void exceptionInCallbackIsStoredUnderTheCallbackName()
	{
		GlobalScope globals = scope(ScriptVariable.GLOBAL_SCOPE);
		Function outer = cx.compileFunction(globals, "function outer() {\n" + //
			"    [1].forEach(function inner(x) {\n" + //
			"        throw 'boom';\n" + //
			"    });\n" + //
			"}", ACTIVE + "/scopes/globals/outer", 1, null);
		assertThrows(JavaScriptException.class, () -> outer.call(cx, globals, globals, new Object[0]));

		assertNotNull(debugger.getException("inner"), "the exception of the callback is stored under its own name");
		// its lines are still counted for the enclosing method
		assertTrue(debugger.getLineNumbers().get("scopes").get(ScriptVariable.GLOBAL_SCOPE).containsKey("outer"));
	}

	@Test
	@DisplayName("the solution of a source is taken from the source name, only for solutions of the flattened solution")
	public void resolveSourceSolution() throws Exception
	{
		module.createNewScriptVariable(NO_NAME_VALIDATION, ScriptVariable.GLOBAL_SCOPE, "modCb", IColumnTypes.MEDIA);
		assertEquals(MODULE, JSUnitCoverageWriter.resolveSourceSolution(MODULE + "/scopes/globals/foo", "globals", flattened));
		assertEquals(ACTIVE, JSUnitCoverageWriter.resolveSourceSolution(ACTIVE + "/scopes/utils/foo", "utils", flattened));
		assertEquals(MODULE, JSUnitCoverageWriter.resolveSourceSolution("/ws/" + MODULE + "/globals.js", "globals", flattened));
		assertEquals(MODULE, JSUnitCoverageWriter.resolveSourceSolution("C:\\ws\\" + MODULE + "\\globals.js", "globals", flattened));
		assertEquals(MODULE, JSUnitCoverageWriter.resolveSourceSolution("modCb", "globals", flattened));
		// not decided by guessing
		assertNull(JSUnitCoverageWriter.resolveSourceSolution("unknownVar", "globals", flattened));
		assertNull(JSUnitCoverageWriter.resolveSourceSolution("Other/scopes/globals/foo", "globals", flattened));
		assertNull(JSUnitCoverageWriter.resolveSourceSolution(MODULE + "/scopes/utils/foo", "globals", flattened));
		assertNull(JSUnitCoverageWriter.resolveSourceSolution("/ws/" + MODULE + "/utils.js", "globals", flattened));
		assertNull(JSUnitCoverageWriter.resolveSourceSolution(null, "globals", flattened));
	}

	/** [covered lines, uncovered lines] of a function in the entry of the given scope and solution */
	private static List<List<Integer>> functionLines(String json, String scopeName, String solutionName, String functionName)
	{
		Matcher entry = Pattern.compile("\"name\": \"" + Pattern.quote(scopeName) + "\",\\s*\"solution\": \"" + Pattern.quote(solutionName) +
			"\",\\s*\"functions\": \\[(.*?)\\n      \\]", Pattern.DOTALL).matcher(json);
		assertTrue(entry.find(), "no entry for scope " + scopeName + " of solution " + solutionName + " in:\n" + json);
		Matcher function = Pattern.compile("\"name\": \"" + Pattern.quote(functionName) +
			"\",\\s*\"coveredLines\": \\[([^\\]]*)\\],\\s*\"uncoveredLines\": \\[([^\\]]*)\\]").matcher(entry.group(1));
		assertTrue(function.find(), "no function " + functionName + " in scope " + scopeName + " of solution " + solutionName + " in:\n" + json);
		return List.of(lineList(function.group(1)), lineList(function.group(2)));
	}

	private static List<Integer> lineList(String commaSeparated)
	{
		if (commaSeparated.isBlank()) return List.of();
		return Arrays.stream(commaSeparated.split(",")).map(String::trim).map(Integer::valueOf).toList();
	}
}
