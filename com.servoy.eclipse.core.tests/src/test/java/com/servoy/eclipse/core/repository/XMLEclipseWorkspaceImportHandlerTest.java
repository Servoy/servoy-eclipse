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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.model.repository.WorkspaceUserManager;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.RootObjectMetaData;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.ILogLevel;
import com.servoy.j2db.util.Pair;
import com.servoy.j2db.util.PersistIdentifier;
import com.servoy.j2db.util.ServoyException;
import com.servoy.j2db.util.UUID;
import com.servoy.j2db.util.xmlxport.GroupInfo;
import com.servoy.j2db.util.xmlxport.GroupInfo.GroupElementInfo;
import com.servoy.j2db.util.xmlxport.IXMLImportHandlerVersions11AndHigher;
import com.servoy.j2db.util.xmlxport.IXMLImportUserChannel;
import com.servoy.j2db.util.xmlxport.ImportInfo;
import com.servoy.j2db.util.xmlxport.ImportTransactable;
import com.servoy.j2db.util.xmlxport.RootObjectImportInfo;
import com.servoy.j2db.util.xmlxport.RootObjectInfo.RootElementInfo;
import com.servoy.j2db.util.xmlxport.UserInfo;

/**
 * The workspace side of a solution import: naming the imported root objects, importing security and users, the failure
 * handling and the delegation to the import handler of the server. The repository, the user manager, the server handler
 * and the user channel are mocks.
 */
class XMLEclipseWorkspaceImportHandlerTest
{
	private static final String CLIENT = "developer";

	private final IXMLImportHandlerVersions11AndHigher x11handler = mock(IXMLImportHandlerVersions11AndHigher.class);
	private final IXMLImportUserChannel channel = mock(IXMLImportUserChannel.class);
	private final EclipseRepository repository = mock(EclipseRepository.class);
	private final WorkspaceUserManager userManager = mock(WorkspaceUserManager.class);
	private final IProgressMonitor monitor = mock(IProgressMonitor.class);
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final List<IProject> createdProjects = new ArrayList<>();
	private final ImportInfo importInfo = new ImportInfo();
	private XMLEclipseWorkspaceImportHandlerVersions11AndHigher handler;

	@BeforeEach
	void setUp()
	{
		when(x11handler.getUserChannel()).thenReturn(channel);
		IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
		when(server.getClientId()).thenReturn(CLIENT);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(server);
		ServoyModelManager.setModelForTests(model);
		handler = new XMLEclipseWorkspaceImportHandlerVersions11AndHigher(x11handler, repository, null, userManager, monitor, createdProjects, false);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		ApplicationServerRegistry.destroy();
	}

	private static RootObjectImportInfo rootObject(String name, int typeId)
	{
		RootObjectImportInfo info = new RootObjectImportInfo();
		info.uuid = UUID.randomUUID();
		info.info = new com.servoy.j2db.util.xmlxport.RootObjectInfo();
		info.info.name = name;
		info.info.elementInfo.typeId = typeId;
		return info;
	}

	private static RootObjectMetaData metaData(UUID uuid, String name, int typeId)
	{
		return new RootObjectMetaData(uuid, name, typeId, 1, 1);
	}

	@Test
	void aNewSolutionKeepsItsName() throws Exception
	{
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);

		handler.getRootObjectNameForImport(importInfo, solution);

		verify(x11handler).addSubstitutionName(importInfo, "crm", solution, IRepository.SOLUTIONS);
		assertFalse(solution.skip);
	}

	@Test
	void aSolutionWhoseNameDiffersOnlyInCaseIsRefused() throws Exception
	{
		when(repository.getRootObjectMetaDatasForType(IRepository.SOLUTIONS))
			.thenReturn(new RootObjectMetaData[] { metaData(UUID.randomUUID(), "CRM", IRepository.SOLUTIONS) });

		RepositoryException e = assertThrows(RepositoryException.class,
			() -> handler.getRootObjectNameForImport(importInfo, rootObject("crm", IRepository.SOLUTIONS)));

		assertTrue(e.getMessage().startsWith("A different solution with the name 'CRM' already exists in the workspace"), e.getMessage());
	}

	@Test
	void theSameSolutionIsOverwrittenWithItsWorkspaceNameOrSkipped() throws Exception
	{
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);
		when(repository.getRootObjectMetaData(solution.uuid)).thenReturn(metaData(solution.uuid, "crm_local", IRepository.SOLUTIONS));
		when(Integer.valueOf(channel.askStyleAlreadyExistsAction("crm"))).thenReturn(Integer.valueOf(IXMLImportUserChannel.OVERWRITE_ACTION),
			Integer.valueOf(IXMLImportUserChannel.SKIP_ACTION));

		handler.getRootObjectNameForImport(importInfo, solution);
		verify(repository).removeRootObject(solution.uuid);
		verify(x11handler).addSubstitutionName(importInfo, "crm_local", solution, IRepository.SOLUTIONS);

		RootObjectImportInfo again = rootObject("crm", IRepository.SOLUTIONS);
		again.uuid = solution.uuid;
		handler.getRootObjectNameForImport(importInfo, again);
		assertTrue(again.skip);
	}

	@Test
	void anotherSolutionWithTheSameNameIsRenamedUntilTheNameIsFree() throws Exception
	{
		when(repository.getRootObjectMetaData("crm", IRepository.SOLUTIONS)).thenReturn(metaData(UUID.randomUUID(), "crm", IRepository.SOLUTIONS));
		when(repository.getRootObjectMetaData("crm2", IRepository.SOLUTIONS)).thenReturn(metaData(UUID.randomUUID(), "crm2", IRepository.SOLUTIONS));
		when(Integer.valueOf(channel.askRenameRootObjectAction(anyString(), eq(IRepository.SOLUTIONS))))
			.thenReturn(Integer.valueOf(IXMLImportUserChannel.RENAME_ACTION));
		when(channel.getNewName()).thenReturn("crm2", "crm3");
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);

		handler.getRootObjectNameForImport(importInfo, solution);

		verify(x11handler).addSubstitutionName(importInfo, "crm3", solution, IRepository.SOLUTIONS);
	}

	@Test
	void anotherSolutionWithTheSameNameCanBeSkippedOrStopsTheImport() throws Exception
	{
		when(repository.getRootObjectMetaData("crm", IRepository.SOLUTIONS)).thenReturn(metaData(UUID.randomUUID(), "crm", IRepository.SOLUTIONS));
		when(Integer.valueOf(channel.askRenameRootObjectAction("crm", IRepository.SOLUTIONS))).thenReturn(
			Integer.valueOf(IXMLImportUserChannel.SKIP_ACTION), Integer.valueOf(IXMLImportUserChannel.CANCEL_ACTION), Integer.valueOf(99));

		RootObjectImportInfo skipped = rootObject("crm", IRepository.SOLUTIONS);
		handler.getRootObjectNameForImport(importInfo, skipped);
		assertTrue(skipped.skip);

		RepositoryException cancelled = assertThrows(RepositoryException.class,
			() -> handler.getRootObjectNameForImport(importInfo, rootObject("crm", IRepository.SOLUTIONS)));
		assertEquals(ServoyException.InternalCodes.OPERATION_CANCELLED, cancelled.getErrorCode());
		RepositoryException unknown = assertThrows(RepositoryException.class,
			() -> handler.getRootObjectNameForImport(importInfo, rootObject("crm", IRepository.SOLUTIONS)));
		assertEquals(ServoyException.INVALID_INPUT, unknown.getErrorCode());
	}

	@Test
	void aProtectedSolutionCannotBeRenamed() throws Exception
	{
		when(repository.getRootObjectMetaData("crm", IRepository.SOLUTIONS)).thenReturn(metaData(UUID.randomUUID(), "crm", IRepository.SOLUTIONS));
		importInfo.isProtected = true;

		RepositoryException e = assertThrows(RepositoryException.class,
			() -> handler.getRootObjectNameForImport(importInfo, rootObject("crm", IRepository.SOLUTIONS)));

		assertTrue(e.getMessage().contains("the import is protected"), e.getMessage());
		verify(channel, never()).askRenameRootObjectAction(anyString(), anyInt());
	}

	@Test
	void stylesAreCheckedAgainstTheResourcesProject() throws Exception
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn("resources");
		ServoyResourcesProject resources = mock(ServoyResourcesProject.class);
		when(resources.getProject()).thenReturn(project);
		handler = new XMLEclipseWorkspaceImportHandlerVersions11AndHigher(x11handler, repository, resources, userManager, monitor, createdProjects, false);
		RootObjectImportInfo style = rootObject("blue", IRepository.STYLES);
		when(repository.deserializeMetaDatas("resources", IRepository.STYLES))
			.thenReturn(new RootObjectMetaData[] { metaData(UUID.randomUUID(), "blue", IRepository.STYLES) });
		when(Integer.valueOf(channel.askRenameRootObjectAction("blue", IRepository.STYLES))).thenReturn(Integer.valueOf(IXMLImportUserChannel.RENAME_ACTION));
		when(channel.getNewName()).thenReturn("blue2");

		handler.getRootObjectNameForImport(importInfo, style);

		verify(x11handler).addSubstitutionName(importInfo, "blue2", style, IRepository.STYLES);
	}

	@Test
	void aStyleWhoseNameDiffersOnlyInCaseIsRefusedAndTheSameStyleCanBeOverwritten() throws Exception
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn("resources");
		ServoyResourcesProject resources = mock(ServoyResourcesProject.class);
		when(resources.getProject()).thenReturn(project);
		handler = new XMLEclipseWorkspaceImportHandlerVersions11AndHigher(x11handler, repository, resources, userManager, monitor, createdProjects, false);
		RootObjectImportInfo style = rootObject("blue", IRepository.STYLES);
		when(repository.deserializeMetaDatas("resources", IRepository.STYLES))
			.thenReturn(new RootObjectMetaData[] { metaData(style.uuid, "blue", IRepository.STYLES) });
		when(Integer.valueOf(channel.askStyleAlreadyExistsAction("blue"))).thenReturn(Integer.valueOf(IXMLImportUserChannel.OVERWRITE_ACTION));

		handler.getRootObjectNameForImport(importInfo, style);
		verify(repository).removeRootObject(style.uuid);

		assertThrows(RepositoryException.class, () -> handler.getRootObjectNameForImport(importInfo, rootObject("BLUE", IRepository.STYLES)));
	}

	private static GroupInfo group(String name, GroupElementInfo... elements)
	{
		GroupInfo group = new GroupInfo();
		group.name = name;
		for (GroupElementInfo element : elements)
		{
			group.elementInfoSet.add(element);
		}
		return group;
	}

	private static GroupElementInfo element(String uuid, int elementAccess, int columnAccess)
	{
		GroupElementInfo element = new GroupElementInfo();
		element.elementUuid = uuid;
		element.elementAccess = elementAccess;
		element.columnInfoAccess = columnAccess;
		return element;
	}

	@Test
	void withoutSecurityInfoNothingIsImported() throws Exception
	{
		handler.importSecurityInfo(importInfo, rootObject("crm", IRepository.SOLUTIONS));

		verifyNoInteractions(userManager);
	}

	@Test
	void aNewGroupIsCreatedWithItsTableAccessOnTheRenamedServer() throws Exception
	{
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);
		solution.securityInfoSet = Set.of(group("Editors", element("example.orders.amount", -1, 3)));
		importInfo.substitutionMap.put(Integer.valueOf(IRepository.SERVERS), Map.of("example", "example_data"));
		when(Integer.valueOf(userManager.getGroupId(CLIENT, "Editors"))).thenReturn(Integer.valueOf(-1));

		handler.importSecurityInfo(importInfo, solution);

		verify(userManager).createGroup(CLIENT, "Editors");
		verify(userManager).setTableSecurityAccess(CLIENT, "Editors", Integer.valueOf(3), "example_data", "orders", "amount");
	}

	@Test
	void aTableAccessWithoutAColumnIsInvalid()
	{
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);
		solution.securityInfoSet = Set.of(group("Editors", element("example.orders", -1, 3)));
		when(Integer.valueOf(userManager.getGroupId(CLIENT, "Editors"))).thenReturn(Integer.valueOf(-1));

		RepositoryException e = assertThrows(RepositoryException.class, () -> handler.importSecurityInfo(importInfo, solution));
		assertEquals("Invalid value in security element.", e.getMessage());
	}

	@Test
	void formElementAccessIsAddedForTheFormThatHasTheElement() throws Exception
	{
		String formUuid = UUID.randomUUID().toString();
		String elementUuid = UUID.randomUUID().toString();
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);
		RootElementInfo form = new RootElementInfo();
		form.typeId = IRepository.FORMS;
		form.uuid = formUuid;
		RootElementInfo button = new RootElementInfo();
		button.uuid = elementUuid;
		form.children.add(button);
		solution.info.elementInfo.children.add(form);
		solution.securityInfoSet = Set.of(group("Editors", element(elementUuid, 1, -1)));
		when(Integer.valueOf(userManager.getGroupId(CLIENT, "Editors"))).thenReturn(Integer.valueOf(-1));

		handler.importSecurityInfo(importInfo, solution);

		verify(userManager).addFormSecurityAccess("Editors", Integer.valueOf(1), elementUuid, UUID.fromString(formUuid));
	}

	@Test
	void aCleanImportUsesTheNewUuidsOfTheElementAndTheForm() throws Exception
	{
		String formUuid = UUID.randomUUID().toString();
		String elementUuid = UUID.randomUUID().toString();
		UUID newForm = UUID.randomUUID();
		UUID newElement = UUID.randomUUID();
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);
		RootElementInfo form = new RootElementInfo();
		form.typeId = IRepository.FORMS;
		form.uuid = formUuid;
		RootElementInfo button = new RootElementInfo();
		button.uuid = elementUuid;
		form.children.add(button);
		solution.info.elementInfo.children.add(form);
		solution.securityInfoSet = Set.of(group("Editors", element(elementUuid, 1, -1)));
		importInfo.cleanImport = true;
		importInfo.cleanImportUUIDMap.put(formUuid, newForm);
		importInfo.cleanImportUUIDMap.put(elementUuid, newElement);
		when(Integer.valueOf(userManager.getGroupId(CLIENT, "Editors"))).thenReturn(Integer.valueOf(-1));

		handler.importSecurityInfo(importInfo, solution);

		verify(userManager).addFormSecurityAccess("Editors", Integer.valueOf(1), PersistIdentifier.fromSimpleUUID(newElement).toJSONString(), newForm);
	}

	@Test
	void anExistingGroupIsOnlyUpdatedWhenTheUserAgrees() throws Exception
	{
		when(Integer.valueOf(userManager.getGroupId(CLIENT, "Editors"))).thenReturn(Integer.valueOf(4));
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);
		solution.securityInfoSet = Set.of(group("Editors", element("example.orders.amount", -1, 3)));
		when(Integer.valueOf(channel.askGroupAlreadyExistsAction("Editors"))).thenReturn(Integer.valueOf(IXMLImportUserChannel.CANCEL_ACTION),
			Integer.valueOf(IXMLImportUserChannel.OVERWRITE_ACTION), Integer.valueOf(99));

		handler.importSecurityInfo(importInfo, solution);
		verify(userManager, never()).setTableSecurityAccess(any(), any(), any(), any(), any(), any());

		handler.importSecurityInfo(importInfo, solution);
		verify(userManager).setTableSecurityAccess(CLIENT, "Editors", Integer.valueOf(3), "example", "orders", "amount");
		verify(userManager, never()).createGroup(any(), any());

		assertThrows(RepositoryException.class, () -> handler.importSecurityInfo(importInfo, solution));
	}

	@Test
	void anExistingGroupWithoutRightsIsLeftAloneOutsideACleanImport() throws Exception
	{
		when(Integer.valueOf(userManager.getGroupId(CLIENT, "Editors"))).thenReturn(Integer.valueOf(4));
		RootObjectImportInfo solution = rootObject("crm", IRepository.SOLUTIONS);
		solution.securityInfoSet = Set.of(group("Editors"));

		handler.importSecurityInfo(importInfo, solution);

		verify(channel, never()).askGroupAlreadyExistsAction(anyString());
	}

	private static UserInfo user(String name, String... groups)
	{
		UserInfo user = new UserInfo();
		user.name = name;
		user.password = "hash";
		user.uid = UUID.randomUUID().toString();
		user.groupSet.addAll(List.of(groups));
		return user;
	}

	@Test
	void usersAreNotImportedWithoutUsersOrWhenTheUserDeclines()
	{
		handler.importUserInfo(null);
		when(Integer.valueOf(channel.askUserImportPolicy())).thenReturn(Integer.valueOf(IXMLImportUserChannel.IMPORT_USER_POLICY_DONT));

		handler.importUserInfo(Set.of(user("anna")));

		verify(channel).info("Skipped import of user information", ILogLevel.INFO);
		verifyNoInteractions(userManager);
	}

	@Test
	void newUsersAreCreatedAndAddedToTheirGroups() throws Exception
	{
		when(Integer.valueOf(channel.askUserImportPolicy())).thenReturn(Integer.valueOf(IXMLImportUserChannel.IMPORT_USER_POLICY_CREATE_U_UPDATE_G));
		UserInfo anna = user("anna", "Editors", "Unknown");
		when(Integer.valueOf(userManager.getUserIdByUserName(CLIENT, "anna"))).thenReturn(Integer.valueOf(-1));
		when(Integer.valueOf(userManager.createUser(CLIENT, "anna", "hash", anna.uid, true))).thenReturn(Integer.valueOf(5));
		when(Integer.valueOf(userManager.getGroupId(CLIENT, "Editors"))).thenReturn(Integer.valueOf(7));
		when(Integer.valueOf(userManager.getGroupId(CLIENT, "Unknown"))).thenReturn(Integer.valueOf(-1));

		handler.importUserInfo(Set.of(anna));

		verify(userManager).addUserToGroup(CLIENT, 5, 7);
		verify(channel).info("Could not find group with name `Unknown', user 'anna' not added.", ILogLevel.ERROR);
		verify(channel).notifyWorkDone(-1);
	}

	@Test
	void theAdministratorsGroupIsCreatedWhenMissingButUsersAreOnlyAddedWhenAllowed() throws Exception
	{
		when(Integer.valueOf(channel.askUserImportPolicy())).thenReturn(Integer.valueOf(IXMLImportUserChannel.IMPORT_USER_POLICY_CREATE_U_UPDATE_G));
		when(Integer.valueOf(userManager.getUserIdByUserName(CLIENT, "admin"))).thenReturn(Integer.valueOf(3));
		when(Integer.valueOf(userManager.getGroupId(CLIENT, IRepository.ADMIN_GROUP))).thenReturn(Integer.valueOf(-1));
		when(Integer.valueOf(userManager.createGroup(CLIENT, IRepository.ADMIN_GROUP))).thenReturn(Integer.valueOf(1));

		handler.importUserInfo(Set.of(user("admin", IRepository.ADMIN_GROUP)));
		verify(userManager, never()).addUserToGroup(any(), anyInt(), anyInt());
		verify(channel).info("User 'admin' not added to '" + IRepository.ADMIN_GROUP + "'.", ILogLevel.INFO);

		when(Boolean.valueOf(channel.getAddUsersToAdministratorGroup())).thenReturn(Boolean.TRUE);
		handler.importUserInfo(Set.of(user("admin", IRepository.ADMIN_GROUP)));
		verify(userManager).addUserToGroup(CLIENT, 3, 1);
	}

	@Test
	void overwritingUsersDeletesTheExistingUserFirst() throws Exception
	{
		when(Integer.valueOf(channel.askUserImportPolicy())).thenReturn(Integer.valueOf(IXMLImportUserChannel.IMPORT_USER_POLICY_OVERWRITE_COMPLETELY));
		UserInfo anna = user("anna");
		when(Integer.valueOf(userManager.getUserIdByUserName(CLIENT, "anna"))).thenReturn(Integer.valueOf(9));
		when(Integer.valueOf(userManager.createUser(CLIENT, "anna", "hash", anna.uid, true))).thenReturn(Integer.valueOf(-1));

		handler.importUserInfo(Set.of(anna));

		verify(userManager).deleteUser(CLIENT, 9);
		verify(channel).info("Could not create user with name `anna'.", ILogLevel.ERROR);
	}

	@Test
	void aFailingUserImportIsReportedAndDoesNotStopTheImport() throws Exception
	{
		when(Integer.valueOf(channel.askUserImportPolicy())).thenReturn(Integer.valueOf(IXMLImportUserChannel.IMPORT_USER_POLICY_CREATE_U_UPDATE_G));
		when(Integer.valueOf(userManager.getUserIdByUserName(CLIENT, "anna"))).thenReturn(Integer.valueOf(-1));
		ServoyException failure = new ServoyException(ServoyException.INVALID_INPUT);
		doThrow(failure).when(userManager).createUser(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());

		handler.importUserInfo(Set.of(user("anna")));

		verify(channel).info("User information import failed: " + failure, ILogLevel.ERROR);
	}

	@Test
	void aFailedImportDeactivatesTheSolutionAndDeletesTheCreatedProjects() throws Exception
	{
		IProject created = mock(IProject.class);
		IProject undeletable = mock(IProject.class);
		doThrow(new RuntimeException("locked")).when(undeletable).delete(true, true, null);
		createdProjects.add(undeletable);
		createdProjects.add(created);
		ImportTransactable transactable = mock(ImportTransactable.class);
		Exception failure = new Exception("broken");

		handler.importingFailed(importInfo, transactable, failure);

		verify(model).setActiveProject(null, false);
		verify(created).delete(true, true, null);
		verify(transactable).processPostRollBack();
		verify(x11handler).importingFailed(importInfo, transactable, failure);
	}

	@Test
	void theOtherStepsAreDoneByTheServerHandler() throws Exception
	{
		RootObjectImportInfo root = rootObject("crm", IRepository.SOLUTIONS);
		ImportTransactable transactable = mock(ImportTransactable.class);
		when(Boolean.valueOf(x11handler.checkI18NStorage())).thenReturn(Boolean.TRUE);

		handler.getRootObjectIdForImport(importInfo, root);
		handler.addSubstitutionName(importInfo, "x", root, IRepository.SOLUTIONS);
		handler.executePreImport(importInfo, null, transactable);
		handler.importingDone(importInfo, null, transactable);
		handler.startImport(transactable);
		handler.importRevisionInfo(importInfo);
		handler.setStyleActiveRelease(null);
		handler.setAskForImportServerName(true);
		handler.checkDatabaseInfo(importInfo, transactable);
		handler.importDatabaseInfo(importInfo, transactable);
		handler.importSampleData(null, importInfo);
		handler.importBlobs(null, null, importInfo, null);
		handler.checkMovedObjects(importInfo);

		assertTrue(handler.checkI18NStorage());
		assertSame(channel, handler.getUserChannel());
		assertTrue(handler.shouldCheckRepositorySolutionsOverride());
		verify(x11handler).getRootObjectIdForImport(importInfo, root);
		verify(x11handler).addSubstitutionName(importInfo, "x", root, IRepository.SOLUTIONS);
		verify(x11handler).executePreImport(importInfo, null, transactable);
		verify(x11handler).importingDone(importInfo, null, transactable);
		verify(x11handler).startImport(transactable);
		verify(x11handler).importRevisionInfo(importInfo);
		verify(x11handler).setStyleActiveRelease(null);
		verify(x11handler).setAskForImportServerName(true);
		verify(x11handler).checkDatabaseInfo(importInfo, transactable);
		verify(x11handler).importDatabaseInfo(importInfo, transactable);
		verify(x11handler).importSampleData(null, importInfo);
		verify(x11handler).importBlobs(null, null, importInfo, null);
		verify(monitor).setTaskName("Importing database info");
	}

	@Test
	void webPackagesAreKeptPerSolution(@TempDir File dir) throws Exception
	{
		File jar = new File(dir, "import.jar");
		try (JarOutputStream out = new JarOutputStream(new FileOutputStream(jar)))
		{
			out.putNextEntry(new JarEntry("packages/one.zip"));
			out.write("one".getBytes(StandardCharsets.UTF_8));
			out.closeEntry();
		}

		try (JarFile jarFile = new JarFile(jar))
		{
			handler.loadWebPackage("crm", "one", jarFile, jarFile.getJarEntry("packages/one.zip"));
		}

		List<Pair<String, byte[]>> packages = handler.getWebPackages("crm");
		assertEquals(1, packages.size());
		assertEquals("one", packages.get(0).getLeft());
		assertEquals("one", new String(packages.get(0).getRight(), StandardCharsets.UTF_8));
		assertNull(handler.getWebPackages("other"));
	}

	private File webPackageJar(File dir, String entryName, byte[] content) throws Exception
	{
		File jar = new File(dir, "import_" + System.nanoTime() + ".jar");
		try (JarOutputStream out = new JarOutputStream(new FileOutputStream(jar)))
		{
			out.putNextEntry(new JarEntry(entryName));
			out.write(content);
			out.closeEntry();
		}
		return jar;
	}

	@Test
	void theEclipsePathCollapsesDotDotSegmentsSoAHostileNameLeavesTheWebPackagesFolder()
	{
		// this is why the name must be validated: the path built by the import resolves into another project
		assertEquals("otherproject/file", new Path("crm/ng_web_packages/../../otherproject/file").toString());
	}

	@Test
	void hostileWebPackageNamesAreRejected(@TempDir File dir) throws Exception
	{
		String[] hostile = { "../x", "a/../../b", "/abs", "C:/x", "a\\b", "", "a/./b", "a//b", "a/..", "x\u0000y" };
		for (String name : hostile)
		{
			File jar = webPackageJar(dir, "packages/entry.zip", "x".getBytes(StandardCharsets.UTF_8));
			try (JarFile jarFile = new JarFile(jar))
			{
				handler.loadWebPackage("crm", name, jarFile, jarFile.getJarEntry("packages/entry.zip"));
			}
		}
		assertNull(handler.getWebPackages("crm"));
		assertFalse(XMLEclipseWorkspaceImportHandlerVersions11AndHigher.isValidWebPackageName(null));
	}

	@Test
	void plainNamesAreAcceptedAndPathLikeNamesRejected()
	{
		for (String ok : new String[] { "crm", "my server", "a.b", "..x", "t_1" })
		{
			assertTrue(XMLEclipseWorkspaceImportHandlerVersions11AndHigher.isPlainName(ok), ok);
		}
		for (String bad : new String[] { null, "", ".", "..", "a/b", "..\\x", "a\\b", "C:x", "a\u0000b" })
		{
			assertFalse(XMLEclipseWorkspaceImportHandlerVersions11AndHigher.isPlainName(bad), String.valueOf(bad));
		}
	}

	@Test
	void aNormalNestedWebPackageNameIsKept(@TempDir File dir) throws Exception
	{
		File jar = webPackageJar(dir, "packages/entry.zip", "x".getBytes(StandardCharsets.UTF_8));
		try (JarFile jarFile = new JarFile(jar))
		{
			handler.loadWebPackage("crm", "sub/one.zip", jarFile, jarFile.getJarEntry("packages/entry.zip"));
		}
		assertEquals("sub/one.zip", handler.getWebPackages("crm").get(0).getLeft());
	}

	@Test
	void aWebPackageAboveTheSizeLimitIsSkipped(@TempDir File dir) throws Exception
	{
		File jar = webPackageJar(dir, "packages/big.zip", new byte[XMLEclipseWorkspaceImportHandlerVersions11AndHigher.MAX_WEB_PACKAGE_SIZE + 1]);
		try (JarFile jarFile = new JarFile(jar))
		{
			handler.loadWebPackage("crm", "big.zip", jarFile, jarFile.getJarEntry("packages/big.zip"));
		}
		assertNull(handler.getWebPackages("crm"));
	}

	@Test
	void aWebPackageAtTheSizeLimitIsKept(@TempDir File dir) throws Exception
	{
		File jar = webPackageJar(dir, "packages/ok.zip", new byte[XMLEclipseWorkspaceImportHandlerVersions11AndHigher.MAX_WEB_PACKAGE_SIZE]);
		try (JarFile jarFile = new JarFile(jar))
		{
			handler.loadWebPackage("crm", "ok.zip", jarFile, jarFile.getJarEntry("packages/ok.zip"));
		}
		assertEquals(1, handler.getWebPackages("crm").size());
	}

	@Test
	void anImportWithoutMetaDataOrDatasourcesWritesNothing() throws Exception
	{
		handler.importMetaData(importInfo);
		importInfo.datasourcesMap = new HashMap<>();
		handler.importDatasources(importInfo);

		verify(channel, never()).askImportMetaData();
		verify(channel, never()).askImportDatasources();
	}
}
