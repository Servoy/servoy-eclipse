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
package com.servoy.eclipse.core.quickfix.security;

import static com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.permissions;
import static com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.readPermissions;
import static com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.readUsersAndGroups;
import static com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.usersAndGroups;
import static com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.json.JSONException;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.UsersAndGroups;
import com.servoy.eclipse.model.repository.WorkspaceUserManager.SecurityReadException;
import com.servoy.eclipse.model.repository.WorkspaceUserManager.User;
import com.servoy.j2db.persistence.IRepository;

/**
 * The security quick fixes that change a security file without asking the user anything: each one gets real file
 * contents (written with the serialization of WorkspaceUserManager) and the wrong value of its marker, and the test reads
 * back the contents the fix returns. The fixes that open a dialog are tested up to the point where they would ask.
 */
class SecurityFileQuickFixTest
{
	private static final String UID_1 = "11111111-1111-1111-1111-111111111111";
	private static final String UID_2 = "22222222-2222-2222-2222-222222222222";
	private static final String ELEMENT_1 = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
	private static final String ELEMENT_2 = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";

	/** records what a fix reports instead of showing it in a dialog */
	private final List<String> reported = new ArrayList<>();

	private static UsersAndGroups twoUsersInAdministrators()
	{
		UsersAndGroups content = usersAndGroups();
		content.groups().add("Administrators");
		content.groups().add("Editors");
		content.users().add(new User("anna", "hashA", UID_1));
		content.users().add(new User("bert", "hashB", UID_2));
		content.usersForGroups().put("Administrators", new ArrayList<>(List.of(UID_1, UID_2)));
		return content;
	}

	private <T extends SecurityQuickFix> T withWrongValue(T fix, Object wrongValue)
	{
		fix.wrongValue = wrongValue;
		return fix;
	}

	@Test
	void eachFixHandlesOnlyItsOwnProblemType()
	{
		assertTrue(RemoveInvalidUser.getInstance().canHandleType(SecurityReadException.INVALID_USER_NAME_OR_PASSWORD));
		assertFalse(RemoveInvalidUser.getInstance().canHandleType(SecurityReadException.DUPLICATE_USER_NAME));
		assertTrue(CorrectInvalidUser.getInstance().canHandleType(SecurityReadException.INVALID_USER_NAME_OR_PASSWORD));
		assertTrue(RemoveSomeOfDuplicateUsers.getInstance().canHandleType(SecurityReadException.DUPLICATE_USER_NAME));
		assertTrue(RenameSomeDuplicateUsers.getInstance().canHandleType(SecurityReadException.DUPLICATE_USER_NAME));
		assertTrue(RemoveSomeUsersWithDuplicateUUID.getInstance().canHandleType(SecurityReadException.DUPLICATE_USER_UID));
		assertTrue(ReplaceUUIDForOneOfUsersWithDuplicateUUID.getInstance().canHandleType(SecurityReadException.DUPLICATE_USER_UID));
		assertTrue(RemoveUserReferenceInGroup.getInstance().canHandleType(SecurityReadException.MISSING_USER_REFERENCED_IN_GROUP));
		assertTrue(CreateUserFromGroupReferenceUUID.getInstance().canHandleType(SecurityReadException.MISSING_USER_REFERENCED_IN_GROUP));
		assertTrue(RemoveGroupWithInvalidName.getInstance().canHandleType(SecurityReadException.INVALID_GROUP_NAME));
		assertTrue(RenameGroupWithInvalidName.getInstance().canHandleType(SecurityReadException.INVALID_GROUP_NAME));
		assertTrue(RemoveGroupWithInvalidNameFromUserList.getInstance().canHandleType(SecurityReadException.INVALID_GROUP_NAME_IN_USER_LIST));
		assertTrue(RenameGroupWithInvalidNameInUserListAndAdd.getInstance().canHandleType(SecurityReadException.INVALID_GROUP_NAME_IN_USER_LIST));
		assertTrue(RemoveGroupReferencedInPermission.getInstance().canHandleType(SecurityReadException.GROUP_NOT_DECLARED));
		assertTrue(DeclareGroupReferencedInPermissions.getInstance().canHandleType(SecurityReadException.GROUP_NOT_DECLARED));
		assertTrue(RemoveAccessMaskForMissingElement.getInstance().canHandleType(SecurityReadException.MISSING_ELEMENT));
		assertFalse(RemoveAccessMaskForMissingElement.getInstance().canHandleType(SecurityReadException.GROUP_NOT_DECLARED));
		assertTrue(RemoveAllButOneOfTheAccessMasksForElement.getInstance().canHandleType(SecurityReadException.DUPLICATE_ELEMENT_PERMISSION));
	}

	@Test
	void getInstanceReturnsTheSameFixEveryTime()
	{
		assertTrue(RemoveInvalidUser.getInstance() == RemoveInvalidUser.getInstance());
		assertTrue(RemoveAccessMaskForMissingElement.getInstance() == RemoveAccessMaskForMissingElement.getInstance());
		assertTrue(DiscardExistingSecurityInfo.getInstance() == DiscardExistingSecurityInfo.getInstance());
	}

	@Test
	void removeInvalidUserRemovesTheUserAndItsGroupMemberships() throws JSONException
	{
		UsersAndGroups content = twoUsersInAdministrators();
		String wrongUser = new User("anna", "hashA", UID_1).toJSON().toString();

		String result = withWrongValue(new RemoveInvalidUser(), wrongUser).parseAndAlterSecurityFile(write(content));

		UsersAndGroups fixed = readUsersAndGroups(result);
		assertEquals(List.of("bert"), fixed.users().stream().map(User::getName).toList());
		assertEquals(List.of(UID_2), fixed.usersForGroups().get("Administrators"));
		assertEquals(List.of("Administrators", "Editors"), fixed.groups());
	}

	@Test
	void removeInvalidUserReportsAndChangesNothingWhenTheUserIsNotInTheFile() throws JSONException
	{
		RemoveInvalidUser fix = new RemoveInvalidUser()
		{
			@Override
			public void reportProblem(String message)
			{
				reported.add(message);
			}
		};
		fix.wrongValue = new User("carl", "hashC", UID_1).toJSON().toString();

		assertNull(fix.parseAndAlterSecurityFile(write(twoUsersInAdministrators())));
		assertEquals(List.of("Cannot find the user that should be removed."), reported);
	}

	@Test
	void correctInvalidUserKeepsAUserThatNeedsNoNewNameOrPassword() throws JSONException
	{
		// the marker can point at a user whose name and password are both set; then no dialog is needed and the
		// user is replaced by an equal copy, which still counts as a change
		UsersAndGroups content = twoUsersInAdministrators();
		String wrongUser = new User("bert", "hashB", UID_2).toJSON().toString();

		String result = withWrongValue(new CorrectInvalidUser(), wrongUser).parseAndAlterSecurityFile(write(content));

		UsersAndGroups fixed = readUsersAndGroups(result);
		assertEquals(2, fixed.users().size());
		assertTrue(fixed.users().contains(new User("bert", "hashB", UID_2)));
	}

	@Test
	void correctInvalidUserReportsAUserThatIsNotInTheFile() throws JSONException
	{
		CorrectInvalidUser fix = new CorrectInvalidUser()
		{
			@Override
			public void reportProblem(String message)
			{
				reported.add(message);
			}
		};
		fix.wrongValue = new User("carl", "hashC", UID_1).toJSON().toString();

		assertNull(fix.parseAndAlterSecurityFile(write(twoUsersInAdministrators())));
		assertEquals(List.of("Cannot find the user that is to be corrected."), reported);
	}

	@Test
	void removeUserReferenceInGroupDropsTheMissingUidAndTheGroupListThatBecomesEmpty() throws JSONException
	{
		UsersAndGroups content = usersAndGroups();
		content.groups().add("Administrators");
		content.groups().add("Editors");
		content.users().add(new User("bert", "hashB", UID_2));
		content.usersForGroups().put("Administrators", new ArrayList<>(List.of(UID_1, UID_2)));

		String result = withWrongValue(new RemoveUserReferenceInGroup(), UID_1).parseAndAlterSecurityFile(write(content));

		assertEquals(Map.of("Administrators", List.of(UID_2)), readUsersAndGroups(result).usersForGroups());
	}

	@Test
	void removeUserReferenceInGroupLeavesTheFileAloneWhenNoGroupHasTheUid() throws JSONException
	{
		assertNull(withWrongValue(new RemoveUserReferenceInGroup(), "33333333-3333-3333-3333-333333333333")
			.parseAndAlterSecurityFile(write(twoUsersInAdministrators())));
	}

	@Test
	void removeGroupWithInvalidNameRemovesTheGroupAndItsUsersList() throws JSONException
	{
		String result = withWrongValue(new RemoveGroupWithInvalidName(), "Administrators")
			.parseAndAlterSecurityFile(write(twoUsersInAdministrators()));

		UsersAndGroups fixed = readUsersAndGroups(result);
		assertEquals(List.of("Editors"), fixed.groups());
		assertTrue(fixed.usersForGroups().isEmpty());
		assertEquals(2, fixed.users().size());
	}

	@Test
	void removeGroupWithInvalidNameRemovesAGroupThatOnlyExistsInTheDeclaredList() throws JSONException
	{
		String result = withWrongValue(new RemoveGroupWithInvalidName(), "Editors")
			.parseAndAlterSecurityFile(write(twoUsersInAdministrators()));

		assertEquals(List.of("Administrators"), readUsersAndGroups(result).groups());
	}

	@Test
	void removeGroupWithInvalidNameChangesNothingForAnUnknownGroup() throws JSONException
	{
		assertNull(withWrongValue(new RemoveGroupWithInvalidName(), "Nobody").parseAndAlterSecurityFile(write(twoUsersInAdministrators())));
	}

	@Test
	void removeGroupWithInvalidNameFromUserListKeepsTheDeclaredGroup() throws JSONException
	{
		String result = withWrongValue(new RemoveGroupWithInvalidNameFromUserList(), "Administrators")
			.parseAndAlterSecurityFile(write(twoUsersInAdministrators()));

		UsersAndGroups fixed = readUsersAndGroups(result);
		assertTrue(fixed.usersForGroups().isEmpty());
		assertEquals(List.of("Administrators", "Editors"), fixed.groups());
		assertNull(withWrongValue(new RemoveGroupWithInvalidNameFromUserList(), "Editors")
			.parseAndAlterSecurityFile(write(twoUsersInAdministrators())));
	}

	@Test
	void duplicateUserFixesReportWhenThereIsNoSecondUserWithTheSameNameOrUid() throws JSONException
	{
		String file = write(twoUsersInAdministrators());
		List<SecurityQuickFix> fixes = List.of(new RemoveSomeOfDuplicateUsers()
		{
			@Override
			public void reportProblem(String message)
			{
				reported.add(message);
			}
		}, new RenameSomeDuplicateUsers()
		{
			@Override
			public void reportProblem(String message)
			{
				reported.add(message);
			}
		}, new RemoveSomeUsersWithDuplicateUUID()
		{
			@Override
			public void reportProblem(String message)
			{
				reported.add(message);
			}
		}, new ReplaceUUIDForOneOfUsersWithDuplicateUUID()
		{
			@Override
			public void reportProblem(String message)
			{
				reported.add(message);
			}
		});
		fixes.get(0).wrongValue = "anna";
		fixes.get(1).wrongValue = "anna";
		fixes.get(2).wrongValue = UID_1;
		fixes.get(3).wrongValue = UID_1;

		for (SecurityQuickFix fix : fixes)
		{
			assertNull(fix.parseAndAlterSecurityFile(file));
		}
		assertEquals(List.of("Cannot find more than 1 user with this name...", "Cannot find more than 1 user with this name...",
			"Cannot find more than 1 user with this UID...", "Cannot find more than 1 user with this UID..."), reported);
	}

	@Test
	void anEmptyUsersFileIsParsedAndLeftEmpty() throws JSONException
	{
		assertNull(withWrongValue(new RemoveGroupWithInvalidNameFromUserList(), "Administrators").parseAndAlterSecurityFile(""));
	}

	@Test
	void removeAccessMaskForMissingElementRemovesTheElementFromEveryGroup() throws JSONException
	{
		String file = permissions(Map.of("Administrators", Map.of(ELEMENT_1, Integer.valueOf(IRepository.VIEWABLE), ELEMENT_2,
			Integer.valueOf(IRepository.ACCESSIBLE)), "Editors", Map.of(ELEMENT_1, Integer.valueOf(IRepository.ACCESSIBLE))));

		String result = withWrongValue(new RemoveAccessMaskForMissingElement(), ELEMENT_1).parseAndAlterSecurityFile(file);

		// Editors has no permission left, so it is not written at all
		assertEquals(Map.of("Administrators", Map.of(ELEMENT_2, Integer.valueOf(IRepository.ACCESSIBLE))), readPermissions(result));
	}

	@Test
	void removeAccessMaskForMissingElementChangesNothingForAnElementWithoutPermissions() throws JSONException
	{
		String file = permissions(Map.of("Administrators", Map.of(ELEMENT_2, Integer.valueOf(IRepository.VIEWABLE))));

		assertNull(withWrongValue(new RemoveAccessMaskForMissingElement(), ELEMENT_1).parseAndAlterSecurityFile(file));
	}

	@Test
	void removeGroupReferencedInPermissionRemovesOnlyThatGroup() throws JSONException
	{
		String file = permissions(Map.of("Ghosts", Map.of(ELEMENT_1, Integer.valueOf(IRepository.VIEWABLE)), "Editors",
			Map.of(ELEMENT_2, Integer.valueOf(IRepository.ACCESSIBLE))));

		String result = withWrongValue(new RemoveGroupReferencedInPermission(), "Ghosts").parseAndAlterSecurityFile(file);

		assertEquals(Map.of("Editors", Map.of(ELEMENT_2, Integer.valueOf(IRepository.ACCESSIBLE))), readPermissions(result));
		assertNull(withWrongValue(new RemoveGroupReferencedInPermission(), "Nobody").parseAndAlterSecurityFile(file));
	}

	@Test
	void keepOneAccessMaskReportsAGroupWithoutPermissionsAndAnElementWithOneMask() throws JSONException
	{
		RemoveAllButOneOfTheAccessMasksForElement fix = new RemoveAllButOneOfTheAccessMasksForElement()
		{
			@Override
			public void reportProblem(String message)
			{
				reported.add(message);
			}
		};
		String file = permissions(Map.of("Editors", Map.of(ELEMENT_1, Integer.valueOf(IRepository.VIEWABLE))));

		fix.wrongValue = new String[] { ELEMENT_1, "Nobody" };
		assertNull(fix.parseAndAlterSecurityFile(file));
		fix.wrongValue = new String[] { ELEMENT_1, "Editors" };
		assertNull(fix.parseAndAlterSecurityFile(file));

		assertEquals(List.of("Cannot find permissions for this group/element pair.",
			"Cannot find more than 1 element access specified for this element/group pair..."), reported);
	}

	@Test
	void theNewUserAndGroupNameDialogsKnowWhichNamesAreTaken()
	{
		SecurityQuickFix.GetNewUserNameRunnable users = new SecurityQuickFix.GetNewUserNameRunnable(
			List.of(new User("anna", "hashA", UID_1)), "title", null);
		SecurityQuickFix.GetNewGroupNameRunnable groups = new SecurityQuickFix.GetNewGroupNameRunnable(List.of("Editors"), "title", null);

		assertTrue(users.userNameExists("anna"));
		assertFalse(users.userNameExists("Anna"));
		assertTrue(groups.groupNameExists("Editors"));
		assertFalse(groups.groupNameExists("Admins"));
	}
}
