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
package com.servoy.eclipse.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Solution;

/**
 * Whether the projects of a solution and its modules have error or warning markers, which the export wizards use to warn before an
 * export. The workspace and the projects are mocks.
 */
class BuilderUtilsTest
{
	private final IWorkspace workspace = mock(IWorkspace.class, RETURNS_DEEP_STUBS);
	private MockedStatic<ResourcesPlugin> resourcesPlugin;

	@BeforeEach
	void setUp()
	{
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
	}

	@AfterEach
	void tearDown()
	{
		resourcesPlugin.close();
	}

	private static IMarker marker(int severity)
	{
		IMarker marker = mock(IMarker.class);
		when(Integer.valueOf(marker.getAttribute(IMarker.SEVERITY, IMarker.SEVERITY_INFO))).thenReturn(Integer.valueOf(severity));
		return marker;
	}

	private IProject project(String name, IMarker... markers) throws CoreException
	{
		IProject project = mock(IProject.class);
		when(Boolean.valueOf(project.exists())).thenReturn(Boolean.TRUE);
		when(Boolean.valueOf(project.isOpen())).thenReturn(Boolean.TRUE);
		when(project.findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE)).thenReturn(markers);
		when(workspace.getRoot().getProject(name)).thenReturn(project);
		return project;
	}

	@Test
	void anErrorInAnyProjectIsReportedAsAnError() throws Exception
	{
		project("crm", marker(IMarker.SEVERITY_WARNING));
		IProject base = project("base", marker(IMarker.SEVERITY_INFO), marker(IMarker.SEVERITY_ERROR));
		IProject later = project("later", marker(IMarker.SEVERITY_WARNING));

		assertEquals(BuilderUtils.HAS_ERROR_MARKERS, BuilderUtils.getMarkers(new String[] { "crm", "base", "later" }));
		verify(base).findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE);
		verify(later, never()).findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE);
	}

	@Test
	void warningsOnlyAreReportedAsWarnings() throws Exception
	{
		project("crm", marker(IMarker.SEVERITY_INFO));
		project("base", marker(IMarker.SEVERITY_WARNING));

		assertEquals(BuilderUtils.HAS_WARNING_MARKERS, BuilderUtils.getMarkers(new String[] { "crm", "base" }));
	}

	@Test
	void noProblemsAMissingOrClosedProjectOrNoProjectsHaveNoMarkers() throws Exception
	{
		project("crm", marker(IMarker.SEVERITY_INFO));
		IProject closed = project("closed", marker(IMarker.SEVERITY_ERROR));
		when(Boolean.valueOf(closed.isOpen())).thenReturn(Boolean.FALSE);
		IProject missing = project("missing", marker(IMarker.SEVERITY_ERROR));
		when(Boolean.valueOf(missing.exists())).thenReturn(Boolean.FALSE);

		assertEquals(BuilderUtils.HAS_NO_MARKERS, BuilderUtils.getMarkers(new String[] { "crm", "closed", "missing" }));
		assertEquals(BuilderUtils.HAS_NO_MARKERS, BuilderUtils.getMarkers(new String[0]));
		assertEquals(BuilderUtils.HAS_NO_MARKERS, BuilderUtils.getMarkers((String[])null));
	}

	@Test
	void markersThatCannotBeReadCountAsNoProblems() throws Exception
	{
		IProject broken = project("crm");
		when(broken.findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE)).thenThrow(new CoreException(Status.error("gone")));

		assertEquals(BuilderUtils.HAS_NO_MARKERS, BuilderUtils.getMarkers(new String[] { "crm" }));
	}

	@Test
	void theProjectsOfASolutionAreItsModules() throws Exception
	{
		Solution crm = CoreTestSolution.newSolution("crm");
		Solution base = CoreTestSolution.newSolution("base");
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getModules()).thenReturn(new Solution[] { crm, base });
		project("crm");
		project("base", marker(IMarker.SEVERITY_WARNING));

		assertEquals(BuilderUtils.HAS_WARNING_MARKERS, BuilderUtils.getMarkers(servoyProject));
	}
}
