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
package com.servoy.eclipse.jsunit.smart;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.repository.WorkspaceUserManager;
import com.servoy.j2db.dataprocessing.ClientInfo;
import com.servoy.j2db.dataprocessing.IDataServer;
import com.servoy.j2db.dataprocessing.IDataServerInternal;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.server.shared.IClientInternal;
import com.servoy.j2db.server.shared.IClientManagerInternal;
import com.servoy.j2db.util.Debug;
import com.servoy.j2db.util.ServoyException;

/**
 * {@link JSUnitUserManager} works on a copy of the workspace users and only
 * lets admins (or the user itself) change them.
 */
class JSUnitUserManagerTest {
	private final IClientManagerInternal clients = mock(IClientManagerInternal.class);
	private MockedStatic<ApplicationServerRegistry> registry;
	private MockedStatic<Debug> debug;
	private JSUnitUserManager userManager;

	@BeforeEach
	void setUp() {
		IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
		doReturn("server").when(server).getClientId();
		// the user manager casts the data server of the application server to
		// IDataServerInternal
		IDataServerInternal dataServer = mock(IDataServerInternal.class,
				withSettings().extraInterfaces(IDataServer.class));
		doReturn(clients).when(dataServer).getClientManager();
		doReturn(dataServer).when(server).getDataServer();
		registry = mockStatic(ApplicationServerRegistry.class);
		registry.when(ApplicationServerRegistry::get).thenReturn(server);
		debug = mockStatic(Debug.class);
		userManager = new JSUnitUserManager(new WorkspaceUserManager());
	}

	@AfterEach
	void tearDown() {
		debug.close();
		registry.close();
	}

	private void client(String clientId, String userUid, String... groups) {
		IClientInternal client = mock(IClientInternal.class, RETURNS_DEEP_STUBS);
		ClientInfo info = mock(ClientInfo.class);
		when(info.getUserGroups()).thenReturn(groups);
		when(info.getUserUid()).thenReturn(userUid);
		when(client.getClientInfo()).thenReturn(info);
		when(clients.getClient(clientId)).thenReturn(client);
	}

	@Test
	void isAlwaysOperationalAndCreatesGroupsInMemory() throws ServoyException {
		assertTrue(userManager.isOperational());
		int id = userManager.createGroup("server", "testers");
		assertTrue(id > 0);
		assertEquals(id, userManager.getGroupId("server", "testers"));
	}

	@Test
	void reloadFromWorkspaceReplacesTheGroupsByTheWorkspaceOnes() throws ServoyException {
		userManager.createGroup("server", "local");
		userManager.reloadFromWorkspace();
		assertEquals(-1, userManager.getGroupId("server", "local"));
	}

	@Test
	void serverAndAdministratorsAreAllowed() throws RepositoryException {
		assertDoesNotThrow(() -> userManager.checkForAdminUser("server", null));
		client("admin", "u1", IRepository.ADMIN_GROUP);
		assertDoesNotThrow(() -> userManager.checkForAdminUser("admin", null));
	}

	@Test
	void nonAdministratorMayOnlyChangeItsOwnUser() throws RepositoryException {
		client("user", "u1", "users");
		userManager.checkForAdminUser("user", "u1");
		assertThrows(RepositoryException.class, () -> userManager.checkForAdminUser("user", "u2"));
		assertThrows(RepositoryException.class, () -> userManager.checkForAdminUser("user", null));
	}

	@Test
	void clientWithoutGroupsIsNoAdministrator() {
		client("anonymous", "u1");
		when(clients.getClient("anonymous").getClientInfo().getUserGroups()).thenReturn(null);
		assertThrows(RepositoryException.class, () -> userManager.checkForAdminUser("anonymous", "u2"));
	}
}
