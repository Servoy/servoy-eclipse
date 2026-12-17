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
package com.servoy.eclipse.jsunit.actions;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationType;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.debug.ui.DebugUITools;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.handlers.HandlerUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.jsunit.SolutionUnitTestTarget;
import com.servoy.eclipse.jsunit.launch.JSUnitLaunchConfigurationDelegate;
import com.servoy.eclipse.jsunit.tests.utils.ActiveSolutionFixture;
import com.servoy.eclipse.model.test.TestTarget;
import com.servoy.eclipse.model.util.ServoyLog;

/**
 * {@link RunJSUnitHandler} finds (or creates) the JSUnit launch configuration
 * of the selected test target and launches it;
 * {@link SmartClientTestConfigurationProvider} uses it to re-run tests of the
 * active solution.
 */
class RunJSUnitHandlerTest {
	private ActiveSolutionFixture active;
	private MockedStatic<DebugPlugin> debugPlugin;
	private final ILaunchManager manager = mock(ILaunchManager.class);
	private final ILaunchConfigurationType type = mock(ILaunchConfigurationType.class);
	private final RunJSUnitHandler handler = new RunJSUnitHandler();

	@BeforeEach
	void setUp() throws CoreException {
		active = new ActiveSolutionFixture();
		DebugPlugin plugin = mock(DebugPlugin.class);
		doReturn(manager).when(plugin).getLaunchManager();
		debugPlugin = mockStatic(DebugPlugin.class);
		debugPlugin.when(DebugPlugin::getDefault).thenReturn(plugin);
		when(manager.getLaunchConfigurationType(JSUnitLaunchConfigurationDelegate.LAUNCH_CONFIGURATION_TYPE_ID))
				.thenReturn(type);
		when(manager.getLaunchConfigurations(type)).thenReturn(new ILaunchConfiguration[0]);
	}

	@AfterEach
	void tearDown() {
		debugPlugin.close();
		active.close();
	}

	private static ILaunchConfiguration storedConfiguration(String target) throws CoreException {
		ILaunchConfiguration configuration = mock(ILaunchConfiguration.class);
		when(configuration.getAttribute(eq(JSUnitLaunchConfigurationDelegate.LAUNCH_CONFIG_INSTANCE), anyString()))
				.thenReturn(target);
		return configuration;
	}

	@Test
	void existingConfigurationOfTheTargetIsReused() throws CoreException {
		ILaunchConfiguration other = storedConfiguration("2|sol|f1");
		ILaunchConfiguration same = storedConfiguration("1|sol|mod");
		when(manager.getLaunchConfigurations(type)).thenReturn(new ILaunchConfiguration[] { other, same });

		assertSame(same, handler.findSmartClientTestLaunchConfiguration(new TestTarget(active.module)));
		verify(type, never()).newInstance(null, "sol Module=mod");
	}

	@Test
	void newConfigurationIsCreatedForANewTarget() throws CoreException {
		ILaunchConfigurationWorkingCopy workingCopy = mock(ILaunchConfigurationWorkingCopy.class);
		ILaunchConfiguration saved = mock(ILaunchConfiguration.class);
		when(type.newInstance(null, "sol Module=mod")).thenReturn(workingCopy);
		when(workingCopy.getName()).thenReturn("sol Module=mod");
		when(workingCopy.doSave()).thenReturn(saved);

		assertSame(saved, handler.findSmartClientTestLaunchConfiguration(new TestTarget(active.module)));
		verify(workingCopy).setAttribute(JSUnitLaunchConfigurationDelegate.LAUNCH_CONFIG_INSTANCE, "1|sol|mod");
		verify(workingCopy).setAttribute(org.eclipse.dltk.testing.DLTKTestingConstants.ATTR_ENGINE_ID,
				com.servoy.eclipse.jsunit.scriptunit.JSUnitTestingEngine.ENGINE_ID);
	}

	@Test
	void withoutTargetTheActiveSolutionIsUsed() throws CoreException {
		ILaunchConfiguration solutionConfiguration = storedConfiguration("1|sol|sol");
		when(manager.getLaunchConfigurations(type)).thenReturn(new ILaunchConfiguration[] { solutionConfiguration });

		assertSame(solutionConfiguration, handler.findSmartClientTestLaunchConfiguration(null));
	}

	@Test
	void configurationsBeyondTheMaximumAreDeleted() throws CoreException {
		ILaunchConfiguration[] stored = new ILaunchConfiguration[JSUnitLaunchConfigurationDelegate.MAX_CONFIG_INSTANCES
				+ 2];
		for (int i = 0; i < stored.length; i++) {
			stored[i] = storedConfiguration("2|sol|form" + i);
		}
		when(manager.getLaunchConfigurations(type)).thenReturn(stored);
		ILaunchConfigurationWorkingCopy workingCopy = mock(ILaunchConfigurationWorkingCopy.class);
		when(type.newInstance(null, "sol")).thenReturn(workingCopy);

		handler.findSmartClientTestLaunchConfiguration(new TestTarget(active.solution));

		verify(stored[JSUnitLaunchConfigurationDelegate.MAX_CONFIG_INSTANCES - 1], never()).delete();
		verify(stored[JSUnitLaunchConfigurationDelegate.MAX_CONFIG_INSTANCES]).delete();
		verify(stored[JSUnitLaunchConfigurationDelegate.MAX_CONFIG_INSTANCES + 1]).delete();
	}

	@Test
	void selectionIsAdaptedToItsTestTarget() {
		Object node = new Object();
		TestTarget target = new TestTarget(active.module);
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(node, SolutionUnitTestTarget.class)).thenReturn((SolutionUnitTestTarget) () -> target);
		try (MockedStatic<Platform> platform = mockStatic(Platform.class)) {
			platform.when(Platform::getAdapterManager).thenReturn(adapters);

			assertSame(target, handler.getTestTarget(new StructuredSelection(node)));
			assertNull(handler.getTestTarget(new StructuredSelection(new Object())));
			assertNull(handler.getTestTarget(new StructuredSelection(new Object[] { node, node })));
			assertNull(handler.getTestTarget(null));
		}
	}

	@Test
	void executeLaunchesTheConfigurationOfTheSelectionInDebugMode() throws Exception {
		ILaunchConfiguration solutionConfiguration = storedConfiguration("1|sol|sol");
		when(manager.getLaunchConfigurations(type)).thenReturn(new ILaunchConfiguration[] { solutionConfiguration });
		IWorkbenchWindow window = mock(IWorkbenchWindow.class, RETURNS_DEEP_STUBS);
		when(window.getActivePage().getSelection()).thenReturn(StructuredSelection.EMPTY);
		ExecutionEvent event = new ExecutionEvent();
		try (MockedStatic<HandlerUtil> handlerUtil = mockStatic(HandlerUtil.class);
				MockedStatic<DebugUITools> debugUI = mockStatic(DebugUITools.class)) {
			handlerUtil.when(() -> HandlerUtil.getActiveWorkbenchWindow(event)).thenReturn(window);

			assertNull(handler.execute(event));

			debugUI.verify(() -> DebugUITools.launch(solutionConfiguration, ILaunchManager.DEBUG_MODE));
		}
	}

	@Test
	void failureToFindTheConfigurationIsLogged() throws Exception {
		CoreException failure = new CoreException(Status.error("no configurations"));
		when(manager.getLaunchConfigurations(type)).thenThrow(failure);
		IWorkbenchWindow window = mock(IWorkbenchWindow.class, RETURNS_DEEP_STUBS);
		ExecutionEvent event = new ExecutionEvent();
		try (MockedStatic<HandlerUtil> handlerUtil = mockStatic(HandlerUtil.class);
				MockedStatic<ServoyLog> log = mockStatic(ServoyLog.class);
				MockedStatic<DebugUITools> debugUI = mockStatic(DebugUITools.class)) {
			handlerUtil.when(() -> HandlerUtil.getActiveWorkbenchWindow(event)).thenReturn(window);

			handler.execute(event);

			log.verify(() -> ServoyLog.logError(failure));
			debugUI.verifyNoInteractions();
		}
	}

	@Test
	void providerFindsTheConfigurationOnlyForTheActiveSolution() throws CoreException {
		ILaunchConfiguration solutionConfiguration = storedConfiguration("1|sol|mod");
		when(manager.getLaunchConfigurations(type)).thenReturn(new ILaunchConfiguration[] { solutionConfiguration });
		SmartClientTestConfigurationProvider provider = new SmartClientTestConfigurationProvider();
		ILaunch launch = mock(ILaunch.class);

		assertSame(solutionConfiguration,
				provider.findOrCreateLaunchConfiguration(new TestTarget(active.module), "run", "type", launch));

		TestTarget ofOtherSolution = mock(TestTarget.class);
		com.servoy.j2db.persistence.Solution other = mock(com.servoy.j2db.persistence.Solution.class);
		doReturn("other").when(other).getName();
		doReturn(other).when(ofOtherSolution).getActiveSolution();
		assertNull(provider.findOrCreateLaunchConfiguration(ofOtherSolution, "run", "type", launch));
	}
}
