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

package com.servoy.eclipse.model.tests.plainjunit.nature;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.resources.ICommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyDeveloperProject;
import com.servoy.eclipse.model.nature.ServoyNGPackageProject;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * {@link ServoyProject} without an editing solution: the solution and its modules come from a mocked developer repository, the projects, their
 * descriptions and natures are mocks of the workspace API. The editing solution has its own test, as it needs a real repository.
 */
class ServoyProjectTest
{
	private IServoyModel model;
	private IApplicationServerSingleton server;
	private EclipseRepository repository;
	private IWorkspace workspace;
	private IWorkspaceRoot root;
	private MockedStatic<ResourcesPlugin> resources;

	@BeforeEach
	void setUp()
	{
		model = ModelTestAccess.installMockServoyModel();
		server = ModelTestAccess.installMockApplicationServer();
		repository = mock(EclipseRepository.class);
		when(server.getDeveloperRepository()).thenReturn(repository);
		workspace = mock(IWorkspace.class);
		root = mock(IWorkspaceRoot.class);
		when(workspace.getRoot()).thenReturn(root);
		resources = Mockito.mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
	}

	@AfterEach
	void tearDown()
	{
		resources.close();
		ModelTestAccess.reset();
	}

	private IProject project(String name)
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn(name);
		when(project.exists()).thenReturn(Boolean.TRUE);
		when(project.isOpen()).thenReturn(Boolean.TRUE);
		when(project.getWorkspace()).thenReturn(workspace);
		when(root.getProject(name)).thenReturn(project);
		return project;
	}

	/** a solution project that is registered in the workspace with its Servoy nature and its (mocked) solution */
	private ServoyProject solutionProject(String name, String modules) throws Exception
	{
		IProject project = project(name);
		ServoyProject servoyProject = new ServoyProject();
		servoyProject.setProject(project);
		when(project.hasNature(ServoyProject.NATURE_ID)).thenReturn(Boolean.TRUE);
		when(project.getNature(ServoyProject.NATURE_ID)).thenReturn(servoyProject);
		Solution solution = mock(Solution.class);
		when(solution.getName()).thenReturn(name);
		when(solution.getModulesNames()).thenReturn(modules);
		doReturn(solution).when(repository).getActiveRootObject(name, IRepository.SOLUTIONS);
		return servoyProject;
	}

	private IProject referenced(String natureId, Object nature, boolean open)
	{
		IProject project = mock(IProject.class);
		when(project.exists()).thenReturn(Boolean.TRUE);
		when(project.isOpen()).thenReturn(Boolean.valueOf(open));
		try
		{
			when(project.hasNature(natureId)).thenReturn(Boolean.TRUE);
			when(project.getNature(natureId)).thenReturn((org.eclipse.core.resources.IProjectNature)nature);
		}
		catch (CoreException e)
		{
			throw new IllegalStateException(e);
		}
		return project;
	}

	private IProjectDescription references(IProject project, IProject... referenced) throws CoreException
	{
		IProjectDescription description = mock(IProjectDescription.class);
		when(description.getReferencedProjects()).thenReturn(referenced);
		when(project.getDescription()).thenReturn(description);
		return description;
	}

	@Test
	@DisplayName("the solution is the active root object of the repository for the project name")
	void solutionFromRepository() throws Exception
	{
		ServoyProject sp = solutionProject("main", null);

		assertEquals("main", sp.getSolution().getName());
	}

	@Test
	@DisplayName("a repository that fails gives no solution")
	void solutionRepositoryFails() throws Exception
	{
		ServoyProject sp = solutionProject("main", null);
		doThrow(new RepositoryException("broken")).when(repository).getActiveRootObject("main", IRepository.SOLUTIONS);

		assertNull(sp.getSolution());
	}

	@Test
	@DisplayName("whether the solution is loaded is asked to the repository")
	void solutionLoaded() throws Exception
	{
		ServoyProject sp = solutionProject("main", null);
		when(repository.isSolutionLoaded("main")).thenReturn(Boolean.TRUE);

		assertTrue(sp.isSolutionLoaded());
		assertFalse(solutionProject("other", null).isSolutionLoaded());
	}

	@Test
	@DisplayName("the modules are the solution and its modules in depth, each once; closed and unknown projects are skipped")
	void modules() throws Exception
	{
		ServoyProject main = solutionProject("main", "m1,m2,closed,ghost");
		solutionProject("m1", "m2");
		solutionProject("m2", null);
		IProject closed = project("closed");
		when(closed.isOpen()).thenReturn(Boolean.FALSE);

		Solution[] modules = main.getModules();

		assertEquals(List.of("main", "m1", "m2"), java.util.Arrays.stream(modules).map(Solution::getName).toList());
	}

	@Test
	@DisplayName("a project without a solution has no modules")
	void modulesWithoutSolution() throws Exception
	{
		ServoyProject sp = solutionProject("main", null);
		doReturn(null).when(repository).getActiveRootObject("main", IRepository.SOLUTIONS);

		assertEquals(0, sp.getModules().length);
	}

	@Test
	@DisplayName("configure adds the servoy builder to the project once")
	void configureAddsBuilder() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		IProjectDescription description = mock(IProjectDescription.class);
		ICommand other = mock(ICommand.class);
		when(other.getBuilderName()).thenReturn("other.builder");
		ICommand created = mock(ICommand.class);
		when(description.getBuildSpec()).thenReturn(new ICommand[] { other });
		when(description.newCommand()).thenReturn(created);
		when(project.getDescription()).thenReturn(description);

		sp.configure();

		verify(created).setBuilderName(ServoyBuilder.BUILDER_ID);
		verify(description).setBuildSpec(argThat((ICommand[] spec) -> spec.length == 2 && spec[0] == other && spec[1] == created));
		verify(project).setDescription(description, null);
	}

	@Test
	@DisplayName("configure does nothing when the servoy builder is already there")
	void configureWithBuilder() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		IProjectDescription description = mock(IProjectDescription.class);
		ICommand builder = mock(ICommand.class);
		when(builder.getBuilderName()).thenReturn(ServoyBuilder.BUILDER_ID);
		when(description.getBuildSpec()).thenReturn(new ICommand[] { builder });
		when(project.getDescription()).thenReturn(description);

		sp.configure();

		verify(project, never()).setDescription(any(), any());
	}

	@Test
	@DisplayName("deconfigure removes only the servoy builder")
	void deconfigure() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		IProjectDescription description = mock(IProjectDescription.class);
		ICommand first = mock(ICommand.class);
		when(first.getBuilderName()).thenReturn("first");
		ICommand builder = mock(ICommand.class);
		when(builder.getBuilderName()).thenReturn(ServoyBuilder.BUILDER_ID);
		ICommand last = mock(ICommand.class);
		when(last.getBuilderName()).thenReturn("last");
		when(description.getBuildSpec()).thenReturn(new ICommand[] { first, builder, last });
		when(project.getDescription()).thenReturn(description);

		sp.deconfigure();

		verify(description).setBuildSpec(argThat((ICommand[] spec) -> spec.length == 2 && spec[0] == first && spec[1] == last));
		verify(project).setDescription(description, null);
	}

	@Test
	@DisplayName("deconfigure leaves a project without the servoy builder alone")
	void deconfigureWithoutBuilder() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		IProjectDescription description = mock(IProjectDescription.class);
		when(description.getBuildSpec()).thenReturn(new ICommand[0]);
		when(project.getDescription()).thenReturn(description);

		sp.deconfigure();

		verify(project, never()).setDescription(any(), any());
	}

	@Test
	@DisplayName("a project is active when the model says so, also for another instance of the same project")
	void active() throws Exception
	{
		ServoyProject sp = solutionProject("main", null);
		ServoyProject sameProject = new ServoyProject();
		sameProject.setProject(sp.getProject());
		ServoyProject otherProject = solutionProject("other", null);

		when(model.getActiveProject()).thenReturn(sp);
		assertTrue(sp.isActive());
		assertTrue(sameProject.isActive());
		assertFalse(otherProject.isActive());

		when(model.getActiveProject()).thenReturn(null);
		assertFalse(sp.isActive());
	}

	@Test
	@DisplayName("the resources project is the one referenced project with the resources nature")
	void resourcesProject() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		ServoyResourcesProject resourcesProject = mock(ServoyResourcesProject.class);
		references(project, referenced(ServoyResourcesProject.NATURE_ID, resourcesProject, true), referenced(ServoyNGPackageProject.NATURE_ID, null, true),
			referenced(ServoyResourcesProject.NATURE_ID, mock(ServoyResourcesProject.class), false));

		assertSame(resourcesProject, sp.getResourcesProject());
	}

	@Test
	@DisplayName("two resources projects, or a project that is not open, give no resources project")
	void resourcesProjectNotUnique() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		references(project, referenced(ServoyResourcesProject.NATURE_ID, mock(ServoyResourcesProject.class), true),
			referenced(ServoyResourcesProject.NATURE_ID, mock(ServoyResourcesProject.class), true));
		assertNull(sp.getResourcesProject());

		when(project.isOpen()).thenReturn(Boolean.FALSE);
		assertNull(sp.getResourcesProject());
	}

	@Test
	@DisplayName("a project description that cannot be read gives no resources project, no package projects and no developer projects")
	void descriptionFails() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		when(project.getDescription()).thenThrow(new CoreException(Status.error("no description")));

		assertNull(sp.getResourcesProject());
		assertEquals(0, sp.getNGPackageProjects().length);
		assertNull(sp.getDeveloperProjects());
	}

	@Test
	@DisplayName("the package projects are all the referenced projects with the package nature")
	void packageProjects() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		ServoyNGPackageProject first = mock(ServoyNGPackageProject.class);
		ServoyNGPackageProject second = mock(ServoyNGPackageProject.class);
		references(project, referenced(ServoyNGPackageProject.NATURE_ID, first, true), referenced(ServoyResourcesProject.NATURE_ID, null, true),
			referenced(ServoyNGPackageProject.NATURE_ID, second, true));

		assertEquals(List.of(first, second), List.of(sp.getNGPackageProjects()));
	}

	@Test
	@DisplayName("the developer projects are all the referenced projects with the developer nature")
	void developerProjects() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		ServoyDeveloperProject developer = mock(ServoyDeveloperProject.class);
		references(project, referenced(ServoyDeveloperProject.NATURE_ID, developer, true), referenced(ServoyNGPackageProject.NATURE_ID, null, true));

		assertEquals(List.of(developer), sp.getDeveloperProjects());
	}

	@Test
	@DisplayName("adding a developer project references it and refreshes the model, a failure is only logged")
	void addDeveloperProject() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		IProject existing = mock(IProject.class);
		IProject added = mock(IProject.class);
		IProjectDescription description = references(project, existing);

		sp.addDeveloperProject(added);

		verify(description).setReferencedProjects(argThat((IProject[] projects) -> projects.length == 2 && projects[0] == existing && projects[1] == added));
		verify(project).setDescription(description, null);
		verify(model).refreshServoyProjects();
	}

	@Test
	@DisplayName("adding a developer project to a project without a readable description does not refresh the model")
	void addDeveloperProjectFails() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		when(project.getDescription()).thenThrow(new CoreException(Status.error("no description")));
		IProject added = mock(IProject.class);
		when(added.getName()).thenReturn("dev");

		sp.addDeveloperProject(added);

		verify(model, never()).refreshServoyProjects();
	}

	@Test
	@DisplayName("removing a developer project drops only that reference and refreshes the model")
	void removeDeveloperProject() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		IProject keep = mock(IProject.class);
		IProject remove = mock(IProject.class);
		IProjectDescription description = references(project, keep, remove);

		sp.removeDeveloperProject(remove);

		verify(description).setReferencedProjects(argThat((IProject[] projects) -> projects.length == 1 && projects[0] == keep));
		verify(project).setDescription(description, null);
		verify(model).refreshServoyProjects();
	}

	@Test
	@DisplayName("removing a project that was not referenced changes nothing")
	void removeUnreferencedDeveloperProject() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		references(project, mock(IProject.class));

		sp.removeDeveloperProject(mock(IProject.class));

		verify(project, never()).setDescription(any(), any());
		verify(model, never()).refreshServoyProjects();
	}

	@Test
	@DisplayName("the referenced projects of a solution and its modules are listed in depth, starting with the solution project")
	void solutionAndModuleReferencedProjects() throws Exception
	{
		ServoyProject main = solutionProject("main", "m1");
		ServoyProject m1 = solutionProject("m1", null);
		IProject resources1 = mock(IProject.class);
		IProject resources2 = mock(IProject.class);
		when(main.getProject().getReferencedProjects()).thenReturn(new IProject[] { resources1 });
		when(m1.getProject().getReferencedProjects()).thenReturn(new IProject[] { resources2 });

		assertEquals(List.of(main.getProject(), resources1, m1.getProject(), resources2), main.getSolutionAndModuleReferencedProjects());
	}

	@Test
	@DisplayName("the global scope names are the js files in the project, each once")
	void globalScopeNames() throws Exception
	{
		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		IFile globals = file("globals.js");
		IFile scope = file("scope2.js");
		IFile readme = file("readme.txt");
		IFile duplicate = file("globals.js");
		IFolder folder = mock(IFolder.class);
		when(folder.getName()).thenReturn("forms.js");
		when(project.members()).thenReturn(new IResource[] { globals, readme, folder, scope, duplicate });

		assertEquals(List.of("globals", "scope2"), sp.getGlobalScopenames());
	}

	private IFile file(String name)
	{
		IFile file = mock(IFile.class);
		when(file.getName()).thenReturn(name);
		return file;
	}

	@Test
	@DisplayName("the global scope names are empty without a project and when the members cannot be listed")
	void globalScopeNamesWithoutMembers() throws Exception
	{
		assertEquals(List.of(), new ServoyProject().getGlobalScopenames());

		IProject project = project("main");
		ServoyProject sp = new ServoyProject();
		sp.setProject(project);
		when(project.members()).thenThrow(new CoreException(Status.error("no members")));
		assertEquals(List.of(), sp.getGlobalScopenames());
	}

	@Test
	@DisplayName("the deserialize errors are kept per file until they are removed")
	void deserializeErrors()
	{
		ServoyProject sp = new ServoyProject();
		File bad = new File("forms/bad.frm");

		sp.addError(bad, "unreadable");
		assertEquals("unreadable", sp.getDeserializeExceptions().get(bad));

		sp.removeError(bad);
		assertTrue(sp.getDeserializeExceptions().isEmpty());
	}

	@Test
	@DisplayName("the solution meta data comes from the repository, and a failing repository gives none")
	void solutionMetaData() throws Exception
	{
		ServoyProject sp = solutionProject("main", null);
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		doReturn(metaData).when(repository).getRootObjectMetaData("main", IRepository.SOLUTIONS);
		assertSame(metaData, sp.getSolutionMetaData());

		doThrow(new RepositoryException("broken")).when(repository).getRootObjectMetaData("main", IRepository.SOLUTIONS);
		assertNull(sp.getSolutionMetaData());
	}

	@Test
	@DisplayName("projects are ordered by name and shown by name")
	void orderAndName() throws Exception
	{
		ServoyProject a = solutionProject("a_project", null);
		ServoyProject b = solutionProject("b_project", null);

		assertTrue(a.compareTo(b) < 0);
		assertTrue(b.compareTo(a) > 0);
		assertEquals(0, a.compareTo(a));
		assertEquals("a_project", a.toString());
		assertTrue(new ServoyProject().toString().contains("ServoyProject"));
	}

	@Test
	@DisplayName("without a loaded solution there is no editing flattened solution")
	void noEditingFlattenedSolution() throws Exception
	{
		ServoyProject sp = solutionProject("main", null);
		doReturn(null).when(repository).getActiveRootObject("main", IRepository.SOLUTIONS);

		assertNull(sp.getEditingFlattenedSolution());
		assertNull(sp.getEditingFlattenedSolution(false));
		assertNull(sp.getEditingSolution());
		sp.resetFlattenedSolution(true);
		assertNull(sp.getEditingPersist(com.servoy.j2db.util.UUID.randomUUID()));
		assertNull(sp.updateEditingPersist(mock(com.servoy.j2db.persistence.IPersist.class), true));
	}
}
