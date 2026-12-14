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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The updating nature of a solution project: whether a project needs the update of its file layout, that configuring the nature
 * always removes it again, and the update of a solution from before file version 38 (.obj files renamed per type, the script folders
 * of forms and tables flattened). The files of the project are a tree of mocked resources.
 */
class ServoyUpdatingProjectTest
{
	private static final String OTHER = "org.eclipse.dltk.javascript.core.nature";

	private static IProject solutionProject(Integer fileVersion) throws Exception
	{
		IProject project = mock(IProject.class);
		when(Boolean.valueOf(project.hasNature(ServoyProject.NATURE_ID))).thenReturn(Boolean.TRUE);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(project.getNature(ServoyProject.NATURE_ID)).thenReturn(servoyProject);
		if (fileVersion != null)
		{
			Solution solution = CoreTestSolution.newSolution("crm");
			solution.getSolutionMetaData().setFileVersion(fileVersion.intValue());
			when(servoyProject.getSolution()).thenReturn(solution);
		}
		IProjectDescription description = mock(IProjectDescription.class);
		when(description.getNatureIds()).thenReturn(new String[] { ServoyProject.NATURE_ID, ServoyUpdatingProject.NATURE_ID, OTHER });
		when(project.getDescription()).thenReturn(description);
		return project;
	}

	@Test
	void onlyASolutionInTheFileLayoutBefore38NeedsTheUpdate() throws Exception
	{
		assertTrue(ServoyUpdatingProject.needUpdate(solutionProject(Integer.valueOf(SolutionSerializer.VERSION_38 - 1))));
		assertFalse(ServoyUpdatingProject.needUpdate(solutionProject(Integer.valueOf(SolutionSerializer.VERSION_38))));
		assertFalse(ServoyUpdatingProject.needUpdate(solutionProject(null)), "a project whose solution is not loaded");
		IProject notASolution = mock(IProject.class);
		assertFalse(ServoyUpdatingProject.needUpdate(notASolution));
	}

	@Test
	void configuringACurrentSolutionOnlyRemovesTheUpdatingNature() throws Exception
	{
		IProject project = solutionProject(Integer.valueOf(SolutionSerializer.VERSION_38));
		ServoyUpdatingProject nature = new ServoyUpdatingProject();
		nature.setProject(project);

		nature.configure();

		assertSame(project, nature.getProject());
		IProjectDescription description = project.getDescription();
		ArgumentCaptor<String[]> natures = ArgumentCaptor.forClass(String[].class);
		verify(description).setNatureIds(natures.capture());
		assertArrayEquals(new String[] { ServoyProject.NATURE_ID, OTHER }, natures.getValue());
		verify(project).setDescription(description, null);
		verify(project, never()).refreshLocal(anyInt(), org.mockito.ArgumentMatchers.<IProgressMonitor> any());
	}

	// ---- the update to file version 38 ----

	/** a mocked workspace tree: folders know their members and visit them like IResource.accept */
	private static final class Tree
	{
		final java.util.Map<String, IResource> byPath = new java.util.LinkedHashMap<>();
		final java.util.List<String> moved = new java.util.ArrayList<>();
		final java.util.List<String> deleted = new java.util.ArrayList<>();
		final IProject project;

		Tree(IProject project)
		{
			this.project = project;
		}

		IResource add(String path, boolean folder) throws Exception
		{
			IResource r = folder ? mock(IFolder.class) : mock(IFile.class);
			String name = path.substring(path.lastIndexOf('/') + 1);
			when(r.getName()).thenReturn(name);
			when(Integer.valueOf(r.getType())).thenReturn(Integer.valueOf(folder ? IResource.FOLDER : IResource.FILE));
			when(r.getFullPath()).thenReturn(new Path("/crm/" + path));
			String parentPath = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : null;
			IContainer parent = parentPath == null ? project : (IContainer)byPath.get(parentPath);
			when(r.getParent()).thenReturn(parent);
			byPath.put(path, r);
			doAnswer(inv -> {
				moved.add(path + " -> " + inv.<IPath> getArgument(0).toString().substring("/crm/".length()));
				return null;
			}).when(r).move(any(IPath.class), anyBoolean(), any());
			doAnswer(inv -> {
				deleted.add(path);
				return null;
			}).when(r).delete(anyBoolean(), any());
			if (folder)
			{
				when(((IFolder)r).findMember(anyString())).thenAnswer(inv -> byPath.get(path + "/" + inv.getArgument(0)));
				doAnswer(inv -> {
					visit(path, inv.getArgument(0));
					return null;
				}).when(r).accept(any(IResourceVisitor.class), anyInt(), anyInt());
			}
			return r;
		}

		void visit(String path, IResourceVisitor visitor) throws Exception
		{
			if (!visitor.visit(byPath.get(path))) return;
			for (String child : new java.util.ArrayList<>(byPath.keySet()))
			{
				if (child.startsWith(path + "/") && child.indexOf('/', path.length() + 1) == -1) visit(child, visitor);
			}
		}

		/** a project whose members are the top level resources of the tree */
		void root() throws Exception
		{
			doAnswer(inv -> {
				IResourceVisitor visitor = inv.getArgument(0);
				for (String top : new java.util.ArrayList<>(byPath.keySet()))
				{
					if (!top.contains("/")) visit(top, visitor);
				}
				return null;
			}).when(project).accept(any(IResourceVisitor.class), anyInt(), anyInt());
			when(project.findMember(anyString())).thenAnswer(inv -> byPath.get(inv.<String> getArgument(0)));
		}
	}

	private static IProject oldSolutionProject(Solution solution) throws Exception
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn("crm");
		when(Boolean.valueOf(project.hasNature(ServoyProject.NATURE_ID))).thenReturn(Boolean.TRUE);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(project.getNature(ServoyProject.NATURE_ID)).thenReturn(servoyProject);
		when(servoyProject.getSolution()).thenReturn(solution);
		IProjectDescription description = mock(IProjectDescription.class);
		when(description.getNatureIds()).thenReturn(new String[] { ServoyUpdatingProject.NATURE_ID });
		when(project.getDescription()).thenReturn(description);
		return project;
	}

	@Test
	void theUpdateRenamesTheObjFilesAndFlattensTheScriptFoldersThenWritesTheSolution() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		solution.getSolutionMetaData().setFileVersion(SolutionSerializer.VERSION_38 - 1);
		IProject project = oldSolutionProject(solution);
		Tree tree = new Tree(project);
		tree.add(".svn", true);
		tree.add(".svn/entries.obj", false);
		tree.add("forms", true);
		tree.add("forms/orders.obj", false);
		tree.add("forms/orders", true);
		tree.add("forms/orders/orders_methods.js", false);
		tree.add("datasources", true);
		tree.add("datasources/crm", true);
		tree.add("datasources/crm/customers.obj", false);
		tree.add("datasources/crm/customers", true);
		tree.add("datasources/crm/customers/customers_calculations.js", false);
		tree.add("valuelists", true);
		tree.add("valuelists/countries.obj", false);
		tree.add("relations", true);
		tree.add("relations/orders_to_customers.obj", false);
		tree.add("media.obj", false);
		tree.root();
		// after the renames no .obj file is left
		when(project.findMember(anyString())).thenReturn(null);

		ServoyUpdatingProject nature = new ServoyUpdatingProject();
		nature.setProject(project);
		try (MockedStatic<SolutionSerializer> serializer = mockStatic(SolutionSerializer.class, CALLS_REAL_METHODS);
			MockedStatic<ResourcesPlugin> resources = mockStatic(ResourcesPlugin.class))
		{
			resources.when(ResourcesPlugin::getWorkspace).thenReturn(mock(IWorkspace.class, RETURNS_DEEP_STUBS));
			// the solution is written by the serializer, which has its own tests
			serializer.when(() -> SolutionSerializer.writePersist(any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean())).thenAnswer(inv -> null);
			IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
			ApplicationServerRegistry.destroy();
			ApplicationServerRegistry.setApplicationServerSingleton(appServer);
			try
			{
				nature.configure();
			}
			finally
			{
				ApplicationServerRegistry.destroy();
			}
			serializer.verify(() -> SolutionSerializer.writePersist(org.mockito.ArgumentMatchers.same(solution), any(), any(), anyBoolean(),
				anyBoolean(), anyBoolean()));
		}

		assertEquals(List.of(//
			"forms/orders.obj -> forms/orders.frm", //
			"forms/orders/orders_methods.js -> forms/orders.js", //
			"datasources/crm/customers.obj -> datasources/crm/customers.tbl", //
			"datasources/crm/customers/customers_calculations.js -> datasources/crm/customers_calculations.js", //
			"valuelists/countries.obj -> valuelists/countries.val", //
			"relations/orders_to_customers.obj -> relations/orders_to_customers.rel"), tree.moved,
			"the .svn folder and an .obj file outside the persist folders are left alone");
		assertEquals(List.of("forms/orders", "datasources/crm/customers"), tree.deleted);
		assertEquals(com.servoy.j2db.persistence.AbstractRepository.repository_version, solution.getSolutionMetaData().getFileVersion());
		verify(project, org.mockito.Mockito.times(2)).refreshLocal(IResource.DEPTH_INFINITE, null);
		verify(project).setDescription(project.getDescription(), null);
	}

	@Test
	void anObjFileThatIsStillThereAfterTheRenamesFailsTheUpdate() throws Exception
	{
		Solution solution = CoreTestSolution.newSolution("crm");
		solution.getSolutionMetaData().setFileVersion(SolutionSerializer.VERSION_38 - 1);
		IProject project = oldSolutionProject(solution);
		Tree tree = new Tree(project);
		tree.add("forms", true);
		tree.add("forms/stuck.obj.bak", false);
		tree.add("forms/sub", true);
		tree.add("forms/sub/left.obj", false);
		tree.root();
		// a sub folder of forms that is a team private member is kept, so the .obj left in it is found afterwards
		when(Boolean.valueOf(tree.byPath.get("forms/sub").isTeamPrivateMember())).thenReturn(Boolean.TRUE);
		ServoyUpdatingProject nature = new ServoyUpdatingProject();
		nature.setProject(project);

		CoreException e = assertThrows(CoreException.class, nature::configure);

		assertTrue(e.getMessage().contains("still obj files"), e.getMessage());
		assertEquals(SolutionSerializer.VERSION_38 - 1, solution.getSolutionMetaData().getFileVersion(), "the solution is not marked as updated");
		verify(project).setDescription(project.getDescription(), null);
	}

	@Test
	void theUpdatingNatureIsAlsoRemovedWhenTheSolutionIsNotLoaded() throws Exception
	{
		IProject project = solutionProject(null);
		ServoyUpdatingProject nature = new ServoyUpdatingProject();
		nature.setProject(project);

		nature.configure();

		verify(project).setDescription(project.getDescription(), null);
	}
}
