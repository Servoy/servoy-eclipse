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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.jobs.Job;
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
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbenchWizard;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.wizards.IWizardDescriptor;
import org.junit.jupiter.api.AfterEach;

import com.servoy.eclipse.ui.wizards.IRestoreDefaultWizard;

/**
 * Opens the real WAR export wizard (from the export wizard registry) in a non-modal, non-blocking {@link WizardDialog} on the active test
 * solution and finds the widgets of its pages by walking the control tree. Finish is never pressed: it would run the WAR export.
 */
public abstract class AbstractExportWarWizardIntegrationTest extends AbstractWarSolutionIntegrationTest
{
	protected static final String WIZARD_ID = "com.servoy.eclipse.warexporter.ExportWarWizard";
	protected static final String FILE = "warfileselection";
	protected static final String DB_IMPORT = "Database Import Properties";
	protected static final String NON_ACTIVE = "noneactivesolutions";
	protected static final String DEPLOY = "userhomepage";
	protected static final String PLUGINS = "pluginpage";
	protected static final String DRIVERS = "driverpage";
	protected static final String COMPONENTS = "componentspage";
	protected static final String SERVICES = "servicespage";
	protected static final String ADMIN = "defaultAdminPage";
	protected static final String PROPERTIES = "servoypropertyselection";
	protected static final String LICENSE = "licensepage";
	protected static final String SERVERS = "serverspage";
	protected static final String SEARCH_JOB = "Searching used components and services data";

	protected IWorkbenchWizard wizard;
	protected WizardDialog dialog;

	@AfterEach
	public void closeWizard()
	{
		if (dialog != null && dialog.getShell() != null && !dialog.getShell().isDisposed()) dialog.close();
		dialog = null;
		wizard = null;
	}

	/** creates the wizard, writes its dialog settings (defaults, then the caller's) before init reads them, then opens it non-modal */
	protected void openWizard(Path tmp, Consumer<IDialogSettings> settings)
	{
		IWizardDescriptor descriptor = PlatformUI.getWorkbench().getExportWizardRegistry().findWizard(WIZARD_ID);
		assertNotNull(descriptor, "the WAR export wizard should be registered");
		try
		{
			wizard = descriptor.createWizard();
		}
		catch (CoreException e)
		{
			fail(e);
		}
		IDialogSettings s = wizard.getDialogSettings();
		assertNotNull(s, "the wizard should have a dialog settings section");
		writeDefaults(s, tmp);
		settings.accept(s);
		wizard.init(PlatformUI.getWorkbench(), StructuredSelection.EMPTY);
		Shell parent = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell();
		dialog = new WizardDialog(parent, wizard);
		dialog.setModal(false);
		dialog.setBlockOnOpen(false);
		dialog.open();
		assertEquals(FILE, dialog.getCurrentPage().getName(), "the wizard starts on the WAR file page");
	}

	/** a WAR file that does not exist yet, the active solution exported and every other setting cleared */
	protected static void writeDefaults(IDialogSettings s, Path tmp)
	{
		s.put("export.warfilename", tmp.resolve("war_it.war").toString());
		s.put("export.exportActiveSolution", "true");
		s.put("export.exportNoneActiveSolutions", "false");
		s.put("export.ng2", "false");
		for (String key : new String[] { "export.servoyPropertiesFileName", "export.log4jConfigurationFile", "export.webxmlfilename",
			"export.userHome", "export.allowDataModelChanges", "export.defaultAdminUser", "export.defaultAdminPassword", "export.servers",
			"export.noneactivesolutions", "export.drivers", "export.plugins", "export.totalLicenses", "export.tomcat.contextFileName",
			"export.overwriteDBServerProperties", "export.overwriteAllProperties" })
		{
			s.put(key, (String)null);
		}
		s.put("export.components", (String[])null);
		s.put("export.services", (String[])null);
		for (String key : new String[] { "export.exportSampleData", "export.exportI18NData", "export.exportMetaData", "export.checkMetadataTables",
			"export.usingDbiFileInfoOnly", "export.exportAllTablesFromReferencedServers", "export.upgradeRepository", "export.precompress.brotli",
			"export.precompress.gzip", "export.precompress.tomcat", "export.skipDatabaseViewsUpdate", "export.updateSequences",
			"export.overwriteGroups", "export.addUsersToAdminGroup", "export.insertNewI18NKeysOnly" })
		{
			s.put(key, "false");
		}
		s.put("export.importUserPolicy", "0");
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

	protected void show(String name)
	{
		dialog.showPage(page(name));
		assertEquals(name, dialog.getCurrentPage().getName());
	}

	protected void restoreDefaults()
	{
		((IRestoreDefaultWizard)wizard).restoreDefaults();
	}

	/** waits until the components/services search job that the export model schedules has finished */
	protected static void waitForSearchJob()
	{
		pumpEventsUntil(120000, () -> {
			for (Job job : Job.getJobManager().find(null))
			{
				assertTrue(!SEARCH_JOB.equals(job.getName()), "the components and services search job is still running");
			}
		});
	}

	/** the control that follows the label with the given text in the composite */
	protected static <T extends Control> T after(Composite parent, String labelText, Class<T> type)
	{
		Control[] children = parent.getChildren();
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

	/** the index-th control of the type in the composite tree, depth first */
	protected static <T extends Control> T find(Composite parent, Class<T> type, int index)
	{
		List<T> all = new ArrayList<>();
		collect(parent, type, all);
		assertTrue(all.size() > index, "no " + type.getSimpleName() + " #" + index + " in " + parent);
		return all.get(index);
	}

	private static <T extends Control> void collect(Composite parent, Class<T> type, List<T> result)
	{
		for (Control c : parent.getChildren())
		{
			if (type.isInstance(c)) result.add(type.cast(c));
			if (c instanceof Composite comp) collect(comp, type, result);
		}
	}

	protected static Button button(Composite parent, String text)
	{
		List<Button> all = new ArrayList<>();
		collect(parent, Button.class, all);
		for (Button b : all)
		{
			if (b.getText().replace("&", "").contains(text)) return b;
		}
		return fail("no button '" + text + "'");
	}

	/** a button of the wizard dialog itself: Next, Back, Cancel */
	protected Button dialogButton(String text)
	{
		return button(dialog.getShell(), text);
	}

	protected static void click(Button b, boolean selected)
	{
		b.setSelection(selected);
		b.notifyListeners(SWT.Selection, new Event());
	}

	protected static void press(Button b)
	{
		b.notifyListeners(SWT.Selection, new Event());
	}

	/** types the text the way the pages listen for it: they react on key up */
	protected static void type(Text text, String value)
	{
		text.setText(value);
		text.notifyListeners(SWT.KeyUp, new Event());
	}

	protected static Path write(Path file, String content) throws IOException
	{
		return Files.writeString(file, content);
	}
}
