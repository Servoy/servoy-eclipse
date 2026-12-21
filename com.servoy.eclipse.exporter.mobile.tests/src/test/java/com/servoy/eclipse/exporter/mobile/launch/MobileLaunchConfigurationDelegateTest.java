package com.servoy.eclipse.exporter.mobile.launch;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.browser.IWebBrowser;
import org.eclipse.ui.browser.IWorkbenchBrowserSupport;
import org.eclipse.ui.internal.browser.BrowserManager;
import org.eclipse.ui.internal.browser.ExternalBrowserInstance;
import org.eclipse.ui.internal.browser.IBrowserDescriptor;
import org.eclipse.ui.internal.browser.IBrowserExt;
import org.eclipse.ui.internal.browser.Messages;
import org.eclipse.ui.internal.browser.WebBrowserUIPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.eclipse.ui.util.EditorUtil;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

class MobileLaunchConfigurationDelegateTest
{
	@TempDir
	File tmp;

	private final Map<String, String> attributes = new HashMap<>();
	private ILaunchConfiguration configuration;
	private IApplicationServerSingleton appServer;
	private MobileExporter exporter;
	private final AtomicReference<File> outputFolder = new AtomicReference<>();
	private final AtomicReference<String> openedUrl = new AtomicReference<>();
	private final AtomicReference<IWebBrowser> openedBrowser = new AtomicReference<>();
	private IWebBrowser browser;
	private boolean httpOk = true;
	private boolean createTrackingDirBeforeWait = true;
	private File webapps;

	@BeforeEach
	void setUp() throws Exception
	{
		configuration = mock(ILaunchConfiguration.class);
		when(configuration.getAttribute(anyString(), nullable(String.class)))
			.thenAnswer(inv -> attributes.getOrDefault(inv.getArgument(0), inv.getArgument(1)));
		appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getServoyApplicationServerDirectory()).thenReturn(new File(tmp, "appserver").getPath());
		webapps = new File(new File(tmp, "appserver"), "server/webapps");
		webapps.mkdirs();
		browser = mock(IWebBrowser.class);
		exporter = mock(MobileExporter.class);
		org.mockito.Mockito.doAnswer(inv -> {
			outputFolder.set(inv.getArgument(0));
			return null;
		}).when(exporter).setOutputFolder(any(File.class));
		when(exporter.doExport(anyBoolean(), nullable(IProgressMonitor.class))).thenAnswer(inv -> {
			File war = new File(outputFolder.get(), "sol.war");
			Files.writeString(war.toPath(), "WAR");
			return war;
		});
		attributes.put(IMobileLaunchConstants.SOLUTION_NAME, "sol");
		attributes.put(IMobileLaunchConstants.APPLICATION_URL, "http://localhost:8080/sol/index.html");
		attributes.put(IMobileLaunchConstants.BROWSER_ID, "firefox");
	}

	private class TestDelegate extends MobileLaunchConfigurationDelegate
	{
		@Override
		protected MobileExporter createExporter()
		{
			return exporter;
		}

		@Override
		protected IApplicationServerSingleton getApplicationServer()
		{
			return appServer;
		}

		@Override
		protected boolean httpCheckOK(IProgressMonitor monitor, long startTimestamp, int maxWaitTime, String url)
		{
			return httpOk;
		}

		@Override
		protected IWebBrowser findWebBrowser(String browserID)
		{
			assertEquals("firefox", browserID);
			return browser;
		}

		@Override
		protected void openBrowser(IWebBrowser webBrowser, ILaunch launch, ILaunchConfiguration config, IProgressMonitor monitor) throws CoreException
		{
			openedBrowser.set(webBrowser);
			openedUrl.set(getApplicationURL(config));
		}

		@Override
		protected void beforeWaitForDeployment(IProgressMonitor monitor, ILaunchConfiguration config) throws CoreException
		{
			if (createTrackingDirBeforeWait) trackingDir().mkdirs();
			super.beforeWaitForDeployment(monitor, config);
		}
	}

	private File trackingDir()
	{
		return new File(webapps.getParentFile(), "work/Catalina/localhost/sol");
	}

	private IProgressMonitor monitor()
	{
		return mock(IProgressMonitor.class);
	}

	@Test
	void warExportDirIsWebappsOfApplicationServer() throws CoreException
	{
		assertEquals(webapps, new TestDelegate().getWarExportDir(configuration));
	}

	@Test
	void applicationUrlGetsNodebugParameterByDefault() throws CoreException
	{
		assertEquals("http://localhost:8080/sol/index.html?nodebug=true", new TestDelegate().getApplicationURL(configuration));
	}

	@Test
	void applicationUrlWithQueryGetsNodebugAsExtraParameter() throws CoreException
	{
		attributes.put(IMobileLaunchConstants.APPLICATION_URL, "http://h/sol/index.html?a=b");
		assertEquals("http://h/sol/index.html?a=b&nodebug=true", new TestDelegate().getApplicationURL(configuration));
	}

	@Test
	void applicationUrlIsUnchangedWhenAlreadyNodebugOrDebugging() throws CoreException
	{
		attributes.put(IMobileLaunchConstants.APPLICATION_URL, "http://h/x?nodebug=true");
		assertEquals("http://h/x?nodebug=true", new TestDelegate().getApplicationURL(configuration));
		attributes.put(IMobileLaunchConstants.APPLICATION_URL, "http://h/x");
		attributes.put(IMobileLaunchConstants.NODEBUG, "false");
		assertEquals("http://h/x", new TestDelegate().getApplicationURL(configuration));
	}

	@Test
	void prepareExporterCopiesConfigurationToExporter() throws CoreException
	{
		attributes.put(IMobileLaunchConstants.SERVER_URL, "http://srv");
		attributes.put(IMobileLaunchConstants.SERVICE_SOLUTION, "sol_service");
		attributes.put(IMobileLaunchConstants.TIMEOUT, "77");
		attributes.put(IMobileLaunchConstants.COMPANY_NAME, "comp");
		attributes.put(IMobileLaunchConstants.LICENSE_CODE, "lic");
		when(appServer.checkMobileLicense("comp", "lic")).thenReturn(true);
		File folder = new File(tmp, "out");

		new TestDelegate().prepareExporter(exporter, folder, configuration, mock(ILaunch.class), monitor());

		verify(exporter).setSolutionName("sol");
		verify(exporter).setOutputFolder(folder);
		verify(exporter).setServerURL("http://srv");
		verify(exporter).setServiceSolutionName("sol_service");
		verify(exporter).setTimeout(77);
		verify(exporter).setSkipConnect(true);
	}

	@Test
	void prepareExporterUsesDefaultsAndInvalidLicense() throws CoreException
	{
		new TestDelegate().prepareExporter(exporter, tmp, configuration, mock(ILaunch.class), null);

		verify(exporter).setServerURL("");
		verify(exporter).setServiceSolutionName(null);
		verify(exporter).setTimeout(Integer.parseInt(IMobileLaunchConstants.DEFAULT_TIMEOUT));
		verify(exporter).setSkipConnect(false);
	}

	@Test
	void launchExportsWarIntoWebappsAndOpensBrowser() throws Exception
	{
		IProgressMonitor monitor = monitor();

		new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor);

		File war = new File(webapps, "sol.war");
		assertAll(() -> assertTrue(war.exists(), "war moved to webapps"), () -> assertEquals("WAR", Files.readString(war.toPath())),
			() -> assertEquals(browser, openedBrowser.get()), () -> assertEquals("http://localhost:8080/sol/index.html?nodebug=true", openedUrl.get()),
			() -> assertFalse(outputFolder.get().exists(), "temporary export folder removed"));
		verify(exporter).doExport(false, monitor);
		verify(exporter).setSolutionName("sol");
	}

	@Test
	void launchSwitchesToServiceSolutionWhenDebugging() throws Exception
	{
		attributes.put(IMobileLaunchConstants.NODEBUG, "false");
		com.servoy.eclipse.core.IDeveloperServoyModel model = mock(com.servoy.eclipse.core.IDeveloperServoyModel.class);
		com.servoy.eclipse.model.nature.ServoyProject service = mock(com.servoy.eclipse.model.nature.ServoyProject.class);
		when(model.getServoyProject("sol_service")).thenReturn(service);
		com.servoy.eclipse.core.ServoyModelManager.setModelForTests(model);
		try
		{
			new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor());
		}
		finally
		{
			com.servoy.eclipse.core.ServoyModelManager.setModelForTests(null);
		}

		verify(model).setActiveProject(service, true);
		assertEquals("http://localhost:8080/sol/index.html", openedUrl.get());
	}

	@Test
	void launchDoesNotSwitchSolutionWhenServiceProjectIsMissing() throws Exception
	{
		attributes.put(IMobileLaunchConstants.NODEBUG, "false");
		com.servoy.eclipse.core.IDeveloperServoyModel model = mock(com.servoy.eclipse.core.IDeveloperServoyModel.class);
		com.servoy.eclipse.core.ServoyModelManager.setModelForTests(model);
		try
		{
			new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor());
		}
		finally
		{
			com.servoy.eclipse.core.ServoyModelManager.setModelForTests(null);
		}

		verify(model, never()).setActiveProject(any(), anyBoolean());
	}

	@Test
	void launchReplacesPreviouslyDeployedWar() throws Exception
	{
		File oldWar = new File(webapps, "sol.war");
		Files.writeString(oldWar.toPath(), "OLD");
		createTrackingDirBeforeWait = false;
		Thread creator = new Thread(() -> {
			try
			{
				Thread.sleep(300);
			}
			catch (InterruptedException e)
			{
				Thread.currentThread().interrupt();
			}
			trackingDir().mkdirs();
		});
		creator.start();

		new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor());
		creator.join();

		assertEquals("WAR", Files.readString(oldWar.toPath()));
	}

	@Test
	void launchReplacesLeftoverDeploymentDirectory() throws Exception
	{
		File oldDir = new File(webapps, "sol");
		oldDir.mkdirs();
		Files.writeString(new File(oldDir, "index.html").toPath(), "OLD");
		createTrackingDirBeforeWait = false;
		Thread creator = new Thread(() -> {
			try
			{
				Thread.sleep(300);
			}
			catch (InterruptedException e)
			{
				Thread.currentThread().interrupt();
			}
			trackingDir().mkdirs();
		});
		creator.start();

		new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor());
		creator.join();

		assertAll(() -> assertFalse(oldDir.exists(), "old directory undeployed"), () -> assertTrue(new File(webapps, "sol.war").exists()));
	}

	@Test
	void launchFailsWhenWarIsNotDeployedInTime() throws Exception
	{
		createTrackingDirBeforeWait = false;
		attributes.put(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, "1");

		CoreException e = assertThrows(CoreException.class, () -> new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor()));

		assertTrue(e.getMessage().startsWith("War deployment timeout after: 1 seconds"), e.getMessage());
		assertNull(openedBrowser.get());
	}

	@Test
	void launchFailsWhenHttpCheckFails() throws Exception
	{
		httpOk = false;

		CoreException e = assertThrows(CoreException.class, () -> new TestDelegate().launch(configuration, "run", mock(ILaunch.class), null));

		assertTrue(e.getMessage().startsWith("War deployment http check failed after: 30 seconds"), e.getMessage());
	}

	@Test
	void invalidMaxDeploymentTimeFallsBackToDefault() throws Exception
	{
		attributes.put(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, "abc");

		new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor());

		assertTrue(new File(webapps, "sol.war").exists());
	}

	private static class RealHttpDelegate extends MobileLaunchConfigurationDelegate
	{
	}

	private com.sun.net.httpserver.HttpServer serverReplying(int status, java.util.concurrent.atomic.AtomicInteger hits) throws IOException
	{
		com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			hits.incrementAndGet();
			exchange.sendResponseHeaders(status, -1);
			exchange.close();
		});
		server.start();
		return server;
	}

	@Test
	void httpCheckSucceedsWhenServerAnswers200() throws Exception
	{
		java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
		com.sun.net.httpserver.HttpServer server = serverReplying(200, hits);
		try
		{
			IProgressMonitor monitor = monitor();
			assertTrue(
				new RealHttpDelegate().httpCheckOK(monitor, System.currentTimeMillis(), 5000, "http://127.0.0.1:" + server.getAddress().getPort() + "/x"));
			verify(monitor).subTask("deploying mobile solution; verifying deployment");
			assertEquals(1, hits.get());
		}
		finally
		{
			server.stop(0);
		}
	}

	@Test
	void httpCheckKeepsRetryingUntilTimeoutOnNon200() throws Exception
	{
		java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
		com.sun.net.httpserver.HttpServer server = serverReplying(404, hits);
		try
		{
			assertFalse(new RealHttpDelegate().httpCheckOK(null, System.currentTimeMillis(), 400, "http://127.0.0.1:" + server.getAddress().getPort() + "/x"));
			assertTrue(hits.get() > 1, "retried: " + hits.get());
		}
		finally
		{
			server.stop(0);
		}
	}

	@Test
	void httpCheckFailsWhenNothingListens() throws Exception
	{
		int port;
		try (java.net.ServerSocket s = new java.net.ServerSocket(0))
		{
			port = s.getLocalPort();
		}
		assertFalse(new RealHttpDelegate().httpCheckOK(null, System.currentTimeMillis(), 200, "http://127.0.0.1:" + port + "/x"));
	}

	@Test
	void httpCheckStopsWhenMonitorIsCanceled() throws Exception
	{
		IProgressMonitor monitor = monitor();
		when(monitor.isCanceled()).thenReturn(true);
		assertFalse(new RealHttpDelegate().httpCheckOK(monitor, System.currentTimeMillis(), 5000, "http://127.0.0.1:1/x"));
	}

	@Test
	void httpCheckStopsWhenMonitorIsCanceledWhileRetrying() throws Exception
	{
		java.util.concurrent.atomic.AtomicInteger hits = new java.util.concurrent.atomic.AtomicInteger();
		com.sun.net.httpserver.HttpServer server = serverReplying(404, hits);
		try
		{
			IProgressMonitor monitor = monitor();
			when(monitor.isCanceled()).thenReturn(false, true);
			assertFalse(
				new RealHttpDelegate().httpCheckOK(monitor, System.currentTimeMillis(), 5000, "http://127.0.0.1:" + server.getAddress().getPort() + "/x"));
			assertEquals(1, hits.get());
		}
		finally
		{
			server.stop(0);
		}
	}

	@Test
	void canceledMonitorStopsBeforeExport() throws Exception
	{
		IProgressMonitor monitor = monitor();
		when(monitor.isCanceled()).thenReturn(true);

		new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor);

		verify(exporter, never()).doExport(anyBoolean(), any());
		assertNull(openedBrowser.get());
	}

	@Test
	void ioFailureIsReportedAsCoreException() throws Exception
	{
		doThrow(new IOException("disk full")).when(exporter).doExport(anyBoolean(), nullable(IProgressMonitor.class));

		CoreException e = assertThrows(CoreException.class, () -> new TestDelegate().launch(configuration, "run", mock(ILaunch.class), monitor()));

		assertEquals("Unexpected error: disk full", e.getMessage());
	}

	private IBrowserDescriptor descriptor(String name, String location, String parameters)
	{
		IBrowserDescriptor d = mock(IBrowserDescriptor.class);
		when(d.getName()).thenReturn(name);
		when(d.getLocation()).thenReturn(location);
		when(d.getParameters()).thenReturn(parameters);
		return d;
	}

	private BrowserManager browserManagerWith(IBrowserDescriptor... descriptors)
	{
		BrowserManager manager = mock(BrowserManager.class);
		when(manager.getWebBrowsers()).thenReturn(Arrays.asList(descriptors));
		return manager;
	}

	private IBrowserExt ext(String id)
	{
		IBrowserExt ext = mock(IBrowserExt.class);
		when(ext.getId()).thenReturn(id);
		return ext;
	}

	@Test
	void getBrowserCreatesBrowserOfMatchingExtension()
	{
		IBrowserDescriptor system = descriptor(Messages.prefSystemBrowser, null, null);
		IBrowserDescriptor ff = descriptor("Firefox", "/usr/bin/firefox", "-new-tab");
		IBrowserExt ext = ext("org.eclipse.ui.browser.firefox");
		when(ext.createBrowser("org.eclipse.ui.browser.firefox", "/usr/bin/firefox", "-new-tab")).thenReturn(browser);
		BrowserManager manager = browserManagerWith(system, ff);
		try (MockedStatic<BrowserManager> bm = mockStatic(BrowserManager.class);
			MockedStatic<WebBrowserUIPlugin> plugin = mockStatic(WebBrowserUIPlugin.class))
		{
			bm.when(BrowserManager::getInstance).thenReturn(manager);
			plugin.when(() -> WebBrowserUIPlugin.findBrowsers("/usr/bin/firefox")).thenReturn(ext);

			assertSame(browser, MobileLaunchConfigurationDelegate.getBrowser("org.eclipse.ui.browser.firefox"));
			plugin.verify(() -> WebBrowserUIPlugin.findBrowsers(null), never());
		}
	}

	@Test
	void getBrowserFallsBackToExternalBrowserInstanceWhenExtensionCreatesNone()
	{
		IBrowserDescriptor ff = descriptor("Firefox", "/usr/bin/firefox", null);
		IBrowserExt ext = ext("org.eclipse.ui.browser.firefox");
		BrowserManager manager = browserManagerWith(ff);
		try (MockedStatic<BrowserManager> bm = mockStatic(BrowserManager.class);
			MockedStatic<WebBrowserUIPlugin> plugin = mockStatic(WebBrowserUIPlugin.class))
		{
			bm.when(BrowserManager::getInstance).thenReturn(manager);
			plugin.when(() -> WebBrowserUIPlugin.findBrowsers("/usr/bin/firefox")).thenReturn(ext);

			IWebBrowser result = MobileLaunchConfigurationDelegate.getBrowser("org.eclipse.ui.browser.firefox");

			assertInstanceOf(ExternalBrowserInstance.class, result);
			assertEquals("org.eclipse.ui.browser.firefox", result.getId());
		}
	}

	@Test
	void getBrowserMatchesDescriptorByNameWhenNoExtensionIsFound()
	{
		IBrowserDescriptor other = descriptor("Opera", "/usr/bin/opera", null);
		IBrowserDescriptor chrome = descriptor("Google Chrome", "/usr/bin/chrome", null);
		BrowserManager manager = browserManagerWith(other, chrome);
		IBrowserExt operaExt = ext("org.eclipse.ui.browser.opera");
		try (MockedStatic<BrowserManager> bm = mockStatic(BrowserManager.class);
			MockedStatic<WebBrowserUIPlugin> plugin = mockStatic(WebBrowserUIPlugin.class))
		{
			bm.when(BrowserManager::getInstance).thenReturn(manager);
			plugin.when(() -> WebBrowserUIPlugin.findBrowsers("/usr/bin/opera")).thenReturn(operaExt);

			IWebBrowser result = MobileLaunchConfigurationDelegate.getBrowser("org.eclipse.ui.browser.google_chrome");

			assertInstanceOf(ExternalBrowserInstance.class, result);
			assertEquals("org.eclipse.ui.browser.google_chrome", result.getId());
		}
	}

	@Test
	void getBrowserReturnsNullWhenNoDescriptorMatches()
	{
		BrowserManager manager = browserManagerWith(descriptor("Opera", null, null));
		try (MockedStatic<BrowserManager> bm = mockStatic(BrowserManager.class);
			MockedStatic<WebBrowserUIPlugin> plugin = mockStatic(WebBrowserUIPlugin.class))
		{
			bm.when(BrowserManager::getInstance).thenReturn(manager);

			assertNull(MobileLaunchConfigurationDelegate.getBrowser("org.eclipse.ui.browser.firefox"));
		}
	}

	@Test
	void getBrowserReturnsNullWhenBrowserManagerFails()
	{
		try (MockedStatic<BrowserManager> bm = mockStatic(BrowserManager.class))
		{
			bm.when(BrowserManager::getInstance).thenThrow(new IllegalStateException("no browsers"));

			assertNull(MobileLaunchConfigurationDelegate.getBrowser("org.eclipse.ui.browser.firefox"));
		}
	}

	@Test
	void findWebBrowserFallsBackToWorkbenchExternalBrowser() throws Exception
	{
		IWorkbench workbench = mock(IWorkbench.class);
		IWorkbenchBrowserSupport support = mock(IWorkbenchBrowserSupport.class);
		when(workbench.getBrowserSupport()).thenReturn(support);
		when(support.getExternalBrowser()).thenReturn(browser);
		BrowserManager manager = browserManagerWith();
		try (MockedStatic<BrowserManager> bm = mockStatic(BrowserManager.class);
			MockedStatic<PlatformUI> platform = mockStatic(PlatformUI.class))
		{
			bm.when(BrowserManager::getInstance).thenReturn(manager);
			platform.when(PlatformUI::getWorkbench).thenReturn(workbench);

			assertSame(browser, new RealHttpDelegate().findWebBrowser("org.eclipse.ui.browser.firefox"));
		}
	}

	@Test
	void findWebBrowserReturnsConfiguredBrowserWithoutAskingWorkbench() throws Exception
	{
		IBrowserDescriptor ff = descriptor("Firefox", "/usr/bin/firefox", null);
		IBrowserExt ext = ext("org.eclipse.ui.browser.firefox");
		when(ext.createBrowser("org.eclipse.ui.browser.firefox", "/usr/bin/firefox", null)).thenReturn(browser);
		BrowserManager manager = browserManagerWith(ff);
		try (MockedStatic<BrowserManager> bm = mockStatic(BrowserManager.class);
			MockedStatic<WebBrowserUIPlugin> plugin = mockStatic(WebBrowserUIPlugin.class);
			MockedStatic<PlatformUI> platform = mockStatic(PlatformUI.class))
		{
			bm.when(BrowserManager::getInstance).thenReturn(manager);
			plugin.when(() -> WebBrowserUIPlugin.findBrowsers("/usr/bin/firefox")).thenReturn(ext);

			assertSame(browser, new RealHttpDelegate().findWebBrowser("org.eclipse.ui.browser.firefox"));
			platform.verify(PlatformUI::getWorkbench, never());
		}
	}

	@Test
	void openBrowserOpensApplicationUrlInGivenBrowser() throws Exception
	{
		IProgressMonitor monitor = monitor();
		try (MockedStatic<EditorUtil> editorUtil = mockStatic(EditorUtil.class))
		{
			new RealHttpDelegate().openBrowser(browser, mock(ILaunch.class), configuration, monitor);

			editorUtil.verify(() -> EditorUtil.openURL(browser, "http://localhost:8080/sol/index.html?nodebug=true"));
		}
		verify(monitor).subTask("opening mobile client in browser");
	}

	@Test
	void openBrowserFailureShowsErrorDialogAsynchronously() throws Exception
	{
		Display display = mock(Display.class);
		try (MockedStatic<EditorUtil> editorUtil = mockStatic(EditorUtil.class);
			MockedStatic<Display> displays = mockStatic(Display.class))
		{
			editorUtil.when(() -> EditorUtil.openURL(any(), anyString())).thenThrow(new IllegalStateException("no browser"));
			displays.when(Display::getDefault).thenReturn(display);

			new RealHttpDelegate().openBrowser(browser, mock(ILaunch.class), configuration, null);
		}
		verify(display).asyncExec(any(Runnable.class));
	}
}
