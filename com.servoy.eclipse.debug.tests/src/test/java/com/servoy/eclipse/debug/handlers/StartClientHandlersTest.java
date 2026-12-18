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
package com.servoy.eclipse.debug.handlers;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.commands.Command;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.internal.ui.DebugUIPlugin;
import org.eclipse.debug.internal.ui.IInternalDebugUIConstants;
import org.eclipse.dltk.debug.ui.DLTKDebugUIPlugin;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.MessageDialogWithToggle;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.browser.IWebBrowser;
import org.eclipse.ui.browser.IWorkbenchBrowserSupport;
import org.eclipse.ui.commands.ICommandService;
import org.eclipse.ui.handlers.IHandlerService;
import org.eclipse.ui.internal.browser.BrowserManager;
import org.eclipse.ui.internal.browser.IBrowserDescriptor;
import org.eclipse.ui.internal.browser.IBrowserExt;
import org.eclipse.ui.internal.browser.Messages;
import org.eclipse.ui.internal.browser.WebBrowserUIPlugin;
import org.eclipse.ui.menus.UIElement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.osgi.service.prefs.BackingStoreException;

import com.servoy.eclipse.core.IActiveProjectListener;
import com.servoy.eclipse.core.util.UIUtils;
import com.servoy.eclipse.debug.DebugStarter;
import com.servoy.eclipse.debug.tests.utils.Jobs;
import com.servoy.eclipse.debug.tests.utils.ScriptContextFixture;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.ngclient.ui.RunNPMCommand;
import com.servoy.eclipse.ui.preferences.StartupPreferences;
import com.servoy.eclipse.ui.util.EditorUtil;
import com.servoy.eclipse.ui.util.EditorUtil.SaveDirtyEditorsOutputEnum;
import com.servoy.j2db.IDebugClient;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The client launch handlers with the active solution of a {@link ScriptContextFixture}, and the workbench, the debug and
 * browser plugins, the debugger start, the dialogs, the display (runnables run inline) and the dialog settings of the UI plugin
 * mocked. The jobs the handlers schedule are recorded through their scheduling seam and run with {@link Jobs#run}; no client,
 * browser or launch is started.
 */
@SuppressWarnings("restriction")
class StartClientHandlersTest
{
	private ScriptContextFixture fx;
	private final List<AutoCloseable> statics = new ArrayList<>();
	private MockedStatic<DebugStarter> debugStarter;
	private MockedStatic<EditorUtil> editors;
	private MockedStatic<MessageDialog> dialogs;
	private MockedStatic<WebBrowserUIPlugin> browserPlugin;
	private final IWorkbench workbench = mock(IWorkbench.class, RETURNS_DEEP_STUBS);
	private final ICommandService commands = mock(ICommandService.class);
	private final IHandlerService handlers = mock(IHandlerService.class);
	private final IWorkbenchBrowserSupport browserSupport = mock(IWorkbenchBrowserSupport.class);
	private final IWebBrowser systemBrowser = mock(IWebBrowser.class);
	private final BrowserManager browserManager = mock(BrowserManager.class);
	private final List<IBrowserDescriptor> webBrowsers = new ArrayList<>();
	private final IDialogSettings settings = mock(IDialogSettings.class);
	private final IEclipsePreferences uiPreferences = mock(IEclipsePreferences.class);
	private final IPreferenceStore debugUiStore = mock(IPreferenceStore.class);
	private final IApplicationServerSingleton applicationServer = mock(IApplicationServerSingleton.class);
	private final Display display = mock(Display.class);
	private final Shell shell = mock(Shell.class);
	private final IMarker[] noMarkers = new IMarker[0];
	private final List<Job> scheduled = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		fx = new ScriptContextFixture();
		try
		{
			MockedStatic<PlatformUI> platform = open(mockStatic(PlatformUI.class));
			platform.when(PlatformUI::getWorkbench).thenReturn(workbench);
			MockedStatic<Display> displays = open(mockStatic(Display.class));
			displays.when(Display::getDefault).thenReturn(display);
			MockedStatic<UIUtils> uiUtils = open(mockStatic(UIUtils.class));
			uiUtils.when(UIUtils::getActiveShell).thenReturn(shell);
			dialogs = open(mockStatic(MessageDialog.class));
			com.servoy.eclipse.ui.Activator uiPlugin = mock(com.servoy.eclipse.ui.Activator.class);
			fx.uiActivator.when(com.servoy.eclipse.ui.Activator::getDefault).thenReturn(uiPlugin);
			doReturn(settings).when(uiPlugin).getDialogSettings();
			doReturn(uiPreferences).when(uiPlugin).getEclipsePreferences();
			MockedStatic<DebugUIPlugin> debugUi = open(mockStatic(DebugUIPlugin.class));
			DebugUIPlugin debugUiPlugin = mock(DebugUIPlugin.class);
			debugUi.when(DebugUIPlugin::getDefault).thenReturn(debugUiPlugin);
			doReturn(debugUiStore).when(debugUiPlugin).getPreferenceStore();
			open(mockStatic(DLTKDebugUIPlugin.class));
			open(mockStatic(DebugPlugin.class));
			debugStarter = open(mockStatic(DebugStarter.class));
			editors = open(mockStatic(EditorUtil.class));
			MockedStatic<BrowserManager> browsers = open(mockStatic(BrowserManager.class));
			browsers.when(BrowserManager::getInstance).thenReturn(browserManager);
			browserPlugin = open(mockStatic(WebBrowserUIPlugin.class));
			MockedStatic<ApplicationServerRegistry> registry = open(mockStatic(ApplicationServerRegistry.class));
			registry.when(ApplicationServerRegistry::get).thenReturn(applicationServer);
			MockedStatic<RunNPMCommand> npm = open(mockStatic(RunNPMCommand.class));
			npm.when(RunNPMCommand::isNGBuildRunning).thenReturn(Boolean.FALSE);
		}
		catch (RuntimeException | Error e)
		{
			closeStatics();
			fx.close();
			fx = null;
			throw e;
		}
		doReturn(commands).when(workbench).getService(ICommandService.class);
		doReturn(handlers).when(workbench).getService(IHandlerService.class);
		doReturn(browserSupport).when(workbench).getBrowserSupport();
		doReturn(systemBrowser).when(browserSupport).getExternalBrowser();
		doReturn(new IWorkbenchWindow[0]).when(workbench).getWorkbenchWindows();
		doAnswer(invocation -> {
			((Runnable)invocation.getArgument(0)).run();
			return null;
		}).when(display).syncExec(any());
		doAnswer(invocation -> {
			((Runnable)invocation.getArgument(0)).run();
			return null;
		}).when(display).asyncExec(any());
		doReturn(MessageDialogWithToggle.NEVER).when(debugUiStore).getString(IInternalDebugUIConstants.PREF_SAVE_DIRTY_EDITORS_BEFORE_LAUNCH);
		doReturn(new com.servoy.eclipse.model.nature.ServoyProject[] { fx.servoyProject }).when(fx.developerModel).getModulesOfActiveProject();
		doReturn(noMarkers).when(fx.project).findMarkers(anyString(), anyBoolean(), anyInt());
		doReturn(Integer.valueOf(8183)).when(applicationServer).getWebServerPort();
		doReturn(Integer.valueOf(SolutionMetaData.NG_CLIENT_ONLY)).when(fx.solution).getSolutionType();
		debugStarter.when(() -> DebugStarter.startDebugger(any())).thenReturn(Boolean.TRUE);
		doReturn(webBrowsers).when(browserManager).getWebBrowsers();
	}

	private <T extends AutoCloseable> T open(T mock)
	{
		statics.add(mock);
		return mock;
	}

	private void closeStatics()
	{
		for (int i = statics.size() - 1; i >= 0; i--)
		{
			try
			{
				statics.get(i).close();
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}
		}
		statics.clear();
	}

	@AfterEach
	void tearDown()
	{
		try
		{
			closeStatics();
		}
		finally
		{
			if (fx != null) fx.close();
		}
	}

	private static IMarker marker(String message, int severity) throws CoreException
	{
		IMarker marker = mock(IMarker.class);
		doReturn(message).when(marker).getAttribute(eq(IMarker.MESSAGE), anyString());
		doReturn(Integer.valueOf(severity)).when(marker).getAttribute(IMarker.SEVERITY, IMarker.SEVERITY_INFO);
		return marker;
	}

	/** An NG client handler whose launch job is recorded and whose preferences are this node. */
	private StartNGClientHandler ngHandler(IEclipsePreferences preferences)
	{
		return new StartNGClientHandler()
		{
			@Override
			void schedule(Job job)
			{
				scheduled.add(job);
			}

			@Override
			IEclipsePreferences getPreferences()
			{
				return preferences;
			}
		};
	}

	@Nested
	class TestAndStartDebugger
	{
		private final StartNGClientHandler handler = ngHandler(mock(IEclipsePreferences.class));

		@Test
		@DisplayName("missing modules and multiple resources projects show an error and stop the start")
		void fatalMarkers() throws Exception
		{
			IMarker missing = marker("module x missing", IMarker.SEVERITY_ERROR);
			doReturn(new IMarker[] { missing }).when(fx.project).findMarkers(ServoyBuilder.MISSING_MODULES_MARKER_TYPE, false,
				org.eclipse.core.resources.IResource.DEPTH_INFINITE);
			boolean withMissingModules = handler.testAndStartDebugger();
			doReturn(noMarkers).when(fx.project).findMarkers(ServoyBuilder.MISSING_MODULES_MARKER_TYPE, false,
				org.eclipse.core.resources.IResource.DEPTH_INFINITE);
			IMarker multiple = marker("two resources projects", IMarker.SEVERITY_ERROR);
			doReturn(new IMarker[] { multiple }).when(fx.project).findMarkers(ServoyBuilder.MULTIPLE_RESOURCES_PROJECTS_MARKER_TYPE, false,
				org.eclipse.core.resources.IResource.DEPTH_INFINITE);
			boolean withMultipleResources = handler.testAndStartDebugger();

			assertAll(() -> assertFalse(withMissingModules), () -> assertFalse(withMultipleResources));
			dialogs.verify(() -> MessageDialog.openError(shell, "Cannot start client", "module x missing"));
			dialogs.verify(() -> MessageDialog.openError(shell, "Cannot start client", "two resources projects"));
			debugStarter.verify(() -> DebugStarter.startDebugger(any()), never());
		}

		@Test
		@DisplayName("with an error marker and the confirmation on, the user decides; a refusal stops the start")
		void errorsConfirmed() throws Exception
		{
			doReturn(new IMarker[] { marker("bad", IMarker.SEVERITY_ERROR) }).when(fx.project).findMarkers(IMarker.PROBLEM, true,
				org.eclipse.core.resources.IResource.DEPTH_INFINITE);
			doReturn(Boolean.TRUE).when(uiPreferences).getBoolean(StartupPreferences.DEBUG_CLIENT_CONFIRMATION_WHEN_ERRORS,
				StartupPreferences.DEFAULT_ERROR_CONFIRMATION);
			dialogs.when(() -> MessageDialog.openConfirm(eq(shell), eq("Errors in project"), anyString())).thenReturn(Boolean.FALSE);
			boolean refused = handler.testAndStartDebugger();
			dialogs.when(() -> MessageDialog.openConfirm(eq(shell), eq("Errors in project"), anyString())).thenReturn(Boolean.TRUE);
			boolean accepted = handler.testAndStartDebugger();

			assertAll(() -> assertFalse(refused), () -> assertTrue(accepted));
			debugStarter.verify(() -> DebugStarter.startDebugger(null));
		}

		@Test
		@DisplayName("a warning only asks when the warning confirmation is on; a failing marker lookup is logged")
		void warnings() throws Exception
		{
			doReturn(new IMarker[] { marker("careful", IMarker.SEVERITY_WARNING) }).when(fx.project).findMarkers(IMarker.PROBLEM, true,
				org.eclipse.core.resources.IResource.DEPTH_INFINITE);
			boolean withoutConfirmation = handler.testAndStartDebugger();
			dialogs.verify(() -> MessageDialog.openConfirm(any(), anyString(), anyString()), never());
			doReturn(Boolean.TRUE).when(uiPreferences).getBoolean(StartupPreferences.DEBUG_CLIENT_CONFIRMATION_WHEN_WARNINGS,
				StartupPreferences.DEFAULT_WARNING_CONFIRMATION);
			dialogs.when(() -> MessageDialog.openConfirm(eq(shell), eq("Errors in project"), anyString())).thenReturn(Boolean.FALSE);
			boolean withConfirmation = handler.testAndStartDebugger();
			CoreException failure = new CoreException(Status.CANCEL_STATUS);
			doThrow(failure).when(fx.project).findMarkers(ServoyBuilder.MISSING_MODULES_MARKER_TYPE, false,
				org.eclipse.core.resources.IResource.DEPTH_INFINITE);
			handler.testAndStartDebugger();

			assertAll(() -> assertTrue(withoutConfirmation), () -> assertFalse(withConfirmation));
			fx.log.verify(() -> ServoyLog.logError(failure));
		}

		@Test
		@DisplayName("dirty editors are saved first unless never; a cancelled save stops the start; compile errors are then always ignored")
		void dirtyEditors()
		{
			IWorkbenchWindow window = mock(IWorkbenchWindow.class);
			doReturn(shell).when(window).getShell();
			doReturn(new IWorkbenchWindow[] { window }).when(workbench).getWorkbenchWindows();
			doReturn(MessageDialogWithToggle.PROMPT).when(debugUiStore).getString(IInternalDebugUIConstants.PREF_SAVE_DIRTY_EDITORS_BEFORE_LAUNCH);
			editors.when(() -> EditorUtil.saveDirtyEditors(shell, true)).thenReturn(SaveDirtyEditorsOutputEnum.CANCELED);
			boolean cancelled = handler.testAndStartDebugger();
			editors.when(() -> EditorUtil.saveDirtyEditors(shell, true)).thenReturn(SaveDirtyEditorsOutputEnum.ALL_SAVED);
			boolean saved = handler.testAndStartDebugger();

			assertAll(() -> assertFalse(cancelled), () -> assertTrue(saved));
			verify(debugUiStore).setValue(IInternalDebugUIConstants.PREF_CONTINUE_WITH_COMPILE_ERROR, MessageDialogWithToggle.ALWAYS);
		}
	}

	@Nested
	class NGClient
	{
		private final IEclipsePreferences preferences = mock(IEclipsePreferences.class);
		private final StartNGClientHandler handler = ngHandler(preferences);
		private final IProgressMonitor monitor = mock(IProgressMonitor.class);

		@Test
		@DisplayName("the client opens the solution's index page on the local web server after shutting down the running debug NG client")
		void start() throws Exception
		{
			IDebugClient running = mock(IDebugClient.class);
			doReturn(fx.solution).when(running).getSolution();
			doReturn(running).when(fx.core).getDebugNGClient();

			handler.run(monitor);

			verify(running).shutDown(true);
			editors.verify(() -> EditorUtil.openURL(systemBrowser, "http://localhost:8183/solution/sol/index.html"));
			verify(settings).put("lastDebugCommandId", StartClientHandler.START_NG_CLIENT);
			verify(commands).refreshElements("com.servoy.eclipse.ui.StartClient", null);
			verify(monitor).worked(4);
			verify(monitor).done();
		}

		@Test
		@DisplayName("a browser that cannot be opened is logged and reported; a debugger that does not start opens nothing")
		void browserFailsAndNoDebugger() throws Exception
		{
			IllegalStateException failure = new IllegalStateException("no browser");
			editors.when(() -> EditorUtil.openURL(any(), anyString())).thenThrow(failure);
			handler.startNGClient(monitor);
			fx.log.verify(() -> ServoyLog.logError("Cant open external browser", failure));
			dialogs.verify(() -> MessageDialog.openError(shell, "Cant open external browser", "no browser"));

			debugStarter.when(() -> DebugStarter.startDebugger(any())).thenReturn(Boolean.FALSE);
			handler.startNGClient(monitor);
			verify(monitor, org.mockito.Mockito.times(1)).worked(3);
		}

		@Test
		@DisplayName("a smart client only solution is refused with an error; without an active project nothing happens")
		void refused()
		{
			doReturn(Integer.valueOf(SolutionMetaData.SMART_CLIENT_ONLY)).when(fx.solution).getSolutionType();
			handler.startNGClient(monitor);
			dialogs.verify(() -> MessageDialog.openError(shell, "Solution type problem", "Cant open this solution type in this client"));
			doReturn(null).when(fx.developerModel).getActiveProject();
			handler.startNGClient(monitor);
			debugStarter.verify(() -> DebugStarter.startDebugger(any()), never());
			verify(monitor, org.mockito.Mockito.times(2)).done();
		}

		@Test
		@DisplayName("execute schedules a user job that starts the client in the browser of the command parameter")
		void execute() throws Exception
		{
			doReturn(Messages.prefSystemBrowser).when(preferences).get(eq(StartNGClientHandler.LAST_USED_BROWSER), any());
			ExecutionEvent event = mock(ExecutionEvent.class);

			assertNull(handler.execute(event));
			Job job = scheduled.get(0);
			assertAll(() -> assertEquals(1, scheduled.size()), () -> assertEquals("NGClient launch", job.getName()), () -> assertTrue(job.isUser()),
				() -> assertSame(Status.OK_STATUS, Jobs.run(job, monitor)));
			editors.verify(() -> EditorUtil.openURL(systemBrowser, "http://localhost:8183/solution/sol/index.html"));
		}

		private IBrowserDescriptor browser(String name, String location)
		{
			IBrowserDescriptor browser = mock(IBrowserDescriptor.class);
			doReturn(name).when(browser).getName();
			doReturn(location).when(browser).getLocation();
			doReturn("-new %URL%").when(browser).getParameters();
			webBrowsers.add(browser);
			return browser;
		}

		@Test
		@DisplayName("a named browser with a location is an external browser instance; the chosen name is stored as the last used browser")
		void externalBrowser() throws Exception
		{
			IBrowserDescriptor firefox = browser("Fire Fox", "/usr/bin/firefox");
			doReturn(Messages.prefSystemBrowser).when(preferences).get(eq(StartNGClientHandler.LAST_USED_BROWSER), any());

			handler.initBrowser("Fire Fox");

			ExternalBrowserInstance instance = assertInstanceOf(ExternalBrowserInstance.class, handler.webBrowser);
			assertAll(() -> assertEquals("org.eclipse.ui.browser.fire_fox", instance.getId()), () -> assertSame(firefox, instance.browser),
				() -> assertSame(instance, handler.getWebBrowser()));
			verify(preferences).put(StartNGClientHandler.LAST_USED_BROWSER, "Fire Fox");
			verify(preferences).flush();
		}

		@Test
		@DisplayName("a browser without location is created by its browser extension; the system browser and an unknown name use the external browser")
		void browserExtensionAndSystem() throws Exception
		{
			browser("Chrome", null);
			IBrowserExt extension = mock(IBrowserExt.class);
			IWebBrowser created = mock(IWebBrowser.class);
			doReturn("chrome.ext").when(extension).getId();
			doReturn(created).when(extension).createBrowser("chrome.ext", null, "-new %URL%");
			browserPlugin.when(() -> WebBrowserUIPlugin.findBrowsers(null)).thenReturn(extension);
			doReturn("Chrome").when(preferences).get(eq(StartNGClientHandler.LAST_USED_BROWSER), any());

			handler.initBrowser(null);
			IWebBrowser fromExtension = handler.webBrowser;
			doReturn(null).when(extension).createBrowser(anyString(), any(), any());
			handler.webBrowser = null;
			handler.initBrowser(null);
			IWebBrowser fallback = handler.webBrowser;

			browser(Messages.prefSystemBrowser, null);
			handler.webBrowser = null;
			handler.initBrowser(Messages.prefSystemBrowser);

			assertAll(() -> assertSame(created, fromExtension),
				() -> assertEquals("chrome.ext", assertInstanceOf(ExternalBrowserInstance.class, fallback).getId()),
				() -> assertSame(systemBrowser, handler.webBrowser));
			verify(preferences, never()).put(eq(StartNGClientHandler.LAST_USED_BROWSER), eq("Chrome"));
		}

		@Test
		@DisplayName("a failing flush of the preferences is logged on the core plugin; a failing browser lookup is logged")
		void failures() throws Exception
		{
			doReturn(Messages.prefSystemBrowser).when(preferences).get(eq(StartNGClientHandler.LAST_USED_BROWSER), any());
			doThrow(new BackingStoreException("read only")).when(preferences).flush();
			org.eclipse.core.runtime.ILog log = mock(org.eclipse.core.runtime.ILog.class);
			doReturn(log).when(fx.core).getLog();
			handler.initBrowser("Other");
			IllegalStateException failure = new IllegalStateException("no browsers");
			doThrow(failure).when(browserManager).getWebBrowsers();
			handler.initBrowser("Other");

			verify(log).log(org.mockito.ArgumentMatchers.argThat(status -> status.getSeverity() == org.eclipse.core.runtime.IStatus.ERROR &&
				"read only".equals(status.getMessage())));
			fx.log.verify(() -> ServoyLog.logError(failure));
		}
	}

	@Nested
	class LaunchCommand
	{
		private StartClientHandler handler;

		@BeforeEach
		void handler()
		{
			handler = new StartClientHandler()
			{
				@Override
				void schedule(Job job)
				{
					scheduled.add(job);
				}
			};
		}

		@Test
		@DisplayName("the command follows the solution type; NG uses the last command when that was NG desktop; other types the last command or NG")
		void commandIds()
		{
			doReturn(Integer.valueOf(SolutionMetaData.SMART_CLIENT_ONLY)).when(fx.solution).getSolutionType();
			String smart = handler.getCommandId();
			doReturn(Integer.valueOf(SolutionMetaData.WEB_CLIENT_ONLY)).when(fx.solution).getSolutionType();
			String web = handler.getCommandId();
			doReturn(Integer.valueOf(SolutionMetaData.MOBILE)).when(fx.solution).getSolutionType();
			String mobile = handler.getCommandId();
			doReturn(Integer.valueOf(SolutionMetaData.NG_MODULE)).when(fx.solution).getSolutionType();
			String ng = handler.getCommandId();
			doReturn(StartClientHandler.START_NG_DESKTOP_CLIENT).when(settings).get("lastDebugCommandId");
			String desktop = handler.getCommandId();
			doReturn(Integer.valueOf(SolutionMetaData.SOLUTION)).when(fx.solution).getSolutionType();
			String last = handler.getCommandId();
			doReturn(null).when(settings).get("lastDebugCommandId");
			String fallback = handler.getCommandId();
			doReturn(null).when(fx.developerModel).getActiveProject();

			assertAll(() -> assertEquals(StartClientHandler.START_SMART_CLIENT, smart), () -> assertEquals(StartClientHandler.START_WEB_CLIENT, web),
				() -> assertEquals(StartClientHandler.START_MOBILE_CLIENT, mobile), () -> assertEquals(StartClientHandler.START_NG_CLIENT, ng),
				() -> assertEquals(StartClientHandler.START_NG_DESKTOP_CLIENT, desktop), () -> assertEquals(StartClientHandler.START_NG_DESKTOP_CLIENT, last),
				() -> assertEquals(StartClientHandler.START_NG_CLIENT, fallback), () -> assertNull(handler.getCommandId()));
		}

		@Test
		@DisplayName("the tooltip names the client that will be launched")
		void tooltips()
		{
			UIElement element = mock(UIElement.class);
			doReturn(Integer.valueOf(SolutionMetaData.SMART_CLIENT_ONLY)).when(fx.solution).getSolutionType();
			handler.updateElement(element, null);
			verify(element).setTooltip("Smart client launch");
			assertAll(() -> assertEquals("Web client launch", handler.getStartTitle(StartClientHandler.START_WEB_CLIENT)),
				() -> assertEquals("Mobile client launch", handler.getStartTitle(StartClientHandler.START_MOBILE_CLIENT)),
				() -> assertEquals("NGDesktop client launch", handler.getStartTitle(StartClientHandler.START_NG_DESKTOP_CLIENT)),
				() -> assertEquals("NG client launch", handler.getStartTitle(StartClientHandler.START_NG_CLIENT)),
				() -> assertEquals("No Solution Active", handler.getStartTitle(null)));
		}

		@Test
		@DisplayName("execute schedules a user job that executes the command of the solution type; a failing command is logged")
		void execute() throws Exception
		{
			Command command = mock(Command.class);
			doReturn(command).when(commands).getCommand(StartClientHandler.START_NG_CLIENT);
			ExecutionEvent event = mock(ExecutionEvent.class);
			doReturn(event).when(handlers).createExecutionEvent(eq(command), any());
			IProgressMonitor monitor = mock(IProgressMonitor.class);

			assertNull(handler.execute(mock(ExecutionEvent.class)));
			Job job = scheduled.get(0);
			assertAll(() -> assertEquals("Launching client", job.getName()), () -> assertTrue(job.isUser()),
				() -> assertSame(Status.OK_STATUS, Jobs.run(job, monitor)));
			verify(command).executeWithChecks(event);
			verify(monitor).beginTask("NG client launch", 2);
			verify(monitor).done();

			org.eclipse.core.commands.ExecutionException failure = new org.eclipse.core.commands.ExecutionException("failed");
			doThrow(failure).when(command).executeWithChecks(event);
			Jobs.run(job, monitor);
			fx.log.verify(() -> ServoyLog.logError(failure));
		}

		@Test
		@DisplayName("the handler listens to the active project: a changed project or solution type refreshes the start client button")
		void activeProject()
		{
			verify(fx.developerModel).addActiveProjectListener(handler);
			handler.activeProjectChanged(fx.servoyProject);
			handler.activeProjectUpdated(fx.servoyProject, IActiveProjectListener.MODULES_UPDATED);
			handler.activeProjectUpdated(fx.servoyProject, IActiveProjectListener.SOLUTION_TYPE_CHANGED);
			handler.dispose();

			verify(commands, org.mockito.Mockito.times(2)).refreshElements("com.servoy.eclipse.ui.StartClient", null);
			verify(fx.developerModel).removeActiveProjectListener(handler);
			assertTrue(handler.activeProjectWillChange(null, fx.servoyProject));
		}
	}

	@Nested
	class ExternalBrowser
	{
		@Test
		@DisplayName("the browser is started with its location and parameters, the url in place of %URL%; close destroys the process")
		void open() throws Exception
		{
			IBrowserDescriptor descriptor = mock(IBrowserDescriptor.class);
			doReturn("/no/such/browser").when(descriptor).getLocation();
			doReturn("-new %URL% -x").when(descriptor).getParameters();
			List<String[]> commandLines = new ArrayList<>();
			Process started = mock(Process.class);
			ExternalBrowserInstance browser = new ExternalBrowserInstance("id", descriptor)
			{
				@Override
				Process exec(String[] cmd)
				{
					commandLines.add(cmd);
					return started;
				}
			};
			try (MockedStatic<org.eclipse.ui.internal.browser.Trace> trace = mockStatic(org.eclipse.ui.internal.browser.Trace.class))
			{
				browser.openURL(new URL("http://localhost:8183/solution/sol/index.html"));
			}

			assertAll(
				() -> assertEquals(List.of("/no/such/browser", "-new", "http://localhost:8183/solution/sol/index.html", "-x"), List.of(commandLines.get(0))),
				() -> assertTrue(browser.close()));
			verify(started).destroy();
		}

		@Test
		@DisplayName("a browser that cannot be started is reported; closing a browser that never started fails")
		void failure() throws Exception
		{
			IBrowserDescriptor descriptor = mock(IBrowserDescriptor.class);
			doReturn("/no/such/browser").when(descriptor).getLocation();
			ExternalBrowserInstance browser = new ExternalBrowserInstance("id", descriptor)
			{
				@Override
				Process exec(String[] cmd) throws java.io.IOException
				{
					throw new java.io.IOException("cannot run");
				}
			};
			try (MockedStatic<org.eclipse.ui.internal.browser.Trace> trace = mockStatic(org.eclipse.ui.internal.browser.Trace.class);
				MockedStatic<org.eclipse.ui.internal.browser.WebBrowserUtil> util = mockStatic(org.eclipse.ui.internal.browser.WebBrowserUtil.class,
					org.mockito.Mockito.CALLS_REAL_METHODS))
			{
				util.when(() -> org.eclipse.ui.internal.browser.WebBrowserUtil.openError(anyString())).thenAnswer(invocation -> null);
				browser.openURL(null);
				util.verify(() -> org.eclipse.ui.internal.browser.WebBrowserUtil
					.openError("Could not launch external web browser for null. Check the Web Browser preferences."));
			}
			assertFalse(browser.close());
		}
	}
}
