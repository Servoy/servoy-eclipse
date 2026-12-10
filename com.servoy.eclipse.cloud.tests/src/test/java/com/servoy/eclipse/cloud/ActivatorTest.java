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
package com.servoy.eclipse.cloud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.transport.URIish;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyProject;

/**
 * The checkout of a Servoy Cloud application: which applications of the Servoy Cloud answer can be checked out, which one
 * is selected, and when the checkout does not start. The Servoy Cloud call, the dialogs and the workspace are replaced.
 */
class ActivatorTest
{
	private static final String APPLICATIONS = "{\"applications\":[" +
		"{\"name\":\"crm\",\"repository_url\":\"https://git.example.com/crm.git\",\"branch\":\"main\",\"main_solution\":\"crm\"}," +
		"{\"name\":\"no branch\",\"repository_url\":\"https://git.example.com/x.git\",\"main_solution\":\"x\"}," +
		"{\"name\":\"\",\"repository_url\":\"https://git.example.com/y.git\",\"branch\":\"main\",\"main_solution\":\"y\"}," +
		"{\"name\":\"hr\",\"repository_url\":\"https://git.example.com/hr.git\",\"branch\":\"dev\",\"main_solution\":\"hr_main\"}]}";

	/** an activator whose Servoy Cloud answer, dialogs and workspace the test sets, and that records what it was asked */
	private static final class TestActivator extends Activator
	{
		final IWorkspace workspace = mock(IWorkspace.class);
		final IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		String answer;
		JSONObject chosen;
		boolean confirmed;
		final List<String> asked = new ArrayList<>();
		final List<URIish> credentials = new ArrayList<>();

		TestActivator(IProject... projects)
		{
			when(workspace.getRoot()).thenReturn(root);
			when(root.getProjects()).thenReturn(projects);
		}

		@Override
		protected IWorkspace getWorkspace()
		{
			return workspace;
		}

		@Override
		protected String fetchApplications(String loginToken)
		{
			asked.add("fetch " + loginToken);
			return answer;
		}

		@Override
		protected JSONObject chooseApplication(List<JSONObject> applications)
		{
			asked.add("choose " + applications.size());
			return chosen;
		}

		@Override
		protected boolean confirmApplication(String name)
		{
			asked.add("confirm " + name);
			return confirmed;
		}

		@Override
		protected void storeCredentials(URIish uri, String username, String password)
		{
			credentials.add(uri);
		}
	}

	@Test
	void onlyApplicationsWithANameRepositoryBranchAndMainSolutionCanBeCheckedOut()
	{
		List<JSONObject> applications = Activator.getApplications(APPLICATIONS);

		assertEquals(List.of("crm", "hr"), applications.stream().map(a -> a.getString("name")).toList());
		assertTrue(Activator.getApplications("{}").isEmpty());
		assertTrue(Activator.getApplications("{\"applications\":[]}").isEmpty());
	}

	@Test
	void withMoreApplicationsTheUserChoosesOne()
	{
		TestActivator activator = new TestActivator();
		List<JSONObject> applications = Activator.getApplications(APPLICATIONS);
		activator.chosen = applications.get(1);

		assertSame(applications.get(1), activator.selectApplication(applications));
		assertEquals(List.of("choose 2"), activator.asked);
	}

	@Test
	void theOnlyApplicationIsCheckedOutWhenTheUserConfirms()
	{
		TestActivator activator = new TestActivator();
		List<JSONObject> applications = Activator.getApplications(APPLICATIONS).subList(0, 1);

		activator.confirmed = true;
		assertSame(applications.get(0), activator.selectApplication(applications));
		activator.confirmed = false;
		assertNull(activator.selectApplication(applications));
		assertEquals(List.of("confirm crm", "confirm crm"), activator.asked);
	}

	@Test
	void withoutApplicationsNothingIsAsked()
	{
		TestActivator activator = new TestActivator();

		assertNull(activator.selectApplication(List.of()));
		assertTrue(activator.asked.isEmpty());
	}

	@Test
	void aWorkspaceWithProjectsIsNotCheckedOutInto() throws Exception
	{
		TestActivator activator = new TestActivator(mock(IProject.class));

		activator.checkout("token", "user", "pw", mock(IProgressMonitor.class));

		assertTrue(activator.asked.isEmpty());
	}

	@Test
	void noAnswerOrNoSelectedApplicationChecksOutNothing() throws Exception
	{
		IProgressMonitor monitor = mock(IProgressMonitor.class);
		TestActivator noAnswer = new TestActivator();
		noAnswer.checkout("token", "user", "pw", monitor);

		TestActivator declined = new TestActivator();
		declined.answer = APPLICATIONS;
		declined.checkout("token", "user", "pw", monitor);

		assertEquals(List.of("fetch token"), noAnswer.asked);
		assertEquals(List.of("fetch token", "choose 2"), declined.asked);
		assertTrue(declined.credentials.isEmpty());
		verify(monitor, never()).beginTask(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyInt());
	}

	@Test
	void aSkippedCheckoutDoesNotCallTheServoyCloud()
	{
		String old = System.getProperty("servoy.cloud.skipCheckout");
		System.setProperty("servoy.cloud.skipCheckout", "true");
		try
		{
			TestActivator activator = new TestActivator();
			activator.checkoutFromCloud("token", "user", "pw");
			assertTrue(activator.asked.isEmpty());
		}
		finally
		{
			if (old == null) System.clearProperty("servoy.cloud.skipCheckout");
			else System.setProperty("servoy.cloud.skipCheckout", old);
		}
	}

	@Test
	void theProjectsOfACheckoutAreTheFoldersWithAProjectFile(@TempDir File dir) throws Exception
	{
		File crm = new File(dir, "crm");
		File nested = new File(dir, "modules/shared");
		File plain = new File(dir, "docs");
		crm.mkdirs();
		nested.mkdirs();
		plain.mkdirs();
		new File(crm, ".project").createNewFile();
		new File(nested, ".project").createNewFile();
		List<File> projects = new ArrayList<>();

		// a folder without a .project is searched further, a folder with one is a project (its subfolders are not searched)
		new File(crm, "sub").mkdirs();
		new File(crm, "sub/.project").createNewFile();

		Activator.visitDir(dir.toPath(), projects);

		assertEquals(2, projects.size());
		assertTrue(projects.contains(crm));
		assertTrue(projects.contains(nested));
	}

	@Test
	void theSelectedApplicationIsClonedIntoTheWorkspaceAndItsMainSolutionActivated(@TempDir File remoteDir, @TempDir File workspaceDir) throws Exception
	{
		// a git repository as the Servoy Cloud repository of the application: a solution project and a nested module project
		try (Git remote = Git.init().setDirectory(remoteDir).setInitialBranch("main").call())
		{
			new File(remoteDir, "crm").mkdirs();
			Files.writeString(new File(remoteDir, "crm/.project").toPath(), "<projectDescription/>");
			new File(remoteDir, "modules/shared").mkdirs();
			Files.writeString(new File(remoteDir, "modules/shared/.project").toPath(), "<projectDescription/>");
			remote.add().addFilepattern(".").call();
			remote.commit().setMessage("solution").setSign(Boolean.FALSE).call();
		}
		new File(workspaceDir, ".metadata").mkdirs();
		String uri = remoteDir.toURI().toString();

		TestActivator activator = new TestActivator();
		activator.answer = "{\"applications\":[{\"name\":\"crm\",\"repository_url\":\"" + uri +
			"\",\"branch\":\"main\",\"main_solution\":\"crm\"}]}";
		activator.confirmed = true;
		when(activator.root.getLocation()).thenReturn(org.eclipse.core.runtime.Path.fromOSString(workspaceDir.getAbsolutePath()));
		when(activator.workspace.newProjectDescription(anyString())).thenAnswer(invocation -> mock(IProjectDescription.class));
		IProject crm = mock(IProject.class);
		IProject shared = mock(IProject.class);
		when(activator.root.getProject("crm")).thenReturn(crm);
		when(activator.root.getProject("shared")).thenReturn(shared);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(crm.getNature(ServoyProject.NATURE_ID)).thenReturn(servoyProject);
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		ServoyModelManager.setModelForTests(model);
		IProgressMonitor monitor = mock(IProgressMonitor.class);
		try
		{
			activator.checkout("token", "user", "pw", monitor);
		}
		finally
		{
			ServoyModelManager.setModelForTests(null);
		}

		assertEquals(List.of(new URIish(uri)), activator.credentials);
		assertTrue(new File(workspaceDir, "crm/.project").exists(), "the files are moved into the workspace");
		assertTrue(new File(workspaceDir, "modules/shared/.project").exists());
		assertTrue(new File(workspaceDir, ".git").isDirectory(), "the workspace becomes the git repository");
		assertFalse(new File(workspaceDir, ".servoy_tmp").exists());
		verify(crm).create(org.mockito.ArgumentMatchers.any(IProjectDescription.class), org.mockito.ArgumentMatchers.eq(monitor));
		verify(crm).open(monitor);
		verify(shared).open(monitor);
		verify(model).setActiveProject(servoyProject, true);
		verify(monitor).done();
	}
}
