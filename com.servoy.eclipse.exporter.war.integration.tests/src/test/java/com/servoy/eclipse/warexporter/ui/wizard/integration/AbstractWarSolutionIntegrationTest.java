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
package com.servoy.eclipse.warexporter.ui.wizard.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.integration.support.RunOnDisplayThreadExtension;
import com.servoy.eclipse.integration.support.TestUtilitiesClass;

/**
 * Creates and activates an NG test solution with its resources project, plus a second, non-active solution on the same resources project
 * (which the WAR export wizard offers on its non-active solutions page), once per test class.
 */
@ExtendWith(RunOnDisplayThreadExtension.class)
public abstract class AbstractWarSolutionIntegrationTest extends TestUtilitiesClass
{
	public static final String TEST_SOLUTION = "war_it";
	public static final String SERVOY_RESOURCES = "war_it_resources";
	public static final String OTHER_SOLUTION = "war_it_other";

	private static boolean solutionReady;

	protected AbstractWarSolutionIntegrationTest()
	{
		super(TEST_SOLUTION, SERVOY_RESOURCES);
	}

	@BeforeAll
	public static void deleteProjectsBeforeClass() throws Exception
	{
		deleteProjects(TEST_SOLUTION, OTHER_SOLUTION, SERVOY_RESOURCES);
		waitForWorkspaceBuildJobs();
		solutionReady = false;
	}

	@BeforeEach
	public void activateWarSolution() throws Exception
	{
		if (solutionReady) return;
		waitForAppServer();
		ensureTestSolutionInWorkspace(null, null);
		ensureSolutionInWorkspace(OTHER_SOLUTION, UUID.randomUUID().toString(), SERVOY_RESOURCES, null, null);
		ensureActiveProject();
		waitForWorkspaceBuildJobs();
		assertEquals(TEST_SOLUTION, ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject().getProject().getName(),
			"the test solution should be the active solution");
		assertEquals(List.of(), errorMarkers(), "the WAR test solutions should have no error markers");
		solutionReady = true;
	}

	private static List<String> errorMarkers() throws CoreException
	{
		List<String> errors = new ArrayList<>();
		for (String name : new String[] { TEST_SOLUTION, OTHER_SOLUTION, SERVOY_RESOURCES })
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
