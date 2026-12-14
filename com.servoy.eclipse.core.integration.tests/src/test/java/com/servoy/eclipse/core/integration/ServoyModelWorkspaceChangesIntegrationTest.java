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
package com.servoy.eclipse.core.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRunnable;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkingSet;
import org.eclipse.ui.IWorkingSetManager;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.ServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.integration.support.TestUtilitiesClass;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Style;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;

/**
 * How the developer model follows what changes in the workspace while a
 * solution is active: the Servoy working sets are written to the resources
 * project, a style file that is added, changed or deleted on disk is added to,
 * reloaded in or removed from the repository, and a script file that is changed
 * outside the editor is read into the solution and gets the JSDoc of its new
 * function.
 */
public class ServoyModelWorkspaceChangesIntegrationTest extends TestUtilitiesClass {
	private static final String TEST_SOLUTION = "test_svy21829_model";
	private static final String SERVOY_RESOURCES = "servoy_resources_svy21829";
	private static final long WAIT_MS = 20_000;

	public ServoyModelWorkspaceChangesIntegrationTest() {
		super(TEST_SOLUTION, SERVOY_RESOURCES);
	}

	@BeforeAll
	public static void deleteProjectsBeforeClass() throws Exception {
		deleteProjects(TEST_SOLUTION, SERVOY_RESOURCES);
		waitForWorkspaceBuildJobs();
	}

	@BeforeEach
	public void setUp() throws Exception {
		assertNotNull(Display.getDefault(), "No Display available - test requires a running Eclipse UI");
		ensureTestSolutionInWorkspace(null, null);
		ensureActiveProject();
	}

	private static IProject project(String name) {
		return ResourcesPlugin.getWorkspace().getRoot().getProject(name);
	}

	/**
	 * the content of the file as it is on disk now; an assertion error when it
	 * cannot be read, so pumpEventsUntil tries again
	 */
	private static String contents(IFile file) {
		try {
			file.refreshLocal(IResource.DEPTH_ZERO, null);
			try (InputStream in = file.getContents(true)) {
				return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		} catch (Exception e) {
			throw new AssertionError("cannot read " + file, e);
		}
	}

	private static Style style(String name) {
		try {
			return (Style) ApplicationServerRegistry.get().getDeveloperRepository().getActiveRootObject(name,
					IRepository.STYLES);
		} catch (Exception e) {
			throw new AssertionError("cannot get style " + name, e);
		}
	}

	private static void inUI(Runnable runnable) {
		Display.getDefault().syncExec(runnable);
	}

	/**
	 * Waits until no job runs any more: writing the working sets file makes the
	 * model read that file again in the background, which must be done before the
	 * next change of a working set.
	 */
	private static void waitUntilNoJobsRun() {
		pumpEventsUntil(WAIT_MS,
				() -> assertTrue(org.eclipse.core.runtime.jobs.Job.getJobManager().isIdle(), "jobs are still running"));
	}

	private static void removeTestWorkingSets(IWorkingSetManager manager) {
		inUI(() -> {
			for (IWorkingSet set : manager.getAllWorkingSets()) {
				if (set.getName().startsWith("svy21829_"))
					manager.removeWorkingSet(set);
			}
		});
	}

	@Test
	@DisplayName("a Servoy working set that is added, renamed or removed is written to the working sets file of the resources project")
	public void servoyWorkingSetsAreWrittenToTheResourcesProject() throws Exception {
		IWorkingSetManager manager = PlatformUI.getWorkbench().getWorkingSetManager();
		IFile workingSetsFile = ResourcesPlugin.getWorkspace().getRoot()
				.getFile(new Path(SolutionSerializer.getWorkingSetPath(SERVOY_RESOURCES)));
		IFile solutionSettings = project(TEST_SOLUTION).getFile("solution_settings.obj");
		IWorkingSet[] workingSet = new IWorkingSet[1];
		removeTestWorkingSets(manager);
		waitUntilNoJobsRun();
		try {
			inUI(() -> {
				workingSet[0] = manager.createWorkingSet("svy21829_orders", new IAdaptable[] { solutionSettings });
				workingSet[0].setId(ServoyModel.SERVOY_WORKING_SET_ID);
				manager.addWorkingSet(workingSet[0]);
			});
			pumpEventsUntil(WAIT_MS, () -> {
				assertTrue(workingSetsFile.exists(), "the working sets file is written");
				String json = contents(workingSetsFile);
				assertTrue(json.contains("svy21829_orders"), json);
				assertTrue(json.contains(solutionSettings.getFullPath().toString()), json);
			});
			waitUntilNoJobsRun();

			inUI(() -> workingSet[0].setName("svy21829_sales"));
			pumpEventsUntil(WAIT_MS, () -> {
				String json = contents(workingSetsFile);
				assertTrue(json.contains("svy21829_sales"), json);
				assertFalse(json.contains("svy21829_orders"), json);
			});
			waitUntilNoJobsRun();

			inUI(() -> manager.removeWorkingSet(workingSet[0]));
			pumpEventsUntil(WAIT_MS, () -> assertFalse(contents(workingSetsFile).contains("svy21829_sales")));
		} finally {
			removeTestWorkingSets(manager);
		}
	}

	@Test
	@DisplayName("a style file that is added, changed or deleted in the resources project is added to, reloaded in or removed from the repository")
	public void aStyleFileOfTheResourcesProjectFollowsTheFileOnDisk() throws Exception {
		IProject resources = project(SERVOY_RESOURCES);
		String name = "svy21829_blue";
		String path = "styles/" + name + SolutionSerializer.STYLE_FILE_EXTENSION;

		writeProjectFileInWorkspaceRun(resources, path, ".label { color: blue; }");
		pumpEventsUntil(WAIT_MS, () -> {
			Style style = style(name);
			assertNotNull(style, "the new style file is added to the repository");
			assertEquals(".label { color: blue; }", style.getContent());
		});

		writeProjectFileInWorkspaceRun(resources, path, ".label { color: navy; }");
		pumpEventsUntil(WAIT_MS, () -> assertEquals(".label { color: navy; }", style(name).getContent(),
				"the changed style is reloaded"));

		ResourcesPlugin.getWorkspace().run(
				(IWorkspaceRunnable) monitor -> resources.getFile(path).delete(true, monitor),
				new NullProgressMonitor());
		pumpEventsUntil(WAIT_MS, () -> assertNull(style(name), "the deleted style is removed from the repository"));
	}

	@Test
	@DisplayName("a script file changed outside the editor is read into the solution and the new function gets its JSDoc in the file")
	public void aScriptFileChangedOnDiskIsReadIntoTheSolutionAndGetsItsJSDoc() throws Exception {
		ServoyProject activeProject = ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject();
		String formName = "svy21829_orders";
		Form form = activeProject.getEditingSolution().getForm(formName);
		if (form == null) {
			form = activeProject.getEditingSolution().createNewForm(
					ServoyModelManager.getServoyModelManager().getServoyModel().getNameValidator(), null, formName,
					null, true, new Dimension(640, 480));
			activeProject.saveEditingSolutionNodes(new IPersist[] { form }, true);
			waitForWorkspaceBuildJobs();
		}
		IFile script = project(TEST_SOLUTION)
				.getFile(SolutionSerializer.FORMS_DIR + "/" + formName + SolutionSerializer.JS_FILE_EXTENSION);

		writeProjectFileInWorkspaceRun(project(TEST_SOLUTION), script.getProjectRelativePath().toString(),
				"function svy21829_onShow() {\n\treturn 1;\n}\n");

		pumpEventsUntil(WAIT_MS, () -> {
			Form saved = activeProject.getSolution().getForm(formName);
			assertNotNull(saved);
			ScriptMethod method = saved.getScriptMethod("svy21829_onShow");
			assertNotNull(method, "the function of the changed script file is read into the solution");
			assertNotNull(activeProject.getEditingSolution().getForm(formName).getScriptMethod("svy21829_onShow"),
					"and into the editing solution");
			String text = contents(script);
			assertTrue(text.contains("@properties={typeid:24,uuid:\"" + method.getUUID()), text);
			assertTrue(text.contains("function svy21829_onShow()"), text);
		});
	}
}
