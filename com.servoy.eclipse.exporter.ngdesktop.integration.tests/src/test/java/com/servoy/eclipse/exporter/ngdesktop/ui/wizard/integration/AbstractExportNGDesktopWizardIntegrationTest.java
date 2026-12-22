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
package com.servoy.eclipse.exporter.ngdesktop.ui.wizard.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWizard;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.wizards.IWizardDescriptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;

import com.servoy.eclipse.integration.support.RunOnDisplayThreadExtension;
import com.servoy.eclipse.integration.support.TestUtilitiesClass;

/**
 * Opens the real NG Desktop export wizard (from the export wizard registry) in a non-modal {@link WizardDialog} on an active test solution, and
 * finds the widgets of its page by walking the control tree: a field is the control that follows its label in the page composite.
 */
@ExtendWith(RunOnDisplayThreadExtension.class)
public abstract class AbstractExportNGDesktopWizardIntegrationTest extends TestUtilitiesClass
{
	protected static final String TEST_SOLUTION = "ngd_it";
	protected static final String SERVOY_RESOURCES = "ngd_it_resources";
	protected static final String WIZARD_ID = "com.servoy.eclipse.electronexporter.ExportElectronWizard";
	protected static final String TITLE = "NG Desktop Export";

	private static boolean solutionReady;

	protected IWorkbenchWizard wizard;
	protected WizardDialog dialog;
	protected Composite page;

	protected AbstractExportNGDesktopWizardIntegrationTest()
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
	public void activateTestSolution() throws Exception
	{
		if (solutionReady) return;
		waitForAppServer();
		ensureTestSolutionInWorkspace(null, null);
		ensureActiveProject();
		waitForWorkspaceBuildJobs();
		solutionReady = true;
	}

	@AfterEach
	public void closeWizard()
	{
		if (dialog != null && dialog.getShell() != null && !dialog.getShell().isDisposed()) dialog.close();
		dialog = null;
		wizard = null;
		page = null;
	}

	/** creates the wizard, lets the caller write its dialog settings, then opens it non-modal and non-blocking */
	protected void openWizard(java.util.function.Consumer<IDialogSettings> settings) throws Exception
	{
		IWizardDescriptor descriptor = PlatformUI.getWorkbench().getExportWizardRegistry().findWizard(WIZARD_ID);
		assertNotNull(descriptor, "the NG Desktop export wizard should be registered");
		wizard = descriptor.createWizard();
		wizard.init(PlatformUI.getWorkbench(), StructuredSelection.EMPTY);
		assertNotNull(wizard.getDialogSettings(), "the wizard should have a dialog settings section");
		settings.accept(wizard.getDialogSettings());
		Shell parent = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell();
		dialog = new WizardDialog(parent, wizard);
		dialog.setModal(false);
		dialog.setBlockOnOpen(false);
		dialog.open();
		page = (Composite)wizard.getPages()[0].getControl();
		assertNotNull(page, "the export page should have created its control");
	}

	/** settings with a valid value for every key, except the ones the test overrides afterwards */
	protected static void writeDefaults(IDialogSettings s)
	{
		s.put("win_export", true);
		s.put("osx_export", false);
		s.put("linux_export", false);
		s.put("app_url", "http://localhost:8183/solution/ngd_it/index.html");
		s.put("ngdesktop_version", "none");
		s.put("include_update", true);
		s.put("icon_path", "");
		s.put("image_path", "");
		s.put("copyright", "Copyright IT");
		s.put("ngdesktop_width", "800");
		s.put("ngdesktop_height", "600");
		s.put("application_name", "itapp");
		s.put("update_url", "http://example.com/updates");
		s.put("email_address", "it@example.com");
		s.put("store_data", true);
	}

	/** the control that follows the label with the given text in the page composite */
	protected <T extends Control> T after(String labelText, Class<T> type)
	{
		Control[] children = page.getChildren();
		for (int i = 0; i < children.length - 1; i++)
		{
			if (children[i] instanceof Label l && labelText.equals(l.getText()))
			{
				assertEquals(type, children[i + 1].getClass(), "the control after '" + labelText + "'");
				return type.cast(children[i + 1]);
			}
		}
		return fail("no label '" + labelText + "' on the export page");
	}

	protected <T extends Control> T child(Composite parent, Class<T> type, int index)
	{
		int seen = 0;
		for (Control c : parent.getChildren())
		{
			if (type.isInstance(c) && seen++ == index) return type.cast(c);
		}
		return fail("no " + type.getSimpleName() + " #" + index + " in " + parent);
	}

	protected Button platform(String text)
	{
		Composite group = after("Platform", Composite.class);
		for (Control c : group.getChildren())
		{
			if (c instanceof Button b && text.equals(b.getText())) return b;
		}
		return fail("no platform checkbox '" + text + "'");
	}

	/** sets the selection of a checkbox and sends the Selection event the user click would send */
	protected static void click(Button checkbox, boolean selected)
	{
		checkbox.setSelection(selected);
		checkbox.notifyListeners(SWT.Selection, new Event());
	}

	/** presses the Finish button of the wizard dialog and returns how many modal dialogs titled {@link #TITLE} were shown meanwhile */
	protected int pressFinishCountingErrorDialogs()
	{
		Button finish = findButton(dialog.getShell(), "Finish");
		assertNotNull(finish, "the wizard dialog should have a Finish button");
		AtomicInteger shown = new AtomicInteger();
		Listener counter = e -> {
			// the dialog guard's filter runs first and may already have answered (disposed) the expected dialog
			if (e.widget instanceof Shell s && s != dialog.getShell() && (s.isDisposed() || TITLE.equals(s.getText()))) shown.incrementAndGet();
		};
		Display display = Display.getDefault();
		display.addFilter(SWT.Show, counter);
		try
		{
			finish.notifyListeners(SWT.Selection, new Event());
		}
		finally
		{
			display.removeFilter(SWT.Show, counter);
		}
		return shown.get();
	}

	private static Button findButton(Composite parent, String text)
	{
		for (Control c : parent.getChildren())
		{
			if (c instanceof Button b && b.getText().replace("&", "").contains(text)) return b;
			if (c instanceof Composite comp)
			{
				Button found = findButton(comp, text);
				if (found != null) return found;
			}
		}
		return null;
	}
}
