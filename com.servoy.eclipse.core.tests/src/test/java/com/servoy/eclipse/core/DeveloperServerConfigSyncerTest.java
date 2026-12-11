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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * Keeps the servers of the developer in line with a changed server configuration: the old server is replaced by the new one,
 * a change of state is reported and the active solution is built again.
 */
class DeveloperServerConfigSyncerTest
{
	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private int proxyUpdates;

	private final DeveloperServerConfigSyncer syncer = new DeveloperServerConfigSyncer()
	{
		@Override
		void updateActiveSolutionServerProxies()
		{
			proxyUpdates++;
		}
	};

	@BeforeEach
	void setUp()
	{
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
		ServoyModelManager.setModelForTests(model);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		ApplicationServerRegistry.destroy();
	}

	private static ServerConfig config(boolean enabled)
	{
		return new ServerConfig.Builder().setServerName("crm").setServerUrl("jdbc:postgresql://localhost/crm").setDriver("org.postgresql.Driver")
			.setEnabled(enabled).build();
	}

	private IServerInternal server(ServerConfig config, int state, boolean valid)
	{
		IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		when(Integer.valueOf(server.getState())).thenReturn(Integer.valueOf(state));
		when(Boolean.valueOf(server.isValid())).thenReturn(Boolean.valueOf(valid));
		return server;
	}

	@Test
	void aNewServerIsCreatedAndTheActiveSolutionIsBuilt()
	{
		ServerConfig config = config(true);

		syncer.serverConfigurationChanged(null, config);

		verify(serverManager).createServer(config);
		verify(serverManager, never()).deleteServer(config);
		assertEquals(0, proxyUpdates);
		verify(model).buildActiveProjectsInJob();
	}

	@Test
	void aDeletedServerIsRemovedFromTheSolutions()
	{
		ServerConfig config = config(true);

		syncer.serverConfigurationChanged(config, null);

		verify(serverManager).deleteServer(config);
		assertEquals(1, proxyUpdates);
		verify(model).buildActiveProjectsInJob();
	}

	@Test
	void aServerThatIsNoLongerValidReportsItsNewStateAndFlushesTheCachedData()
	{
		ServerConfig oldConfig = config(true);
		ServerConfig newConfig = config(true);
		IServerInternal oldServer = server(oldConfig, 1, true);
		IServerInternal newServer = server(newConfig, 2, false);
		when(serverManager.getServer("crm", false, false)).thenReturn((IServer)oldServer);
		when(serverManager.createServer(newConfig)).thenReturn((IServer)newServer);

		syncer.serverConfigurationChanged(oldConfig, newConfig);

		verify(newServer).fireStateChanged(1, 2);
		verify(model).flushAllCachedData();
		verify(model).buildActiveProjectsInJob();
	}

	@Test
	void aDisabledServerAlsoFlushesTheCachedData()
	{
		ServerConfig oldConfig = config(true);
		ServerConfig newConfig = config(false);
		IServerInternal oldServer = server(oldConfig, 1, true);
		IServerInternal newServer = server(newConfig, 2, true);
		when(serverManager.getServer("crm", false, false)).thenReturn((IServer)oldServer);
		when(serverManager.createServer(newConfig)).thenReturn((IServer)newServer);

		syncer.serverConfigurationChanged(oldConfig, newConfig);

		verify(model).flushAllCachedData();
	}

	@Test
	void aServerThatWasAlreadyInvalidOrKeepsItsStateFlushesNothing()
	{
		ServerConfig oldConfig = config(true);
		ServerConfig newConfig = config(true);
		IServerInternal invalidServer = server(oldConfig, 1, false);
		when(serverManager.getServer("crm", false, false)).thenReturn((IServer)invalidServer);
		IServerInternal newServer = server(newConfig, 2, false);
		when(serverManager.createServer(newConfig)).thenReturn((IServer)newServer);

		syncer.serverConfigurationChanged(oldConfig, newConfig);

		verify(newServer).fireStateChanged(1, 2);
		verify(model, never()).flushAllCachedData();

		IServerInternal sameState = server(newConfig, 1, false);
		IServerInternal validServer = server(oldConfig, 1, true);
		when(serverManager.getServer("crm", false, false)).thenReturn((IServer)validServer);
		when(serverManager.createServer(newConfig)).thenReturn((IServer)sameState);

		syncer.serverConfigurationChanged(oldConfig, newConfig);

		verify(sameState, never()).fireStateChanged(anyInt(), anyInt());
		verify(model, never()).flushAllCachedData();
	}
}
