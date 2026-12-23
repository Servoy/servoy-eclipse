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

package com.servoy.eclipse.core;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.ngpackages.NGPackageManager;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.core.tests.utils.ScriptParserPreferences;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.PersistHelper;

/**
 * SVY-21490: {@link ServoyModel#refreshGlobalScopes(boolean)} puts the test scope names of each active project (ServoyProject.getTestScopeNames())
 * into the real and the editing solution, next to the scope names, and fires SCOPE_NAMES_CHANGED when only the test scopes changed. A real
 * ServoyModel with mocked workspace, workbench and web packages (as in ServoyModelChangesTest); the projects are mocks over real solutions.
 */
@SuppressWarnings("restriction")
class ServoyModelTestScopesTest
{
	private MockedStatic<ResourcesPlugin> resourcesPlugin;
	private MockedStatic<PlatformUI> platformUI;
	private MockedStatic<ResourceProvider> resourceProvider;
	private MockedConstruction<NGPackageManager> packageManagers;
	private ScriptParserPreferences preferences;
	private TestModel model;
	private final List<Integer> updates = new ArrayList<>();

	private Solution solution;
	private Solution editingSolution;
	private ServoyProject project;

	/** the model with one active (module) project */
	private static class TestModel extends ServoyModel
	{
		ServoyProject[] modules = new ServoyProject[0];

		void activeProject(ServoyProject p)
		{
			activeProject = p;
		}

		@Override
		public ServoyProject[] getModulesOfActiveProject()
		{
			return modules;
		}
	}

	@BeforeEach
	void setUp() throws Exception
	{
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(mock(Workspace.class, RETURNS_DEEP_STUBS));
		platformUI = mockStatic(PlatformUI.class, RETURNS_DEEP_STUBS);
		resourceProvider = mockStatic(ResourceProvider.class);
		resourceProvider.when(ResourceProvider::getDefaultPackageNames).thenReturn(Set.of());
		packageManagers = mockConstruction(NGPackageManager.class);
		preferences = new ScriptParserPreferences();
		model = new TestModel();

		solution = CoreTestSolution.newSolution("sol");
		editingSolution = CoreTestSolution.newSolution("sol");
		project = mock(ServoyProject.class);
		when(project.getSolution()).thenReturn(solution);
		when(project.getEditingSolution()).thenReturn(editingSolution);
		when(project.getDeveloperProjects()).thenReturn(List.of());
		model.activeProject(project);
		model.modules = new ServoyProject[] { project };
		model.addActiveProjectListener(new IActiveProjectListener.ActiveProjectListener()
		{
			@Override
			public void activeProjectUpdated(ServoyProject activeProject, int updateInfo)
			{
				updates.add(Integer.valueOf(updateInfo));
			}
		});
	}

	@AfterEach
	void tearDown()
	{
		preferences.close();
		packageManagers.close();
		resourceProvider.close();
		platformUI.close();
		resourcesPlugin.close();
	}

	private void scopes(List<String> all, List<String> tests)
	{
		when(project.getGlobalScopenames()).thenReturn(all);
		when(project.getTestScopeNames()).thenReturn(tests);
	}

	@Test
	@DisplayName("the test scope names are set on the real and on the editing solution, the scope names keep all scopes")
	void testScopeNamesAreSet()
	{
		scopes(List.of("globals", "t1"), List.of("t1"));

		model.refreshGlobalScopes(false);

		assertAll(() -> assertArrayEquals(new String[] { "t1" }, solution.getRuntimeProperty(Solution.TEST_SCOPE_NAMES)),
			() -> assertArrayEquals(new String[] { "t1" }, editingSolution.getRuntimeProperty(Solution.TEST_SCOPE_NAMES)),
			() -> assertArrayEquals(new String[] { "globals", "t1" }, solution.getRuntimeProperty(Solution.SCOPE_NAMES)),
			() -> assertEquals(Boolean.TRUE, Boolean.valueOf(PersistHelper.isTestScope(solution, "t1"))),
			() -> assertEquals(Boolean.FALSE, Boolean.valueOf(PersistHelper.isTestScope(solution, "globals"))));
	}

	@Test
	@DisplayName("a change of only the test scopes fires SCOPE_NAMES_CHANGED, the same names again do not")
	void onlyTestScopesChangedFires()
	{
		scopes(List.of("globals", "t1"), List.of());
		model.refreshGlobalScopes(true);
		updates.clear();

		scopes(List.of("globals", "t1"), List.of("t1"));
		model.refreshGlobalScopes(true);
		assertEquals(List.of(Integer.valueOf(IActiveProjectListener.SCOPE_NAMES_CHANGED)), updates);

		updates.clear();
		model.refreshGlobalScopes(true);
		assertEquals(List.of(), updates, "nothing changed");
	}

	@Test
	@DisplayName("without fireChange nothing is fired, and a project without test scopes gets an empty list")
	void noFireAndEmptyList()
	{
		scopes(List.of("globals"), List.of());

		model.refreshGlobalScopes(false);

		assertAll(() -> assertEquals(List.of(), updates),
			() -> assertArrayEquals(new String[0], solution.getRuntimeProperty(Solution.TEST_SCOPE_NAMES)),
			() -> assertArrayEquals(new String[0], editingSolution.getRuntimeProperty(Solution.TEST_SCOPE_NAMES)));
	}
}
