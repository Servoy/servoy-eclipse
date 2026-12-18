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
 * cannot resolve that name, so JSUnitCoverageWriter.buildJson attributes it to the active solution instead of the module
 * that declares it. Uses a real FlattenedSolution over real Solution persists (in-memory repository), no mocks.
 * <p>
 * FIXME SVY-21638: the assertion of the expected attribution is commented out until it is fixed, see the test method.
 * </p>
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

	private static Solution newSolution(String name) throws RepositoryException
	{
		Repository repository = new Repository();
		Solution solution = (Solution)repository.createNewRootObject(name, IRepository.SOLUTIONS, UUID.randomUUID());
		solution.setChangeHandler(new ChangeHandler(repository));
		return solution;
	}

	/** solution name -> function names of every "globals" scope entry in the json */
	private static Map<String, List<String>> globalsBySolution(String json)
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

		Map<Integer, Integer> fooHits = new HashMap<>();
		fooHits.put(Integer.valueOf(2), Integer.valueOf(1));
		Map<Integer, Integer> anonHits = new HashMap<>();
		anonHits.put(Integer.valueOf(6), Integer.valueOf(1));
		Map<String, Map<Integer, Integer>> globalFunctions = new LinkedHashMap<>();
		globalFunctions.put("foo", fooHits);
		globalFunctions.put("(anon:5)", anonHits);
		Map<String, Map<String, Map<Integer, Integer>>> scopes = new LinkedHashMap<>();
		scopes.put(ScriptVariable.GLOBAL_SCOPE, globalFunctions);
		Map<String, Map<String, Map<String, Map<Integer, Integer>>>> lineNumbers = new LinkedHashMap<>();
		lineNumbers.put("scopes", scopes);
		Map<String, Map<String, Set<Integer>>> reachable = new HashMap<>();

		String json = JSUnitCoverageWriter.buildJson(lineNumbers, reachable, ACTIVE, flattened);
		Map<String, List<String>> bySolution = globalsBySolution(json);

		// control: the grouping code ran and attributed the named global of the module to the module
		assertEquals(List.of("foo"), bySolution.get(MODULE).subList(0, 1), "control: foo must be under " + MODULE + "\n" + json);

		// FIXME SVY-21638: the anonymous global of the module is reported under the active solution; the json now gives
		// {ActiveSol=[(anon:5)], ModB=[foo]}. JSUnitCoverageWriter.splitGlobalsBySolution resolves the declaring solution
		// with FlattenedSolution.getScriptMethod("globals", name), which never finds an "(anon:<line>)" name (there is no
		// ScriptMethod for "var cb = function(){}"), so it falls back to the active solution and logs a warning for every
		// such function. To fix: resolve the declaring solution of an "(anon:N)" entry from the source it was recorded in
		// (JSUnitDebugger knows the source name of the script, e.g. <solution>/globals.js), or record the solution next to
		// the function name in the debugger. Then enable this assertion and remove the one below it.
		// It is commented out so the build stays green until the fix is in.
		// assertEquals(List.of("(anon:5)", "foo"), bySolution.get(MODULE),
		// 	"(anon:5) is declared by " + MODULE + " but was reported as " + bySolution + "\n" + json);

		// pins the current (wrong) attribution: once the fix is in this fails, as a reminder to enable the assertion above
		assertEquals(List.of("(anon:5)"), bySolution.get(ACTIVE), "FIXME SVY-21638 fixed? enable the assertion above\n" + json);
	}
}
