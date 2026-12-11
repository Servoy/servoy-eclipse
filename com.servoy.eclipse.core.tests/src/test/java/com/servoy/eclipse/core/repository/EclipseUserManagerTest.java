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
package com.servoy.eclipse.core.repository;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.j2db.dataprocessing.ClientInfo;
import com.servoy.j2db.dataprocessing.IDataServer;
import com.servoy.j2db.dataprocessing.IDataServerInternal;
import com.servoy.j2db.persistence.DummyValidator;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IColumn;
import com.servoy.j2db.persistence.IItemChangeListener;
import com.servoy.j2db.persistence.IPersistChangeListener;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerListener;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ITableListener;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Table;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.GroupSecurityInfo;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.server.shared.IClientInternal;
import com.servoy.j2db.server.shared.IClientManagerInternal;
import com.servoy.j2db.server.shared.SecurityInfo;
import com.servoy.j2db.util.ServoyException;

/**
 * The developer user manager: who may change the users and groups, which form elements have permissions, and how it follows
 * the tables, columns, servers and forms that change in the developer.
 */
class EclipseUserManagerTest
{
	private static final String INTERNAL = "internal";

	private final IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
	private final IClientManagerInternal clientManager = mock(IClientManagerInternal.class);
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);

	/** The user manager with what the listeners call recorded instead of reading security files. */
	private final List<Object> reloaded = new ArrayList<>();
	private final IProject resources = mock(IProject.class);
	private final DataModelManager dataModelManager = mock(DataModelManager.class);
	private final TestUserManager manager = new TestUserManager();

	private final class TestUserManager extends EclipseUserManager
	{
		void inResourcesProject()
		{
			resourcesProject = resources;
			super.dataModelManager = EclipseUserManagerTest.this.dataModelManager;
		}

		List<GroupSecurityInfo> groups()
		{
			return groupInfos;
		}

		@Override
		protected void refreshLoadedAccessRights(ITable table)
		{
			reloaded.add(table);
		}

		@Override
		public synchronized void reloadSecurityInfo(Form f)
		{
			reloaded.add(f);
		}

		@Override
		public void reloadSecurityInfo(String serverName, String tableName)
		{
			reloaded.add(serverName + "." + tableName);
		}
	}

	@BeforeEach
	void setUp()
	{
		IDataServer dataServer = mock(IDataServer.class, withSettings().extraInterfaces(IDataServerInternal.class));
		when(((IDataServerInternal)dataServer).getClientManager()).thenReturn(clientManager);
		when(appServer.getDataServer()).thenReturn(dataServer);
		when(appServer.getClientId()).thenReturn(INTERNAL);
		when(appServer.getServerManager()).thenReturn(serverManager);
		when(serverManager.getServerNames(false, false, true, true)).thenReturn(new String[0]);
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

	private void client(String clientId, String userUid, String... groups)
	{
		ClientInfo info = new ClientInfo();
		info.setUserUid(userUid);
		info.setUserGroups(groups);
		IClientInternal client = mock(IClientInternal.class);
		when(client.getClientInfo()).thenReturn(info);
		when(clientManager.getClient(clientId)).thenReturn(client);
	}

	@Test
	void theDeveloperItselfAndAdministratorsMayChangeTheUsers()
	{
		client("admin", "u1", "Editors", IRepository.ADMIN_GROUP);

		assertDoesNotThrow(() -> manager.checkForAdminUser(INTERNAL, null));
		assertDoesNotThrow(() -> manager.checkForAdminUser("admin", null));
		verify(clientManager, never()).getClient(INTERNAL);
	}

	@Test
	void anotherUserMayOnlyChangeItsOwnUser() throws Exception
	{
		client("editor", "u2", "Editors");

		assertDoesNotThrow(() -> manager.checkForAdminUser("editor", "u2"));
		RepositoryException other = assertThrows(RepositoryException.class, () -> manager.checkForAdminUser("editor", "u3"));
		assertEquals(ServoyException.NO_ACCESS, other.getErrorCode());
		RepositoryException noOwner = assertThrows(RepositoryException.class, () -> manager.checkForAdminUser("editor", null));
		assertEquals(ServoyException.NO_ACCESS, noOwner.getErrorCode());
	}

	@Test
	void aClientWithoutGroupsOrAnUnknownClientIsNoAdministrator()
	{
		client("nogroups", "u4", (String[])null);

		assertThrows(RepositoryException.class, () -> manager.checkForAdminUser("nogroups", null));
		assertThrows(RepositoryException.class, () -> manager.checkForAdminUser("unknown", null));
	}

	@Test
	void anElementHasSecurityInfoWhenAGroupHasAPermissionForIt() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		GraphicalComponent secured = form.createNewGraphicalComponent(new java.awt.Point(0, 0));
		GraphicalComponent open = form.createNewGraphicalComponent(new java.awt.Point(0, 20));
		GroupSecurityInfo editors = new GroupSecurityInfo("Editors");
		editors.formSecurity.put(form.getUUID(), List.of(new SecurityInfo(secured.getUUID().toString(), 0)));
		manager.groups().add(editors);

		assertTrue(manager.hasSecurityInfo(secured));
		assertFalse(manager.hasSecurityInfo(open));

		manager.groups().clear();
		assertFalse(manager.hasSecurityInfo(secured));
	}

	private IServerInternal server(String name, boolean tableListLoaded, String... loadedTables) throws Exception
	{
		IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		when(server.getName()).thenReturn(name);
		when(server.getConfig()).thenReturn(new ServerConfig.Builder().setServerName(name).setServerUrl("jdbc:postgresql://localhost/" + name)
			.setDriver("org.postgresql.Driver").build());
		when(Boolean.valueOf(server.isValid())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(server.isTableListLoaded())).thenReturn(Boolean.valueOf(tableListLoaded));
		when(server.getTableAndViewNames(false)).thenReturn(List.of(loadedTables));
		when(server.getTableNames(false)).thenReturn(List.of(loadedTables));
		for (String tableName : loadedTables)
		{
			ITable table = mock(ITable.class);
			when(table.getName()).thenReturn(tableName);
			when(Boolean.valueOf(server.isTableLoaded(tableName))).thenReturn(Boolean.TRUE);
			when(server.getTable(tableName)).thenReturn(table);
		}
		when(serverManager.getServer(name, false, false)).thenReturn((IServer)server);
		return server;
	}

	@SuppressWarnings("unchecked")
	private static IItemChangeListener<IColumn> columnListenerOf(ITable table)
	{
		ArgumentCaptor<IItemChangeListener<IColumn>> listener = ArgumentCaptor.forClass(IItemChangeListener.class);
		verify(table).addIColumnListener(listener.capture());
		return listener.getValue();
	}

	private ITableListener tableListenerOf(IServerInternal server)
	{
		ArgumentCaptor<ITableListener> listener = ArgumentCaptor.forClass(ITableListener.class);
		verify(server).addTableListener(listener.capture());
		return listener.getValue();
	}

	@Test
	void beingChangeAwareListensToTheServersAndTheirLoadedTables() throws Exception
	{
		IServerInternal crm = server("crm", true, "orders");
		IServerInternal notLoaded = server("other", false, "customers");
		when(serverManager.getServerNames(false, false, true, true)).thenReturn(new String[] { "crm", "other" });

		manager.setFormAndTableChangeAware();

		ITable orders = crm.getTable("orders");
		IItemChangeListener<IColumn> columnListener = columnListenerOf(orders);
		verify(notLoaded).addTableListener(any());
		verify(notLoaded.getTable("customers"), never()).addIColumnListener(any());
		verify(model).addPersistChangeListener(eq(true), any());

		IColumn column = mock(IColumn.class);
		when(column.getTable()).thenReturn(orders);
		columnListener.itemChanged(column);
		columnListener.itemCreated(column);
		columnListener.itemRemoved(column);
		columnListener.itemChanged(List.of(column, column));
		assertEquals(List.of(orders, orders, orders, orders), reloaded, "the access rights of the table of a changed column are refreshed, once per table");

		ArgumentCaptor<IServerListener> serverListener = ArgumentCaptor.forClass(IServerListener.class);
		verify(serverManager).addServerListener(serverListener.capture());
		IServerInternal added = mock(IServerInternal.class);
		serverListener.getValue().serverAdded(added);
		serverListener.getValue().serverRemoved(added);
		ITableListener tableListener = tableListenerOf(crm);
		verify(added).addTableListener(tableListener);
		verify(added).removeTableListener(tableListener);
	}

	@Test
	void aNewOrInitializedTableGetsTheColumnListenerAndAReloadOfItsSecurity() throws Exception
	{
		IServerInternal crm = server("crm", true, "orders");
		when(serverManager.getServerNames(false, false, true, true)).thenReturn(new String[] { "crm" });
		manager.setFormAndTableChangeAware();
		ITableListener tableListener = tableListenerOf(crm);
		IItemChangeListener<IColumn> columnListener = columnListenerOf(crm.getTable("orders"));

		ITable invoices = mock(ITable.class);
		when(Boolean.valueOf(crm.isTableLoaded("invoices"))).thenReturn(Boolean.TRUE);
		when(crm.getTable("invoices")).thenReturn(invoices);
		tableListener.tablesAdded(crm, new String[] { "invoices", "notloaded" });
		Table initialized = mock(Table.class);
		tableListener.tableInitialized(initialized);

		verify(invoices).addIColumnListener(columnListener);
		verify(initialized).addIColumnListener(columnListener);
	}

	@Test
	void aRemovedTableLosesItsListenerAndItsSecurityIsReloaded() throws Exception
	{
		IServerInternal crm = server("crm", true, "orders");
		when(serverManager.getServerNames(false, false, true, true)).thenReturn(new String[] { "crm" });
		manager.inResourcesProject();
		manager.setFormAndTableChangeAware();
		ITableListener tableListener = tableListenerOf(crm);
		ITable orders = crm.getTable("orders");
		IItemChangeListener<IColumn> columnListener = columnListenerOf(orders);

		tableListener.tablesRemoved(crm, new ITable[] { orders }, false);

		verify(orders).removeIColumnListener(columnListener);
		assertTrue(reloaded.contains("crm.orders"), reloaded.toString());
	}

	@Test
	void theSecurityFileOfATableThatTheUserDeletedIsDeleted() throws Exception
	{
		IServerInternal crm = server("crm", true, "orders", "invoices");
		when(serverManager.getServerNames(false, false, true, true)).thenReturn(new String[] { "crm" });
		IFile ordersSec = mock(IFile.class);
		IFile invoicesSec = mock(IFile.class);
		when(Boolean.valueOf(ordersSec.exists())).thenReturn(Boolean.TRUE);
		when(dataModelManager.getSecurityFile("crm", "orders")).thenReturn(ordersSec);
		when(dataModelManager.getSecurityFile("crm", "invoices")).thenReturn(invoicesSec);
		manager.inResourcesProject();
		manager.setFormAndTableChangeAware();

		tableListenerOf(crm).tablesRemoved(crm, new ITable[] { crm.getTable("orders"), crm.getTable("invoices") }, true);

		verify(ordersSec).delete(true, null);
		verify(invoicesSec, never()).delete(true, null);
		assertTrue(reloaded.isEmpty(), "nothing to reload for deleted tables: " + reloaded);
	}

	@Test
	void anAddedFormElementReloadsTheSecurityOfItsFormOnce() throws Exception
	{
		manager.setFormAndTableChangeAware();
		ArgumentCaptor<IPersistChangeListener> listener = ArgumentCaptor.forClass(IPersistChangeListener.class);
		verify(model).addPersistChangeListener(eq(true), listener.capture());
		Solution solution = CoreTestSolution.newSolution("crm");
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		GraphicalComponent label = form.createNewGraphicalComponent(new java.awt.Point(0, 0));
		GraphicalComponent button = form.createNewGraphicalComponent(new java.awt.Point(0, 20));

		listener.getValue().persistChanges(List.of(label, button));

		assertEquals(List.of(form), reloaded);
	}

	@Test
	void aChangedFormIsReloadedUnlessItsSecurityIsAlreadyLoaded() throws Exception
	{
		manager.setFormAndTableChangeAware();
		ArgumentCaptor<IPersistChangeListener> listener = ArgumentCaptor.forClass(IPersistChangeListener.class);
		verify(model).addPersistChangeListener(eq(true), listener.capture());
		Solution solution = CoreTestSolution.newSolution("crm");
		Form orders = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		Form customers = solution.createNewForm(DummyValidator.INSTANCE, null, "customers", null, false, new Dimension(300, 200));
		GroupSecurityInfo editors = new GroupSecurityInfo("Editors");
		editors.formSecurity.put(customers.getUUID(), List.of(new SecurityInfo("x", 0)));
		manager.groups().add(editors);

		listener.getValue().persistChanges(Set.of(orders, customers));

		assertEquals(List.of(orders), reloaded);
	}

	@Test
	void disposeRemovesAllListeners() throws Exception
	{
		IServerInternal crm = server("crm", true, "orders");
		when(serverManager.getServerNames(false, false, true, true)).thenReturn(new String[] { "crm" });
		manager.setFormAndTableChangeAware();
		ITableListener tableListener = tableListenerOf(crm);
		ITable orders = crm.getTable("orders");
		IItemChangeListener<IColumn> columnListener = columnListenerOf(orders);
		ArgumentCaptor<IServerListener> serverListener = ArgumentCaptor.forClass(IServerListener.class);
		verify(serverManager).addServerListener(serverListener.capture());
		ArgumentCaptor<IPersistChangeListener> persistListener = ArgumentCaptor.forClass(IPersistChangeListener.class);
		verify(model).addPersistChangeListener(eq(true), persistListener.capture());

		manager.dispose();
		manager.dispose();

		verify(serverManager).removeServerListener(serverListener.getValue());
		verify(crm).removeTableListener(tableListener);
		verify(orders).removeIColumnListener(columnListener);
		verify(model).removePersistChangeListener(true, persistListener.getValue());
	}

	@Test
	void disposeWithoutAnApplicationServerDoesNotStartOne() throws Exception
	{
		manager.setFormAndTableChangeAware();
		ApplicationServerRegistry.destroy();

		manager.dispose();

		verify(serverManager, never()).removeServerListener(any());
		verify(model).removePersistChangeListener(eq(true), any());
	}
}
