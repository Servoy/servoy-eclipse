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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.function.Consumer;

import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.wizard.IWizardPage;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWizard;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.wizards.IWizardDescriptor;
import org.junit.jupiter.api.AfterEach;

/**
 * Opens the real mobile export wizard (from the export wizard registry) in a non-modal, non-blocking {@link WizardDialog} on the active mobile
 * test solution and finds the widgets of its pages by walking the control tree.
 */
public abstract class AbstractExportMobileWizardIntegrationTest extends AbstractMobileSolutionIntegrationTest
{
	protected static final String WIZARD_ID = "com.servoy.eclipse.exporter.mobile.ExportMobileWizard";
	protected static final String OPTIONS = "optionsPage";
	protected static final String MEDIA_ORDER = "mediaOrderPage";
	protected static final String LICENSE = "licensePage";
	protected static final String OUTPUT = "outputPage";
	protected static final String PHONEGAP = "PhoneGap Application";
	protected static final String CAN_FINISH_KEY = "canFinish_" + TEST_SOLUTION;

	protected IWorkbenchWizard wizard;
	protected WizardDialog dialog;

	@AfterEach
	public void closeWizard()
	{
		if (dialog != null && dialog.getShell() != null && !dialog.getShell().isDisposed()) dialog.close();
		dialog = null;
		wizard = null;
	}

	/** creates the wizard, lets the caller write its dialog settings after {@link #writeDefaults}, then opens it non-modal and non-blocking */
	protected void openWizard(String outputFolder, Consumer<IDialogSettings> settings)
	{
		IWizardDescriptor descriptor = PlatformUI.getWorkbench().getExportWizardRegistry().findWizard(WIZARD_ID);
		assertNotNull(descriptor, "the mobile export wizard should be registered");
		try
		{
			wizard = descriptor.createWizard();
		}
		catch (org.eclipse.core.runtime.CoreException e)
		{
			fail(e);
		}
		wizard.init(PlatformUI.getWorkbench(), StructuredSelection.EMPTY);
		IDialogSettings s = wizard.getDialogSettings();
		assertNotNull(s, "the wizard should have a dialog settings section");
		writeDefaults(s, outputFolder);
		settings.accept(s);
		Shell parent = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell();
		dialog = new WizardDialog(parent, wizard);
		dialog.setModal(false);
		dialog.setBlockOnOpen(false);
		dialog.open();
		assertEquals(OPTIONS, dialog.getCurrentPage().getName(), "the wizard starts on the export options page");
	}

	/** valid WAR export settings with an existing output folder; the license and PhoneGap keys are empty */
	protected static void writeDefaults(IDialogSettings s, String outputFolder)
	{
		s.put("serverURL", "http://it-host:8080");
		s.put("serviceSolution_" + TEST_SOLUTION, "mob_it_service");
		s.put("timeout", "45");
		s.put("company", "");
		s.put("license", "");
		s.put("initialOutputPath", outputFolder);
		s.put("isWarExport", true);
		s.put("phonegapEmail", "");
		s.put("inSecureStore", false);
		s.put("hasConfigFile_" + TEST_SOLUTION, true);
		s.put("configFilePath_" + TEST_SOLUTION, "");
		s.put(CAN_FINISH_KEY, false);
	}

	protected IWizardPage page(String name)
	{
		IWizardPage p = wizard.getPage(name);
		assertNotNull(p, "the wizard should have the page " + name);
		assertNotNull(p.getControl(), "the page " + name + " should have created its control");
		return p;
	}

	protected Composite pageControl(String name)
	{
		return (Composite)page(name).getControl();
	}

	/** the control that follows the label with the given text in the page composite */
	protected static <T extends Control> T after(Composite page, String labelText, Class<T> type)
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
		return fail("no label '" + labelText + "' on the page");
	}

	protected static <T extends Control> T child(Composite parent, Class<T> type, int index)
	{
		int seen = 0;
		for (Control c : parent.getChildren())
		{
			if (type.isInstance(c) && seen++ == index) return type.cast(c);
		}
		return fail("no " + type.getSimpleName() + " #" + index + " in " + parent);
	}

	protected static Button button(Composite parent, String text)
	{
		Button b = findButton(parent, text);
		assertNotNull(b, "no button '" + text + "'");
		return b;
	}

	/** a button of the wizard dialog itself: Next, Back, Finish, Cancel */
	protected Button dialogButton(String text)
	{
		return button(dialog.getShell(), text);
	}

	/** sets the selection of a checkbox or radio button and sends the Selection event the user click would send */
	protected static void click(Button b, boolean selected)
	{
		b.setSelection(selected);
		b.notifyListeners(SWT.Selection, new Event());
	}

	protected static void press(Button b)
	{
		b.notifyListeners(SWT.Selection, new Event());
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
