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
package com.servoy.eclipse.exporter.mobile.launch.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.Arrays;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.Platform;

import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationType;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.ui.ILaunchConfigurationTab;
import org.eclipse.debug.ui.ILaunchConfigurationTabGroup;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.exporter.mobile.ui.wizard.integration.AbstractMobileSolutionIntegrationTest;

/**
 * The mobile launch configuration tab on a real parent shell and a working copy of the mobile launch configuration type: the widgets show
 * the attributes, editing them changes isValid / the error message, and performApply writes them back. The configuration is never launched
 * and never saved.
 */
@DisplayName("mobile launch configuration tab")
public class MobileLaunchConfigurationTabIntegrationTest extends AbstractMobileSolutionIntegrationTest
{
	private static final String CONFIG_NAME = "mob_it_launch_tab";
	private static final String TYPE_ID = "com.servoy.eclipse.mobile.launch";
	private static final String SOLUTION_NAME = "solution_name";
	private static final String SERVER_URL = "server_url";
	private static final String SERVICE_SOLUTION = "service_solution";
	private static final String NODEBUG = "nodebug";
	private static final String BROWSER_ID = "browserID";
	private static final String MAX_WAR_DEPLOYMENT_TIME = "max_war_deploy_time";
	private static final String TIMEOUT = "timeout";
	private static final String COMPANY_NAME = "company_name";
	private static final String LICENSE_CODE = "license_code";
	private static final String DEFAULT_TIMEOUT = "30";
	private static final String DEFAULT_MAX_WAR_DEPLOYMENT_TIME = "30";

	private Shell shell;
	private ILaunchConfigurationTab tab;
	private ILaunchConfigurationWorkingCopy wc;
	private Composite page;

	@BeforeEach
	public void createTab() throws Exception
	{
		ILaunchManager manager = DebugPlugin.getDefault().getLaunchManager();
		ILaunchConfigurationType type = manager.getLaunchConfigurationType(TYPE_ID);
		assertNotNull(type, "the mobile launch configuration type should be registered");
		wc = type.newInstance(null, CONFIG_NAME);
		shell = new Shell(PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell());
		shell.setLayout(new FillLayout());
		tab = mobileTab();
		assertEquals("Mobile Client Configuration", tab.getName(), "the first tab of the mobile tab group");
		tab.createControl(shell);
		page = (Composite)tab.getControl();
		assertNotNull(page, "the tab should have created its control");
		shell.open();
	}

	@AfterEach
	public void disposeTab() throws Exception
	{
		if (tab != null) tab.dispose();
		if (shell != null && !shell.isDisposed()) shell.dispose();
		for (ILaunchConfiguration c : DebugPlugin.getDefault().getLaunchManager().getLaunchConfigurations())
		{
			if (CONFIG_NAME.equals(c.getName())) c.delete();
		}
	}

	@Test
	@DisplayName("setDefaults + initializeFrom show the default attributes of the active mobile solution")
	public void showsDefaults() throws Exception
	{
		tab.setDefaults(wc);
		assertEquals(TEST_SOLUTION, wc.getAttribute(SOLUTION_NAME, ""));
		assertEquals(TEST_SOLUTION + "_service", wc.getAttribute(SERVICE_SOLUTION, ""));
		tab.initializeFrom(wc);

		assertEquals(TEST_SOLUTION, after("Solution", Label.class).getText());
		assertEquals(TEST_SOLUTION + "_service", after("Service Solution", Text.class).getText());
		assertEquals(wc.getAttribute(SERVER_URL, ""), after("Application Server Url", Text.class).getText());
		assertTrue(after("Start URL", Text.class).getText().endsWith("/" + TEST_SOLUTION + "/index.html"), "the start URL points at the solution");
		assertEquals(DEFAULT_TIMEOUT, after("Sync Timeout (in seconds)", Text.class).getText());
		assertEquals(DEFAULT_MAX_WAR_DEPLOYMENT_TIME, after("WAR deployment timeout", Text.class).getText());
		assertTrue(noDebug().getSelection(), "No Debug is checked by default");
		Combo browser = after("Browser", Combo.class);
		assertTrue(browser.getItemCount() > 0, "the browser combo lists the available browsers");
		int chrome = Arrays.asList(browser.getItems()).indexOf("Google Chrome");
		assertEquals(Math.max(0, chrome), browser.getSelectionIndex(), "Chrome (the default) is selected when available, else the first browser");
		assertTrue(tab.isValid(wc), "the defaults are valid");
		assertNull(tab.getErrorMessage(), "the defaults give no error");
	}

	@Test
	@DisplayName("initializeFrom shows stored attributes and performApply writes the edited widgets back")
	public void initializeAndApply() throws Exception
	{
		tab.setDefaults(wc);
		wc.setAttribute(SERVER_URL, "http://it-host:9000");
		wc.setAttribute(TIMEOUT, "77");
		wc.setAttribute(NODEBUG, "false");
		wc.setAttribute(MAX_WAR_DEPLOYMENT_TIME, "");
		wc.setAttribute(COMPANY_NAME, "IT Company");
		wc.setAttribute(LICENSE_CODE, "lic-1");
		tab.initializeFrom(wc);
		assertEquals("http://it-host:9000", after("Application Server Url", Text.class).getText());
		assertEquals("77", after("Sync Timeout (in seconds)", Text.class).getText());
		assertFalse(noDebug().getSelection(), "No Debug follows the attribute");
		assertEquals(DEFAULT_MAX_WAR_DEPLOYMENT_TIME, after("WAR deployment timeout", Text.class).getText(),
			"an empty deployment time shows the default");
		assertEquals("IT Company", after("Company Name", Text.class).getText());
		assertEquals("lic-1", after("License Code", Text.class).getText());

		after("Service Solution", Text.class).setText("other_service");
		after("Sync Timeout (in seconds)", Text.class).setText("12");
		after("WAR deployment timeout", Text.class).setText("90");
		after("License Code", Text.class).setText("lic-2");
		Combo browser = after("Browser", Combo.class);
		assertTrue(browser.getItemCount() > 0, "at least one browser is listed");
		int picked = browser.getItemCount() - 1;
		browser.select(picked);
		Button check = noDebug();
		check.setSelection(true);
		check.notifyListeners(SWT.Selection, new Event());
		assertEquals(feedbackText(true), feedback().getText(), "checking No Debug shows its explanation");

		tab.performApply(wc);
		assertEquals("other_service", wc.getAttribute(SERVICE_SOLUTION, ""));
		assertEquals("12", wc.getAttribute(TIMEOUT, ""));
		assertEquals("true", wc.getAttribute(NODEBUG, ""));
		assertEquals("90", wc.getAttribute(MAX_WAR_DEPLOYMENT_TIME, ""));
		assertEquals("lic-2", wc.getAttribute(LICENSE_CODE, ""));
		assertEquals("IT Company", wc.getAttribute(COMPANY_NAME, ""));
		assertEquals(TEST_SOLUTION, wc.getAttribute(SOLUTION_NAME, ""));

		assertFalse(wc.getAttribute(BROWSER_ID, "").isEmpty(), "performApply stores a browser id");
		browser.select(0);
		tab.initializeFrom(wc);
		assertEquals(picked, browser.getSelectionIndex(), "the stored browser id selects the picked browser again");
	}

	@Test
	@DisplayName("an invalid timeout makes the tab invalid with an error message, unchecking No Debug changes the explanation")
	public void invalidTimeoutAndNoDebugFeedback() throws Exception
	{
		tab.setDefaults(wc);
		tab.initializeFrom(wc);
		Text timeout = after("Sync Timeout (in seconds)", Text.class);
		timeout.setText("1a");
		assertFalse(tab.isValid(wc), "a timeout that is not a number is invalid");
		assertEquals("No valid timeout specified", tab.getErrorMessage());
		timeout.setText("");
		assertFalse(tab.isValid(wc), "an empty timeout is invalid");
		timeout.setText("5");
		assertTrue(tab.isValid(wc), "a number is valid again");
		assertNull(tab.getErrorMessage(), "a number clears the error");

		Button check = noDebug();
		check.setSelection(false);
		check.notifyListeners(SWT.Selection, new Event());
		assertEquals(feedbackText(false), feedback().getText(), "unchecking No Debug shows the other explanation");
	}

	@Test
	@DisplayName("the WAR deployment time field refuses text that is not a number")
	public void deploymentTimeAcceptsDigitsOnly() throws Exception
	{
		tab.setDefaults(wc);
		tab.initializeFrom(wc);
		Text time = after("WAR deployment timeout", Text.class);
		time.setText("abc");
		assertEquals(DEFAULT_MAX_WAR_DEPLOYMENT_TIME, time.getText(), "the verify listener refuses letters");
		time.setText("120");
		assertEquals("120", time.getText(), "digits are accepted");
	}

	/** the first tab of the tab group the plugin registers for the mobile launch configuration type (extension registry, public API) */
	private static ILaunchConfigurationTab mobileTab() throws Exception
	{
		for (IConfigurationElement e : Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.debug.ui.launchConfigurationTabGroups"))
		{
			if (TYPE_ID.equals(e.getAttribute("type")))
			{
				ILaunchConfigurationTabGroup group = (ILaunchConfigurationTabGroup)e.createExecutableExtension("class");
				group.createTabs(null, ILaunchManager.RUN_MODE);
				return group.getTabs()[0];
			}
		}
		return fail("no tab group registered for " + TYPE_ID);
	}

	private Button noDebug()
	{
		for (Control c : page.getChildren())
		{
			if (c instanceof Button b && (b.getStyle() & SWT.CHECK) != 0) return b;
		}
		return fail("no No Debug checkbox");
	}

	/** the read-only explanation next to the No Debug checkbox: the multi-line text that is not editable */
	private Text feedback()
	{
		for (Control c : page.getChildren())
		{
			if (c instanceof Text t && !t.getEditable()) return t;
		}
		return fail("no No Debug explanation");
	}

	private static String feedbackText(boolean checked)
	{
		return checked
			? "when checked, running this launch configuration will start the service solution without switching to it as an active solution"
			: "when unchecked running this launch configuration will switch to service solution as active solution.";
	}

	private <T extends Control> T after(String labelText, Class<T> type)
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
		return fail("no label '" + labelText + "' on the tab");
	}
}
