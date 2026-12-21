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

import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Scriptable;

import com.servoy.eclipse.jsunit.runner.JSUnitDebugger;
import com.servoy.eclipse.jsunit.runner.JSUnitDebugger.CoverageFunction;

/**
 * SVY-21638: every function compiled in a source (methods, callbacks, inner functions, functions in variables) is
 * registered with its first line and the number of times it was called, so the LCOV can give each of them its own FN/FNDA
 * record. Runs real JavaScript with Rhino (interpreted, with debug info) with a {@link JSUnitDebugger} attached.
 */
public class JSUnitDebuggerFunctionCoverageTest
{
	private static final String SOURCE = "ActiveSol/scopes/utils/doubleAll";

	private Context cx;
	private JSUnitDebugger debugger;
	private Scriptable scope;

	@BeforeEach
	public void setUp()
	{
		cx = Context.enter();
		cx.setInterpretedMode(true);
		cx.setGeneratingDebug(true);
		debugger = new JSUnitDebugger(null);
		cx.setDebugger(debugger, null);
		scope = cx.initStandardObjects();
	}

	@AfterEach
	public void tearDown()
	{
		Context.exit();
	}

	private Function compile(String code, String sourceName, int firstLine)
	{
		return cx.compileFunction(scope, code, sourceName, firstLine, null);
	}

	private Object call(Function function, Object... args)
	{
		return function.call(cx, scope, scope, args);
	}

	/** function label -&gt; "firstLine:calls" of the functions of a source, sorted */
	private Map<String, String> functions(String sourceName)
	{
		Map<String, CoverageFunction> functions = debugger.getFunctionsBySource().get(sourceName);
		assertNotNull(functions, "no functions for " + sourceName + " in " + debugger.getFunctionsBySource().keySet());
		Map<String, String> result = new TreeMap<>();
		functions.forEach((label, function) -> result.put(label, function.getFirstLine() + ":" + function.getCalls()));
		return result;
	}

	@Test
	@DisplayName("a callback called three times is registered under method/(anon:line) with 3 calls")
	public void callbackCalledThreeTimes()
	{
		Function doubleAll = compile("function doubleAll(values) {\n" + //  1
			"    return values.map(function(x) {\n" + //  2
			"        return x * 2;\n" + //  3
			"    });\n" + //  4
			"}", SOURCE, 1);
		call(doubleAll, cx.newArray(scope, new Object[] { 1, 2, 3 }));

		assertEquals(Map.of("doubleAll", "1:1", "doubleAll/(anon:2)", "2:3"), functions(SOURCE));
	}

	@Test
	@DisplayName("a callback that is never called is registered with 0 calls")
	public void callbackNeverCalled()
	{
		Function doubleAll = compile("function doubleAll(values) {\n" + //  1
			"    if (values.length > 10) {\n" + //  2
			"        values.forEach(function(x) {\n" + //  3
			"            x++;\n" + //  4
			"        });\n" + //  5
			"    }\n" + //  6
			"    return values;\n" + //  7
			"}", SOURCE, 1);
		call(doubleAll, cx.newArray(scope, new Object[] { 1 }));

		assertEquals(Map.of("doubleAll", "1:1", "doubleAll/(anon:3)", "3:0"), functions(SOURCE));
	}

	@Test
	@DisplayName("two callbacks on the same line get their own record, the second with suffix #2")
	public void twoCallbacksOnTheSameLine()
	{
		Function doubleAll = compile("function doubleAll(values) {\n" + //  1
			"    return values.map(function(x) { return x * 2; }).filter(function(y) { return y > 2; });\n" + //  2
			"}", SOURCE, 1);
		call(doubleAll, cx.newArray(scope, new Object[] { 1, 2, 3 }));

		// map runs its callback 3 times, filter 3 times on the 3 doubled values
		assertEquals(Map.of("doubleAll", "1:1", "doubleAll/(anon:2)", "2:3", "doubleAll/(anon:2)#2", "2:3"), functions(SOURCE));
	}

	@Test
	@DisplayName("the same source compiled twice (another form instance) keeps one record per function and adds up the calls")
	public void sameSourceCompiledTwice()
	{
		String code = "function doubleAll(values) {\n" + //  1
			"    return values.map(function(x) { return x * 2; }).filter(function(y) { return y > 2; });\n" + //  2
			"}";
		Function first = compile(code, SOURCE, 1);
		Function second = compile(code, SOURCE, 1);
		call(first, cx.newArray(scope, new Object[] { 1 }));
		call(second, cx.newArray(scope, new Object[] { 1, 2 }));

		assertEquals(Map.of("doubleAll", "1:2", "doubleAll/(anon:2)", "2:3", "doubleAll/(anon:2)#2", "2:3"), functions(SOURCE));
	}

	@Test
	@DisplayName("a named inner function is registered as method/name, nested ones under the outermost method")
	public void namedInnerFunction()
	{
		Function outer = compile("function outer() {\n" + //  1
			"    function helper(a) {\n" + //  2
			"        return [a].map(function(b) {\n" + //  3
			"            return b + 1;\n" + //  4
			"        });\n" + //  5
			"    }\n" + //  6
			"    return helper(1).concat(helper(2));\n" + //  7
			"}", "ActiveSol/scopes/utils/outer", 1);
		call(outer);

		assertEquals(Map.of("outer", "1:1", "outer/helper", "2:2", "outer/(anon:3)", "3:2"), functions("ActiveSol/scopes/utils/outer"));
	}

	@Test
	@DisplayName("an unnamed function in a scope variable is registered as (anon:line)")
	public void anonymousFunctionInVariable()
	{
		// "var cb = function(flag) {...}" as ScriptVariableScope evaluates it, starting on line 5 of globals.js
		Function cb = (Function)cx.evaluateString(scope, "(function(flag) {\n" + //  5
			"    return flag ? 1 : 2;\n" + //  6
			"})", "/ws/ActiveSol/globals.js", 5, null);
		call(cb, Boolean.TRUE);
		call(cb, Boolean.FALSE);

		assertEquals(Map.of("(anon:5)", "5:2"), functions("/ws/ActiveSol/globals.js"));
	}
}
