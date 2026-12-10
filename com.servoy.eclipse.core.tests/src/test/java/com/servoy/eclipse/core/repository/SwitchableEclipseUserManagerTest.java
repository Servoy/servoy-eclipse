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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IUserManager;
import com.servoy.j2db.server.shared.IUserManagerInternal;
import com.servoy.j2db.util.UUID;

/**
 * The user manager of the developer delegates to the workspace user manager, or to another one that a test or a debug
 * client switches to.
 */
class SwitchableEclipseUserManagerTest
{
	private static final String CLIENT = "client";

	private final IUserManager other = mock(IUserManager.class, withSettings().extraInterfaces(IUserManagerInternal.class));

	/**
	 * ApplicationServerRegistry.get() waits until an application server is set, unless the registry is destroyed (then it is
	 * null). The workspace user manager calls it (for instance in dispose()), so without this the test hangs when it runs
	 * before any other test that destroyed the registry.
	 */
	@BeforeEach
	@AfterEach
	void noApplicationServer()
	{
		ApplicationServerRegistry.destroy();
	}

	@Test
	void aUserManagerToSwitchToMustAlsoBeInternal()
	{
		SwitchableEclipseUserManager manager = new SwitchableEclipseUserManager();

		RuntimeException e = assertThrows(RuntimeException.class, () -> manager.switchTo(mock(IUserManager.class)));
		assertTrue(e.getMessage().startsWith("this user manager needs to implement IUserManagerInternal as well"), e.getMessage());
	}

	@Test
	void withoutASwitchTheWorkspaceUsersAreUsed() throws Exception
	{
		SwitchableEclipseUserManager manager = new SwitchableEclipseUserManager();

		assertNotNull(manager.getEclipseUserManager());
		assertEquals(-1, manager.getUserIdByUserName(CLIENT, "nobody"));
		assertEquals(-1, manager.getGroupId(CLIENT, "nobody"));
		assertFalse(manager.checkIfAdministratorsAreAvailable(CLIENT));
	}

	@Test
	void afterASwitchEveryCallGoesToTheOtherUserManager() throws Exception
	{
		SwitchableEclipseUserManager manager = new SwitchableEclipseUserManager();
		manager.switchTo(other);
		IDataSet users = mock(IDataSet.class);
		UUID form = UUID.randomUUID();
		when(other.getUsers(CLIENT)).thenReturn(users);
		when(other.getUserGroups(CLIENT, "u1")).thenReturn(new String[] { "Editors" });
		when(Integer.valueOf(other.getUserIdByUserName(CLIENT, "anna"))).thenReturn(Integer.valueOf(7));
		when(Integer.valueOf(other.getGroupId(CLIENT, "Editors"))).thenReturn(Integer.valueOf(3));
		when(other.checkPasswordForUserName(CLIENT, "anna", "pw")).thenReturn("u1");
		when(Boolean.valueOf(((IUserManagerInternal)other).checkIfUserIsAdministrator(CLIENT, "u1"))).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(((IUserManagerInternal)other).checkIfAdministratorsAreAvailable(CLIENT))).thenReturn(Boolean.TRUE);
		when(Long.valueOf(other.getPasswordLastSet(CLIENT, "u1"))).thenReturn(Long.valueOf(42));

		assertSame(users, manager.getUsers(CLIENT));
		assertArrayEquals(new String[] { "Editors" }, manager.getUserGroups(CLIENT, "u1"));
		assertEquals(7, manager.getUserIdByUserName(CLIENT, "anna"));
		assertEquals(3, manager.getGroupId(CLIENT, "Editors"));
		assertEquals("u1", manager.checkPasswordForUserName(CLIENT, "anna", "pw"));
		assertTrue(manager.checkIfUserIsAdministrator(CLIENT, "u1"));
		assertTrue(manager.checkIfAdministratorsAreAvailable(CLIENT));
		assertEquals(42, manager.getPasswordLastSet(CLIENT, "u1"));

		manager.checkPasswordForUserUID(CLIENT, "u1", "pw");
		manager.getUserUID(CLIENT, "anna");
		manager.getUserUID(CLIENT, 7);
		manager.getGroupNameById(CLIENT, 3);
		manager.getUserGroups(CLIENT, 7);
		manager.getGroups(CLIENT);
		manager.getUserName(CLIENT, 7);
		manager.getUserName(CLIENT, "u1");
		manager.getUserPasswordHash(CLIENT, "u1");
		manager.getUserIdByUID(CLIENT, "u1");
		manager.getUsersByGroup(CLIENT, "Editors");
		manager.addUserToGroup(CLIENT, 7, 3);
		manager.createGroup(CLIENT, "New");
		manager.createUser(CLIENT, "bert", "pw", "u2", false);
		manager.setPassword(CLIENT, "u2", "pw2", true);
		manager.setUserUID(CLIENT, "u2", "u3");
		manager.deleteUser(CLIENT, "u3");
		manager.deleteUser(CLIENT, 8);
		manager.deleteGroup(CLIENT, 4);
		manager.removeUserFromGroup(CLIENT, 7, 3);
		manager.changeGroupName(CLIENT, 3, "Writers");
		manager.changeUserName(CLIENT, "u1", "annie");
		manager.setFormSecurityAccess(CLIENT, "Editors", Integer.valueOf(1), "element", "crm");
		manager.setFormSecurityAccess(CLIENT, "Editors", Integer.valueOf(1), form, "element", "crm");
		manager.setTableSecurityAccess(CLIENT, "Editors", Integer.valueOf(2), "example_data", "orders", "amount");
		manager.getSecurityAccessForTablesAndForms(CLIENT, new UUID[0], new int[0], new String[0]);
		manager.dispose();

		verify(other).checkPasswordForUserUID(CLIENT, "u1", "pw");
		verify(other).getUserUID(CLIENT, "anna");
		verify(other).getUserUID(CLIENT, 7);
		verify(other).getGroupNameById(CLIENT, 3);
		verify(other).getUserGroups(CLIENT, 7);
		verify(other).getGroups(CLIENT);
		verify(other).getUserName(CLIENT, 7);
		verify(other).getUserName(CLIENT, "u1");
		verify(other).getUserPasswordHash(CLIENT, "u1");
		verify(other).getUserIdByUID(CLIENT, "u1");
		verify(other).getUsersByGroup(CLIENT, "Editors");
		verify(other).addUserToGroup(CLIENT, 7, 3);
		verify(other).createGroup(CLIENT, "New");
		verify(other).createUser(CLIENT, "bert", "pw", "u2", false);
		verify(other).setPassword(CLIENT, "u2", "pw2", true);
		verify(other).setUserUID(CLIENT, "u2", "u3");
		verify(other).deleteUser(CLIENT, "u3");
		verify(other).deleteUser(CLIENT, 8);
		verify(other).deleteGroup(CLIENT, 4);
		verify(other).removeUserFromGroup(CLIENT, 7, 3);
		verify(other).changeGroupName(CLIENT, 3, "Writers");
		verify(other).changeUserName(CLIENT, "u1", "annie");
		verify(other).setFormSecurityAccess(CLIENT, "Editors", Integer.valueOf(1), "element", "crm");
		verify(other).setFormSecurityAccess(CLIENT, "Editors", Integer.valueOf(1), form, "element", "crm");
		verify(other).setTableSecurityAccess(CLIENT, "Editors", Integer.valueOf(2), "example_data", "orders", "amount");
		verify(other).getSecurityAccessForTablesAndForms(CLIENT, new UUID[0], new int[0], new String[0]);
		verify(other).dispose();
	}

	@Test
	void switchingBackUsesTheWorkspaceUsersAgain() throws Exception
	{
		SwitchableEclipseUserManager manager = new SwitchableEclipseUserManager();
		manager.switchTo(other);
		when(Integer.valueOf(other.getUserIdByUserName(CLIENT, "anna"))).thenReturn(Integer.valueOf(7));
		assertEquals(7, manager.getUserIdByUserName(CLIENT, "anna"));

		manager.switchTo(null);

		assertEquals(-1, manager.getUserIdByUserName(CLIENT, "anna"));
	}
}
