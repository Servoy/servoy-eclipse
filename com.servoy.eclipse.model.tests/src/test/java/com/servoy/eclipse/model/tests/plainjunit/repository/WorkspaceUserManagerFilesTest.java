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

package com.servoy.eclipse.model.tests.plainjunit.repository;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.repository.TestWorkspaceUserManager;
import com.servoy.eclipse.model.repository.WorkspaceUserManager;
import com.servoy.eclipse.model.repository.WorkspaceUserManager.SecurityReadException;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.GroupSecurityInfo;
import com.servoy.j2db.server.shared.SecurityInfo;

/**
 * {@link WorkspaceUserManager} reading and writing its security files in the resources project: the users, groups and memberships in security.sec, the
 * table security of each server table and the form security of each form. A file with a problem puts the manager in a read error state (not
 * operational) with the type of the problem. The files are in a mocked workspace that keeps their content; the servers, tables and forms are mocks and
 * real persists.
 */
class WorkspaceUserManagerFilesTest
{
	private static final String CLIENT = "client";
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final String SECURITY = "{\"groups\":[\"Administrators\",\"sales\"],\"users\":[{\"name\":\"anna\",\"password_hash\":\"h1\",\"user_uid\":\"u1\",\"password_last_set_time\":5}],"
		+ "\"usergroups\":{\"Administrators\":[\"u1\"]}}";

	private RepositoryFixture fixture;
	private IServoyModel model;
	private IProject project;
	private DataModelManager dataModelManager;
	private IServerManagerInternal serverManager;
	private TestWorkspaceUserManager manager;
	private Form form;
	private IServerInternal server;
	private ITable table;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		model = ModelTestAccess.currentModel();
		project = fixture.workspace().project("res");
		dataModelManager = mock(DataModelManager.class);
		when(dataModelManager.getSecurityFile()).thenAnswer(i -> project.getFile("security.sec"));
		when(dataModelManager.getSecurityFile("srv", "orders")).thenAnswer(i -> project.getFile("srv/orders.sec"));
		serverManager = mock(IServerManagerInternal.class);
		when(serverManager.getServerNames(true, true, false, false)).thenReturn(new String[0]);
		when(ApplicationServerRegistry.get().getServerManager()).thenReturn(serverManager);

		Solution solution = fixture.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(flattened.getForms(false)).thenAnswer(i -> List.<Form> of().iterator());
		when(model.getFlattenedSolution()).thenReturn(flattened);

		server = mock(IServerInternal.class, Mockito.withSettings().extraInterfaces(IServer.class));
		table = mock(ITable.class);
		when(table.getColumnNames()).thenReturn(new String[] { "id", "name" });
		when(table.getColumnCount()).thenReturn(2);
		when(table.getServerName()).thenReturn("srv");
		when(table.getName()).thenReturn("orders");
		when(((IServer)server).getTable("orders")).thenReturn(table);
		when(server.isTableListLoaded()).thenReturn(Boolean.TRUE);
		when(server.getName()).thenReturn("srv");
		when(server.getTableAndViewNames(false)).thenReturn(List.of("orders"));
		doReturn(server).when(serverManager).getServer("srv");

		manager = new TestWorkspaceUserManager();
		manager.setWriteMode(WorkspaceUserManager.WRITE_MODE_MANUAL);
		manager.use(project, dataModelManager);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private void withTableSecurityFile(String content)
	{
		when(serverManagerNames()).thenReturn(new String[] { "srv" });
		fixture.workspace().withFile("/res/srv/orders.sec", content);
	}

	private String[] serverManagerNames()
	{
		try
		{
			return serverManager.getServerNames(true, true, false, false);
		}
		catch (Exception e)
		{
			throw new IllegalStateException(e);
		}
	}

	private GroupSecurityInfo group(String name)
	{
		return manager.getGroupInfos().stream().filter(g -> g.getName().equals(name)).findFirst().orElse(null);
	}

	private String formSecurityPath()
	{
		return new Path(SolutionSerializer.getRelativePath(form, false) + "/" + DataModelManager.getSecurityFileName(form.getName())).toString();
	}

	@Test
	@DisplayName("a manager with a resources project is operational, and reading without a security file leaves it empty")
	void noSecurityFile()
	{
		assertTrue(manager.isOperational());

		manager.reloadAllSecurityInformation();

		assertAll(() -> assertTrue(manager.isOperational()), () -> assertEquals(0, manager.getUsers(CLIENT).getRowCount()),
			() -> assertEquals(0, manager.getGroups(CLIENT).getRowCount()), () -> assertNull(manager.readError()));
	}

	@Test
	@DisplayName("the users, groups and memberships of the security file are read")
	void readUsersAndGroups() throws Exception
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);

		manager.reloadAllSecurityInformation();

		assertAll(() -> assertTrue(manager.isOperational()), () -> assertEquals("anna", manager.getUserName(CLIENT, "u1")),
			() -> assertEquals(2, manager.getGroups(CLIENT).getRowCount()), () -> assertArrayEqualsOf(new String[] { "Administrators" }, manager.getUserGroups(CLIENT, "u1")),
			() -> assertTrue(manager.checkIfUserIsAdministrator(CLIENT, "u1")), () -> assertEquals(0, manager.getUsersByGroup(CLIENT, "sales").getRowCount()),
			() -> assertEquals("h1", manager.getUserPasswordHash(CLIENT, "u1")));
	}

	private static void assertArrayEqualsOf(String[] expected, String[] actual)
	{
		org.junit.jupiter.api.Assertions.assertArrayEquals(expected, actual);
	}

	@Test
	@DisplayName("a group that only appears in the memberships is created, a user without uid gets one")
	void readCorrections() throws Exception
	{
		fixture.workspace().withFile("/res/security.sec",
			"{\"groups\":[],\"users\":[{\"name\":\"bob\",\"password_hash\":\"h\",\"user_uid\":\"\"}],\"usergroups\":{\"extra\":[\"\"]}}");

		manager.reloadAllSecurityInformation();

		assertAll(() -> assertTrue(manager.isOperational()), () -> assertNotNull(manager.getUserUID(CLIENT, "bob")),
			() -> assertEquals(36, manager.getUserUID(CLIENT, "bob").length()), () -> assertTrue(manager.getGroupId(CLIENT, "extra") > 0),
			() -> assertEquals(0, manager.getUsersByGroup(CLIENT, "extra").getRowCount()));
	}

	private void assertReadError(int type)
	{
		assertAll(() -> assertFalse(manager.isOperational()), () -> assertNotNull(manager.readError()),
			() -> assertEquals(type, manager.readError().getType(), manager.readError().getMessage()),
			() -> assertEquals(0, manager.getUsers(CLIENT).getRowCount(), "the loaded information is dropped"));
	}

	@Test
	@DisplayName("a security file that is not json puts the manager in a read error state")
	void notJson()
	{
		fixture.workspace().withFile("/res/security.sec", "{ not json");

		manager.reloadAllSecurityInformation();

		assertReadError(SecurityReadException.JSON_DESERIALIZE_ERROR);
	}

	@Test
	@DisplayName("two users with the same name are a read error, and the wrong value is the name")
	void duplicateUserName()
	{
		fixture.workspace().withFile("/res/security.sec", "{\"groups\":[],\"users\":[{\"name\":\"anna\",\"password_hash\":\"h\",\"user_uid\":\"u1\"},"
			+ "{\"name\":\"anna\",\"password_hash\":\"h\",\"user_uid\":\"u2\"}],\"usergroups\":{}}");

		manager.reloadAllSecurityInformation();

		assertReadError(SecurityReadException.DUPLICATE_USER_NAME);
		assertEquals("anna", manager.readError().getWrongValue());
	}

	@Test
	@DisplayName("two users with the same uid are a read error")
	void duplicateUserUid()
	{
		fixture.workspace().withFile("/res/security.sec", "{\"groups\":[],\"users\":[{\"name\":\"anna\",\"password_hash\":\"h\",\"user_uid\":\"u1\"},"
			+ "{\"name\":\"bob\",\"password_hash\":\"h\",\"user_uid\":\"u1\"}],\"usergroups\":{}}");

		manager.reloadAllSecurityInformation();

		assertReadError(SecurityReadException.DUPLICATE_USER_UID);
	}

	@Test
	@DisplayName("a user without a password hash is a read error")
	void invalidUser()
	{
		fixture.workspace().withFile("/res/security.sec", "{\"groups\":[],\"users\":[{\"name\":\"anna\",\"password_hash\":\"\",\"user_uid\":\"u1\"}],\"usergroups\":{}}");

		manager.reloadAllSecurityInformation();

		assertReadError(SecurityReadException.INVALID_USER_NAME_OR_PASSWORD);
	}

	@Test
	@DisplayName("a group that lists a user that does not exist is a read error, and so is a group with a blank name")
	void invalidMemberships()
	{
		fixture.workspace().withFile("/res/security.sec", "{\"groups\":[\"g\"],\"users\":[],\"usergroups\":{\"g\":[\"ghost\"]}}");
		manager.reloadAllSecurityInformation();
		assertReadError(SecurityReadException.MISSING_USER_REFERENCED_IN_GROUP);

		TestWorkspaceUserManager second = new TestWorkspaceUserManager();
		second.setWriteMode(WorkspaceUserManager.WRITE_MODE_MANUAL);
		second.use(project, dataModelManager);
		fixture.workspace().withFile("/res/security.sec", "{\"groups\":[\" \"],\"users\":[],\"usergroups\":{}}");
		second.reloadAllSecurityInformation();
		assertEquals(SecurityReadException.INVALID_GROUP_NAME, second.readError().getType());
	}

	@Test
	@DisplayName("a read error is cleared by reloading after the file was fixed")
	void errorIsFixedByReload() throws Exception
	{
		fixture.workspace().withFile("/res/security.sec", "{ not json");
		manager.reloadAllSecurityInformation();
		assertFalse(manager.isOperational());

		fixture.workspace().withFile("/res/security.sec", SECURITY);
		manager.reloadSecurityInfo("srv", "orders"); // in an error state this reloads everything

		assertAll(() -> assertTrue(manager.isOperational()), () -> assertEquals("anna", manager.getUserName(CLIENT, "u1")));
	}

	@Test
	@DisplayName("the table security file gives every column of the table the access of the group")
	void readTableSecurity()
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);
		withTableSecurityFile("{\"Administrators\":{\"permission\":3}}");

		manager.reloadAllSecurityInformation();

		List<SecurityInfo> infos = group("Administrators").tableSecurity.get("srv.orders");
		assertAll(() -> assertTrue(manager.isOperational()), () -> assertEquals(List.of("id=3", "name=3"), infos.stream().map(s -> s.element_uid + "=" + s.access).toList()),
			() -> assertEquals(infos, manager.getSecurityInfos("Administrators", table)), () -> assertNull(manager.getSecurityInfos("nogroup", table)));
	}

	@Test
	@DisplayName("a table security file for a group that does not exist is a read error")
	void tableSecurityUnknownGroup()
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);
		withTableSecurityFile("{\"ghosts\":{\"permission\":3}}");

		manager.reloadAllSecurityInformation();

		assertReadError(SecurityReadException.GROUP_NOT_DECLARED);
	}

	@Test
	@DisplayName("reloading the security of a table reads its file again")
	void reloadTableSecurity()
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);
		withTableSecurityFile("{\"Administrators\":{\"permission\":3}}");
		manager.reloadAllSecurityInformation();

		fixture.workspace().withFile("/res/srv/orders.sec", "{\"Administrators\":{\"permission\":7}}");
		manager.reloadSecurityInfo("srv", "orders");
		manager.reloadSecurityInfo(null, "orders");

		assertEquals(7, group("Administrators").tableSecurity.get("srv.orders").get(0).access);
	}

	@Test
	@DisplayName("the form security file gives the elements of the form the access of the group")
	void readFormSecurity() throws Exception
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);
		when(model.getFlattenedSolution().getForms(false)).thenAnswer(i -> List.of(form).iterator());
		fixture.workspace().withFile(formSecurityPath(), "{\"Administrators\":{\"element-1\":3,\"element-2\":1}}");

		manager.reloadAllSecurityInformation();

		List<SecurityInfo> infos = group("Administrators").formSecurity.get(form.getUUID());
		assertAll(() -> assertTrue(manager.isOperational(), String.valueOf(manager.readError())),
			() -> assertEquals(List.of("element-1=3", "element-2=1"), infos.stream().map(s -> s.element_uid + "=" + s.access).toList()),
			() -> assertEquals(infos, manager.getSecurityInfos("Administrators", form)));

		manager.reloadAllFormInfo();
		assertEquals(2, group("Administrators").formSecurity.get(form.getUUID()).size());
		fixture.workspace().withFile(formSecurityPath(), "{\"Administrators\":{\"element-1\":5}}");
		manager.reloadSecurityInfo(form);
		assertEquals(List.of("element-1=5"), group("Administrators").formSecurity.get(form.getUUID()).stream().map(s -> s.element_uid + "=" + s.access).toList());
	}

	@Test
	@DisplayName("a form security file for a group that does not exist is a read error")
	void formSecurityUnknownGroup()
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);
		when(model.getFlattenedSolution().getForms(false)).thenAnswer(i -> List.of(form).iterator());
		fixture.workspace().withFile(formSecurityPath(), "{\"ghosts\":{\"element-1\":3}}");

		manager.reloadAllSecurityInformation();

		assertReadError(SecurityReadException.GROUP_NOT_DECLARED);
	}

	@Test
	@DisplayName("all security information is written: the users and groups, and the table and form security of the groups")
	void writeAllSecurityInformation() throws Exception
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);
		withTableSecurityFile("{\"Administrators\":{\"permission\":3}}");
		when(model.getFlattenedSolution().getForms(false)).thenAnswer(i -> List.of(form).iterator());
		fixture.workspace().withFile(formSecurityPath(), "{\"Administrators\":{\"element-1\":3}}");
		manager.reloadAllSecurityInformation();
		fixture.workspace().withFile("/res/security.sec", "old");
		fixture.workspace().withFile("/res/srv/orders.sec", "old");
		fixture.workspace().withFile(formSecurityPath(), "old");

		manager.writeAllSecurityInformation(false);

		assertAll(() -> assertTrue(fixture.workspace().content("/res/security.sec").contains("anna")),
			() -> assertTrue(fixture.workspace().content("/res/srv/orders.sec").contains("permission")),
			() -> assertTrue(fixture.workspace().content(formSecurityPath()).contains("element-1")), () -> assertFalse(manager.isWritingResources()));
	}

	@Test
	@DisplayName("deleting a group removes it and its table and form security from memory")
	void deleteGroupWithSecurity() throws Exception
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);
		withTableSecurityFile("{\"Administrators\":{\"permission\":3}}");
		manager.reloadAllSecurityInformation();

		assertTrue(manager.deleteGroup(CLIENT, manager.getGroupId(CLIENT, "Administrators")));

		assertAll(() -> assertNull(group("Administrators")), () -> assertEquals(-1, manager.getGroupId(CLIENT, "Administrators")), () -> assertNotNull(group("sales")));
	}

	@Test
	@DisplayName("resetting the form security of a group removes it, an unknown group is only logged")
	void resetFormSecurity() throws Exception
	{
		fixture.workspace().withFile("/res/security.sec", SECURITY);
		when(model.getFlattenedSolution().getForms(false)).thenAnswer(i -> List.of(form).iterator());
		fixture.workspace().withFile(formSecurityPath(), "{\"Administrators\":{\"element-1\":3}}");
		manager.reloadAllSecurityInformation();

		manager.resetFormSecurityAccess(CLIENT, "Administrators", form.getUUID());
		manager.resetFormSecurityAccess(CLIENT, "ghost", form.getUUID());

		assertNull(group("Administrators").formSecurity.get(form.getUUID()));
	}

	@Test
	@DisplayName("a new resources project and the write mode are kept, and the manager can be disposed")
	void projectAndWriteMode() throws Exception
	{
		assertEquals(WorkspaceUserManager.WRITE_MODE_MANUAL, manager.getWriteMode());
		manager.setWriteMode(WorkspaceUserManager.WRITE_MODE_AUTOMATIC);
		assertEquals(WorkspaceUserManager.WRITE_MODE_AUTOMATIC, manager.getWriteMode());
		manager.dispose();
		manager.writeSecurityInfoIfNeeded("srv", "orders", false);
		assertFalse(manager.isWritingResources());
	}
}
