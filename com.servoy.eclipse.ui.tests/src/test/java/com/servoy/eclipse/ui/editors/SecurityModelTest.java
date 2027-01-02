/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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


package com.servoy.eclipse.ui.editors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeColumn;
import org.eclipse.swt.widgets.TreeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

import com.servoy.eclipse.core.repository.EclipseUserManager;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ui.tests.utils.UiTestFixture;
import com.servoy.eclipse.ui.tests.utils.UiTestSolution;
import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.util.ServoyException;

/**
 * {@link SecurityModel}, the pending user and group edits of the security editor: how they are shown in the users tree (on a real SWT
 * tree), the uniqueness checks of new names, and how saving applies them to a mocked {@link EclipseUserManager}.
 */
class SecurityModelTest
{
	private static final String CLIENT = "client-1";

	private UiTestFixture ui;
	private UiTestSolution solution;
	private EclipseUserManager users;
	private Tree tree;
	private SecurityModel model;

	@BeforeEach
	void open() throws Exception
	{
		ui = new UiTestFixture();
		solution = new UiTestSolution(ui, "sec");
		doReturn(CLIENT).when(solution.applicationServer()).getClientId();
		users = mock(EclipseUserManager.class);
		doReturn(users).when(ui.model()).getUserManager();
		// two users in the workspace: uid-a/alice (in group admins) and uid-b/bob
		IDataSet dataSet = mock(IDataSet.class);
		doReturn(2).when(dataSet).getRowCount();
		doReturn(new Object[] { "uid-a", "alice" }).when(dataSet).getRow(0);
		doReturn(new Object[] { "uid-b", "bob" }).when(dataSet).getRow(1);
		doReturn(dataSet).when(users).getUsers(CLIENT);
		doReturn("uid-a").when(users).getUserUID(CLIENT, "alice");
		doReturn("uid-b").when(users).getUserUID(CLIENT, "bob");
		doReturn(new String[] { "admins" }).when(users).getUserGroups(CLIENT, "uid-a");
		doReturn(new String[0]).when(users).getUserGroups(CLIENT, "uid-b");
		doReturn(1).when(users).getUserIdByUserName(CLIENT, "alice");
		doReturn(2).when(users).getUserIdByUserName(CLIENT, "bob");
		doReturn(-1).when(users).getUserIdByUserName(CLIENT, "carol");
		doReturn(10).when(users).getGroupId(CLIENT, "admins");
		doReturn(11).when(users).getGroupId(CLIENT, "sales");
		doReturn(-1).when(users).getGroupId(CLIENT, "new group");
		doReturn(-1).when(users).getUserIdByUID(CLIENT, "uid-new");
		doReturn(1).when(users).getUserIdByUID(CLIENT, "uid-a");

		tree = new Tree(ui.shell(), SWT.CHECK);
		for (int i = 0; i < 3; i++)
		{
			new TreeColumn(tree, SWT.NONE);
		}
		model = new SecurityModel();
	}

	@AfterEach
	void close()
	{
		solution.close();
		ui.close();
	}

	private List<String> row(int index)
	{
		TreeItem item = tree.getItem(index);
		return Arrays.asList(item.getText(0), item.getText(1), item.getText(2));
	}

	private List<String> names()
	{
		List<String> names = new ArrayList<>();
		for (TreeItem item : tree.getItems())
		{
			names.add(item.getText(0));
		}
		return names;
	}

	@Test
	void theTreeShowsTheWorkspaceUsersWithAMaskedPassword()
	{
		model.createTreeData(tree, null);

		assertEquals(2, tree.getItemCount());
		assertEquals(List.of("alice", "password", "uid-a"), row(0));
		assertEquals(List.of("bob", "password", "uid-b"), row(1));
		assertFalse(tree.getItem(0).getChecked());
	}

	@Test
	void newUsersAreAddedAtTheEndAndDeletedOnesLeftOut()
	{
		model.addUser("carol");
		model.removeUser("bob");

		model.createTreeData(tree, null);

		assertEquals(List.of("alice", "carol"), names());
		assertEquals(List.of("carol", "password", ""), row(1));
	}

	@Test
	void removingANewUserJustForgetsIt() throws Exception
	{
		model.addUser("carol");
		model.removeUser("carol");

		model.createTreeData(tree, null);
		assertEquals(List.of("alice", "bob"), names());

		model.saveSecurity();
		verify(users, never()).createUser(anyString(), anyString(), anyString(), any(), Mockito.anyBoolean());
		verify(users, never()).deleteUser(anyString(), anyInt());
	}

	@Test
	void editedNamesAndUidsAreShown()
	{
		model.editElement("alice", "alicia", SecurityEditor.CI_NAME);
		// the user is now known by the edited name; the edit must still apply to the original user
		model.editElement("alicia", "uid-x", SecurityEditor.CI_UID);
		model.addUser("carol");
		model.editElement("carol", "caroline", SecurityEditor.CI_NAME);

		model.createTreeData(tree, null);

		assertEquals(List.of("alicia", "password", "uid-x"), row(0));
		assertEquals(List.of("caroline", "password", ""), row(2));
	}

	@Test
	void theMembershipOfTheGroupIsCheckedFromTheWorkspace()
	{
		model.createTreeData(tree, "admins");

		assertTrue(tree.getItem(0).getChecked());
		assertFalse(tree.getItem(1).getChecked());
	}

	@Test
	void pendingMembershipChangesOverruleTheWorkspace()
	{
		model.modifyUserGroup("alice", "admins", false);
		model.modifyUserGroup("bob", "admins", true);

		model.createTreeData(tree, "admins");

		assertFalse(tree.getItem(0).getChecked());
		assertTrue(tree.getItem(1).getChecked());
	}

	@Test
	void theLastMembershipChangeWins()
	{
		model.modifyUserGroup("bob", "admins", true);
		model.modifyUserGroup("bob", "admins", false);
		model.modifyUserGroup("alice", "admins", false);
		model.modifyUserGroup("alice", "admins", true);

		model.createTreeData(tree, "admins");

		assertTrue(tree.getItem(0).getChecked());
		assertFalse(tree.getItem(1).getChecked());
	}

	@Test
	void newUsersShowTheirPendingMembership()
	{
		model.addUser("carol");
		model.addUser("dave");
		model.addUser("erin");
		model.modifyUserGroup("carol", "admins", true);
		model.modifyUserGroup("dave", "admins", false);

		model.createTreeData(tree, "admins");

		assertTrue(tree.getItem(2).getChecked());
		assertFalse(tree.getItem(3).getChecked());
		assertFalse(tree.getItem(4).getChecked());
	}

	@Test
	void theSelectedUserStaysSelectedAfterARefresh()
	{
		model.createTreeData(tree, null);
		tree.setSelection(tree.getItem(1));

		model.createTreeData(tree, null);

		assertEquals(1, tree.getSelectionCount());
		assertSame(tree.getItem(1), tree.getSelection()[0]);
		assertEquals("bob", tree.getSelection()[0].getText(0));
	}

	@Test
	void aSelectedNewUserStaysSelectedAfterARefresh()
	{
		model.addUser("carol");
		model.createTreeData(tree, null);
		tree.setSelection(tree.getItem(2));

		model.createTreeData(tree, null);

		assertEquals("carol", tree.getSelection()[0].getText(0));
	}

	@Test
	void aPasswordIsValidWhenNotEmpty()
	{
		assertTrue(model.isColumnValid("x", SecurityEditor.CI_PASSWORD));
		assertFalse(model.isColumnValid("", SecurityEditor.CI_PASSWORD));
		assertFalse(model.isColumnValid(null, SecurityEditor.CI_PASSWORD));
	}

	@Test
	void aUidMustBeUnique()
	{
		assertTrue(model.isColumnValid("uid-new", SecurityEditor.CI_UID));
		assertFalse(model.isColumnValid("uid-a", SecurityEditor.CI_UID));
		assertFalse(model.isColumnValid("", SecurityEditor.CI_UID));
	}

	@Test
	void aUserNameMustBeUniqueAlsoAmongTheNewUsers()
	{
		assertTrue(model.isColumnValid("carol", SecurityEditor.CI_NAME));
		assertFalse(model.isColumnValid("alice", SecurityEditor.CI_NAME));

		model.addUser("carol");
		assertFalse(model.isColumnValid("carol", SecurityEditor.CI_NAME));
	}

	@Test
	void aGroupNameMustBeUniqueAlsoAmongTheNewGroups()
	{
		assertTrue(model.isColumnValid("new group", SecurityEditor.CI_GROUP));
		assertFalse(model.isColumnValid("admins", SecurityEditor.CI_GROUP));

		model.addGroup("new group");
		assertFalse(model.isColumnValid("new group", SecurityEditor.CI_GROUP));
	}

	@Test
	void savingCreatesTheNewGroupsAndUsersAndDeletesTheRemovedOnes() throws Exception
	{
		model.addGroup("new group");
		model.addGroup("dropped");
		model.removeGroups(List.of("dropped", "sales"));
		model.removeGroups(null);
		model.addUser("carol");
		model.removeUser("bob");
		// the model clears its list after the call, so copy what is passed
		List<Object> deletedGroups = new ArrayList<>();
		Mockito.doAnswer(invocation -> {
			deletedGroups.addAll(invocation.getArgument(1));
			return Boolean.TRUE;
		}).when(users).deleteGroups(anyString(), any());

		model.saveSecurity();

		verify(users).createGroup(CLIENT, "new group");
		verify(users, never()).createGroup(CLIENT, "dropped");
		verify(users).createUser(CLIENT, "carol", "password", null, false);
		verify(users).deleteUser(CLIENT, 2);
		assertEquals(List.of("sales"), deletedGroups);
	}

	@Test
	void savingAppliesPasswordsNamesAndMemberships() throws Exception
	{
		model.editElement("bob", "secret", SecurityEditor.CI_PASSWORD);
		model.editElement("bob", "robert", SecurityEditor.CI_NAME);
		model.modifyUserGroup("bob", "sales", true);
		model.modifyUserGroup("alice", "admins", false);

		model.saveSecurity();

		verify(users).setPassword(CLIENT, "uid-b", "secret");
		verify(users).addUserToGroup(CLIENT, 2, 11);
		verify(users).removeUserFromGroup(CLIENT, 1, 10);
		verify(users).changeUserName(CLIENT, "uid-b", "robert");
	}

	@Test
	void aNewUidIsSetWhileTheUserIsOutOfItsGroups() throws Exception
	{
		model.editElement("alice", "uid-x", SecurityEditor.CI_UID);

		model.saveSecurity();

		InOrder order = Mockito.inOrder(users);
		order.verify(users).removeUserFromGroup(CLIENT, 1, 10);
		order.verify(users).setUserUID(CLIENT, "uid-a", "uid-x");
		order.verify(users).addUserToGroup(CLIENT, 1, 10);
	}

	@Test
	void aSecondSaveDoesNotChangeTheUidAgain() throws Exception
	{
		model.editElement("alice", "uid-x", SecurityEditor.CI_UID);
		model.saveSecurity();

		model.saveSecurity();

		// the pending uid edit is applied once; a second save has nothing left to do
		verify(users).setUserUID(CLIENT, "uid-a", "uid-x");
		verify(users).removeUserFromGroup(CLIENT, 1, 10);
		verify(users).addUserToGroup(CLIENT, 1, 10);
	}

	@Test
	void aNewUidOfAUserWithoutGroupsIsJustSet() throws Exception
	{
		model.editElement("bob", "uid-y", SecurityEditor.CI_UID);

		model.saveSecurity();

		verify(users).setUserUID(CLIENT, "uid-b", "uid-y");
		verify(users, never()).removeUserFromGroup(anyString(), anyInt(), anyInt());
		verify(users, never()).addUserToGroup(anyString(), anyInt(), anyInt());
	}

	@Test
	void afterSavingThePendingEditsAreGone() throws Exception
	{
		model.addGroup("new group");
		model.addUser("carol");
		model.removeUser("bob");
		model.editElement("alice", "alicia", SecurityEditor.CI_NAME);
		model.modifyUserGroup("bob", "admins", true);
		model.saveSecurity();

		model.createTreeData(tree, "admins");

		assertEquals(List.of("alice", "bob"), names());
		assertFalse(tree.getItem(1).getChecked());
		assertTrue(model.isColumnValid("new group", SecurityEditor.CI_GROUP));
	}

	@Test
	void aFailingSaveIsLogged() throws Exception
	{
		ServoyException failure = new ServoyException();
		doThrow(failure).when(users).createGroup(CLIENT, "new group");
		model.addGroup("new group");

		model.saveSecurity();

		ui.log().verify(() -> ServoyLog.logError(failure));
		verify(users, never()).deleteGroups(anyString(), any());
	}
}
