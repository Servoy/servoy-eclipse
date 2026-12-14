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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

import net.sourceforge.sqlexplorer.ExplorerException;
import net.sourceforge.sqlexplorer.dbproduct.Alias;
import net.sourceforge.sqlexplorer.dbproduct.AliasManager;
import net.sourceforge.sqlexplorer.plugin.SQLExplorerPlugin;

/**
 * The SQL Explorer aliases of the Servoy servers: one alias per enabled, valid server that logs on by itself and gets its connections
 * from the Servoy server. The SQL Explorer plugin and the servers are mocks.
 */
class SQLExplorerAliasCreatorJobTest
{
	private MockedStatic<SQLExplorerPlugin> plugins;
	private MockedStatic<PlatformUI> platformUI;
	private final AliasManager aliases = mock(AliasManager.class);
	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);

	@BeforeEach
	void setUp()
	{
		SQLExplorerPlugin plugin = mock(SQLExplorerPlugin.class);
		when(plugin.getAliasManager()).thenReturn(aliases);
		plugins = mockStatic(SQLExplorerPlugin.class);
		plugins.when(SQLExplorerPlugin::getDefault).thenReturn(plugin);
		platformUI = mockStatic(PlatformUI.class, RETURNS_DEEP_STUBS);
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
	}

	@AfterEach
	void tearDown()
	{
		ApplicationServerRegistry.destroy();
		platformUI.close();
		plugins.close();
	}

	@Test
	void anAliasLogsOnByItselfAndIsAddedToTheAliasManager() throws Exception
	{
		Alias alias = SQLExplorerAliasCreatorJob.generateSQLExplorerAlias("crm");

		assertEquals("crm", alias.getName());
		assertTrue(alias.isAutoLogon());
		assertFalse(alias.isConnectAtStartup());
		assertTrue(alias.hasNoUserName());
		assertEquals("crm", alias.getDriver().getId(), "the driver knows which Servoy server to ask for a connection");
		org.mockito.Mockito.verify(aliases).addAlias(alias);
	}

	@Test
	void theConnectionOfAnAliasComesFromItsServoyServer() throws Exception
	{
		IServerInternal crm = mock(IServerInternal.class, org.mockito.Mockito.withSettings().extraInterfaces(IServer.class));
		when(serverManager.getServer("crm")).thenReturn((IServer)crm);
		when(crm.getRawConnection()).thenThrow(new RepositoryException("server is down"));
		Alias alias = SQLExplorerAliasCreatorJob.generateSQLExplorerAlias("crm");

		SQLException e = assertThrows(SQLException.class, () -> alias.getDriver().getConnection(null));

		assertEquals("server is down", e.getMessage());
	}

	@Test
	void anAliasThatCannotBeAddedIsStillGiven() throws Exception
	{
		doThrow(new ExplorerException("duplicate")).when(aliases).addAlias(any());

		assertEquals("crm", SQLExplorerAliasCreatorJob.generateSQLExplorerAlias("crm").getName());
	}

	@Test
	void theJobLoadsTheAliasesAddsOnePerServerAndSavesThem() throws Exception
	{
		when(serverManager.getServerNames(true, true, false, false)).thenReturn(new String[] { "crm", "example_data" });

		assertSame(Status.OK_STATUS, new SQLExplorerAliasCreatorJob("aliases").runInUIThread(mock(IProgressMonitor.class)));

		InOrder order = inOrder(aliases);
		order.verify(aliases).loadAliases();
		ArgumentCaptor<Alias> added = ArgumentCaptor.forClass(Alias.class);
		order.verify(aliases, org.mockito.Mockito.times(2)).addAlias(added.capture());
		order.verify(aliases).saveAliases();
		List<String> names = new ArrayList<>();
		added.getAllValues().forEach(a -> names.add(a.getName()));
		assertEquals(List.of("crm", "example_data"), names);
	}

	@Test
	void aliasesThatCannotBeLoadedOrSavedDoNotFailTheJob() throws Exception
	{
		when(serverManager.getServerNames(true, true, false, false)).thenReturn(new String[] { "crm" });
		doThrow(new ExplorerException("no file")).when(aliases).loadAliases();
		doThrow(new ExplorerException("read only")).when(aliases).saveAliases();

		assertSame(Status.OK_STATUS, new SQLExplorerAliasCreatorJob("aliases").runInUIThread(mock(IProgressMonitor.class)));

		org.mockito.Mockito.verify(aliases).addAlias(any());
	}
}
