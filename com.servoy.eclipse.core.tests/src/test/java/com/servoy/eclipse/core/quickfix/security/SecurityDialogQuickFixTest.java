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

import static com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.readUsersAndGroups;
import static com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.usersAndGroups;
import static com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.jface.dialogs.IInputValidator;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.dialogs.ElementListSelectionDialog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.quickfix.security.SecurityTestFiles.UsersAndGroups;
import com.servoy.eclipse.core.repository.EclipseUserManager;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.WorkspaceUserManager.User;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.server.shared.SecurityInfo;

/**
 * The security quick fixes that ask the user which users, access mask or name to use: the selection and input dialogs are
 * mocks that answer as the user would, the security file contents are real and the test reads back what the fix returns.
 */
class SecurityDialogQuickFixTest
{
	private static final String UID_1 = "11111111-1111-1111-1111-111111111111";
	private static final String ELEMENT = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";

	private final Shell shell = mock(Shell.class);
	private MockedStatic<Display> displays;
	private MockedStatic<MessageDialog> messageDialogs;

	/** what the selection dialog answers: the button, and which of the elements the fix offered (by index) the user chooses */
	private int selectionChoice = Window.OK;
	private int[] chosen = new int[0];
	/** the values the input dialogs answer, in order; an empty queue is a cancel */
	private final Deque<String> inputs = new ArrayDeque<>();
	/** what the validator of each input dialog answered for the probes, at the moment the dialog was opened */
	private final List<Map<String, String>> validatorAnswers = new ArrayList<>();
	private static final List<String> PROBES = List.of("", " ", "anna2", "bert", "Admins", "Administrators", "secret");
	private MockedConstruction<ElementListSelectionDialog> selectionDialogs;
	private MockedConstruction<InputDialog> inputDialogs;

	@BeforeEach
	void setUp()
	{
		Display display = mock(Display.class);
		when(display.getActiveShell()).thenReturn(shell);
		displays = mockStatic(Display.class);
		displays.when(Display::getCurrent).thenReturn(display);
		messageDialogs = mockStatic(MessageDialog.class);
		selectionDialogs = mockConstruction(ElementListSelectionDialog.class, (dialog, context) -> {
			Object[][] offered = new Object[1][];
			org.mockito.Mockito.doAnswer(invocation -> {
				offered[0] = invocation.getArgument(0);
				return null;
			}).when(dialog).setElements(org.mockito.ArgumentMatchers.any(Object[].class));
			when(Integer.valueOf(dialog.open())).thenAnswer(invocation -> Integer.valueOf(selectionChoice));
			when(dialog.getResult()).thenAnswer(invocation -> java.util.Arrays.stream(chosen).mapToObj(i -> offered[0][i]).toArray());
		});
		inputDialogs = mockConstruction(InputDialog.class, (dialog, context) -> {
			IInputValidator validator = (IInputValidator)context.arguments().get(4);
			String answer = inputs.poll();
			when(Integer.valueOf(dialog.open())).thenAnswer(invocation -> {
				Map<String, String> answers = new java.util.HashMap<>();
				PROBES.forEach(probe -> answers.put(probe, validator.isValid(probe)));
				validatorAnswers.add(answers);
				return Integer.valueOf(answer == null ? Window.CANCEL : Window.OK);
			});
			when(dialog.getValue()).thenReturn(answer);
		});
	}

	@AfterEach
	void tearDown()
	{
		inputDialogs.close();
		selectionDialogs.close();
		messageDialogs.close();
		displays.close();
		ServoyModelManager.setModelForTests(null);
	}

	private static <T extends SecurityQuickFix> T withWrongValue(T fix, Object wrongValue)
	{
		fix.wrongValue = wrongValue;
		return fix;
	}

	/** anna twice (different passwords), bert once; the second anna and bert in Administrators */
	private static UsersAndGroups duplicateNames()
	{
		UsersAndGroups content = usersAndGroups();
		content.groups().add("Administrators");
		content.users().add(new User("anna", "hashA", "uid-a1"));
		content.users().add(new User("anna", "hashB", "uid-a2"));
		content.users().add(new User("bert", "hashC", "uid-b"));
		content.usersForGroups().put("Administrators", new ArrayList<>(List.of("uid-a2", "uid-b")));
		return content;
	}

	/** two users with the same uid, both in Administrators by that uid */
	private static UsersAndGroups duplicateUids()
	{
		UsersAndGroups content = usersAndGroups();
		content.groups().add("Administrators");
		content.users().add(new User("anna", "hashA", UID_1));
		content.users().add(new User("bert", "hashB", UID_1));
		content.usersForGroups().put("Administrators", new ArrayList<>(List.of(UID_1)));
		return content;
	}

	private static User user(UsersAndGroups content, String name, String hash)
	{
		return content.users().stream().filter(u -> u.name.equals(name) && u.passwordHash.equals(hash)).findFirst().orElseThrow();
	}

	@Test
	void theChosenDuplicateUsersAreRemovedWithTheirGroupMemberships() throws Exception
	{
		UsersAndGroups content = duplicateNames();
		chosen = new int[] { 1 }; // the anna with hashB

		String result = withWrongValue(new RemoveSomeOfDuplicateUsers(), "anna").parseAndAlterSecurityFile(write(content));

		UsersAndGroups written = readUsersAndGroups(result);
		assertEquals(List.of("anna", "bert"), written.users().stream().map(u -> u.name).toList());
		assertEquals("hashA", written.users().get(0).passwordHash);
		assertEquals(List.of("uid-b"), written.usersForGroups().get("Administrators"));
		ElementListSelectionDialog dialog = selectionDialogs.constructed().get(0);
		verify(dialog).setMessage("Please select which user(s) should be removed.");
		verify(dialog).setMultipleSelection(true);
	}

	@Test
	void cancellingOrChoosingNobodyChangesNothing() throws Exception
	{
		String file = write(duplicateNames());

		selectionChoice = Window.CANCEL;
		assertNull(withWrongValue(new RemoveSomeOfDuplicateUsers(), "anna").parseAndAlterSecurityFile(file));

		selectionChoice = Window.OK;
		chosen = new int[0];
		assertNull(withWrongValue(new RemoveSomeOfDuplicateUsers(), "anna").parseAndAlterSecurityFile(file));
		assertNull(withWrongValue(new RenameSomeDuplicateUsers(), "anna").parseAndAlterSecurityFile(file));
	}

	@Test
	void theChosenDuplicateUsersAreRenamedToANameThatIsNotTaken() throws Exception
	{
		UsersAndGroups content = duplicateNames();
		chosen = new int[] { 1 };
		inputs.add("anna2");

		String result = withWrongValue(new RenameSomeDuplicateUsers(), "anna").parseAndAlterSecurityFile(write(content));

		assertEquals(List.of("anna", "anna2", "bert"), readUsersAndGroups(result).users().stream().map(u -> u.name).toList());
		Map<String, String> validator = validatorAnswers.get(0);
		assertEquals("Please specify user name", validator.get(" "));
		assertEquals("Another user with this name exists", validator.get("bert"));
		assertNull(validator.get("anna2"));
	}

	@Test
	void cancellingTheNewNameOfARenameChangesNothing() throws Exception
	{
		UsersAndGroups content = duplicateNames();
		chosen = new int[] { 1 };

		assertNull(withWrongValue(new RenameSomeDuplicateUsers(), "anna").parseAndAlterSecurityFile(write(content)));
	}

	@Test
	void removingAllUsersWithADuplicateUidAlsoRemovesTheUidFromTheGroups() throws Exception
	{
		UsersAndGroups content = duplicateUids();
		chosen = new int[] { 0, 1 };

		String result = withWrongValue(new RemoveSomeUsersWithDuplicateUUID(), UID_1).parseAndAlterSecurityFile(write(content));

		UsersAndGroups written = readUsersAndGroups(result);
		assertTrue(written.users().isEmpty());
		assertNull(written.usersForGroups().get("Administrators"), "the group lost its only member");
	}

	@Test
	void removingSomeUsersWithADuplicateUidKeepsTheUidInTheGroups() throws Exception
	{
		UsersAndGroups content = duplicateUids();
		chosen = new int[] { 1 }; // bert

		String result = withWrongValue(new RemoveSomeUsersWithDuplicateUUID(), UID_1).parseAndAlterSecurityFile(write(content));

		UsersAndGroups written = readUsersAndGroups(result);
		assertEquals(List.of("anna"), written.users().stream().map(u -> u.name).toList());
		assertEquals(List.of(UID_1), written.usersForGroups().get("Administrators"));
	}

	@Test
	void theChosenUsersWithADuplicateUidGetANewUid() throws Exception
	{
		UsersAndGroups content = duplicateUids();
		chosen = new int[] { 1 }; // bert

		String result = withWrongValue(new ReplaceUUIDForOneOfUsersWithDuplicateUUID(), UID_1).parseAndAlterSecurityFile(write(content));

		UsersAndGroups written = readUsersAndGroups(result);
		assertEquals(UID_1, user(written, "anna", "hashA").userUid);
		assertNotEquals(UID_1, user(written, "bert", "hashB").userUid);
		assertEquals(List.of(UID_1), written.usersForGroups().get("Administrators"), "the one that kept the uid stays in the group");
	}

	@Test
	void allUsersWithADuplicateUidGetANewUidAndTheGroupFollowsTheFirst() throws Exception
	{
		UsersAndGroups content = duplicateUids();
		chosen = new int[] { 0, 1 };

		String result = withWrongValue(new ReplaceUUIDForOneOfUsersWithDuplicateUUID(), UID_1).parseAndAlterSecurityFile(write(content));

		UsersAndGroups written = readUsersAndGroups(result);
		assertTrue(written.users().stream().noneMatch(u -> u.userUid.equals(UID_1)));
		assertEquals(List.of(user(written, "anna", "hashA").userUid), written.usersForGroups().get("Administrators"));
	}

	@Test
	void onlyTheChosenAccessMaskOfAnElementIsKept()
	{
		// a file cannot have the same element twice (json keys are unique), so the permissions are given as the reader would collect them
		List<SecurityInfo> editors = new ArrayList<>(List.of(new SecurityInfo(ELEMENT, IRepository.VIEWABLE), new SecurityInfo(ELEMENT,
			IRepository.ACCESSIBLE), new SecurityInfo("other", IRepository.VIEWABLE)));
		Map<String, List<SecurityInfo>> access = new java.util.HashMap<>(Map.of("Editors", editors));
		chosen = new int[] { 1 }; // the accessible mask

		boolean altered = withWrongValue(new RemoveAllButOneOfTheAccessMasksForElement(), new String[] { ELEMENT, "Editors" })
			.alterPermissionInfo(access);

		assertTrue(altered);
		assertEquals(List.of(ELEMENT + "=" + IRepository.ACCESSIBLE, "other=" + IRepository.VIEWABLE),
			editors.stream().map(si -> si.element_uid + "=" + si.access).toList());
		verify(selectionDialogs.constructed().get(0)).setMultipleSelection(false);
	}

	@Test
	void keepingTheMaskOfAnElementWithOneMaskIsAProblem()
	{
		List<String> reported = new ArrayList<>();
		RemoveAllButOneOfTheAccessMasksForElement fix = new RemoveAllButOneOfTheAccessMasksForElement()
		{
			@Override
			public void reportProblem(String message)
			{
				reported.add(message);
			}
		};
		fix.wrongValue = new String[] { ELEMENT, "Editors" };

		org.junit.jupiter.api.Assertions.assertFalse(fix.alterPermissionInfo(
			new java.util.HashMap<>(Map.of("Editors", new ArrayList<>(List.of(new SecurityInfo(ELEMENT, IRepository.VIEWABLE)))))));
		org.junit.jupiter.api.Assertions.assertFalse(fix.alterPermissionInfo(new java.util.HashMap<>()));

		assertEquals(List.of("Cannot find more than 1 element access specified for this element/group pair...",
			"Cannot find permissions for this group/element pair."), reported);
		assertTrue(selectionDialogs.constructed().isEmpty());
	}

	@Test
	void aUserIsCreatedForAUidThatAGroupReferences() throws Exception
	{
		inputs.add("carl");
		inputs.add("secret");

		String result = withWrongValue(new CreateUserFromGroupReferenceUUID(), UID_1).parseAndAlterSecurityFile(write(duplicateUids()));

		User carl = readUsersAndGroups(result).users().stream().filter(u -> u.name.equals("carl")).findFirst().orElseThrow();
		assertEquals(UID_1, carl.userUid);
		assertNotEquals("secret", carl.passwordHash, "the password is hashed");
		assertEquals("Please specify password", validatorAnswers.get(1).get(""));
		assertNull(validatorAnswers.get(1).get("secret"));
	}

	@Test
	void noUserIsCreatedWhenTheNameOrThePasswordIsCancelled() throws Exception
	{
		String file = write(duplicateUids());

		assertNull(withWrongValue(new CreateUserFromGroupReferenceUUID(), UID_1).parseAndAlterSecurityFile(file));
		inputs.add("carl");
		assertNull(withWrongValue(new CreateUserFromGroupReferenceUUID(), UID_1).parseAndAlterSecurityFile(file));
	}

	@Test
	void aGroupWithAnInvalidNameIsRenamedWithItsMembers() throws Exception
	{
		UsersAndGroups content = duplicateUids();
		inputs.add("Admins");

		String result = withWrongValue(new RenameGroupWithInvalidName(), "Administrators").parseAndAlterSecurityFile(write(content));

		UsersAndGroups written = readUsersAndGroups(result);
		assertEquals(List.of("Admins"), written.groups());
		assertEquals(List.of(UID_1), written.usersForGroups().get("Admins"));
		Map<String, String> validator = validatorAnswers.get(0);
		assertEquals("Please specify permission name", validator.get(""));
		assertEquals("Another permission with this name exists", validator.get("Administrators"));
		assertNull(validator.get("Admins"));
	}

	@Test
	void aGroupThatIsOnlyInTheUserListIsRenamedAndDeclared() throws Exception
	{
		UsersAndGroups content = usersAndGroups();
		content.users().add(new User("anna", "hashA", UID_1));
		content.usersForGroups().put("bad name", new ArrayList<>(List.of(UID_1)));
		inputs.add("Editors");

		String result = withWrongValue(new RenameGroupWithInvalidNameInUserListAndAdd(), "bad name").parseAndAlterSecurityFile(write(content));

		UsersAndGroups written = readUsersAndGroups(result);
		assertEquals(List.of("Editors"), written.groups());
		assertEquals(List.of(UID_1), written.usersForGroups().get("Editors"));
		assertNull(written.usersForGroups().get("bad name"));
	}

	@Test
	void cancellingAGroupRenameChangesNothing() throws Exception
	{
		String file = write(duplicateUids());

		assertNull(withWrongValue(new RenameGroupWithInvalidName(), "Administrators").parseAndAlterSecurityFile(file));
		assertNull(withWrongValue(new RenameGroupWithInvalidNameInUserListAndAdd(), "Administrators").parseAndAlterSecurityFile(file));
	}

	private IMarker markerOn(IProject project)
	{
		IResource resource = mock(IResource.class);
		when(resource.getProject()).thenReturn(project);
		IMarker marker = mock(IMarker.class);
		when(marker.getResource()).thenReturn(resource);
		return marker;
	}

	private EclipseUserManager activeSolution(IProject resources, IProject module)
	{
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		ServoyResourcesProject resourcesProject = mock(ServoyResourcesProject.class);
		when(resourcesProject.getProject()).thenReturn(resources);
		when(model.getActiveResourcesProject()).thenReturn(resourcesProject);
		ServoyProject moduleProject = mock(ServoyProject.class);
		when(moduleProject.getProject()).thenReturn(module);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { moduleProject });
		EclipseUserManager userManager = mock(EclipseUserManager.class);
		when(model.getUserManager()).thenReturn(userManager);
		ServoyModelManager.setModelForTests(model);
		return userManager;
	}

	@Test
	void discardingTheSecurityInfoOfAnActiveModuleRewritesItAfterTheUserConfirms() throws Exception
	{
		IProject module = mock(IProject.class);
		EclipseUserManager userManager = activeSolution(mock(IProject.class), module);
		messageDialogs.when(() -> MessageDialog.openQuestion(org.mockito.ArgumentMatchers.eq(shell), org.mockito.ArgumentMatchers.eq("Confirm discard"),
			org.mockito.ArgumentMatchers.anyString())).thenReturn(Boolean.TRUE);

		DiscardExistingSecurityInfo.getInstance().run(markerOn(module));

		verify(userManager).writeAllSecurityInformation(true);
		assertTrue(DiscardExistingSecurityInfo.getInstance().canHandleMarker(mock(IMarker.class)));
	}

	@Test
	void discardingIsNotDoneWhenTheUserSaysNoOrTheProjectIsNotActive() throws Exception
	{
		IProject resources = mock(IProject.class);
		EclipseUserManager userManager = activeSolution(resources, mock(IProject.class));

		DiscardExistingSecurityInfo.getInstance().run(markerOn(resources));
		DiscardExistingSecurityInfo.getInstance().run(markerOn(mock(IProject.class)));

		verify(userManager, never()).writeAllSecurityInformation(org.mockito.ArgumentMatchers.anyBoolean());
	}

	/** the users and groups file of the resources project, with the given contents; what the fix writes is kept in written */
	private org.eclipse.core.resources.IFile usersFileOf(IProject resources, UsersAndGroups content, String[] written) throws Exception
	{
		org.eclipse.core.resources.IFile usersFile = mock(org.eclipse.core.resources.IFile.class);
		when(usersFile.getProject()).thenReturn(resources);
		when(Boolean.valueOf(usersFile.exists())).thenReturn(Boolean.TRUE);
		String file = write(content);
		when(usersFile.getContents(true)).thenAnswer(invocation -> new java.io.ByteArrayInputStream(file.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		org.mockito.Mockito.doAnswer(invocation -> {
			written[0] = new String(invocation.<java.io.InputStream> getArgument(0).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			return null;
		}).when(usersFile).setContents(org.mockito.ArgumentMatchers.any(java.io.InputStream.class), org.mockito.ArgumentMatchers.anyBoolean(),
			org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.any());
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		ServoyResourcesProject resourcesProject = mock(ServoyResourcesProject.class);
		when(resourcesProject.getProject()).thenReturn(resources);
		when(model.getActiveResourcesProject()).thenReturn(resourcesProject);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);
		com.servoy.eclipse.model.repository.DataModelManager dmm = mock(com.servoy.eclipse.model.repository.DataModelManager.class);
		when(dmm.getSecurityFile()).thenReturn(usersFile);
		when(model.getDataModelManager()).thenReturn(dmm);
		ServoyModelManager.setModelForTests(model);
		return usersFile;
	}

	@Test
	void aGroupThatPermissionsReferToIsDeclaredInTheUsersFile() throws Exception
	{
		String[] written = new String[1];
		usersFileOf(mock(IProject.class), duplicateUids(), written);
		Map<String, List<SecurityInfo>> access = new java.util.HashMap<>(Map.of("Editors", new ArrayList<>(List.of(new SecurityInfo(ELEMENT,
			IRepository.VIEWABLE)))));

		boolean permissionsAltered = withWrongValue(new DeclareGroupReferencedInPermissions(), "Editors").alterPermissionInfo(access);

		org.junit.jupiter.api.Assertions.assertFalse(permissionsAltered, "the permissions keep their group name");
		assertEquals(List.of("Administrators", "Editors"), readUsersAndGroups(written[0]).groups());
		assertTrue(inputDialogs.constructed().isEmpty(), "a valid name is declared without asking");
	}

	@Test
	void aGroupWithoutANameIsNamedByTheUserInTheUsersFileAndThePermissions() throws Exception
	{
		String[] written = new String[1];
		usersFileOf(mock(IProject.class), duplicateUids(), written);
		List<SecurityInfo> permissions = new ArrayList<>(List.of(new SecurityInfo(ELEMENT, IRepository.VIEWABLE)));
		Map<String, List<SecurityInfo>> access = new java.util.HashMap<>();
		access.put("", permissions);
		inputs.add("Editors");

		boolean permissionsAltered = withWrongValue(new DeclareGroupReferencedInPermissions(), "").alterPermissionInfo(access);

		assertTrue(permissionsAltered);
		assertEquals(Map.of("Editors", permissions), access);
		assertEquals(List.of("Administrators", "Editors"), readUsersAndGroups(written[0]).groups());
	}
}
