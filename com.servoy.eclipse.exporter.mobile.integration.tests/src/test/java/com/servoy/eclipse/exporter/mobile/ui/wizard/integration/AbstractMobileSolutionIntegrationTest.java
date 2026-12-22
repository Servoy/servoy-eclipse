/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
*/
package com.servoy.eclipse.exporter.mobile.ui.wizard.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.integration.support.RunOnDisplayThreadExtension;
import com.servoy.eclipse.integration.support.TestUtilitiesClass;
import com.servoy.j2db.persistence.AbstractRepository;
import com.servoy.j2db.persistence.SolutionMetaData;

/**
 * Creates and activates a mobile test solution (solution type {@link SolutionMetaData#MOBILE}) with three media files, once per test class.
 */
@ExtendWith(RunOnDisplayThreadExtension.class)
public abstract class AbstractMobileSolutionIntegrationTest extends TestUtilitiesClass
{
	public static final String TEST_SOLUTION = "mob_it";
	public static final String SERVOY_RESOURCES = "mob_it_resources";
	public static final String[] MEDIA = { "m1.txt", "m2.txt", "m3.txt" };

	private static boolean solutionReady;

	protected AbstractMobileSolutionIntegrationTest()
	{
		super(TEST_SOLUTION, SERVOY_RESOURCES);
	}

	@BeforeAll
	public static void deleteProjectsBeforeClass() throws Exception
	{
		deleteProjects(TEST_SOLUTION, SERVOY_RESOURCES);
		waitForWorkspaceBuildJobs();
		solutionReady = false;
	}

	@BeforeEach
	public void activateMobileSolution() throws Exception
	{
		if (solutionReady) return;
		waitForAppServer();
		ensureTestSolutionInWorkspace(null, this::writeMobileSolution);
		ensureActiveProject();
		waitForWorkspaceBuildJobs();
		assertEquals(SolutionMetaData.MOBILE,
			ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject().getSolution().getSolutionType(),
			"the active test solution should be a mobile solution");
		assertEquals(List.of(), errorMarkers(), "the mobile test solution should have no error markers");
		solutionReady = true;
	}

	private void writeMobileSolution(IProject sol, IProgressMonitor monitor)
	{
		try
		{
			writeProjectFile(sol, "rootmetadata.obj", "fileVersion:" + AbstractRepository.repository_version +
				",\nmustAuthenticate:false,\nname:\"" + TEST_SOLUTION + "\",\nsolutionType:" + SolutionMetaData.MOBILE + ",\ntypeid:43,\nuuid:\"" +
				solutionUUID + "\"\n", monitor);
			StringBuilder medias = new StringBuilder("[\n");
			for (int i = 0; i < MEDIA.length; i++)
			{
				medias.append(i > 0 ? ",\n" : "").append("{\n\"encapsulation\":0,\n\"mimeType\":\"text/plain\",\n\"name\":\"").append(MEDIA[i])
					.append("\",\n\"typeid\":37,\n\"uuid\":\"").append(java.util.UUID.randomUUID().toString().toUpperCase()).append("\"\n}");
				writeProjectFile(sol, "medias/" + MEDIA[i], "media " + i, monitor);
			}
			writeProjectFile(sol, "medias.obj", medias.append("\n]\n").toString(), monitor);
		}
		catch (CoreException e)
		{
			throw new IllegalStateException(e);
		}
	}

	private static List<String> errorMarkers() throws CoreException
	{
		List<String> errors = new ArrayList<>();
		for (String name : new String[] { TEST_SOLUTION, SERVOY_RESOURCES })
		{
			IProject project = ResourcesPlugin.getWorkspace().getRoot().getProject(name);
			assertTrue(project.exists(), name + " should exist");
			for (IMarker m : project.findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE))
			{
				if (m.getAttribute(IMarker.SEVERITY, IMarker.SEVERITY_INFO) == IMarker.SEVERITY_ERROR)
				{
					errors.add(m.getResource().getName() + ": " + m.getAttribute(IMarker.MESSAGE, ""));
				}
			}
		}
		return errors;
	}
}
