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

import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;
import com.servoy.j2db.util.PersistHelper;

/**
 * Serialises JSUnit line-coverage data to a JSON file after a test run.
 * <p>
 * The output format is:
 * <pre>
 * {
 *   "solution": "A",
 *   "timestamp": "2026-06-05T10:00:00Z",
 *   "summary": { "coveredLines": 142, "uncoveredLines": 38 },
 *   "scopes": [
 *     { "name": "globals",      "solution": "A", "functions": [ { "name": "fn",  "coveredLines": [1,2], "uncoveredLines": [3] } ] },
 *     { "name": "globals",      "solution": "B", "functions": [ { "name": "foo", "coveredLines": [6,7], "uncoveredLines": []  } ] },
 *     { "name": "myScope",      "solution": "A", "functions": [ ... ] }
 *   ],
 *   "forms":  [ { "name": "myForm", "solution": "A", "functions": [ ... ] } ]
 * }
 * </pre>
 * Every <code>scopes[]</code> and <code>forms[]</code> entry carries a <code>solution</code> field naming the
 * {@link Solution} (active/main solution or one of its modules) that declares that scope or form. The entry's
 * <code>name</code> always stays the real scope/form name (<code>globals</code>, a named scope, a form name) and is
 * never a solution name. The runtime merges every solution's globals into a single <code>globals</code> scope, so the
 * writer splits that bucket into one <code>{ "name": "globals", "solution": &lt;declaring solution&gt; }</code> entry
 * per declaring solution (parity with the SVY-21607 LCOV <code>SF:&lt;solution&gt;/globals.js</code>).
 * <p>
 * JsUnit internal library scripts (JsUtil.js, JsUnit.js, JsUnitToJava.js, solutionTestSuite.js)
 * are excluded from the output.
 *
 * @author SVY-21131
 */
public class JSUnitCoverageWriter
{
	/** Source file names belonging to JsUnit infrastructure â excluded from coverage output. */
	private static final Set<String> EXCLUDED_SOURCES = Set.of(
		"JsUtil.js", "JsUnit.js", "JsUnitToJava.js",
		ApplicationJSTestSuite.SOLUTION_TEST_JS_NAME,
		"suiteName", "anonymous", "Getting test tree");

	/**
	 * Writes coverage data to a JSON file at the given path (SVY-21638). The hits are given per source, see
	 * {@link JSUnitSuite#getLineNumbersBySource()}: a function is attributed to the solution whose source it was compiled
	 * from, and its uncovered lines are taken from that same source.
	 *
	 * @param lineNumbersBySource hit-count map from {@link JSUnitSuite#getLineNumbersBySource()}, may be null
	 * @param reachableLines reachable-line map from {@link JSUnitSuite#getReachableLines()}, may be null
	 * @param solutionName  name of the active/main solution under test (used as the top-level metadata in the JSON, and
	 *                      as the fallback <code>solution</code> value for any scope/form whose declaring solution cannot
	 *                      be resolved)
	 * @param flattenedSolution the active {@link FlattenedSolution}, used to resolve the declaring solution of every
	 *                      scope and form (set on each entry's <code>solution</code> field) and to split the merged
	 *                      <code>globals</code> bucket into one entry per declaring solution. Required: without it no
	 *                      report is written (a warning is logged), as the functions can not be attributed to a solution.
	 * @param outputPath    absolute path for the output .json file
	 */
	public static void write(
		Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> lineNumbersBySource,
		Map<String, Map<String, Set<Integer>>> reachableLines,
		String solutionName,
		FlattenedSolution flattenedSolution,
		String outputPath)
	{
		if (outputPath == null || outputPath.isEmpty()) return;
		if (lineNumbersBySource == null && reachableLines == null) return;
		if (flattenedSolution == null)
		{
			ServoyLog.logWarning("JSUnit coverage: no flattened solution available, the coverage can not be attributed to the declaring " +
				"solutions: no report written to " + outputPath, null);
			return;
		}

		try
		{
			String json = buildJson(lineNumbersBySource, reachableLines, solutionName, flattenedSolution);
			try (BufferedWriter writer = new BufferedWriter(
				new OutputStreamWriter(new FileOutputStream(outputPath), StandardCharsets.UTF_8)))
			{
				writer.write(json);
			}
			ServoyLog.logInfo("JSUnit coverage written to: " + outputPath);
		}
		catch (IOException e)
		{
			ServoyLog.logError("Failed to write JSUnit coverage JSON to " + outputPath, e);
		}
	}

	/**
	 * Builds the coverage JSON from the hits per source (see {@link JSUnitDebugger#getLineNumbersBySource()}). The functions
	 * of a scope are attributed to the solution whose source they were compiled from (see
	 * {@link #resolveSourceSolution(String, String, FlattenedSolution)}) and their reachable lines are taken from that same
	 * source. So two functions with the same name in the globals of two solutions (like "(anon:5)") stay apart, and the
	 * reachable lines of a function can not come from the file of another solution (SVY-21638). Public so the plain JUnit
	 * tests can drive it without an OSGi runtime; it has no side effects beyond producing the JSON string.
	 *
	 * @param flattenedSolution the active flattened solution, not null
	 */
	public static String buildJson(
		Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> lineNumbersBySource,
		Map<String, Map<String, Set<Integer>>> reachableLines,
		String solutionName,
		FlattenedSolution flattenedSolution)
	{
		Objects.requireNonNull(flattenedSolution, "flattenedSolution");
		StringBuilder sb = new StringBuilder();
		sb.append("{\n");
		sb.append("  \"solution\": ").append(jsonString(solutionName)).append(",\n");
		sb.append("  \"timestamp\": ").append(jsonString(Instant.now().toString())).append(",\n");

		// ---- collect per-type data ----
		List<ScopeEntry> scopes = new ArrayList<>();
		List<ScopeEntry> forms = new ArrayList<>();

		// scope name -> declaring solution name, resolved once from the persist model
		Map<String, String> scopeToSolution = buildScopeToSolutionMap(flattenedSolution);

		if (lineNumbersBySource != null)
		{
			collectBySource(lineNumbersBySource, reachableLines, solutionName, flattenedSolution, scopeToSolution, scopes, forms);
		}

		scopes.sort((a, b) -> a.name.compareTo(b.name));
		forms.sort((a, b) -> a.name.compareTo(b.name));

		// ---- summary ----
		int totalCovered = 0, totalUncovered = 0;
		for (ScopeEntry se : scopes)
		{
			for (FunctionEntry fe : se.functions)
			{
				totalCovered += fe.coveredLines.size();
				totalUncovered += fe.uncoveredLines.size();
			}
		}
		for (ScopeEntry se : forms)
		{
			for (FunctionEntry fe : se.functions)
			{
				totalCovered += fe.coveredLines.size();
				totalUncovered += fe.uncoveredLines.size();
			}
		}

		sb.append("  \"summary\": { \"coveredLines\": ").append(totalCovered)
			.append(", \"uncoveredLines\": ").append(totalUncovered).append(" },\n");

		// ---- scopes array ----
		sb.append("  \"scopes\": ");
		appendScopeArray(sb, scopes);
		sb.append(",\n");

		// ---- forms array ----
		sb.append("  \"forms\": ");
		appendScopeArray(sb, forms);
		sb.append("\n");

		sb.append("}\n");
		return sb.toString();
	}

	/**
	 * Builds the scope and form entries from the hits per source (SVY-21638). A function of a scope is attributed to the
	 * solution its source belongs to ({@link #resolveSourceSolution(String, String, FlattenedSolution)}); only when the
	 * source does not tell, to the solution that declares the method (globals) or the scope, and else to the active
	 * solution. A form keeps the solution that declares the form, as form names are unique. The reachable lines of a
	 * function are taken from the source it was compiled from, so never from the file of another solution.
	 */
	private static void collectBySource(
		Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> lineNumbersBySource,
		Map<String, Map<String, Set<Integer>>> reachableLines, String activeSolutionName, FlattenedSolution flattenedSolution,
		Map<String, String> scopeToSolution, List<ScopeEntry> scopes, List<ScopeEntry> forms)
	{
		for (Map.Entry<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> typeEntry : lineNumbersBySource.entrySet())
		{
			boolean isForm = "forms".equals(typeEntry.getKey());
			for (Map.Entry<String, Map<String, Map<String, Map<Integer, Integer>>>> scopeEntry : typeEntry.getValue().entrySet())
			{
				String scopeName = scopeEntry.getKey();
				if (EXCLUDED_SOURCES.contains(scopeName)) continue;
				// coverage is about production files: skip test scopes and test forms (live repository only, no marker means production)
				if (isForm ? isTestForm(flattenedSolution, scopeName) : isTestScope(flattenedSolution, scopeName)) continue;
				String formSolution = isForm ? resolveFormSolution(flattenedSolution, scopeName, activeSolutionName) : null;

				// declaring solution -> function name -> line -> hits, and -> function name -> reachable lines
				Map<String, Map<String, Map<Integer, Integer>>> hitsBySolution = new TreeMap<>();
				Map<String, Map<String, Set<Integer>>> reachableBySolution = new HashMap<>();
				for (Map.Entry<String, Map<String, Map<Integer, Integer>>> sourceEntry : scopeEntry.getValue().entrySet())
				{
					String sourceName = sourceEntry.getKey();
					String sourceSolution = isForm ? formSolution : resolveSourceSolution(sourceName, scopeName, flattenedSolution);
					Map<String, Set<Integer>> reachableForSource = reachableLines != null ? reachableLines.get(sourceName) : null;
					for (Map.Entry<String, Map<Integer, Integer>> funcEntry : sourceEntry.getValue().entrySet())
					{
						String funcName = funcEntry.getKey();
						if (EXCLUDED_SOURCES.contains(funcName)) continue;
						String declaring = sourceSolution != null ? sourceSolution
							: resolveScopeFunctionSolution(flattenedSolution, scopeToSolution, scopeName, funcName, sourceName, activeSolutionName);
						Map<Integer, Integer> hits = hitsBySolution.computeIfAbsent(declaring, k -> new HashMap<>())
							.computeIfAbsent(funcName, k -> new HashMap<>());
						funcEntry.getValue().forEach((line, count) -> hits.merge(line, count, Integer::sum));
						Set<Integer> reachable = reachableForSource != null ? reachableForSource.get(funcName) : null;
						if (reachable != null)
						{
							reachableBySolution.computeIfAbsent(declaring, k -> new HashMap<>())
								.computeIfAbsent(funcName, k -> new TreeSet<>()).addAll(reachable);
						}
					}
				}

				for (Map.Entry<String, Map<String, Map<Integer, Integer>>> solutionEntry : hitsBySolution.entrySet())
				{
					Map<String, Set<Integer>> reachableForSolution = reachableBySolution.getOrDefault(solutionEntry.getKey(), Map.of());
					List<FunctionEntry> functions = new ArrayList<>();
					for (Map.Entry<String, Map<Integer, Integer>> funcEntry : solutionEntry.getValue().entrySet())
					{
						Set<Integer> hitLines = funcEntry.getValue().keySet();
						List<Integer> coveredList = new ArrayList<>(new TreeSet<>(hitLines));
						List<Integer> uncoveredList = new ArrayList<>();
						for (Integer line : reachableForSolution.getOrDefault(funcEntry.getKey(), Set.of()))
						{
							if (!hitLines.contains(line)) uncoveredList.add(line);
						}
						Collections.sort(uncoveredList);
						functions.add(new FunctionEntry(funcEntry.getKey(), coveredList, uncoveredList));
					}
					functions.sort((a, b) -> a.name.compareTo(b.name));
					(isForm ? forms : scopes).add(new ScopeEntry(scopeName, solutionEntry.getKey(), functions));
				}
			}
		}
	}

	private static boolean isTestForm(FlattenedSolution flattenedSolution, String formName)
	{
		return flattenedSolution != null && PersistHelper.isTestPersist(flattenedSolution.getForm(formName));
	}

	private static boolean isTestScope(FlattenedSolution flattenedSolution, String scopeName)
	{
		Collection<Pair<String, IRootObject>> scopes = flattenedSolution != null ? flattenedSolution.getScopes() : null;
		if (scopes == null) return false;
		for (Pair<String, IRootObject> scope : scopes)
		{
			if (scope != null && scopeName.equals(scope.getLeft()) && scope.getRight() instanceof Solution solution &&
				PersistHelper.isTestScope(solution, scopeName))
			{
				return true;
			}
		}
		return false;
	}

	/**
	 * Returns the solution a source of a scope belongs to, from the source name Rhino reports for it, or null when the
	 * source does not tell (SVY-21638):
	 * <ul>
	 * <li>a method: "&lt;solution&gt;/scopes/&lt;scope&gt;/&lt;method&gt;" (see ScriptEngine.compileFunction)</li>
	 * <li>the initializer of a variable of a solution read from files, like "var cb = function(){}": the path of the file,
	 * ".../&lt;solution&gt;/&lt;scope&gt;.js"</li>
	 * <li>the initializer of a variable of a solution that was not read from files (an imported solution): only the variable
	 * name, which is then looked up in the scope</li>
	 * </ul>
	 * Only names of solutions of the flattened solution (the active solution and its modules) are accepted.
	 *
	 * @param sourceName the source name, as in {@link JSUnitDebugger#getLineNumbersBySource()}
	 * @param scopeName the scope the code ran in, like "globals"
	 */
	public static String resolveSourceSolution(String sourceName, String scopeName, FlattenedSolution flattenedSolution)
	{
		if (sourceName == null || scopeName == null || flattenedSolution == null) return null;
		String[] names = flattenedSolution.getSolutionNames();
		if (names == null) return null;
		Set<String> solutionNames = new HashSet<>(Arrays.asList(names));
		String path = sourceName.replace('\\', '/');
		String[] segments = path.split("/");
		if (segments.length >= 4 && "scopes".equals(segments[1]) && scopeName.equals(segments[2]) && solutionNames.contains(segments[0]))
		{
			return segments[0];
		}
		if (segments.length >= 2 && path.endsWith('/' + scopeName + ".js") && solutionNames.contains(segments[segments.length - 2]))
		{
			return segments[segments.length - 2];
		}
		if (segments.length == 1)
		{
			ScriptVariable variable = flattenedSolution.getScriptVariable(scopeName, sourceName);
			if (variable != null && variable.getRootObject() instanceof Solution declaring) return declaring.getName();
		}
		return null;
	}

	/**
	 * Resolves the declaring solution of a function of a scope whose source does not tell it: the solution that declares
	 * the global method, else the solution that declares the scope, else the active solution (a warning is logged).
	 */
	private static String resolveScopeFunctionSolution(FlattenedSolution flattenedSolution, Map<String, String> scopeToSolution, String scopeName,
		String funcName, String sourceName, String activeSolutionName)
	{
		ScriptMethod sm = flattenedSolution.getScriptMethod(scopeName, funcName);
		if (sm != null && sm.getRootObject() instanceof Solution declaring) return declaring.getName();
		if (!ScriptVariable.GLOBAL_SCOPE.equals(scopeName) && scopeToSolution.containsKey(scopeName)) return scopeToSolution.get(scopeName);
		ServoyLog.logWarning("JSUnit coverage: could not resolve declaring solution for function '" + funcName + "' of scope '" + scopeName +
			"' (source '" + sourceName + "'), attributing it to the active solution '" + activeSolutionName + "'.", null);
		return activeSolutionName;
	}

	/**
	 * Builds a scope-name &rarr; declaring-solution-name map once per {@link #buildJson} call from
	 * {@link FlattenedSolution#getScopes()} (each {@link Pair}'s left is the scope name, its right the declaring
	 * {@link IRootObject}/{@link Solution}). Named scopes are 1:1 with a single declaring solution, so there is no
	 * collision. Returns an empty map when no flattened solution is available.
	 */
	private static Map<String, String> buildScopeToSolutionMap(FlattenedSolution flattenedSolution)
	{
		Map<String, String> map = new HashMap<>();
		if (flattenedSolution == null) return map;
		Collection<Pair<String, IRootObject>> scopes = flattenedSolution.getScopes();
		if (scopes == null) return map;
		for (Pair<String, IRootObject> scope : scopes)
		{
			if (scope == null) continue;
			String scopeName = scope.getLeft();
			IRootObject rootObject = scope.getRight();
			if (scopeName != null && rootObject instanceof Solution declaring)
			{
				map.put(scopeName, declaring.getName());
			}
		}
		return map;
	}

	/**
	 * Resolves the declaring solution of a form via {@link FlattenedSolution#getForm(String)} and
	 * {@link Form#getRootObject()}. Falls back to the active solution name and logs a warning when the form or its
	 * declaring solution cannot be resolved, so no coverage is dropped.
	 */
	private static String resolveFormSolution(FlattenedSolution flattenedSolution, String formName, String activeSolutionName)
	{
		if (flattenedSolution != null)
		{
			Form form = flattenedSolution.getForm(formName);
			if (form != null && form.getRootObject() instanceof Solution declaring)
			{
				return declaring.getName();
			}
		}
		ServoyLog.logWarning("JSUnit coverage: could not resolve declaring solution for form '" + formName +
			"', attributing it to the active solution '" + activeSolutionName + "'.", null);
		return activeSolutionName;
	}

	private static void appendScopeArray(StringBuilder sb, List<ScopeEntry> entries)
	{
		sb.append("[\n");
		for (int i = 0; i < entries.size(); i++)
		{
			ScopeEntry se = entries.get(i);
			sb.append("    {\n");
			sb.append("      \"name\": ").append(jsonString(se.name)).append(",\n");
			sb.append("      \"solution\": ").append(jsonString(se.solution)).append(",\n");
			sb.append("      \"functions\": [\n");
			for (int j = 0; j < se.functions.size(); j++)
			{
				FunctionEntry fe = se.functions.get(j);
				sb.append("        {\n");
				sb.append("          \"name\": ").append(jsonString(fe.name)).append(",\n");
				sb.append("          \"coveredLines\": ").append(intListJson(fe.coveredLines)).append(",\n");
				sb.append("          \"uncoveredLines\": ").append(intListJson(fe.uncoveredLines)).append("\n");
				sb.append("        }");
				if (j < se.functions.size() - 1) sb.append(",");
				sb.append("\n");
			}
			sb.append("      ]\n");
			sb.append("    }");
			if (i < entries.size() - 1) sb.append(",");
			sb.append("\n");
		}
		sb.append("  ]");
	}

	private static String jsonString(String s)
	{
		if (s == null) return "null";
		return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
	}

	private static String intListJson(List<Integer> list)
	{
		if (list == null || list.isEmpty()) return "[]";
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < list.size(); i++)
		{
			if (i > 0) sb.append(", ");
			sb.append(list.get(i));
		}
		sb.append("]");
		return sb.toString();
	}

	// ---- simple data holders ----

	private static class ScopeEntry
	{
		final String name;
		/** Name of the {@link Solution} (active/main solution or a module) that declares this scope or form. */
		final String solution;
		final List<FunctionEntry> functions;

		ScopeEntry(String name, String solution, List<FunctionEntry> functions)
		{
			this.name = name;
			this.solution = solution;
			this.functions = functions;
		}
	}

	private static class FunctionEntry
	{
		final String name;
		final List<Integer> coveredLines;
		final List<Integer> uncoveredLines;

		FunctionEntry(String name, List<Integer> coveredLines, List<Integer> uncoveredLines)
		{
			this.name = name;
			this.coveredLines = coveredLines;
			this.uncoveredLines = uncoveredLines;
		}
	}
}
