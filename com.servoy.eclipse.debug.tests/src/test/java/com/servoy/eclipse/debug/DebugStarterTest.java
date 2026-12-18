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
package com.servoy.eclipse.debug;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.InputStream;
import java.util.Collections;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Preferences;
import org.eclipse.core.runtime.Status;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationType;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.core.model.IDebugTarget;
import org.eclipse.debug.ui.DebugUITools;
import org.eclipse.debug.ui.IDebugUIConstants;
import org.eclipse.dltk.debug.core.DLTKDebugPlugin;
import org.eclipse.dltk.debug.core.DLTKDebugPreferenceConstants;
import org.eclipse.dltk.debug.ui.DLTKDebugUIPlugin;
import org.eclipse.dltk.internal.debug.core.model.ScriptDebugTarget;
import org.eclipse.dltk.javascript.launching.JavaScriptLaunchConfigurationConstants;
import org.eclipse.dltk.launching.ScriptLaunchConfigurationConstants;
import org.eclipse.swt.widgets.Display;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.debug.actions.IDebuggerStartListener;
import com.servoy.eclipse.debug.tests.utils.ScriptContextFixture;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.j2db.debug.RemoteDebugScriptEngine;
import com.servoy.j2db.persistence.Form;

/**
 * DebugStarter with the debug UI plugins, the remote debug engine, the launch manager, the workspace and the display mocked:
 * runnables given to the display run inline on the test's thread.
 */
@SuppressWarnings({ "restriction", "deprecation" })
class DebugStarterTest
{
	private ScriptContextFixture fx;
	private MockedStatic<DLTKDebugUIPlugin> debugUi;
	private MockedStatic<RemoteDebugScriptEngine> engine;
	private MockedStatic<DLTKDebugPlugin> dltkDebug;
	private MockedStatic<DebugPlugin> debugPlugin;
	private MockedStatic<DebugUITools> debugUiTools;
	private MockedStatic<Display> displays;
	private MockedStatic<ResourcesPlugin> resources;

	private final Preferences preferences = mock(Preferences.class);
	private final ILaunchManager launchManager = mock(ILaunchManager.class);
	private final ILaunchConfigurationType configType = mock(ILaunchConfigurationType.class);
	private final Display display = mock(Display.class);
	private final IWorkspaceRoot root = mock(IWorkspaceRoot.class);
	private final IFile globals = mock(IFile.class);

	@BeforeEach
	void setUp() throws CoreException
	{
		fx = new ScriptContextFixture();
		try
		{
			debugUi = mockStatic(DLTKDebugUIPlugin.class);
			engine = mockStatic(RemoteDebugScriptEngine.class);
			dltkDebug = mockStatic(DLTKDebugPlugin.class);
			debugPlugin = mockStatic(DebugPlugin.class);
			debugUiTools = mockStatic(DebugUITools.class);
			displays = mockStatic(Display.class);
			resources = mockStatic(ResourcesPlugin.class);
		}
		catch (RuntimeException | Error e)
		{
			closeStatics();
			throw e;
		}
		DLTKDebugPlugin dltkPlugin = mock(DLTKDebugPlugin.class);
		doReturn(preferences).when(dltkPlugin).getPluginPreferences();
		dltkDebug.when(DLTKDebugPlugin::getDefault).thenReturn(dltkPlugin);
		DebugPlugin plugin = mock(DebugPlugin.class);
		doReturn(launchManager).when(plugin).getLaunchManager();
		debugPlugin.when(DebugPlugin::getDefault).thenReturn(plugin);
		doReturn(configType).when(launchManager).getLaunchConfigurationType(JavaScriptLaunchConfigurationConstants.ID_JAVASCRIPT_SCRIPT);
		doReturn(new ILaunchConfiguration[0]).when(launchManager).getLaunchConfigurations(configType);
		displays.when(Display::getDefault).thenReturn(display);
		doAnswer(invocation -> {
			((Runnable)invocation.getArgument(0)).run();
			return null;
		}).when(display).syncExec(any());
		IWorkspace workspace = mock(IWorkspace.class);
		doReturn(root).when(workspace).getRoot();
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		doReturn(globals).when(fx.project).getFile(SolutionSerializer.GLOBALS_FILE);
		doReturn(Boolean.TRUE).when(globals).exists();
		doReturn(Path.fromPortableString("globals.js")).when(globals).getProjectRelativePath();
		doReturn("globals.js").when(globals).getName();
		doReturn(fx.project).when(globals).getProject();
		DebugStarter.lastTimeStarted = 0;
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
			DebugStarter.lastTimeStarted = 0;
			fx.close();
		}
	}

	private void closeStatics()
	{
		for (MockedStatic< ? > mock : new MockedStatic< ? >[] { resources, displays, debugUiTools, debugPlugin, dltkDebug, engine, debugUi })
		{
			if (mock != null) mock.close();
		}
	}

	private ILaunchConfiguration config(String script, String project) throws CoreException
	{
		ILaunchConfiguration config = mock(ILaunchConfiguration.class);
		doReturn(script).when(config).getAttribute(ScriptLaunchConfigurationConstants.ATTR_MAIN_SCRIPT_NAME, "");
		doReturn(project).when(config).getAttribute(ScriptLaunchConfigurationConstants.ATTR_PROJECT_NAME, "");
		return config;
	}

	@Nested
	class StartDebugger
	{
		@Test
		@DisplayName("when the debugger does not start, an error is shown later and nothing is launched")
		void noPort()
		{
			engine.when(RemoteDebugScriptEngine::startupDebugger).thenReturn(Integer.valueOf(-1));

			assertFalse(DebugStarter.startDebugger(null));
			verify(display).asyncExec(any());
			verify(preferences, never()).setValue(anyString(), org.mockito.ArgumentMatchers.anyInt());
			debugUiTools.verify(() -> DebugUITools.launch(any(), anyString()), never());
		}

		@Test
		@DisplayName("with a connected engine and a running script debug target only the port is stored")
		void alreadyRunning()
		{
			engine.when(RemoteDebugScriptEngine::startupDebugger).thenReturn(Integer.valueOf(4711));
			engine.when(RemoteDebugScriptEngine::isConnected).thenReturn(Boolean.TRUE);
			doReturn(new IDebugTarget[] { mock(IDebugTarget.class), mock(ScriptDebugTarget.class) }).when(launchManager).getDebugTargets();
			IDebuggerStartListener listener = mock(IDebuggerStartListener.class);

			assertTrue(DebugStarter.startDebugger(listener));
			verify(preferences).setValue(DLTKDebugPreferenceConstants.PREF_DBGP_REMOTE_PORT, 4711);
			verify(listener, never()).aboutToStartDebugClient();
			debugUiTools.verify(() -> DebugUITools.launch(any(), anyString()), never());
		}

		@Test
		@DisplayName("a connected engine without a script debug target launches the matching configuration of the globals file")
		void existingConfiguration() throws CoreException
		{
			engine.when(RemoteDebugScriptEngine::startupDebugger).thenReturn(Integer.valueOf(4711));
			engine.when(RemoteDebugScriptEngine::isConnected).thenReturn(Boolean.TRUE);
			doReturn(new IDebugTarget[] { mock(IDebugTarget.class) }).when(launchManager).getDebugTargets();
			ILaunchConfiguration other = config("globals.js", "other");
			ILaunchConfiguration matching = config("globals.js", ScriptContextFixture.SOLUTION);
			doReturn(new ILaunchConfiguration[] { other, matching }).when(launchManager).getLaunchConfigurations(configType);
			IDebuggerStartListener listener = mock(IDebuggerStartListener.class);

			assertTrue(DebugStarter.startDebugger(listener));
			verify(listener).aboutToStartDebugClient();
			debugUiTools.verify(() -> DebugUITools.launch(matching, "debug"));
			assertTrue(DebugStarter.lastTimeStarted > 0);
		}

		@Test
		@DisplayName("without a configuration for the script a new one is created, saved and launched")
		void newConfiguration() throws CoreException
		{
			engine.when(RemoteDebugScriptEngine::startupDebugger).thenReturn(Integer.valueOf(4711));
			ILaunchConfigurationWorkingCopy copy = mock(ILaunchConfigurationWorkingCopy.class);
			ILaunchConfiguration saved = mock(ILaunchConfiguration.class);
			doReturn("globals.js (1)").when(launchManager).generateUniqueLaunchConfigurationNameFrom("globals.js");
			doReturn(copy).when(configType).newInstance(null, "globals.js (1)");
			doReturn(saved).when(copy).doSave();

			assertTrue(DebugStarter.startDebugger(null));
			assertAll(() -> verify(copy).setAttribute(ScriptLaunchConfigurationConstants.ATTR_PROJECT_NAME, ScriptContextFixture.SOLUTION),
				() -> verify(copy).setAttribute(ScriptLaunchConfigurationConstants.ATTR_MAIN_SCRIPT_NAME, "globals.js"),
				() -> verify(copy).setAttribute(IDebugUIConstants.ATTR_LAUNCH_IN_BACKGROUND, true),
				() -> verify(copy).setAttribute(ScriptLaunchConfigurationConstants.ATTR_DLTK_DBGP_WAITING_TIMEOUT, 100000),
				() -> verify(copy).setMappedResources(new IResource[] { fx.project }));
			debugUiTools.verify(() -> DebugUITools.launch(saved, "debug"));
		}

		@Test
		@DisplayName("a configuration that cannot be saved is logged and nothing is launched")
		void saveFails() throws CoreException
		{
			engine.when(RemoteDebugScriptEngine::startupDebugger).thenReturn(Integer.valueOf(4711));
			ILaunchConfigurationWorkingCopy copy = mock(ILaunchConfigurationWorkingCopy.class);
			doReturn(copy).when(configType).newInstance(any(), any());
			CoreException failure = new CoreException(Status.CANCEL_STATUS);
			doThrow(failure).when(copy).doSave();

			assertFalse(DebugStarter.startDebugger(null));
			fx.log.verify(() -> ServoyLog.logError(failure));
			fx.log.verify(() -> ServoyLog.logError("Couldn't start the debugger because there was no launch config", null));
			debugUiTools.verify(() -> DebugUITools.launch(any(), anyString()), never());
		}

		@Test
		@DisplayName("a second start within two seconds of the previous one does nothing")
		void tooSoon()
		{
			engine.when(RemoteDebugScriptEngine::startupDebugger).thenReturn(Integer.valueOf(4711));
			// a start time in the future keeps the "less than 2 s ago" check true however slow the test thread is
			long previousStart = System.currentTimeMillis() + 60_000;
			DebugStarter.lastTimeStarted = previousStart;
			IDebuggerStartListener listener = mock(IDebuggerStartListener.class);

			assertFalse(DebugStarter.startDebugger(listener));
			verify(listener, never()).aboutToStartDebugClient();
			debugUiTools.verify(() -> DebugUITools.launch(any(), anyString()), never());
			assertEquals(previousStart, DebugStarter.lastTimeStarted);
		}

		@Test
		@DisplayName("without an active project nothing is launched but the start counts as done")
		void noActiveProject()
		{
			engine.when(RemoteDebugScriptEngine::startupDebugger).thenReturn(Integer.valueOf(4711));
			doReturn(null).when(fx.developerModel).getActiveProject();

			assertTrue(DebugStarter.startDebugger(null));
			debugUiTools.verify(() -> DebugUITools.launch(any(), anyString()), never());
		}

		@Test
		@DisplayName("testAndStartDebugger starts the debugger without a listener")
		void testAndStart()
		{
			engine.when(RemoteDebugScriptEngine::startupDebugger).thenReturn(Integer.valueOf(-1));
			new DebugStarter().testAndStartDebugger();
			engine.verify(RemoteDebugScriptEngine::startupDebugger);
		}
	}

	@Nested
	class JavascriptFile
	{
		@Test
		@DisplayName("the globals file is the script when it exists")
		void globals()
		{
			assertSame(globals, DebugStarter.getJavascriptFile(fx.servoyProject));
		}

		@Test
		@DisplayName("otherwise the file of the first global scope")
		void scope()
		{
			doReturn(Boolean.FALSE).when(globals).exists();
			IFile utils = mock(IFile.class);
			doReturn(utils).when(fx.project).getFile("utils.js");
			doReturn(List.of("utils", "other")).when(fx.servoyProject).getGlobalScopenames();
			assertSame(utils, DebugStarter.getJavascriptFile(fx.servoyProject));
		}

		@Test
		@DisplayName("without scopes the first existing form script of the solution, then of the flattened solution")
		void formScripts()
		{
			doReturn(Boolean.FALSE).when(globals).exists();
			doReturn(List.of()).when(fx.servoyProject).getGlobalScopenames();
			Form missing = mock(Form.class);
			Form existing = mock(Form.class);
			doReturn(List.of(missing).iterator()).when(fx.solution).getForms(null, false);
			doReturn(List.of(missing, existing).iterator()).when(fx.flattenedSolution).getForms(false);
			IFile missingFile = mock(IFile.class);
			IFile existingFile = mock(IFile.class);
			doReturn(Boolean.TRUE).when(existingFile).exists();
			doReturn(missingFile).when(root).getFile(new Path("sol/forms/missing.js"));
			doReturn(existingFile).when(root).getFile(new Path("sol/forms/f1.js"));

			IFile script;
			try (MockedStatic<SolutionSerializer> serializer = mockStatic(SolutionSerializer.class))
			{
				serializer.when(() -> SolutionSerializer.getScriptPath(missing, false)).thenReturn("sol/forms/missing.js");
				serializer.when(() -> SolutionSerializer.getScriptPath(existing, false)).thenReturn("sol/forms/f1.js");
				script = DebugStarter.getJavascriptFile(fx.servoyProject);
			}
			assertSame(existingFile, script);
		}

		@Test
		@DisplayName("when no form script exists the script of the last form is created empty; a failing create is logged")
		void createLast() throws CoreException
		{
			doReturn(Boolean.FALSE).when(globals).exists();
			doReturn(List.of()).when(fx.servoyProject).getGlobalScopenames();
			Form last = mock(Form.class);
			doReturn(Collections.emptyIterator()).when(fx.solution).getForms(null, false);
			doReturn(List.of(last).iterator(), List.of(last).iterator()).when(fx.flattenedSolution).getForms(false);
			IFile lastFile = mock(IFile.class);
			doReturn(lastFile).when(root).getFile(new Path("sol/forms/last.js"));

			IFile created;
			CoreException failure = new CoreException(Status.CANCEL_STATUS);
			try (MockedStatic<SolutionSerializer> serializer = mockStatic(SolutionSerializer.class))
			{
				serializer.when(() -> SolutionSerializer.getScriptPath(last, false)).thenReturn("sol/forms/last.js");
				created = DebugStarter.getJavascriptFile(fx.servoyProject);
				verify(lastFile).create(any(InputStream.class), org.mockito.ArgumentMatchers.eq(true), org.mockito.ArgumentMatchers.isNull());
				doThrow(failure).when(lastFile).create(any(InputStream.class), org.mockito.ArgumentMatchers.anyBoolean(), any());
				DebugStarter.getJavascriptFile(fx.servoyProject);
			}
			assertSame(lastFile, created);
			fx.log.verify(() -> ServoyLog.logError(failure));
		}
	}
}
