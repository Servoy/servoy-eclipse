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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.jsunit.runner.JSUnitCoverageWriter;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.AbstractRepository;
import com.servoy.j2db.persistence.ChangeHandler;
import com.servoy.j2db.persistence.ContentSpec;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.RootObjectMetaData;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.StaticContentSpecLoader;
import com.servoy.j2db.util.UUID;

/**
 * Peer review proof for SVY-21638 (Mockito free): the coverage debugger names an unnamed function declared in the
 * globals of a module (<code>var cb = function(){}</code>) <code>(anon:&lt;line&gt;)</code>. FlattenedSolution.getScriptMethod
 * cannot resolve that name, so JSUnitCoverageWriter.buildJson takes the solution from the source the function was
 * compiled from, and attributes it to the module that declares it. Uses a real FlattenedSolution over real Solution
 * persists (in-memory repository), no mocks.
 */
public class JSUnitCoverageWriterAnonGlobalAttributionProofTest
{
	private static final String ACTIVE = "ActiveSol";
	private static final String MODULE = "ModB";

	/** in-memory repository so real solutions with a change handler can be created (same as CoreTestSolution) */
	private static final class Repository extends AbstractRepository
	{
		private RootObjectMetaData metaData;
		private IRootObject rootObject;

		Repository()
		{
			super(null);
		}

		@Override
		public IRootObject createNewRootObject(String name, int objectTypeId, UUID uuid) throws RepositoryException
		{
			metaData = createRootObjectMetaData(uuid, name, objectTypeId, 1, 1);
			rootObject = createRootObject(metaData);
			return rootObject;
		}

		@Override
		protected Collection<RootObjectMetaData> loadRootObjectMetaDatas()
		{
			return Arrays.asList(metaData);
		}

		@Override
		protected IRootObject loadRootObject(RootObjectMetaData romd, int releaseNumber)
		{
			return rootObject;
		}

		@Override
		protected ContentSpec loadContentSpec()
		{
			return StaticContentSpecLoader.getContentSpec();
		}

		@Override
		public void setUserProperties(int systemUserId, @SuppressWarnings("rawtypes") Map props)
		{
		}

		@Override
		public void setRootObjectActiveRelease(UUID rootObjectId, int releaseNumber)
		{
		}

		@Override
		public long[] getActiveRootObjectsLastModified(UUID[] rootObjectIds)
		{
			return null;
		}

		@Override
		public byte[] getMediaBlob(int blob_id)
		{
			return null;
		}

		@Override
		public Properties getUserProperties(int user_id)
		{
			return null;
		}

		@Override
		public void restoreObjectToCurrentRelease(IPersist persist)
		{
		}

		@Override
		public void updateRootObject(IRootObject root)
		{
		}
	}

	static Solution newSolution(String name) throws RepositoryException
	{
		Repository repository = new Repository();
		Solution solution = (Solution)repository.createNewRootObject(name, IRepository.SOLUTIONS, UUID.randomUUID());
		solution.setChangeHandler(new ChangeHandler(repository));
		return solution;
	}

	/** solution name -> function names of every "globals" scope entry in the json */
	static Map<String, List<String>> globalsBySolution(String json)
	{
		Map<String, List<String>> result = new LinkedHashMap<>();
		Pattern entry = Pattern.compile("\"name\": \"globals\",\\s*\"solution\": \"([^\"]*)\",\\s*\"functions\": \\[(.*?)\\n      \\]",
			Pattern.DOTALL);
		Pattern func = Pattern.compile("\"name\": \"([^\"]*)\"");
		Matcher m = entry.matcher(json);
		while (m.find())
		{
			List<String> names = result.computeIfAbsent(m.group(1), k -> new ArrayList<>());
			Matcher f = func.matcher(m.group(2));
			while (f.find())
			{
				names.add(f.group(1));
			}
		}
		return result;
	}

	@Test
	@DisplayName("an (anon:N) global declared by a module is attributed to that module, like a named global of the module")
	public void anonymousGlobalOfModuleIsAttributedToTheModule() throws Exception
	{
		Solution active = newSolution(ACTIVE);
		Solution module = newSolution(MODULE);
		active.setModulesNames(MODULE);
		// the module declares the named global "foo"; "(anon:5)" is how JSUnitDebugger.getCoverageFunctionName names
		// "var cb = function(){}" in the globals of the module: there is no ScriptMethod with that name
		module.createNewGlobalScriptMethod((name, skip, ctx, sql) -> {
			// no name validation needed
		}, ScriptVariable.GLOBAL_SCOPE, "foo");

		FlattenedSolution flattened = new FlattenedSolution()
		{
			{
				setSolutionAndModules(ACTIVE, new Solution[] { active, module });
			}
		};
		// fixture check: the real flattened solution resolves the named global of the module
		assertNotNull(flattened.getScriptMethod(ScriptVariable.GLOBAL_SCOPE, "foo"), "fixture: foo must resolve");

		// the hits per source: ScriptEngine.compileFunction names the source of the method foo
		// "<solution>/scopes/<scope>/<method>", the source of the unnamed function is the globals.js of the module
		String fooSource = MODULE + "/scopes/globals/foo";
		String anonSource = "/ws/" + MODULE + "/globals.js";
		Map<String, Map<Integer, Integer>> fooFunctions = new LinkedHashMap<>();
		fooFunctions.put("foo", new HashMap<>(Map.of(Integer.valueOf(2), Integer.valueOf(1))));
		Map<String, Map<Integer, Integer>> anonFunctions = new LinkedHashMap<>();
		anonFunctions.put("(anon:5)", new HashMap<>(Map.of(Integer.valueOf(6), Integer.valueOf(1))));
		Map<String, Map<String, Map<Integer, Integer>>> sources = new LinkedHashMap<>();
		sources.put(fooSource, fooFunctions);
		sources.put(anonSource, anonFunctions);
		Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> lineNumbers = bySource(sources);
		// the debugger records the reachable lines per source: the globals.js of the module declares the unnamed function
		Map<String, Map<String, Set<Integer>>> reachable = new HashMap<>();
		reachable.put(fooSource, Map.of("foo", Set.of(Integer.valueOf(2))));
		reachable.put(anonSource, Map.of("(anon:5)", Set.of(Integer.valueOf(5), Integer.valueOf(6))));

		String json = JSUnitCoverageWriter.buildJson(lineNumbers, reachable, ACTIVE, flattened);
		Map<String, List<String>> bySolution = globalsBySolution(json);

		// control: the grouping code ran and attributed the named global of the module to the module
		assertTrue(bySolution.get(MODULE) != null && bySolution.get(MODULE).contains("foo"), "control: foo must be under " + MODULE + "\n" + json);

		// the anonymous global of the module is attributed to the module, like the named global "foo" (SVY-21638)
		assertEquals(List.of("(anon:5)", "foo"), bySolution.get(MODULE),
			"(anon:5) is declared by " + MODULE + " but was reported as " + bySolution + "\n" + json);
		assertEquals(null, bySolution.get(ACTIVE), "nothing is declared by the active solution\n" + json);
	}

	@Test
	@DisplayName("an (anon:N) global whose source does not tell the solution stays attributed to the active solution")
	public void anonymousGlobalWithoutSourceStaysWithTheActiveSolution() throws Exception
	{
		Solution active = newSolution(ACTIVE);
		Solution module = newSolution(MODULE);
		active.setModulesNames(MODULE);
		FlattenedSolution flattened = new FlattenedSolution()
		{
			{
				setSolutionAndModules(ACTIVE, new Solution[] { active, module });
			}
		};
		// a source whose name does not tell the solution (and is no variable of the flattened solution)
		Map<String, Map<Integer, Integer>> functions = new LinkedHashMap<>();
		functions.put("(anon:5)", new HashMap<>(Map.of(Integer.valueOf(6), Integer.valueOf(1))));
		Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> lineNumbers = bySource(Map.of("unknownSource", functions));

		// no solution can be derived from the source: same result as before the fix
		Map<String, List<String>> bySolution = globalsBySolution(
			JSUnitCoverageWriter.buildJson(lineNumbers, new HashMap<>(), ACTIVE, flattened));
		assertEquals(List.of("(anon:5)"), bySolution.get(ACTIVE), bySolution.toString());
	}

	@Test
	@DisplayName("the same (anon:N) name in the globals.js of two solutions is reported per solution, not merged")
	public void sameAnonymousNameInTwoSolutionsIsReportedPerSolution() throws Exception
	{
		Solution active = newSolution(ACTIVE);
		Solution module = newSolution(MODULE);
		active.setModulesNames(MODULE);
		FlattenedSolution flattened = new FlattenedSolution()
		{
			{
				setSolutionAndModules(ACTIVE, new Solution[] { active, module });
			}
		};
		// both globals.js declare a function that starts on line 5: the hits are recorded per source, so they stay apart
		String activeSource = "/ws/" + ACTIVE + "/globals.js";
		String moduleSource = "/ws/" + MODULE + "/globals.js";
		Map<String, Map<String, Map<Integer, Integer>>> sources = new LinkedHashMap<>();
		sources.put(activeSource, new LinkedHashMap<>(Map.of("(anon:5)", new HashMap<>(Map.of(Integer.valueOf(6), Integer.valueOf(1))))));
		sources.put(moduleSource, new LinkedHashMap<>(Map.of("(anon:5)", new HashMap<>(Map.of(Integer.valueOf(7), Integer.valueOf(1))))));
		Map<String, Map<String, Set<Integer>>> reachable = new HashMap<>();
		reachable.put(activeSource, Map.of("(anon:5)", Set.of(Integer.valueOf(5), Integer.valueOf(6))));
		reachable.put(moduleSource, Map.of("(anon:5)", Set.of(Integer.valueOf(5), Integer.valueOf(7))));

		String json = JSUnitCoverageWriter.buildJson(bySource(sources), reachable, ACTIVE, flattened);
		Map<String, List<String>> bySolution = globalsBySolution(json);
		assertEquals(List.of("(anon:5)"), bySolution.get(ACTIVE), json);
		assertEquals(List.of("(anon:5)"), bySolution.get(MODULE), json);
		// each solution has the covered and uncovered lines of its own source
		assertTrue(json.contains("\"coveredLines\": [6]"), json);
		assertTrue(json.contains("\"coveredLines\": [7]"), json);
		assertTrue(json.contains("\"uncoveredLines\": [5]"), json);
	}

	/** hits of the globals scope: scopes -> globals -> source name -> function -> line -> hits */
	private static Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> bySource(
		Map<String, Map<String, Map<Integer, Integer>>> sources)
	{
		Map<String, Map<String, Map<String, Map<Integer, Integer>>>> scopes = new LinkedHashMap<>();
		scopes.put(ScriptVariable.GLOBAL_SCOPE, new LinkedHashMap<>(sources));
		Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> lineNumbers = new LinkedHashMap<>();
		lineNumbers.put("scopes", scopes);
		return lineNumbers;
	}
}
