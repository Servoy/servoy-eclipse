package com.servoy.eclipse.exporter.mobile.launch;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.ui.internal.browser.BrowserManager;
import org.eclipse.ui.internal.browser.IBrowserDescriptor;
import org.eclipse.ui.internal.browser.IBrowserExt;
import org.eclipse.ui.internal.browser.Messages;
import org.eclipse.ui.internal.browser.WebBrowserUIPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The launch configuration tab's widget-free logic: its defaults (with the Servoy model and the application server mocked) and the list of
 * browsers it offers (with the browser manager and the web browser plugin mocked). The tab's default application URL is replaced through
 * its protected getter, so the start handler is not loaded. No control is created.
 */
@SuppressWarnings("restriction")
class MobileLaunchConfigurationTabTest
{
	private static final String DEFAULT_URL = "http://localhost:8183/sol/index.html";

	private final List<IBrowserDescriptor> browsers = new ArrayList<>();
	private MockedStatic<BrowserManager> browserManagers;
	private MockedStatic<WebBrowserUIPlugin> browserPlugin;
	private final BrowserManager browserManager = mock(BrowserManager.class);

	private static class TestTab extends MobileLaunchConfigurationTab
	{
		@Override
		protected String getDefaultApplicationURL()
		{
			return DEFAULT_URL;
		}
	}

	@BeforeEach
	void setUp()
	{
		browserManagers = mockStatic(BrowserManager.class);
		browserManagers.when(BrowserManager::getInstance).thenReturn(browserManager);
		doReturn(browsers).when(browserManager).getWebBrowsers();
		browserPlugin = mockStatic(WebBrowserUIPlugin.class);
	}

	@AfterEach
	void tearDown()
	{
		browserPlugin.close();
		browserManagers.close();
	}

	private IBrowserDescriptor browser(String name, String location)
	{
		IBrowserDescriptor descriptor = mock(IBrowserDescriptor.class);
		doReturn(name).when(descriptor).getName();
		doReturn(location).when(descriptor).getLocation();
		browsers.add(descriptor);
		return descriptor;
	}

	private void extensionFor(String location, String id)
	{
		IBrowserExt ext = mock(IBrowserExt.class);
		doReturn(id).when(ext).getId();
		browserPlugin.when(() -> WebBrowserUIPlugin.findBrowsers(location)).thenReturn(ext);
	}

	@Test
	void nameOfTheTab()
	{
		assertEquals("Mobile Client Configuration", new TestTab().getName());
	}

	@Nested
	class AvailableBrowsers
	{
		@Test
		void systemBrowserIsTheDefaultBrowser()
		{
			browser(Messages.prefSystemBrowser, null);

			assertArrayEquals(new String[] { MobileLaunchConfigurationTab.DEFAULT }, new TestTab().getAvailableBrowsers());
		}

		@Test
		void externalBrowsersGetTheirUserVisibleNamesInOrder()
		{
			browser("Chrome", "/usr/bin/chrome");
			extensionFor("/usr/bin/chrome", "org.eclipse.ui.browser.chrome");
			browser("Firefox", "/usr/bin/firefox");
			extensionFor("/usr/bin/firefox", "org.eclipse.ui.browser.firefox");
			browser(Messages.prefSystemBrowser, null);

			assertArrayEquals(new String[] { MobileLaunchConfigurationTab.CHROME, MobileLaunchConfigurationTab.FIREFOX, MobileLaunchConfigurationTab.DEFAULT },
				new TestTab().getAvailableBrowsers());
		}

		@Test
		void browserWithoutExtensionIsIdentifiedByItsName()
		{
			browser("Opera", "/usr/bin/opera");

			assertArrayEquals(new String[] { MobileLaunchConfigurationTab.OPERA }, new TestTab().getAvailableBrowsers());
		}

		@Test
		void browserWithoutExtensionAndLocationIsSkipped()
		{
			browser("Opera", null);

			assertArrayEquals(new String[0], new TestTab().getAvailableBrowsers());
		}

		@Test
		void unknownBrowserIsSkipped()
		{
			browser("Lynx", "/usr/bin/lynx");
			browser("Edge", "/usr/bin/edge");
			extensionFor("/usr/bin/edge", "org.eclipse.ui.browser.msedge");

			assertArrayEquals(new String[] { MobileLaunchConfigurationTab.EDGE }, new TestTab().getAvailableBrowsers());
		}

		@Test
		void nullDescriptorIsSkipped()
		{
			browsers.add(null);
			browser("Safari", "/usr/bin/safari");
			extensionFor("/usr/bin/safari", "org.eclipse.ui.browser.safari");

			assertArrayEquals(new String[] { MobileLaunchConfigurationTab.SAFARI }, new TestTab().getAvailableBrowsers());
		}

		@Test
		void browserManagerFailureGivesNoBrowsers()
		{
			browserManagers.when(BrowserManager::getInstance).thenThrow(new IllegalStateException("no browser support"));

			assertArrayEquals(new String[0], new TestTab().getAvailableBrowsers());
		}
	}

	@Nested
	class Defaults
	{
		private MockedStatic<ApplicationServerRegistry> registry;

		@BeforeEach
		void activeSolution()
		{
			IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
			ServoyProject project = mock(ServoyProject.class);
			Solution solution = mock(Solution.class);
			doReturn("sol").when(solution).getName();
			doReturn(solution).when(project).getSolution();
			doReturn(project).when(model).getActiveProject();
			ServoyModelManager.setModelForTests(model);
			IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
			doReturn(Integer.valueOf(8183)).when(appServer).getWebServerPort();
			registry = mockStatic(ApplicationServerRegistry.class);
			registry.when(ApplicationServerRegistry::get).thenReturn(appServer);
		}

		@AfterEach
		void reset()
		{
			registry.close();
			ServoyModelManager.setModelForTests(null);
		}

		@Test
		void defaultsAreSetForTheActiveSolution()
		{
			ILaunchConfigurationWorkingCopy configuration = mock(ILaunchConfigurationWorkingCopy.class);

			new TestTab().setDefaults(configuration);

			verify(configuration).setAttribute(IMobileLaunchConstants.SOLUTION_NAME, "sol");
			verify(configuration).setAttribute(IMobileLaunchConstants.SERVICE_SOLUTION, "sol_service");
			verify(configuration).setAttribute(IMobileLaunchConstants.SERVER_URL, "http://localhost:8183");
			verify(configuration).setAttribute(IMobileLaunchConstants.APPLICATION_URL, DEFAULT_URL);
			verify(configuration).setAttribute(IMobileLaunchConstants.TIMEOUT, IMobileLaunchConstants.DEFAULT_TIMEOUT);
			verify(configuration).setAttribute(IMobileLaunchConstants.NODEBUG, "true");
			verify(configuration).setAttribute(IMobileLaunchConstants.BROWSER_ID, "org.eclipse.ui.browser.chrome");
			verify(configuration).setAttribute(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, "30");
			verify(configuration).setAttribute(IMobileLaunchConstants.COMPANY_NAME, "");
			verify(configuration).setAttribute(IMobileLaunchConstants.LICENSE_CODE, "");
		}
	}
}
