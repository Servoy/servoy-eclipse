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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.dltk.core.DLTKCore;
import org.eclipse.dltk.core.IBuildpathEntry;
import org.eclipse.dltk.core.IScriptProject;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkingSet;
import org.eclipse.ui.IWorkingSetManager;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.ngpackages.NGPackageManager;
import com.servoy.eclipse.core.quickfix.ChangeResourcesProjectQuickFix.ResourcesProjectSetupJob;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.util.ResourcesUtils;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Solution;

/**
 * The parts of the developer model that work on the projects of the workspace: the Servoy working sets of the resources project, the
 * build paths of the solution projects, a renamed resources project and the modules of the active solution. A real ServoyModel is
 * created; the workspace, the workbench, DLTK and the web packages are mocks.
 */
@SuppressWarnings("restriction")
class ServoyModelProjectsTest
{
	private MockedStatic<ResourcesPlugin> resourcesPlugin;
	private MockedStatic<PlatformUI> platformUI;
	private MockedStatic<ResourceProvider> resourceProvider;
	private MockedConstruction<NGPackageManager> packageManagers;
	private final IWorkspaceRoot root = mock(IWorkspaceRoot.class);
	private final IWorkingSetManager workingSets = mock(IWorkingSetManager.class);
	private TestModel model;

	/** the model with the state the active solution and its resources project would give it */
	private static class TestModel extends ServoyModel
	{
		ServoyProject[] projects = new ServoyProject[0];
		FlattenedSolution flattened;

		void activeResourcesProject(ServoyResourcesProject project)
		{
			activeResourcesProject = project;
		}

		@Override
		public ServoyProject[] getServoyProjects()
		{
			return projects;
		}

		@Override
		public synchronized FlattenedSolution getFlattenedSolution()
		{
			return flattened;
		}
	}

	@BeforeEach
	void setUp()
	{
		Workspace workspace = mock(Workspace.class, RETURNS_DEEP_STUBS);
		when(workspace.getRoot()).thenReturn(root);
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		platformUI = mockStatic(PlatformUI.class, RETURNS_DEEP_STUBS);
		resourceProvider = mockStatic(ResourceProvider.class);
		resourceProvider.when(ResourceProvider::getDefaultPackageNames).thenReturn(Set.of());
		packageManagers = mockConstruction(NGPackageManager.class);
		model = new TestModel();

		IWorkbench workbench = mock(IWorkbench.class);
		when(workbench.getWorkingSetManager()).thenReturn(workingSets);
		platformUI.when(PlatformUI::getWorkbench).thenReturn(workbench);
	}

	@AfterEach
	void tearDown()
	{
		packageManagers.close();
		resourceProvider.close();
		platformUI.close();
		resourcesPlugin.close();
	}

	// ---- working sets ----

	private IResource existing(String path)
	{
		IResource resource = mock(IResource.class);
		when(Boolean.valueOf(resource.exists())).thenReturn(Boolean.TRUE);
		when(root.findMember(new Path(path))).thenReturn(resource);
		return resource;
	}

	private static IWorkingSet workingSet(String name, String id)
	{
		IWorkingSet set = mock(IWorkingSet.class);
		when(set.getName()).thenReturn(name);
		when(set.getId()).thenReturn(id);
		return set;
	}

	@Test
	void theWorkingSetsFileOfTheResourcesProjectDefinesTheServoyWorkingSets() throws Exception
	{
		ServoyResourcesProject resources = mock(ServoyResourcesProject.class, RETURNS_DEEP_STUBS);
		when(resources.getProject().getName()).thenReturn("res");
		model.activeResourcesProject(resources);
		IFile file = mock(IFile.class);
		when(Boolean.valueOf(file.exists())).thenReturn(Boolean.TRUE);
		when(file.getContents(true)).thenReturn(new ByteArrayInputStream(
			"[{name:'orders',paths:['/crm/forms/orders.frm','/crm/gone.frm']},{name:'reports'}]".getBytes(StandardCharsets.UTF_8)));
		when(root.getFile(new Path(SolutionSerializer.getWorkingSetPath("res")))).thenReturn(file);
		IResource ordersForm = existing("/crm/forms/orders.frm");

		IWorkingSet orders = workingSet("orders", ServoyModel.SERVOY_WORKING_SET_ID);
		when(workingSets.getWorkingSet("orders")).thenReturn(orders);
		IWorkingSet reports = workingSet("reports", null);
		when(workingSets.createWorkingSet(any(), any())).thenReturn(reports);
		IWorkingSet removedFromTheFile = workingSet("old", ServoyModel.SERVOY_WORKING_SET_ID);
		IWorkingSet notAServoyOne = workingSet("java", "org.eclipse.jdt.ui.JavaWorkingSetPage");
		when(workingSets.getAllWorkingSets()).thenReturn(new IWorkingSet[] { orders, reports, removedFromTheFile, notAServoyOne });

		model.installWorkingSetChangeListener();
		model.readWorkingSetsFromResourcesProject();

		verify(orders).setElements(new IResource[] { ordersForm });
		verify(reports).setId(ServoyModel.SERVOY_WORKING_SET_ID);
		verify(workingSets).addWorkingSet(reports);
		verify(reports).setElements(new IResource[0]);
		verify(workingSets).removeWorkingSet(removedFromTheFile);
		verify(workingSets, never()).removeWorkingSet(notAServoyOne);
		Map<String, List<String>> refreshed = new HashMap<>();
		refreshed.put("orders", List.of("/crm/forms/orders.frm"));
		refreshed.put("reports", List.of());
		verify(resources).refreshServoyWorkingSets(refreshed);
		// not told about its own changes while it reads them
		verify(workingSets).removePropertyChangeListener(any());
		verify(workingSets, times(2)).addPropertyChangeListener(any());
	}

	@Test
	void withoutTheWorkingSetListenerNothingIsRead()
	{
		model.readWorkingSetsFromResourcesProject();

		verify(workingSets, never()).removePropertyChangeListener(any());
		verify(workingSets, never()).getAllWorkingSets();
	}

	// ---- build paths ----

	private static IProject project(String name, boolean exists)
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn(name);
		when(project.getFullPath()).thenReturn(new Path("/" + name));
		when(Boolean.valueOf(project.exists())).thenReturn(Boolean.valueOf(exists));
		when(Boolean.valueOf(project.isAccessible())).thenReturn(Boolean.valueOf(exists));
		return project;
	}

	private static ServoyProject servoyProject(IProject project, String modules) throws Exception
	{
		Solution solution = CoreTestSolution.newSolution(project.getName());
		solution.setModulesNames(modules);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getSolution()).thenReturn(solution);
		return servoyProject;
	}

	@Test
	void theBuildPathOfASolutionExcludesStpAndMediasAndReferencesItsModules() throws Exception
	{
		IProject crm = project("crm", true);
		IProject base = project("base", true);
		IProject missing = project("missing", false);
		when(root.getProject("base")).thenReturn(base);
		when(root.getProject("missing")).thenReturn(missing);
		ServoyProject crmProject = servoyProject(crm, "missing,crm,base");
		ServoyProject baseProject = servoyProject(base, null);
		when(base.getNature(ServoyProject.NATURE_ID)).thenReturn(baseProject);

		IScriptProject crmScript = mock(IScriptProject.class);
		IScriptProject baseScript = mock(IScriptProject.class);
		IBuildpathEntry source = DLTKCore.newSourceEntry(new Path("/crm"), new IPath[] { new Path(ResourcesUtils.STP_DIR + "/") });
		when(crmScript.getRawBuildpath()).thenReturn(new IBuildpathEntry[] { source });
		when(baseScript.getRawBuildpath()).thenReturn(new IBuildpathEntry[0]);

		try (MockedStatic<DLTKCore> dltk = mockStatic(DLTKCore.class, CALLS_REAL_METHODS))
		{
			dltk.when(() -> DLTKCore.create(crm)).thenReturn(crmScript);
			dltk.when(() -> DLTKCore.create(base)).thenReturn(baseScript);

			model.testBuildPaths(crmProject, new java.util.HashSet<>());
		}

		IPath[] excluded = { new Path(ResourcesUtils.STP_DIR + "/"), new Path(SolutionSerializer.MEDIAS_DIR + "/") };
		ArgumentCaptor<IBuildpathEntry[]> crmPath = ArgumentCaptor.forClass(IBuildpathEntry[].class);
		verify(crmScript).setRawBuildpath(crmPath.capture(), any());
		IBuildpathEntry[] entries = crmPath.getValue();
		assertEquals(2, entries.length, "the source of the solution and the one module that exists; not itself");
		assertEquals(IBuildpathEntry.BPE_SOURCE, entries[0].getEntryKind());
		assertEquals(new Path("/crm"), entries[0].getPath());
		assertArrayEquals(excluded, entries[0].getExclusionPatterns(), "medias added to the .stp that was already excluded");
		assertEquals(IBuildpathEntry.BPE_PROJECT, entries[1].getEntryKind());
		assertEquals(new Path("/base"), entries[1].getPath());

		ArgumentCaptor<IBuildpathEntry[]> basePath = ArgumentCaptor.forClass(IBuildpathEntry[].class);
		verify(baseScript).setRawBuildpath(basePath.capture(), any());
		assertEquals(1, basePath.getValue().length, "the module gets its own source entry");
		assertArrayEquals(excluded, basePath.getValue()[0].getExclusionPatterns());
	}

	@Test
	void aSolutionProjectThatDoesNotExistOrWasDoneAlreadyIsNotTouched() throws Exception
	{
		IProject crm = project("crm", true);
		ServoyProject crmProject = servoyProject(crm, null);
		try (MockedStatic<DLTKCore> dltk = mockStatic(DLTKCore.class))
		{
			model.testBuildPaths(servoyProject(project("gone", false), null), new java.util.HashSet<>());
			model.testBuildPaths(crmProject, new java.util.HashSet<>(Set.of(crmProject)));

			dltk.verifyNoInteractions();
		}
	}

	// ---- a renamed resources project ----

	private static IResourceDelta movedFrom(String oldPath)
	{
		IResourceDelta delta = mock(IResourceDelta.class);
		when(Integer.valueOf(delta.getKind())).thenReturn(Integer.valueOf(IResourceDelta.ADDED));
		when(Integer.valueOf(delta.getFlags())).thenReturn(Integer.valueOf(IResourceDelta.MOVED_FROM));
		when(delta.getMovedFromPath()).thenReturn(new Path(oldPath));
		return delta;
	}

	private static ServoyProject referencing(String name, IProject... referenced) throws Exception
	{
		IProject project = project(name, true);
		when(project.getReferencedProjects()).thenReturn(referenced);
		org.eclipse.core.resources.IWorkspace workspace = ResourcesPlugin.getWorkspace();
		when(project.getWorkspace()).thenReturn(workspace);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		return servoyProject;
	}

	@Test
	void theSolutionsThatReferencedARenamedResourcesProjectAreMovedToTheNewName() throws Exception
	{
		IProject renamed = project("res2", true);
		when(Boolean.valueOf(renamed.isOpen())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(renamed.hasNature(ServoyResourcesProject.NATURE_ID))).thenReturn(Boolean.TRUE);
		IProject old = project("res", false);
		ServoyProject crm = referencing("crm", project("other", true), old);
		model.projects = new ServoyProject[] { crm, referencing("hr", project("hrres", true)) };
		List<List< ? >> created = new ArrayList<>();

		try (MockedConstruction<ResourcesProjectSetupJob> jobs = mockConstruction(ResourcesProjectSetupJob.class,
			(job, context) -> created.add(context.arguments())))
		{
			model.checkForResourcesProjectRename(movedFrom("/res"), renamed);

			assertEquals(1, jobs.constructed().size(), "only crm referenced the old resources project");
			assertEquals(List.of("Updating resources project for solution 'crm' due to resources project rename.", renamed, old,
				crm.getProject(), Boolean.TRUE), created.get(0));
			ResourcesProjectSetupJob job = jobs.constructed().get(0);
			verify(job).setRule(root);
			verify(job).setSystem(true);
			verify(job).schedule();
		}
	}

	@Test
	void aProjectThatWasNotMovedOrIsNoResourcesProjectChangesNoSolution() throws Exception
	{
		IProject renamed = project("res2", true);
		when(Boolean.valueOf(renamed.isOpen())).thenReturn(Boolean.TRUE);
		model.projects = new ServoyProject[] { referencing("crm", project("res", false)) };
		IResourceDelta added = mock(IResourceDelta.class);
		when(Integer.valueOf(added.getKind())).thenReturn(Integer.valueOf(IResourceDelta.ADDED));

		try (MockedConstruction<ResourcesProjectSetupJob> jobs = mockConstruction(ResourcesProjectSetupJob.class))
		{
			model.checkForResourcesProjectRename(added, renamed);
			model.checkForResourcesProjectRename(movedFrom("/res"), renamed);

			assertTrue(jobs.constructed().isEmpty());
		}
	}

	// ---- modules of the active solution ----

	@Test
	void aSolutionIsAModuleWhenTheFlattenedSolutionHasIt() throws Exception
	{
		Solution base = CoreTestSolution.newSolution("base");
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		doReturn(new Solution[] { CoreTestSolution.newSolution("crm"), base }).when(flattened).getModules();
		model.flattened = flattened;

		assertTrue(model.isModule(base));
		assertFalse(model.isModule(CoreTestSolution.newSolution("base")), "the same instance, not the same name");

		doReturn(null).when(flattened).getModules();
		assertFalse(model.isModule(base));
	}
}
