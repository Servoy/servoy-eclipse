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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.QualifiedName;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.Activator;
import com.servoy.eclipse.core.quickfix.ChangeResourcesProjectQuickFix.ResourcesProjectSetupJob;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;

/**
 * The job that gives a solution project another resources project: it creates the resources project when needed and makes it the first
 * referenced project, dropping the old resources project (and the closed or deleted ones it remembered) but keeping the other references.
 * The projects are mocks.
 */
@SuppressWarnings("restriction")
class ResourcesProjectSetupJobTest
{
	private static final QualifiedName CLOSED_OR_DELETED = new QualifiedName(Activator.PLUGIN_ID,
		ResourcesProjectSetupJob.CLOSED_DELETED_RESOURCES_PROJECT_KEY);

	private final IProject solution = mock(IProject.class);
	private final IProjectDescription description = mock(IProjectDescription.class);

	/** a workspace job asks for the (internal) workspace when it is constructed */
	private MockedStatic<ResourcesPlugin> resourcesPlugin;

	@BeforeEach
	void setUp() throws Exception
	{
		when(solution.getDescription()).thenReturn(description);
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(mock(Workspace.class, RETURNS_DEEP_STUBS));
	}

	@AfterEach
	void tearDown()
	{
		resourcesPlugin.close();
	}

	private static IProject project(String name, boolean exists, boolean resourcesProject) throws Exception
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn(name);
		when(Boolean.valueOf(project.exists())).thenReturn(Boolean.valueOf(exists));
		when(Boolean.valueOf(project.isOpen())).thenReturn(Boolean.valueOf(exists));
		when(Boolean.valueOf(project.hasNature(ServoyResourcesProject.NATURE_ID))).thenReturn(Boolean.valueOf(resourcesProject));
		return project;
	}

	private IProject[] references()
	{
		ArgumentCaptor<IProject[]> references = ArgumentCaptor.forClass(IProject[].class);
		verify(description).setReferencedProjects(references.capture());
		return references.getValue();
	}

	private static ResourcesProjectSetupJob job(IProject newResources, IProject toRemove, IProject solution, boolean checkExisting)
	{
		return new ResourcesProjectSetupJob("Setting up resources project", newResources, toRemove, solution, checkExisting);
	}

	@Test
	void theNewResourcesProjectReplacesTheOldOneAndOtherReferencesStay() throws Exception
	{
		IProject oldResources = project("resources", true, true);
		IProject module = project("base", true, false);
		IProject newResources = project("resources_new", true, true);
		when(description.getReferencedProjects()).thenReturn(new IProject[] { oldResources, module });

		assertSame(Status.OK_STATUS, job(newResources, null, solution, true).runInWorkspace(mock(IProgressMonitor.class)));

		assertArrayEquals(new IProject[] { newResources, module }, references());
		verify(solution).setDescription(description, null);
		verify(newResources, never()).create(any());
	}

	@Test
	void withoutTheCheckTheOldReferencesStayAndTheNewOneIsNotAddedTwice() throws Exception
	{
		IProject oldResources = project("resources", true, true);
		IProject newResources = project("resources_new", true, true);
		when(description.getReferencedProjects()).thenReturn(new IProject[] { oldResources, newResources });

		job(newResources, null, solution, false).runInWorkspace(mock(IProgressMonitor.class));

		assertArrayEquals(new IProject[] { newResources, oldResources }, references());
	}

	@Test
	void theRememberedClosedOrDeletedResourcesProjectsAndTheProjectToRemoveAreDropped() throws Exception
	{
		IProject deleted = project("old_resources", false, false);
		IProject closed = project("other_resources", false, false);
		IProject removed = project("removed", false, false);
		IProject module = project("base", false, false);
		IProject newResources = project("resources_new", true, true);
		when(description.getReferencedProjects()).thenReturn(new IProject[] { deleted, closed, removed, module });
		when(solution.getPersistentProperty(CLOSED_OR_DELETED)).thenReturn("old_resources" +
			ResourcesProjectSetupJob.CLOSED_DELETED_RESOURCES_PROJECT_DELIM + "other_resources");

		job(newResources, removed, solution, false).runInWorkspace(mock(IProgressMonitor.class));

		assertArrayEquals(new IProject[] { newResources, module }, references(),
			"a module that does not exist (yet) is kept, the remembered resources projects and the removed project are not");
		verify(solution).setPersistentProperty(CLOSED_OR_DELETED, null);
	}

	@Test
	void noResourcesProjectOnlyDropsTheOldOne() throws Exception
	{
		IProject oldResources = project("resources", true, true);
		IProject module = project("base", true, false);
		when(description.getReferencedProjects()).thenReturn(new IProject[] { oldResources, module });

		job(null, null, solution, true).runInWorkspace(mock(IProgressMonitor.class));

		assertArrayEquals(new IProject[] { module }, references());
	}

	@Test
	void aMissingResourcesProjectIsCreatedWithTheResourcesNature() throws Exception
	{
		IProject newResources = project("resources_new", false, false);
		IProjectDescription resourcesDescription = mock(IProjectDescription.class);
		when(newResources.getDescription()).thenReturn(resourcesDescription);

		ResourcesProjectSetupJob.createResourcesProjectIfNeeded(newResources);

		InOrder order = inOrder(newResources, resourcesDescription);
		order.verify(newResources).create(null);
		order.verify(newResources).open(null);
		order.verify(resourcesDescription).setNatureIds(new String[] { ServoyResourcesProject.NATURE_ID });
		order.verify(newResources).setDescription(resourcesDescription, null);

		IProject existing = project("resources", true, true);
		ResourcesProjectSetupJob.createResourcesProjectIfNeeded(existing);
		ResourcesProjectSetupJob.createResourcesProjectIfNeeded(null);
		verify(existing, never()).create(any());
	}
}
