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
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Table;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.integration.support.TestUtilitiesClass;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.editors.ITabbedEditor;
import com.servoy.eclipse.ui.util.EditorUtil;
import com.servoy.j2db.FlattenedSolution;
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
		// the form editor closes itself when its solution is not in the flattened active solution; after switching from the solution of another test
		// class the flattened solution can still be the one of that solution for a moment, so wait until it is the one of the test solution
		pumpEventsUntil(30_000, () -> {
			FlattenedSolution flattened = ServoyModelManager.getServoyModelManager().getServoyModel().getFlattenedSolution();
			assertTrue(flattened != null && flattened.isMainSolutionLoaded() && testSolutionName.equals(flattened.getName()),
				"the flattened solution should be the one of the test solution");
		});
		// a test solution that was just created can be active as another ServoyProject instance than the one the model now gives for its name (the
		// project cache was rebuilt after the activation); the form editor looks its project up by name, so make that instance the active one
		IDeveloperServoyModel model = ServoyModelManager.getServoyModelManager().getServoyModel();
		ServoyProject lookedUp = model.getServoyProject(testSolutionName);
		if (lookedUp != null && lookedUp != model.getActiveProject())
		{
			model.setActiveProject(lookedUp, true);
			waitForWorkspaceBuildJobs();
		}
		activeProject = model.getActiveProject();
		pumpEventsUntil(30_000, () -> assertTrue(isTestSolutionActive(), activeSolutionState()));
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

	/**
	 * Opens the form in the form editor of the workbench, as a double click in the solution explorer does. Right after another solution was activated
	 * the developer can still be finishing that switch for a moment; a form editor that opens then closes itself again (its solution is "not part of
	 * the active solution", see the workspace log). In that case this waits for the workspace jobs and opens it again, at most three times.
	 */
	protected VisualFormEditor openFormEditor(Form form) throws Throwable
	{
		for (int attempt = 1;; attempt++)
		{
			IEditorPart[] editor = new IEditorPart[1];
			runOnDisplayThread(() -> editor[0] = EditorUtil.openFormDesignEditor(form));
			assertTrue(editor[0] instanceof VisualFormEditor, "the form should open in the form editor, not in " + editor[0]);
			VisualFormEditor formEditor = (VisualFormEditor)editor[0];
			boolean[] closed = new boolean[1];
			waitOnDisplayUntil(90_000, () -> {
				closed[0] = formEditor.isClosing() || formEditor.getSite() == null ||
					formEditor.getSite().getPage().findEditor(formEditor.getEditorInput()) != formEditor;
				if (!closed[0]) assertNotNull(formEditor.getGraphicaleditor(), "the design page should be created");
			});
			if (!closed[0]) return formEditor;
			if (attempt == 5) throw new AssertionError("the form editor closed itself five times after opening; " + activeSolutionState());
			// the workbench page can still hold the editor that is closing; opening the form again would give that same editor back, so make sure it is
			// gone first
			closeWithoutSaving(formEditor);
			waitOnDisplayUntil(10_000, () -> assertTrue(formEditor.getSite() == null ||
				PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage().findEditor(formEditor.getEditorInput()) == null, "the closed editor should be gone"));
			waitForWorkspaceBuildJobs();
			// the tests run off the display thread, so the display goes on with the switch of the active solution meanwhile
			pumpEventsUntil(30_000, () -> assertTrue(isTestSolutionActive(), activeSolutionState()));
			Thread.sleep(2_000);
		}
	}

	/**
	 * What the form editor checks before it stays open: the project it looks up by the name of its solution is active (the active solution or one of
	 * its modules). The editor looks the project up again, so this does the same instead of using the project that was activated.
	 */
	private boolean isTestSolutionActive()
	{
		ServoyProject project = ServoyModelManager.getServoyModelManager().getServoyModel().getServoyProject(testSolutionName);
		return project != null && ServoyModelManager.getServoyModelManager().getServoyModel().isProjectActive(project);
	}

	/** the state of the active solution, for the message of a failure */
	private String activeSolutionState()
	{
		FlattenedSolution flattened = ServoyModelManager.getServoyModelManager().getServoyModel().getFlattenedSolution();
		ServoyProject project = ServoyModelManager.getServoyModelManager().getServoyModel().getServoyProject(testSolutionName);
		return "test solution active: " + isTestSolutionActive() + ", looked up project is the activated one: " + (project == activeProject) +
			", looked up project is the active one: " + (project == ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject()) +
			", active project: " +
			ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject() + ", flattened solution: " +
			(flattened == null ? null : flattened.getName() + " (loaded " + flattened.isMainSolutionLoaded() + ")");
	}

	/** closes the editor without saving, and lets the workbench finish closing it */
	protected static void closeWithoutSaving(IEditorPart editor) throws Throwable
	{
		if (editor == null) return;
		runOnDisplayThread(() -> {
			IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			page.closeEditor(editor, false);
		});
		// let the asyncExecs of the closing editor run; the display runs them while this thread waits
		Thread.sleep(500);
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

	/**
	 * Shows the page with the given tab text, as a click on its tab does (the folder tells the editor, so the editor changes its page), and gives its
	 * control. Call on the display thread.
	 */
	protected static Control showPage(VisualFormEditor formEditor, String tabText)
	{
		formEditor.changeActiveTab(ITabbedEditor.VFE_TABSEQ_PAGE);
		CTabFolder folder = (CTabFolder)((Control)formEditor.getSelectedPage()).getParent();
		for (CTabItem item : folder.getItems())
		{
			if (tabText.equals(item.getText()))
			{
				folder.setSelection(item);
				Event event = new Event();
				event.item = item;
				folder.notifyListeners(SWT.Selection, event);
				return item.getControl();
			}
		}
		throw new AssertionError("no page " + tabText + " in the form editor");
	}

	/** all widgets of the given type in the control and its children, in the order of the widget tree */
	protected static <T extends Control> List<T> widgets(Control control, Class<T> type)
	{
		List<T> found = new ArrayList<>();
		if (type.isInstance(control)) found.add(type.cast(control));
		if (control instanceof Composite composite)
		{
			for (Control child : composite.getChildren())
			{
				found.addAll(widgets(child, type));
			}
		}
		return found;
	}

	/** the button with the given text in the control */
	protected static Button button(Control control, String text)
	{
		return widgets(control, Button.class).stream().filter(b -> text.equals(b.getText())).findFirst()
			.orElseThrow(() -> new AssertionError("no button " + text));
	}

	/** a click on the button: a check box changes its state first, then the button tells its listeners */
	protected static void click(Button button)
	{
		if ((button.getStyle() & (SWT.CHECK | SWT.RADIO)) != 0) button.setSelection(!button.getSelection());
		button.notifyListeners(SWT.Selection, new Event());
	}

	/** selects the rows of the table as a user does, so that the viewer of the table tells its listeners */
	protected static void select(Table table, int... indices)
	{
		table.setSelection(indices);
		table.notifyListeners(SWT.Selection, new Event());
	}

	/** selects the items of the list as a user does, so that the viewer of the list tells its listeners */
	protected static void select(org.eclipse.swt.widgets.List list, int... indices)
	{
		list.setSelection(indices);
		list.notifyListeners(SWT.Selection, new Event());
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
