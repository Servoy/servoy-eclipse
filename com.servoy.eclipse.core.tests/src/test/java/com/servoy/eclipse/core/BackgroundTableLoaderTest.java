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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.ServerSettings;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The background loading of the table lists of the servers and of the tables the active solution uses, with mocked
 * servers and a real solution; the loader runs in the test thread instead of a job.
 */
class BackgroundTableLoaderTest
{
	private static final IValidateName NO_CHECK = (name, skip, context, sqlRelated) -> {
	};

	/** a loader that runs right away in the test thread when it would schedule its job */
	private static final class DirectLoader extends BackgroundTableLoader
	{
		int jobs;

		@Override
		void runInJob(int delayBeforeStart)
		{
			jobs++;
			run();
		}
	}

	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
	private final DataModelManager dmm = mock(DataModelManager.class);
	private final List<String> loaded = new ArrayList<>();

	@BeforeEach
	void setUp()
	{
		ServoyModelManager.setModelForTests(model);
		when(model.getDataModelManager()).thenReturn(dmm);
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		ApplicationServerRegistry.destroy();
	}

	private IServer server(String name, boolean valid) throws Exception
	{
		IServer server = mock(IServer.class, withSettings().extraInterfaces(IServerInternal.class));
		when(server.getSettings()).thenReturn(ServerSettings.DEFAULT);
		when(Boolean.valueOf(server.isValid())).thenReturn(Boolean.valueOf(valid));
		when(server.getTableAndViewNames(false)).thenAnswer(invocation -> {
			loaded.add(name);
			return List.of();
		});
		when(serverManager.getServer(name, true, false)).thenReturn(server);
		when(serverManager.getServer(name, true, true)).thenReturn(server);
		return server;
	}

	private ServoyProject activeSolutionUsing(String... dataSources) throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		int i = 0;
		for (String dataSource : dataSources)
		{
			solution.createNewForm(NO_CHECK, null, "form" + i++, dataSource, false, new Dimension(10, 10));
		}
		ServoyProject project = mock(ServoyProject.class);
		when(project.getSolution()).thenReturn(solution);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { project });
		return project;
	}

	@Test
	void theRepositoryServerIsLoadedFirst() throws Exception
	{
		when(serverManager.getServerNames(true, false, false, false)).thenReturn(new String[] { "example_data", "crm", IServer.REPOSITORY_SERVER });
		server("example_data", true);
		server("crm", true);
		server(IServer.REPOSITORY_SERVER, true);

		new DirectLoader().run();

		assertEquals(List.of(IServer.REPOSITORY_SERVER, "crm", "example_data"), loaded);
		verify(model, never()).buildActiveProjectsInJob();
	}

	@Test
	void serversWithClientOnlyConnectionsAreNotLoaded() throws Exception
	{
		when(serverManager.getServerNames(true, false, false, false)).thenReturn(new String[] { "crm", "client_only" });
		server("crm", true);
		IServer clientOnly = server("client_only", true);
		when(clientOnly.getSettings()).thenReturn(new ServerSettings(false, null, null, Boolean.TRUE));

		new DirectLoader().run();

		assertEquals(List.of("crm"), loaded);
	}

	@Test
	void anInvalidServerIsFlaggedAndTheActiveSolutionIsBuiltForItsMarkers() throws Exception
	{
		when(serverManager.getServerNames(true, false, false, false)).thenReturn(new String[] { "down", "broken" });
		IServer down = server("down", false);
		doThrow(new Exception("no connection")).when((IServerInternal)down).testConnection(0);
		IServer broken = server("broken", false);
		when(broken.getTableAndViewNames(false)).thenThrow(new RuntimeException("bad metadata"));

		new DirectLoader().run();

		verify((IServerInternal)down).flagInvalid();
		verify((IServerInternal)broken).flagInvalid();
		verify(model, times(1)).buildActiveProjectsInJob();
	}

	@Test
	void theTablesOfTheActiveSolutionAreLoadedWhenItBecomesActive() throws Exception
	{
		when(serverManager.getServerNames(true, false, false, false)).thenReturn(new String[] { "example_data" });
		IServer exampleData = server("example_data", true);
		ITable orders = mock(ITable.class);
		when(exampleData.getTable("orders")).thenReturn(orders);
		when(exampleData.getTable("customers")).thenReturn(orders);
		ServoyProject project = activeSolutionUsing("db:/example_data/orders", "db:/example_data/customers");
		DirectLoader loader = new DirectLoader();

		loader.activeProjectChanged(project);

		assertEquals(1, loader.jobs);
		verify(exampleData).getTable("orders");
		verify(exampleData).getTable("customers");
		verify(model, never()).buildActiveProjectsInJob();
	}

	@Test
	void aMissingTableWithADbiFileGetsAMarkerAndTheSolutionIsBuilt() throws Exception
	{
		when(serverManager.getServerNames(true, false, false, false)).thenReturn(new String[] { "example_data" });
		IServer exampleData = server("example_data", true);
		IFile dbi = mock(IFile.class);
		when(Boolean.valueOf(dbi.exists())).thenReturn(Boolean.TRUE);
		when(dmm.getDBIFile("db:/example_data/orders")).thenReturn(dbi);
		ServoyProject project = activeSolutionUsing("db:/example_data/orders");

		new DirectLoader().activeProjectChanged(project);

		verify(exampleData).getTable("orders");
		verify(dmm).updateMarkerStatesForMissingTable(null, "example_data", "orders");
		verify(model).buildActiveProjectsInJob();
	}

	@Test
	void aTableOfAServerThatIsNotThereOrFailsIsMissing() throws Exception
	{
		when(serverManager.getServerNames(true, false, false, false)).thenReturn(new String[] { "example_data" });
		IServer exampleData = server("example_data", true);
		when(exampleData.getTable("orders")).thenThrow(new RuntimeException("timeout"));
		ServoyProject project = activeSolutionUsing("db:/example_data/orders", "db:/unknown/things");

		new DirectLoader().activeProjectChanged(project);

		verify((IServerInternal)exampleData).flagInvalid();
		verify(model).buildActiveProjectsInJob();
		verify(dmm, never()).updateMarkerStatesForMissingTable(org.mockito.ArgumentMatchers.any(), anyString(), anyString());
	}

	@Test
	void theTableListsAreLoadedOnlyOnce() throws Exception
	{
		when(serverManager.getServerNames(true, false, false, false)).thenReturn(new String[] { "crm" });
		server("crm", true);
		DirectLoader loader = new DirectLoader();

		loader.run();
		loader.run();

		assertEquals(List.of("crm"), loaded);
	}

	@Test
	void noActiveSolutionLoadsNoTables() throws Exception
	{
		when(serverManager.getServerNames(true, false, false, false)).thenReturn(new String[0]);
		DirectLoader loader = new DirectLoader();

		loader.activeProjectChanged(null);

		assertEquals(1, loader.jobs);
		verify(model, never()).getModulesOfActiveProject();
		verify(serverManager, never()).getServer(anyString(), anyBoolean(), org.mockito.ArgumentMatchers.eq(true));
	}

	@Test
	void theLoaderNeverBlocksAProjectChange()
	{
		org.junit.jupiter.api.Assertions.assertTrue(new BackgroundTableLoader().activeProjectWillChange(null, null));
	}
}
