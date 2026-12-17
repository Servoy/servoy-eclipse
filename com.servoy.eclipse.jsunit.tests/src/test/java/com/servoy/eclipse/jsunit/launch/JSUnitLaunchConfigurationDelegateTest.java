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
package com.servoy.eclipse.jsunit.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.ui.ILaunchConfigurationDialog;
import org.eclipse.dltk.launching.ScriptLaunchConfigurationConstants;
import org.eclipse.dltk.testing.DLTKTestingConstants;
import org.eclipse.dltk.testing.DLTKTestingPlugin;
import org.eclipse.dltk.testing.ITestingEngine;
import org.eclipse.dltk.testing.TestingEngineManager;
import org.eclipse.dltk.testing.model.ITestingModel;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.util.UIUtils;
import com.servoy.eclipse.jsunit.scriptunit.JSUnitTestingEngine;
import com.servoy.eclipse.jsunit.tests.utils.ActiveSolutionFixture;
import com.servoy.eclipse.model.test.TestTarget;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.util.Pair;

/**
 * The JSUnit launch configuration: its name per test target, its attributes,
 * the parsing of the stored target at launch time, and its (read only) launch
 * configuration tab.
 */
class JSUnitLaunchConfigurationDelegateTest {
	private ActiveSolutionFixture active;
	private final Form form = mock(Form.class);

	@BeforeEach
	void setUp() {
		active = new ActiveSolutionFixture();
		doReturn("f1").when(form).getName();
	}

	@AfterEach
	void tearDown() {
		active.close();
	}

	private ScriptMethod method(String name, String scope, Form parentForm) {
		ScriptMethod method = mock(ScriptMethod.class);
		doReturn(name).when(method).getName();
		doReturn(scope).when(method).getScopeName();
		doReturn(parentForm).when(method).getAncestor(IRepository.FORMS);
		return method;
	}

	@Nested
	class ConfigName {
		@Test
		void activeSolutionTargetIsNamedAfterTheSolution() {
			assertEquals("sol",
					JSUnitLaunchConfigurationDelegate.generateLaunchConfigName(new TestTarget(active.solution)));
		}

		@Test
		void moduleTargetNamesTheModule() {
			assertEquals("sol Module=mod",
					JSUnitLaunchConfigurationDelegate.generateLaunchConfigName(new TestTarget(active.module)));
		}

		@Test
		void formTargetNamesTheForm() {
			assertEquals("sol Form=f1",
					JSUnitLaunchConfigurationDelegate.generateLaunchConfigName(new TestTarget(form)));
		}

		@Test
		void scopeTargetOfTheActiveSolutionNamesTheScope() {
			assertEquals("sol Scope=globals", JSUnitLaunchConfigurationDelegate
					.generateLaunchConfigName(new TestTarget(new Pair<>(active.solution, "globals"))));
		}

		@Test
		void scopeTargetOfAModuleNamesTheModuleAndTheScope() {
			assertEquals("sol Module=mod Scope=utils", JSUnitLaunchConfigurationDelegate
					.generateLaunchConfigName(new TestTarget(new Pair<>(active.module, "utils"))));
		}

		@Test
		void formMethodTargetNamesTheFormAndTheFunction() {
			ScriptMethod testB = method("testB", null, form);
			assertEquals("sol Form=f1 func=testB",
					JSUnitLaunchConfigurationDelegate.generateLaunchConfigName(new TestTarget(form, testB)));
		}

		@Test
		void scopeMethodTargetNamesTheScopeAndTheFunction() {
			ScriptMethod testA = method("testA", "globals", null);
			assertEquals("sol Scope=globals func=testA",
					JSUnitLaunchConfigurationDelegate.generateLaunchConfigName(new TestTarget("globals", testA)));
		}
	}

	@Test
	void prepareLaunchConfigForTestingSelectsTheJSUnitEngineAndTheProject() {
		ILaunchConfigurationWorkingCopy workingCopy = mock(ILaunchConfigurationWorkingCopy.class);
		when(workingCopy.getName()).thenReturn("sol Form=f1");

		JSUnitLaunchConfigurationDelegate.prepareLaunchConfigForTesting(workingCopy);

		verify(workingCopy).setAttribute(DLTKTestingConstants.ATTR_ENGINE_ID, JSUnitTestingEngine.ENGINE_ID);
		verify(workingCopy).setAttribute(ScriptLaunchConfigurationConstants.ATTR_PROJECT_NAME, "sol Form=f1");
	}

	@Nested
	class PrepareForLaunch {
		private final ILaunchConfiguration configuration = mock(ILaunchConfiguration.class);
		private final ILaunch launch = mock(ILaunch.class);
		private final ITestingEngine engine = mock(ITestingEngine.class);
		private final ITestingModel model = mock(ITestingModel.class);
		private MockedStatic<DLTKTestingPlugin> plugin;
		private MockedStatic<TestingEngineManager> engines;
		private MockedStatic<UIUtils> ui;

		@BeforeEach
		void setUp() throws CoreException {
			plugin = mockStatic(DLTKTestingPlugin.class);
			plugin.when(DLTKTestingPlugin::getModel).thenReturn(model);
			engines = mockStatic(TestingEngineManager.class);
			engines.when(() -> TestingEngineManager.getEngine(JSUnitTestingEngine.ENGINE_ID)).thenReturn(engine);
			when(configuration.getAttribute(DLTKTestingConstants.ATTR_ENGINE_ID, (String) null))
					.thenReturn(JSUnitTestingEngine.ENGINE_ID);
			ui = mockStatic(UIUtils.class);
		}

		@AfterEach
		void tearDown() {
			ui.close();
			engines.close();
			plugin.close();
		}

		@Test
		void storedTargetOfTheActiveSolutionIsUsedForTheLaunch() throws CoreException {
			when(configuration.getAttribute(eq(JSUnitLaunchConfigurationDelegate.LAUNCH_CONFIG_INSTANCE), anyString()))
					.thenReturn("1|sol|mod");

			TestTarget target = JSUnitLaunchConfigurationDelegate.prepareForLaunch(configuration, launch);

			assertSame(active.module, target.getModuleToTest());
			assertSame(launch, target.launch);
			verify(model).start();
			verify(engine).configureLaunch(null, configuration, launch);
			ui.verify(() -> UIUtils.runInUI(any(Runnable.class), eq(false)), never());
		}

		@Test
		void targetOfAnotherSolutionFallsBackToTheActiveSolutionAndTellsTheUser() throws CoreException {
			when(configuration.getAttribute(eq(JSUnitLaunchConfigurationDelegate.LAUNCH_CONFIG_INSTANCE), anyString()))
					.thenReturn("1|mod|mod");

			TestTarget target = JSUnitLaunchConfigurationDelegate.prepareForLaunch(configuration, launch);

			assertSame(active.solution, target.getModuleToTest());
			assertSame(launch, target.launch);
			ui.verify(() -> UIUtils.runInUI(any(Runnable.class), eq(false)));
		}
	}

	@Nested
	class Tab {
		private final JSUnitMainLaunchConfigurationTab tab = new JSUnitMainLaunchConfigurationTab();
		private final ILaunchConfiguration configuration = mock(ILaunchConfiguration.class);

		@BeforeEach
		void setUp() {
			tab.textArea = mock(Text.class);
		}

		@Test
		void newConfigurationsAreMarkedInvalid() throws CoreException {
			ILaunchConfigurationWorkingCopy workingCopy = mock(ILaunchConfigurationWorkingCopy.class);
			tab.setDefaults(workingCopy);
			verify(workingCopy).setAttribute("servoy.jsunit.launchconfig.invalid", true);

			when(configuration.getAttribute("servoy.jsunit.launchconfig.invalid", false)).thenReturn(Boolean.TRUE);
			assertFalse(tab.isValid(configuration));
			assertEquals("JSUnit", tab.getName());
		}

		@Test
		void invalidConfigurationShowsHowToCreateOne() throws CoreException {
			when(configuration.getAttribute("servoy.jsunit.launchconfig.invalid", false)).thenReturn(Boolean.TRUE);
			tab.initializeFrom(configuration);
			verify(tab.textArea).setText(
					"New JSUnit launch configurations can be created from Solution explorer view.\n This one will be ignored.");
		}

		@Test
		void validConfigurationShowsItsTarget() throws CoreException {
			when(configuration.getAttribute(eq(JSUnitLaunchConfigurationDelegate.LAUNCH_CONFIG_INSTANCE), anyString()))
					.thenReturn("1|sol|mod");
			assertTrue(tab.isValid(configuration));
			tab.initializeFrom(configuration);
			verify(tab.textArea).setText("sol Module=mod");
		}

		@Test
		void unreadableConfigurationIsLoggedAndConsideredValid() throws CoreException {
			CoreException failure = new CoreException(Status.error("unreadable"));
			when(configuration.getAttribute("servoy.jsunit.launchconfig.invalid", false)).thenThrow(failure);
			when(configuration.getAttribute(eq(JSUnitLaunchConfigurationDelegate.LAUNCH_CONFIG_INSTANCE), anyString()))
					.thenThrow(failure);
			try (MockedStatic<ServoyLog> log = mockStatic(ServoyLog.class)) {
				assertTrue(tab.isValid(configuration));
				tab.initializeFrom(configuration);
				log.verify(() -> ServoyLog.logError(failure), org.mockito.Mockito.times(3));
			}
			verify(tab.textArea, never()).setText(anyString());
		}

		@Test
		void tabGroupHasTheJSUnitTab() {
			JSUnitLaunchConfigurationTabGroup group = new JSUnitLaunchConfigurationTabGroup();
			group.createTabs(mock(ILaunchConfigurationDialog.class), "run");
			assertEquals(1, group.getTabs().length);
			assertInstanceOf(JSUnitMainLaunchConfigurationTab.class, group.getTabs()[0]);
		}

		@Test
		void performApplyChangesNothing() {
			ILaunchConfigurationWorkingCopy workingCopy = mock(ILaunchConfigurationWorkingCopy.class);
			tab.performApply(workingCopy);
			org.mockito.Mockito.verifyNoInteractions(workingCopy);
		}
	}
}
