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

package com.servoy.eclipse.designer.editor.integration;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;

import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;

import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.integration.support.TestUtilitiesClass;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.util.EditorUtil;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.Solution;

/**
 * The base of the integration tests of the form editor: a test solution that is active in the developer, forms that are saved in it, and the real
 * form editor opened on such a form in the workbench (and closed again without saving). Everything that touches widgets runs on the display thread.
 */
public abstract class AbstractFormEditorIntegrationTest extends TestUtilitiesClass
{
	protected static final String SERVOY_RESOURCES = "servoy_resources";

	protected ServoyProject activeProject;

	protected AbstractFormEditorIntegrationTest(String testSolutionName)
	{
		super(testSolutionName, SERVOY_RESOURCES);
	}

	/** call from a @BeforeAll of the subclass, so that every run starts without the projects of an earlier run */
	protected static void deleteTestProjects(String testSolutionName) throws Exception
	{
		deleteProjects(testSolutionName, SERVOY_RESOURCES);
		waitForWorkspaceBuildJobs();
	}

	/** the test solution in the workspace and active in the developer; call from a @BeforeEach of the subclass */
	protected void activateTestSolution() throws Exception
	{
		waitForAppServer();
		ensureTestSolutionInWorkspace(null, null);
		ensureActiveProject();
		activeProject = ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject();
		assertNotNull(activeProject, "the test solution should be the active project");
	}

	protected Solution editingSolution()
	{
		return activeProject.getEditingSolution();
	}

	protected static IValidateName nameValidator()
	{
		return ServoyModelManager.getServoyModelManager().getServoyModel().getNameValidator();
	}

	/** a new absolute form with a body part, with a name that no earlier test used */
	protected Form newForm(String prefix) throws RepositoryException
	{
		Form form = editingSolution().createNewForm(nameValidator(), null, prefix + "_" + System.nanoTime(), null, true, new Dimension(640, 480));
		form.createNewPart(Part.BODY, 480);
		return form;
	}

	/** saves the persists to the workspace and waits until the builders are done */
	protected void save(IPersist... persists) throws RepositoryException
	{
		activeProject.saveEditingSolutionNodes(persists, true);
		waitForWorkspaceBuildJobs();
	}

	/** opens the form in the form editor of the workbench, as a double click in the solution explorer does */
	protected VisualFormEditor openFormEditor(Form form) throws Throwable
	{
		IEditorPart[] editor = new IEditorPart[1];
		runOnDisplayThread(() -> editor[0] = EditorUtil.openFormDesignEditor(form));
		assertTrue(editor[0] instanceof VisualFormEditor, "the form should open in the form editor, not in " + editor[0]);
		VisualFormEditor formEditor = (VisualFormEditor)editor[0];
		waitOnDisplayUntil(30_000, () -> assertNotNull(formEditor.getGraphicaleditor(), "the design page should be created"));
		return formEditor;
	}

	/** closes the editor without saving, and lets the workbench finish closing it */
	protected static void closeWithoutSaving(IEditorPart editor) throws Throwable
	{
		if (editor == null) return;
		runOnDisplayThread(() -> {
			IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			page.closeEditor(editor, false);
		});
		pumpEventsUntil(1_000, () -> {
			// let the asyncExecs of the closing editor run
		});
	}

	/**
	 * Waits until the check passes, at most the given time. The check runs on the display thread each time, so it may read widgets; the tests
	 * themselves run on another thread, where the display keeps dispatching events meanwhile.
	 */
	protected static void waitOnDisplayUntil(long forMaxMs, ThrowingRunnable check)
	{
		pumpEventsUntil(forMaxMs, () -> {
			try
			{
				runOnDisplayThread(check);
			}
			catch (AssertionError | RuntimeException e)
			{
				throw e;
			}
			catch (Throwable t)
			{
				throw new RuntimeException(t);
			}
		});
	}

	/** runs on the display thread and rethrows what it threw, so assertion failures reach the test */
	protected static void runOnDisplayThread(ThrowingRunnable runnable) throws Throwable
	{
		Display display = Display.getDefault();
		if (display.getThread() == Thread.currentThread())
		{
			runnable.run();
			return;
		}
		Throwable[] failure = new Throwable[1];
		display.syncExec(() -> {
			try
			{
				runnable.run();
			}
			catch (Throwable t)
			{
				failure[0] = t;
			}
		});
		if (failure[0] != null) throw failure[0];
	}

	@FunctionalInterface
	protected interface ThrowingRunnable
	{
		void run() throws Throwable;
	}
}
