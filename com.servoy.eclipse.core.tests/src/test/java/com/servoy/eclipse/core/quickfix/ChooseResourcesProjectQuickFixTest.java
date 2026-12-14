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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.Status;
import org.eclipse.jface.dialogs.IInputValidator;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Display;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.quickfix.ChangeResourcesProjectQuickFix.ResourcesProjectSetupJob;
import com.servoy.eclipse.core.util.UIUtils;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;

/**
 * The quick fixes for a solution project with several or no resources projects: the user picks one of the resources projects, or names
 * a new one that is created, and the solution is set up to reference it. The dialogs, the workspace and the setup job are mocks.
 */
class ChooseResourcesProjectQuickFixTest
{
	private MockedStatic<Display> displays;
	private MockedStatic<UIUtils> uiUtils;
	private MockedStatic<ResourcesPlugin> resourcesPlugin;
	private MockedConstruction<ResourcesProjectSetupJob> jobs;
	private final List<List< ? >> jobArguments = new ArrayList<>();
	private final IWorkspace workspace = mock(IWorkspace.class);
	private final IWorkspaceRoot root = mock(IWorkspaceRoot.class);
	private final IProject solution = mock(IProject.class);

	@BeforeEach
	void setUp()
	{
		displays = mockStatic(Display.class);
		displays.when(Display::getCurrent).thenReturn(mock(Display.class));
		uiUtils = mockStatic(UIUtils.class);
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		when(workspace.getRoot()).thenReturn(root);
		when(solution.getName()).thenReturn("crm");
		when(solution.getWorkspace()).thenReturn(workspace);
		jobs = mockConstruction(ResourcesProjectSetupJob.class, (job, context) -> jobArguments.add(context.arguments()));
	}

	@AfterEach
	void tearDown()
	{
		jobs.close();
		resourcesPlugin.close();
		uiUtils.close();
		displays.close();
	}

	private IMarker markerOnTheSolution()
	{
		IMarker marker = mock(IMarker.class);
		when(marker.getResource()).thenReturn(solution);
		return marker;
	}

	private static IProject project(String name, boolean resourcesProject) throws Exception
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn(name);
		when(Boolean.valueOf(project.exists())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(project.isOpen())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(project.hasNature(ServoyResourcesProject.NATURE_ID))).thenReturn(Boolean.valueOf(resourcesProject));
		if (resourcesProject)
		{
			ServoyResourcesProject nature = mock(ServoyResourcesProject.class);
			when(nature.getProject()).thenReturn(project);
			when(project.getNature(ServoyResourcesProject.NATURE_ID)).thenReturn(nature);
		}
		return project;
	}

	@Test
	void theResourcesProjectTheUserPicksFromTheReferencedOnesIsSetUp() throws Exception
	{
		IProject first = project("resources", true);
		IProject second = project("resources2", true);
		IProject otherSolution = project("other_solution", false);
		when(solution.getReferencedProjects()).thenReturn(new IProject[] { first, otherSolution, second });
		uiUtils.when(() -> UIUtils.showOptionDialog(any(), anyString(), anyString(), any(String[].class), anyInt())).thenReturn(Integer.valueOf(1));
		MultipleResourcesMarkerQuickFix fix = new MultipleResourcesMarkerQuickFix();

		fix.run(markerOnTheSolution());

		uiUtils
			.verify(() -> UIUtils.showOptionDialog(any(), eq("Select Servoy Resources Project"), org.mockito.ArgumentMatchers.startsWith("Solution \"crm\" "),
				eq(new String[] { "resources", "resources2" }), eq(0)));
		assertEquals(1, jobs.constructed().size());
		assertEquals(java.util.Arrays.asList("Setting up resources project for solution 'crm'", second, null, solution, Boolean.TRUE),
			jobArguments.get(0).subList(0, 5));
		ResourcesProjectSetupJob job = jobs.constructed().get(0);
		verify(job).setRule(root);
		verify(job).setUser(true);
		verify(job).schedule();
	}

	@Test
	void cancellingTheChoiceSetsUpNothing() throws Exception
	{
		IProject resources = project("resources", true);
		when(solution.getReferencedProjects()).thenReturn(new IProject[] { resources });
		uiUtils.when(() -> UIUtils.showOptionDialog(any(), anyString(), anyString(), any(String[].class), anyInt())).thenReturn(Integer.valueOf(-1));

		new MultipleResourcesMarkerQuickFix().run(markerOnTheSolution());

		assertTrue(jobs.constructed().isEmpty());
	}

	@Test
	void withoutAResourcesProjectInTheWorkspaceTheNamedOneIsCreatedAndSetUp() throws Exception
	{
		IProject crm = project("crm", false);
		when(root.getProjects()).thenReturn(new IProject[] { crm });
		IProject created = mock(IProject.class);
		IProjectDescription description = mock(IProjectDescription.class);
		when(created.getDescription()).thenReturn(description);
		when(root.getProject("my_resources")).thenReturn(created);
		IProject existing = mock(IProject.class);
		when(Boolean.valueOf(existing.exists())).thenReturn(Boolean.TRUE);
		when(root.getProject("crm")).thenReturn(existing);
		IProject free = mock(IProject.class);
		when(root.getProject(org.mockito.ArgumentMatchers.argThat(n -> !"my_resources".equals(n) && !"crm".equals(n)))).thenReturn(free);
		when(workspace.validateName(anyString(), eq(IResource.PROJECT))).thenAnswer(
			inv -> inv.<String> getArgument(0).contains("/") ? Status.error("a / is not allowed") : Status.OK_STATUS);
		List<String> validation = new ArrayList<>();

		try (MockedConstruction<InputDialog> dialogs = mockConstruction(InputDialog.class, (dialog, context) -> {
			assertEquals("resources", context.arguments().get(3), "the suggested name");
			IInputValidator validator = (IInputValidator)context.arguments().get(4);
			for (String name : new String[] { " ", "crm", "a/b", "my_resources" })
			{
				validation.add(String.valueOf(validator.isValid(name)));
			}
			when(Integer.valueOf(dialog.open())).thenReturn(Integer.valueOf(Window.OK));
			when(dialog.getValue()).thenReturn("my_resources");
		}))
		{
			new NoResourcesMarkerQuickFix().run(markerOnTheSolution());
		}

		assertEquals(List.of("Please give a name for the new resource project", "A project with the given name already exists in the workspace",
			"The name of the resource project to be created is not valid: a / is not allowed", "null"), validation);
		verify(created).create(null);
		verify(created).open(null);
		verify(description).setNatureIds(new String[] { ServoyResourcesProject.NATURE_ID });
		verify(created).setDescription(description, null);
		assertEquals(created, jobArguments.get(0).get(1));
	}

	@Test
	void cancellingTheNameOfTheNewResourcesProjectCreatesNothing() throws Exception
	{
		when(root.getProjects()).thenReturn(new IProject[0]);

		try (MockedConstruction<InputDialog> dialogs = mockConstruction(InputDialog.class,
			(dialog, context) -> when(Integer.valueOf(dialog.open())).thenReturn(Integer.valueOf(Window.CANCEL))))
		{
			new NoResourcesMarkerQuickFix().run(markerOnTheSolution());
		}

		verify(root, never()).getProject(anyString());
		assertTrue(jobs.constructed().isEmpty());
	}

	@Test
	void outsideTheUIThreadTheChoiceIsMadeInIt() throws Exception
	{
		Display display = mock(Display.class);
		org.mockito.Mockito.doAnswer(inv -> {
			inv.<Runnable> getArgument(0).run();
			return null;
		}).when(display).syncExec(any());
		displays.when(Display::getCurrent).thenReturn(null);
		displays.when(Display::getDefault).thenReturn(display);
		IProject resources = project("resources", true);
		when(solution.getReferencedProjects()).thenReturn(new IProject[] { resources });
		uiUtils.when(() -> UIUtils.showOptionDialog(any(), anyString(), anyString(), any(String[].class), anyInt())).thenReturn(Integer.valueOf(0));

		new MultipleResourcesMarkerQuickFix().run(markerOnTheSolution());

		verify(display).syncExec(any());
		assertEquals(1, jobs.constructed().size());
		assertNull(jobArguments.get(0).get(2), "no project to remove from the references");
	}
}
