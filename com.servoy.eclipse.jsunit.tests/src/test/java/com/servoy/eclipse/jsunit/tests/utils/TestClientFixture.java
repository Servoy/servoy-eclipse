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
package com.servoy.eclipse.jsunit.tests.utils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.Scriptable;

import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.IApplication;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Table;
import com.servoy.j2db.scripting.IExecutingEnviroment;
import com.servoy.j2db.scripting.SolutionScope;

/**
 * A mocked test client with a loaded solution "sol" whose globals scope has the
 * given test methods, implemented by the given JavaScript object literal
 * (evaluated in a real {@link SolutionScope}, as <code>scopes.globals</code>).
 */
public class TestClientFixture {
	public final IApplication application = mock(IApplication.class);
	public final Solution solution = mock(Solution.class);
	public final FlattenedSolution flattenedSolution = mock(FlattenedSolution.class);
	public final IExecutingEnviroment scriptEngine = mock(IExecutingEnviroment.class);
	public final Map<Object, Object> runtimeProperties = new HashMap<>();
	public SolutionScope solutionScope;

	public TestClientFixture(String globalsCode, String... methodNames) throws RepositoryException {
		doReturn("sol").when(solution).getName();
		doReturn(List.of()).when(solution).getReferencedModules(null);
		doReturn(List.of("globals")).when(solution).getScopeNames();
		List<ScriptMethod> methods = new ArrayList<>();
		for (String name : methodNames) {
			ScriptMethod method = mock(ScriptMethod.class);
			doReturn(name).when(method).getName();
			doReturn("globals").when(method).getScopeName();
			doReturn(solution).when(method).getParent();
			methods.add(method);
		}
		doAnswer(invocation -> methods.iterator()).when(solution).getScriptMethods("globals", true);
		doAnswer(invocation -> List.of().iterator()).when(solution).getForms((Table) null, true);

		doReturn(solution).when(application).getSolution();
		doReturn(flattenedSolution).when(application).getFlattenedSolution();
		doReturn(runtimeProperties).when(application).getRuntimeProperties();
		doReturn(scriptEngine).when(application).getScriptEngine();
		doAnswer(invocation -> {
			((Runnable) invocation.getArgument(0)).run();
			return null;
		}).when(application).invokeAndWait(any());

		newSolutionScope(globalsCode);
	}

	/**
	 * Gives the client a new solution scope (as after a solution reload) with the
	 * given globals implementation.
	 */
	public void newSolutionScope(String globalsCode) {
		Context cx = Context.enter();
		try {
			Scriptable topLevel = cx.initStandardObjects();
			solutionScope = new SolutionScope(topLevel);
			Object globals = cx.evaluateString(solutionScope, "({ globals: " + globalsCode + " })", "sol/globals.js", 1,
					null);
			solutionScope.put("scopes", solutionScope, globals);
			doReturn(solutionScope).when(scriptEngine).getSolutionScope();
		} finally {
			Context.exit();
		}
	}
}
