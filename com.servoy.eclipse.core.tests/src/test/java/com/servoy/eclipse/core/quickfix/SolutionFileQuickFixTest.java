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
package com.servoy.eclipse.core.quickfix;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.awt.Dimension;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.jface.dialogs.IInputValidator;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.IOFileAccess;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.model.util.IFileAccess;
import com.servoy.j2db.persistence.DummyValidator;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Table;
import com.servoy.j2db.persistence.TableNode;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.UUID;

/**
 * The quick fixes that change a solution file, a workspace resource or a table: a new uuid for a duplicate, renaming a persist,
 * deleting the obsolete .dbi file of a partition or the lingering files of a table, and hiding a table without a primary key. The
 * solution files are written to a temporary folder; the workspace, the dialogs and the servers are mocks.
 */
class SolutionFileQuickFixTest
{
	@TempDir
	Path workspace;

	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final ServoyProject project = mock(ServoyProject.class);
	private final Shell shell = mock(Shell.class);
	private MockedStatic<Display> displays;
	private MockedStatic<MessageDialog> messageDialogs;
	private Solution solution;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = CoreTestSolution.newSolution("crm");
		ServoyModelManager.setModelForTests(model);
		when(model.getServoyProject("crm")).thenReturn(project);
		when(model.getNameValidator()).thenReturn(DummyValidator.INSTANCE);
		when(project.getEditingSolution()).thenReturn(solution);
		Display display = mock(Display.class);
		when(display.getActiveShell()).thenReturn(shell);
		displays = mockStatic(Display.class);
		displays.when(Display::getCurrent).thenReturn(display);
		messageDialogs = mockStatic(MessageDialog.class);
	}

	@AfterEach
	void tearDown()
	{
		messageDialogs.close();
		displays.close();
		ServoyModelManager.setModelForTests(null);
		ApplicationServerRegistry.destroy();
	}

	/** the project's solution is the eclipse repository's: a mock solution that answers a repository that serializes for real */
	private void solutionOfTheRepository()
	{
		Solution repositorySolution = mock(Solution.class);
		doReturn(mock(EclipseRepository.class, withSettings().defaultAnswer(CALLS_REAL_METHODS))).when(repositorySolution).getRepository();
		when(project.getSolution()).thenReturn(repositorySolution);
	}

	private DuplicateUuidQuickFix duplicateUuid(IPersist persist, String uuid)
	{
		return new DuplicateUuidQuickFix(persist, uuid, "crm")
		{
			@Override
			protected IFileAccess createFileAccess()
			{
				return new IOFileAccess(workspace.toFile());
			}
		};
	}

	private String read(String relativePath) throws Exception
	{
		return Files.readString(workspace.resolve(relativePath), StandardCharsets.UTF_8);
	}

	@Test
	void aFormWithADuplicateUuidIsWrittenWithANewUuid() throws Exception
	{
		solutionOfTheRepository();
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		UUID old = form.getUUID();
		DuplicateUuidQuickFix fix = duplicateUuid(form, old.toString());

		assertEquals("Generate new uuid for 'crm/forms/orders.frm' (" + form + ").", fix.getLabel());
		fix.run(mock(IMarker.class));

		assertNotEquals(old, form.getUUID());
		String frm = read("crm/forms/orders.frm");
		assertTrue(frm.contains(form.getUUID().toString()), frm);
		assertFalse(frm.contains(old.toString()), frm);
	}

	@Test
	void aMethodWithADuplicateUuidIsWrittenInItsScopeFileWithANewUuid() throws Exception
	{
		solutionOfTheRepository();
		ScriptMethod method = solution.createNewGlobalScriptMethod(DummyValidator.INSTANCE, "globals", "refresh");
		method.setDeclaration("function refresh() {}");
		UUID old = method.getUUID();

		duplicateUuid(method, old.toString()).run(mock(IMarker.class));

		assertNotEquals(old, method.getUUID());
		String globals = read("crm/globals.js");
		assertTrue(globals.contains("function refresh() {}"), globals);
		assertTrue(globals.contains(method.getUUID().toString()), globals);
	}

	@Test
	void withoutAUuidOrASolutionProjectNothingIsWritten() throws Exception
	{
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		UUID old = form.getUUID();

		duplicateUuid(form, null).run(mock(IMarker.class));
		new DuplicateUuidQuickFix(form, old.toString(), "unknown").run(mock(IMarker.class));

		assertEquals(old, form.getUUID());
		assertFalse(Files.exists(workspace.resolve("crm")));
	}

	private MockedConstruction<InputDialog> answering(String newName, List<IInputValidator> validators)
	{
		return mockConstruction(InputDialog.class, (dialog, context) -> {
			validators.add((IInputValidator)context.arguments().get(4));
			when(Integer.valueOf(dialog.open())).thenReturn(Integer.valueOf(newName == null ? Window.CANCEL : Window.OK));
			when(dialog.getValue()).thenReturn(newName);
		});
	}

	@Test
	void aPersistIsRenamedToAValidNameAndSaved() throws Exception
	{
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		when(project.getEditingPersist(form.getUUID())).thenReturn(form);
		when(project.getSolution()).thenReturn(solution);
		List<IInputValidator> validators = new ArrayList<>();
		RenamePersistQuickFix fix = new RenamePersistQuickFix(form.getUUID().toString(), "crm");

		try (MockedConstruction<InputDialog> dialogs = answering("customers", validators))
		{
			assertEquals("Rename element 'orders' from solution 'crm'.", fix.getLabel());
			fix.run(mock(IMarker.class));
		}

		assertEquals("customers", form.getName());
		verify(project).saveEditingSolutionNodes(new IPersist[] { form }, false);
		IInputValidator validator = validators.get(0);
		// the validator is asked after the rename here, so the current name of the form is customers
		assertNull(validator.isValid("invoices"));
		assertEquals("", validator.isValid("CUSTOMERS"), "the current name, in any case, is no change");
		assertEquals("Invalid name", validator.isValid("1st form"));
		assertEquals("", validator.isValid(""));
	}

	@Test
	void aMediaIsRenamedWithItsOwnNameRules() throws Exception
	{
		Media media = solution.createNewMedia(DummyValidator.INSTANCE, "logo.png");
		when(project.getEditingPersist(media.getUUID())).thenReturn(media);
		when(project.getSolution()).thenReturn(solution);
		List<IInputValidator> validators = new ArrayList<>();

		try (MockedConstruction<InputDialog> dialogs = answering("company-logo.png", validators))
		{
			new RenamePersistQuickFix(media.getUUID().toString(), "crm").run(mock(IMarker.class));
		}

		assertEquals("company-logo.png", media.getName());
		verify(project).saveEditingSolutionNodes(new IPersist[] { media }, true);
		IInputValidator validator = validators.get(0);
		assertEquals("Invalid new media name", validator.isValid("images/logo.png"));
		assertEquals("Invalid new media name", validator.isValid("my logo.png"));
		assertEquals("", validator.isValid(""));
		assertNull(validator.isValid("logo-1.png"));
	}

	@Test
	void aRenameThatIsCancelledOrRefusedIsNotSaved() throws Exception
	{
		Form form = solution.createNewForm(DummyValidator.INSTANCE, null, "orders", null, false, new Dimension(300, 200));
		when(project.getEditingPersist(form.getUUID())).thenReturn(form);
		when(project.getSolution()).thenReturn(solution);

		try (MockedConstruction<InputDialog> dialogs = answering(null, new ArrayList<>()))
		{
			new RenamePersistQuickFix(form.getUUID().toString(), "crm").run(mock(IMarker.class));
		}
		when(model.getNameValidator()).thenReturn((name, skip, context, sqlRelated) -> {
			throw new RepositoryException("name in use: " + name);
		});
		try (MockedConstruction<InputDialog> dialogs = answering("customers", new ArrayList<>()))
		{
			new RenamePersistQuickFix(form.getUUID().toString(), "crm").run(mock(IMarker.class));
		}

		assertEquals("orders", form.getName());
		verify(project, never()).saveEditingSolutionNodes(any(), anyBoolean());
		messageDialogs.verify(() -> MessageDialog.openError(shell, "Wrong name", "name in use: customers"));
	}

	private static IMarker markerOn(IResource resource, String type) throws CoreException
	{
		IMarker marker = mock(IMarker.class);
		when(marker.getResource()).thenReturn(resource);
		when(Boolean.valueOf(marker.exists())).thenReturn(Boolean.TRUE);
		when(marker.getType()).thenReturn(type);
		return marker;
	}

	private static IResource existing()
	{
		IResource resource = mock(IResource.class);
		when(Boolean.valueOf(resource.exists())).thenReturn(Boolean.TRUE);
		return resource;
	}

	@Test
	void theObsoleteDbiFileOfAPartitionIsDeleted() throws Exception
	{
		IResource dbi = existing();
		IResource gone = mock(IResource.class);
		DeleteObsoletePartitionDbiQuickFix fix = new DeleteObsoletePartitionDbiQuickFix();

		fix.run(markerOn(dbi, ServoyBuilder.OBSOLETE_PARTITION_DBI_TYPE));
		fix.run(markerOn(gone, ServoyBuilder.OBSOLETE_PARTITION_DBI_TYPE));

		verify(dbi).delete(eq(true), any(IProgressMonitor.class));
		verify(gone, never()).delete(anyBoolean(), any(IProgressMonitor.class));
		assertEquals("Delete the obsolete partition database information file", fix.getLabel());
		assertTrue(fix.getDescription().startsWith("Deletes the obsolete database information file of this partition."));
		assertNull(fix.getImage());
	}

	@Test
	void allObsoletePartitionDbiFilesAreDeletedInOneWorkspaceOperation() throws Exception
	{
		IWorkspace workspaceMock = mock(IWorkspace.class);
		doAnswer(invocation -> {
			invocation.<IWorkspaceRunnable> getArgument(0).run(invocation.getArgument(1));
			return null;
		}).when(workspaceMock).run(any(IWorkspaceRunnable.class), any());
		IResource first = existing();
		IResource second = existing();
		DeleteObsoletePartitionDbiQuickFix fix = new DeleteObsoletePartitionDbiQuickFix();
		IMarker one = markerOn(first, ServoyBuilder.OBSOLETE_PARTITION_DBI_TYPE);
		IMarker two = markerOn(second, ServoyBuilder.OBSOLETE_PARTITION_DBI_TYPE);
		IMarker other = markerOn(existing(), "com.servoy.eclipse.core.other");

		try (MockedStatic<ResourcesPlugin> resourcesPlugin = mockStatic(ResourcesPlugin.class))
		{
			resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(workspaceMock);
			fix.run(new IMarker[] { one, two }, mock(IProgressMonitor.class));
		}

		verify(first).delete(eq(true), any(IProgressMonitor.class));
		verify(second).delete(eq(true), any(IProgressMonitor.class));
		assertArrayEquals(new IMarker[] { one, two }, fix.findOtherMarkers(new IMarker[] { one, other, two }));
	}

	@Test
	void aMarkerThatCannotBeReadIsNoOtherMarker() throws Exception
	{
		IMarker broken = mock(IMarker.class);
		when(Boolean.valueOf(broken.exists())).thenReturn(Boolean.TRUE);
		when(broken.getType()).thenThrow(new CoreException(Status.error("gone")));

		assertArrayEquals(new IMarker[0], new DeleteObsoletePartitionDbiQuickFix().findOtherMarkers(new IMarker[] { broken }));
	}

	@Test
	void theLingeringFilesOfATableAreDeletedWithItsNode() throws Exception
	{
		EclipseRepository repository = mock(EclipseRepository.class);
		Solution root = mock(Solution.class);
		doReturn(repository).when(root).getRepository();
		TableNode node = mock(TableNode.class);
		UUID uuid = UUID.randomUUID();
		when(node.getRootObject()).thenReturn(root);
		when(node.getUUID()).thenReturn(uuid);
		when(node.getServerName()).thenReturn("example_data");
		when(node.getTableName()).thenReturn("orders");
		TableNode editing = mock(TableNode.class);
		when(editing.getParent()).thenReturn(solution);
		when(project.getEditingPersist(uuid)).thenReturn(editing);
		IProject eclipseProject = mock(IProject.class);
		IFolder folder = mock(IFolder.class);
		when(project.getProject()).thenReturn(eclipseProject);
		when(eclipseProject.getFolder("datasources/example_data")).thenReturn(folder);
		IFile tbl = mock(IFile.class);
		IFile calculations = mock(IFile.class);
		IFile aggregations = mock(IFile.class);
		when(Boolean.valueOf(tbl.exists())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(calculations.exists())).thenReturn(Boolean.TRUE);
		when(folder.getFile("orders.tbl")).thenReturn(tbl);
		when(folder.getFile("orders_calculations.js")).thenReturn(calculations);
		when(folder.getFile("orders_aggregations.js")).thenReturn(aggregations);
		ClearLingeringTableFilesQuickFix fix = new ClearLingeringTableFilesQuickFix(node, project);

		fix.run(mock(IMarker.class));

		assertEquals("Delete lingering files for table orders", fix.getLabel());
		verify(repository).deleteObject(editing);
		verify(project).saveEditingSolutionNodes(new IPersist[] { solution }, true);
		verify(tbl).delete(eq(true), any(IProgressMonitor.class));
		verify(calculations).delete(eq(true), any(IProgressMonitor.class));
		verify(aggregations, never()).delete(anyBoolean(), any(IProgressMonitor.class));
	}

	@Test
	void aTableWithoutAPrimaryKeyIsHiddenInTheDeveloper() throws Exception
	{
		IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		Table table = mock(Table.class);
		when(server.getTable("orders")).thenReturn(table);
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		when(serverManager.getServer("example_data", true, true)).thenReturn((IServer)server);
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
		IServoyModel servoyModel = mock(IServoyModel.class);
		DataModelManager dataModelManager = mock(DataModelManager.class);
		when(servoyModel.getDataModelManager()).thenReturn(dataModelManager);
		InvalidTableBecauseNoPrimaryKeyQuickFix fix = new InvalidTableBecauseNoPrimaryKeyQuickFix("example_data", "orders");

		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(servoyModel);
			fix.run(mock(IMarker.class));
		}

		assertEquals("The quick fix will hide the table: orders", fix.getLabel());
		verify(server).setTableMarkedAsHiddenInDeveloper(table, true);
		verify(dataModelManager).updateHiddenInDeveloperState(table);
	}

	@Test
	void theHiddenStateIsNotUpdatedWhenTheTableCannotBeRead() throws Exception
	{
		IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		when(server.getTable(anyString())).thenThrow(new RepositoryException("no connection"));
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		when(serverManager.getServer("example_data", true, true)).thenReturn((IServer)server);
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
		IServoyModel servoyModel = mock(IServoyModel.class);
		DataModelManager dataModelManager = mock(DataModelManager.class);
		when(servoyModel.getDataModelManager()).thenReturn(dataModelManager);

		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(servoyModel);
			new InvalidTableBecauseNoPrimaryKeyQuickFix("example_data", "orders").run(mock(IMarker.class));
		}

		verify(server, never()).setTableMarkedAsHiddenInDeveloper(any(), anyBoolean());
		verify(dataModelManager, never()).updateHiddenInDeveloperState(any());
	}
}
