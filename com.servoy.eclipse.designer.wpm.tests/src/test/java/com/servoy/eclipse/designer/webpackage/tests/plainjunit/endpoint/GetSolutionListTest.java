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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IActiveProjectListener;
import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.designer.webpackage.endpoint.GetSolutionList;
import com.servoy.eclipse.designer.webpackage.endpoint.WebPackageManagerEndpoint;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;

/**
 * {@link GetSolutionList}: the web package manager lists the active solution and its modules, registers itself as active project listener
 * and pushes a new list to the page when the active solution or its modules change. The developer model and the endpoint are mocks.
 */
class GetSolutionListTest
{
	private MockedStatic<ServoyModelFinder> finderStatic;
	private IDeveloperServoyModel model;
	private WebPackageManagerEndpoint endpoint;
	private GetSolutionList service;

	@BeforeEach
	void setUp()
	{
		model = mock(IDeveloperServoyModel.class);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		endpoint = mock(WebPackageManagerEndpoint.class);
		// the seam: the real lookup would start the ServoyModel of the developer
		service = new GetSolutionList(endpoint)
		{
			@Override
			protected IDeveloperServoyModel getDeveloperServoyModel()
			{
				return model;
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private static ServoyProject project(String name)
	{
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		when(metaData.getName()).thenReturn(name);
		Solution solution = mock(Solution.class);
		when(solution.getName()).thenReturn(name);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getSolutionMetaData()).thenReturn(metaData);
		when(project.getSolution()).thenReturn(solution);
		return project;
	}

	@Test
	@DisplayName("the list holds the names of the active solution and its modules in the model's order; the service listens until disposed")
	void listAndListener()
	{
		ServoyProject[] modules = { project("main"), project("mod1"), project("mod2") };
		when(model.getModulesOfActiveProject()).thenReturn(modules);

		String list = service.executeMethod(new JSONObject()).toString();
		service.dispose();

		assertAll(() -> assertEquals("[\"main\",\"mod1\",\"mod2\"]", list), () -> verify(model).addActiveProjectListener(service),
			() -> verify(model).removeActiveProjectListener(service));
	}

	@Test
	@DisplayName("a new active solution or changed modules send the list to the page; the import placeholder and other updates do not")
	void pushesList()
	{
		ServoyProject[] modules = { project("main") };
		when(model.getModulesOfActiveProject()).thenReturn(modules);

		service.activeProjectChanged(project("import_placeholder"));
		service.activeProjectChanged(null);
		service.activeProjectUpdated(project("main"), IActiveProjectListener.RESOURCES_UPDATED_ON_ACTIVE_PROJECT);
		verify(endpoint, never()).send(org.mockito.ArgumentMatchers.anyString());

		service.activeProjectChanged(project("main"));
		service.activeProjectUpdated(project("main"), IActiveProjectListener.MODULES_UPDATED);

		ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
		verify(endpoint, Mockito.times(2)).send(sent.capture());
		JSONObject message = new JSONObject(sent.getValue());
		assertAll(() -> assertEquals(GetSolutionList.GET_SOLUTION_LIST_METHOD, message.getString("method")),
			() -> assertEquals("[\"main\"]", message.getJSONArray("result").toString()));
	}
}
