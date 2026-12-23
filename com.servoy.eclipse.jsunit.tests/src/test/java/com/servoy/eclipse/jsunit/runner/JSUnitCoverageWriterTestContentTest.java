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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

/**
 * SVY-21490: {@link JSUnitCoverageWriter#buildJson} reports the coverage of
 * production files only: test scopes (listed in
 * {@link Solution#TEST_SCOPE_NAMES}) and test forms (marked with
 * {@link Form#TEST_FORM}) are left out of the entries and the summary; without
 * the markers everything is production.
 */
class JSUnitCoverageWriterTestContentTest {
	/**
	 * a scope or form entry: "name" directly followed by "solution" (a function
	 * entry has no solution field)
	 */
	private static final Pattern ENTRY_NAME = Pattern.compile("\\{\\s*\"name\": \"([^\"]+)\",\\s*\"solution\"");
	private static final Pattern SUMMARY = Pattern
			.compile("\"summary\": \\{ \"coveredLines\": (\\d+), \"uncoveredLines\": (\\d+) \\}");

	private Solution solution;
	private FlattenedSolution flattenedSolution;
	private Form testForm;

	@BeforeEach
	void setUp() {
		solution = mock(Solution.class);
		doReturn("sol").when(solution).getName();
		flattenedSolution = mock(FlattenedSolution.class);
		doReturn(List.of(new Pair<String, IRootObject>("utils", solution),
				new Pair<String, IRootObject>("mytests", solution))).when(flattenedSolution).getScopes();
		Form productionForm = mock(Form.class);
		doReturn(solution).when(productionForm).getRootObject();
		doReturn(productionForm).when(flattenedSolution).getForm("pf");
		testForm = mock(Form.class);
		doReturn(solution).when(testForm).getRootObject();
		doReturn(testForm).when(flattenedSolution).getForm("tf");
	}

	private void markTestContent() {
		doReturn(new String[] { "mytests" }).when(solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
		doReturn(Boolean.TRUE).when(testForm).getRuntimeProperty(Form.TEST_FORM);
	}

	/**
	 * one covered line (hit once) per function, under one source per scope or form
	 */
	private static Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> hits() {
		Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> byType = new TreeMap<>();
		byType.put("scopes", new LinkedHashMap<>());
		byType.put("forms", new LinkedHashMap<>());
		add(byType, "scopes", "utils", "format", 3);
		add(byType, "scopes", "mytests", "testFormat", 7);
		add(byType, "forms", "pf", "onShow", 4);
		add(byType, "forms", "tf", "testShow", 9);
		return byType;
	}

	private static void add(Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> byType,
			String type, String scope, String function, int line) {
		Map<Integer, Integer> lines = new LinkedHashMap<>();
		lines.put(Integer.valueOf(line), Integer.valueOf(1));
		Map<String, Map<Integer, Integer>> functions = new LinkedHashMap<>();
		functions.put(function, lines);
		Map<String, Map<String, Map<Integer, Integer>>> sources = new LinkedHashMap<>();
		sources.put("source:" + type + "/" + scope, functions);
		byType.get(type).put(scope, sources);
	}

	private static List<String> entryNames(String json) {
		List<String> names = new ArrayList<>();
		Matcher matcher = ENTRY_NAME.matcher(json);
		while (matcher.find()) {
			names.add(matcher.group(1));
		}
		return names;
	}

	private static String section(String json, String key, String nextKey) {
		int start = json.indexOf("\"" + key + "\":");
		int end = nextKey == null ? json.length() : json.indexOf("\"" + nextKey + "\":");
		return json.substring(start, end);
	}

	private static int coveredLines(String json) {
		Matcher matcher = SUMMARY.matcher(json);
		assertTrue(matcher.find(), json);
		return Integer.parseInt(matcher.group(1));
	}

	@Test
	@DisplayName("test scopes and test forms are left out, production scopes and forms are kept")
	void skipsTestContent() {
		markTestContent();

		String json = JSUnitCoverageWriter.buildJson(hits(), null, "sol", flattenedSolution);

		assertAll(() -> assertEquals(List.of("utils"), entryNames(section(json, "scopes", "forms")), json),
				() -> assertEquals(List.of("pf"), entryNames(section(json, "forms", null)), json),
				() -> assertEquals(2, coveredLines(json), "only the lines of the production files are counted"));
	}

	@Test
	@DisplayName("without the test markers every scope and form is production content and is reported")
	void withoutMarkersEverythingIsProduction() {
		String json = JSUnitCoverageWriter.buildJson(hits(), null, "sol", flattenedSolution);

		assertAll(
				() -> assertEquals(Set.of("utils", "mytests"), Set.copyOf(entryNames(section(json, "scopes", "forms"))),
						json),
				() -> assertEquals(Set.of("pf", "tf"), Set.copyOf(entryNames(section(json, "forms", null))), json),
				() -> assertEquals(4, coveredLines(json)));
	}

	@Test
	@DisplayName("a scope is a test scope only for the solution that declares it, not for another solution listing the same name")
	void testScopeOfOtherSolutionDoesNotCount() {
		Solution module = mock(Solution.class);
		doReturn("mod").when(module).getName();
		doReturn(List.of(new Pair<String, IRootObject>("utils", module),
				new Pair<String, IRootObject>("mytests", solution))).when(flattenedSolution).getScopes();
		markTestContent();
		// "utils" is listed as test scope of sol, but it is declared by the module,
		// which has no test scopes
		doReturn(new String[] { "mytests", "utils" }).when(solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);

		String json = JSUnitCoverageWriter.buildJson(hits(), null, "sol", flattenedSolution);

		assertEquals(List.of("utils"), entryNames(section(json, "scopes", "forms")), json);
	}
}
