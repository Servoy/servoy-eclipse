/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2012 Servoy BV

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

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.debug.DebugFrame;
import org.mozilla.javascript.debug.DebuggableScript;
import org.mozilla.javascript.debug.Debugger;

/**
 * @author jcompagner
 */
public class JSUnitDebugger implements Debugger
{
	private final Debugger wrapper;
	private final Map<String, Throwable> exceptions = new HashMap<String, Throwable>();
	// type -> scopeName -> functionName -> lineNumber -> hits
	private final Map<String, Map<String, Map<String, Map<Integer, Integer>>>> lineNumbers = new HashMap<String, Map<String, Map<String, Map<Integer, Integer>>>>();
	// type -> scopeName -> sourceName -> functionName -> lineNumber -> hits: the same hits as lineNumbers, kept apart per source
	// the code was compiled from, so functions with the same name from different solutions (like "(anon:5)" in the globals
	// of the main solution and of a module, which share one runtime scope) are not merged (SVY-21638)
	private final Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> lineNumbersBySource = new HashMap<>();
	// sourceName -> functionName -> reachable line numbers (all executable lines in the compiled source)
	private final Map<String, Map<String, Set<Integer>>> reachableLines = new HashMap<String, Map<String, Set<Integer>>>();
	// sourceName -> function label -> function: every function compiled in a source, nested and anonymous ones included,
	// with the number of times it was called (for the FN/FNDA records of the LCOV, SVY-21638)
	private final Map<String, Map<String, CoverageFunction>> functionsBySource = new HashMap<>();
	// the label every compiled function is registered under, so a function is registered once and its calls counted
	private final Map<DebuggableScript, String> functionLabels = new IdentityHashMap<>();
	// sourceName -> place of a function in the compiled tree (see getFunctionKey) -> label: when a source is compiled again
	// (another instance of a form), its functions get the labels they had, instead of new "#2" ones
	private final Map<String, Map<String, String>> labelsByKey = new HashMap<>();

	/**
	 * A function compiled in a source: the line it starts on and how many times it was called (SVY-21638).
	 */
	public static final class CoverageFunction
	{
		private final int firstLine;
		private int calls;

		public CoverageFunction(int firstLine, int calls)
		{
			this.firstLine = firstLine;
			this.calls = calls;
		}

		public int getFirstLine()
		{
			return firstLine;
		}

		public int getCalls()
		{
			return calls;
		}
	}

	public JSUnitDebugger(Debugger wrapper)
	{
		this.wrapper = wrapper;
	}

	/*
	 * (non-Javadoc)
	 *
	 * @see org.mozilla.javascript.debug.Debugger#handleCompilationDone(org.mozilla.javascript.Context, org.mozilla.javascript.debug.DebuggableScript,
	 * java.lang.String)
	 */
	public void handleCompilationDone(Context cx, DebuggableScript fnOrScript, String source)
	{
		if (wrapper != null) wrapper.handleCompilationDone(cx, fnOrScript, source);
		collectReachableLines(fnOrScript);
	}

	/**
	 * Recursively walks the DebuggableScript tree and records all executable line numbers
	 * per source file and function name. Called from handleCompilationDone before any test
	 * execution so that uncovered lines can be computed after the run.
	 */
	private void collectReachableLines(DebuggableScript script)
	{
		String sourceName = script.getSourceName();
		if (sourceName == null) sourceName = "unknown";

		String functionName = getCoverageFunctionName(script);
		if (functionName == null || functionName.isEmpty()) functionName = "<top-level>";
		if (script.isFunction()) registerFunction(script, sourceName);

		int[] lines = script.getLineNumbers();
		if (lines != null && lines.length > 0)
		{
			Set<Integer> lineSet = new HashSet<Integer>();
			for (int line : lines)
			{
				lineSet.add(line);
			}
			reachableLines.computeIfAbsent(sourceName, k -> new HashMap<String, Set<Integer>>())
				.merge(functionName, lineSet, (existing, newSet) -> {
					existing.addAll(newSet);
					return existing;
				});
		}

		for (int i = 0; i < script.getFunctionCount(); i++)
		{
			collectReachableLines(script.getFunction(i));
		}
	}

	/*
	 * (non-Javadoc)
	 *
	 * @see org.mozilla.javascript.debug.Debugger#getFrame(org.mozilla.javascript.Context, org.mozilla.javascript.debug.DebuggableScript)
	 */
	public DebugFrame getFrame(Context cx, DebuggableScript fnOrScript)
	{
		collectReachableLines(fnOrScript);
		String functionName = getCoverageFunctionName(fnOrScript);
		String sourceName = fnOrScript.getSourceName();
		if (sourceName == null) sourceName = "unknown";
		// a frame is created for every call of a function: count it
		if (fnOrScript.isFunction())
		{
			CoverageFunction function = registerFunction(fnOrScript, sourceName);
			if (function != null) function.calls++;
		}
		// exceptions keep being recorded under the name of the function itself, as before SVY-21638
		String exceptionName = fnOrScript.getFunctionName();
		if (wrapper != null) return new JSUnitDebugFrame(this, functionName, sourceName, exceptionName, wrapper.getFrame(cx, fnOrScript));
		return new JSUnitDebugFrame(this, functionName, sourceName, exceptionName, null);
	}

	/**
	 * Registers a compiled function of the given source once, under its label (see {@link #getFunctionLabel(DebuggableScript)}).
	 * When another function of the same source already has that label (two callbacks starting on the same line), a
	 * suffix "#2", "#3", ... is added. The same function compiled again (same place in the same source) gets the label it
	 * had, so its calls are added up. Returns the registered function, or null when it has no line numbers.
	 */
	private CoverageFunction registerFunction(DebuggableScript script, String sourceName)
	{
		String label = functionLabels.get(script);
		Map<String, CoverageFunction> functions = functionsBySource.computeIfAbsent(sourceName, k -> new HashMap<>());
		if (label != null) return functions.get(label);
		int[] lines = script.getLineNumbers();
		if (lines == null || lines.length == 0) return null;
		Map<String, String> labels = labelsByKey.computeIfAbsent(sourceName, k -> new HashMap<>());
		String key = getFunctionKey(script);
		label = labels.get(key);
		if (label == null)
		{
			String baseLabel = getFunctionLabel(script);
			label = baseLabel;
			for (int i = 2; functions.containsKey(label); i++)
			{
				label = baseLabel + '#' + i;
			}
			labels.put(key, label);
			functions.put(label, new CoverageFunction(Arrays.stream(lines).min().getAsInt(), 0));
		}
		functionLabels.put(script, label);
		return functions.get(label);
	}

	/**
	 * Returns the place of a function in its compiled tree: the name and first line of the outermost script, followed by
	 * the index of each nested function in its parent. It is the same when the source is compiled again, and different for
	 * two callbacks on the same line.
	 */
	private static String getFunctionKey(DebuggableScript script)
	{
		StringBuilder key = new StringBuilder();
		DebuggableScript current = script;
		while (current.getParent() != null)
		{
			DebuggableScript parent = current.getParent();
			int index = -1;
			for (int i = 0; i < parent.getFunctionCount(); i++)
			{
				if (parent.getFunction(i) == current)
				{
					index = i;
					break;
				}
			}
			key.insert(0, "/" + index);
			current = parent;
		}
		int[] lines = current.getLineNumbers();
		key.insert(0, current.getFunctionName() + "@" + (lines != null && lines.length > 0 ? Arrays.stream(lines).min().getAsInt() : 0));
		return key.toString();
	}

	/**
	 * Returns the label of a function for the function records of the coverage (SVY-21638): a function that is not nested in
	 * another function has its own name, or "(anon:&lt;first line&gt;)" when it has none (see
	 * {@link #getCoverageFunctionName(DebuggableScript)}); a nested function (a callback, an inner function) is labelled
	 * "&lt;outermost function&gt;/&lt;own name or (anon:&lt;first line&gt;)&gt;", for example "doubleAll/(anon:25)".
	 */
	public static String getFunctionLabel(DebuggableScript script)
	{
		String ownName = script.getFunctionName();
		if (ownName == null || ownName.isEmpty())
		{
			int[] lines = script.getLineNumbers();
			ownName = "(anon:" + (lines != null && lines.length > 0 ? Arrays.stream(lines).min().getAsInt() : 0) + ')';
		}
		DebuggableScript parent = script.getParent();
		if (parent == null || !parent.isFunction()) return ownName;
		return getCoverageFunctionName(script) + '/' + ownName;
	}

	/**
	 * Returns every function compiled per source: source name -&gt; function label (see
	 * {@link #getFunctionLabel(DebuggableScript)}) -&gt; the line it starts on and the number of calls. Nested and anonymous
	 * functions are included, so the LCOV can write a function record for each of them (SVY-21638).
	 */
	public Map<String, Map<String, CoverageFunction>> getFunctionsBySource()
	{
		return functionsBySource;
	}

	/**
	 * Returns the function name under which the coverage of the given script is recorded. Nested functions (anonymous
	 * callbacks, inner functions) are attributed to their outermost enclosing function, so that their lines are counted
	 * for the scope/form method that contains them (SVY-21638). An outermost function without a name (for example
	 * "var onDone = function() {...}" in a scope, which is evaluated as an unnamed function expression) is named
	 * "(anon:&lt;first line&gt;)", like the profiler names anonymous functions (ScriptEngine.getSourceName), so that its hits
	 * and reachable lines are not mixed with those of the variable initializer. Scripts that are not functions (variable
	 * initializers) keep their own name.
	 */
	public static String getCoverageFunctionName(DebuggableScript script)
	{
		DebuggableScript outermost = script;
		while (outermost.getParent() != null && outermost.getParent().isFunction())
		{
			outermost = outermost.getParent();
		}
		String name = outermost.getFunctionName();
		if (outermost.isFunction() && (name == null || name.isEmpty()))
		{
			int[] lines = outermost.getLineNumbers();
			if (lines != null && lines.length > 0)
			{
				return "(anon:" + Arrays.stream(lines).min().getAsInt() + ')';
			}
		}
		return name;
	}

	/**
	 * @param name
	 * @param ex
	 */
	public void addException(String name, Throwable ex)
	{
		exceptions.put(name, ex);
	}

	/**
	 * @param testName
	 * @return
	 */
	public Object getException(String testName)
	{
		return exceptions.get(testName);
	}

	public void addLineNumberHit(String type, String scopeName, String functionName, int lineNumber)
	{
		lineNumbers.computeIfAbsent(type, k -> new HashMap<String, Map<String, Map<Integer, Integer>>>())
			.computeIfAbsent(scopeName, k -> new HashMap<String, Map<Integer, Integer>>())
			.computeIfAbsent(functionName, k -> new HashMap<Integer, Integer>())
			.merge(lineNumber, 1, Integer::sum);
	}

	/**
	 * Records a hit like {@link #addLineNumberHit(String, String, String, int)} and also under the source the code was
	 * compiled from (see {@link #getLineNumbersBySource()}).
	 */
	public void addLineNumberHit(String type, String scopeName, String sourceName, String functionName, int lineNumber)
	{
		addLineNumberHit(type, scopeName, functionName, lineNumber);
		lineNumbersBySource.computeIfAbsent(type, k -> new HashMap<>())
			.computeIfAbsent(scopeName, k -> new HashMap<>())
			.computeIfAbsent(sourceName, k -> new HashMap<>())
			.computeIfAbsent(functionName, k -> new HashMap<>())
			.merge(lineNumber, 1, Integer::sum);
	}

	public Map<String, Map<String, Map<String, Map<Integer, Integer>>>> getLineNumbers()
	{
		return lineNumbers;
	}

	/**
	 * Returns the hits per source the code was compiled from: type ("scopes"/"forms") -&gt; scope or form name -&gt; source
	 * name -&gt; function name -&gt; line number -&gt; hits. The source name is the one Rhino reports, which is also the key of
	 * {@link #getReachableLines()}: "&lt;solution&gt;/scopes/&lt;scope&gt;/&lt;method&gt;" or "&lt;solution&gt;/forms/&lt;form&gt;/&lt;method&gt;"
	 * for a method; for the initializer of a variable (where "var cb = function(){}" functions live) the path of the .js
	 * file, or only the variable name when the solution was not read from files. The source tells which solution declared
	 * the code, which the function name alone can not tell for the shared globals scope (SVY-21638).
	 */
	public Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> getLineNumbersBySource()
	{
		return lineNumbersBySource;
	}

	/**
	 * Returns all executable lines per source file and function name, as collected at compile time.
	 * Keys are source names (e.g. "globals.js", "forms/myForm.js") and function names.
	 * This data is available before any test executes and is used to compute uncovered lines.
	 *
	 * @return map of sourceName -> functionName -> set of reachable line numbers
	 */
	public Map<String, Map<String, Set<Integer>>> getReachableLines()
	{
		return reachableLines;
	}
}
