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
package com.servoy.eclipse.jsunit.scriptunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtension;
import org.eclipse.core.runtime.IExtensionPoint;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.ui.DebugUITools;
import org.eclipse.dltk.core.IMethod;
import org.eclipse.dltk.core.IScriptProject;
import org.eclipse.dltk.core.ISourceModule;
import org.eclipse.dltk.core.ISourceRange;
import org.eclipse.dltk.core.ModelException;
import org.eclipse.dltk.internal.ui.editor.EditorUtility;
import org.eclipse.dltk.testing.ITestElementResolver;
import org.eclipse.dltk.testing.TestElementResolution;
import org.eclipse.dltk.testing.model.ITestCaseElement;
import org.eclipse.dltk.testing.model.ITestElement;
import org.eclipse.dltk.testing.model.ITestSuiteElement;
import org.eclipse.dltk.ui.DLTKUIPlugin;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.text.IDocument;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.texteditor.IDocumentProvider;
import org.eclipse.ui.texteditor.ITextEditor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.jsunit.Activator;
import com.servoy.eclipse.jsunit.launch.ITestLaunchConfigurationProvider;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.test.TestTarget;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link JSUnitTestRunnerUI} maps the elements of the Script Unit view
 * (solution / scope / form suites and their test cases) to script files and
 * methods, and re-runs them through the launch configuration providers.
 */
class JSUnitTestRunnerUITest {
	private final FlattenedSolution flattenedSolution = mock(FlattenedSolution.class);
	private final IWorkspace workspace = mock(IWorkspace.class, RETURNS_DEEP_STUBS);
	private final ISourceModule sourceModule = mock(ISourceModule.class);
	private final JSUnitTestingEngine engine = mock(JSUnitTestingEngine.class);
	private final IScriptProject project = mock(IScriptProject.class);
	private final Solution solution = mock(Solution.class);

	private MockedStatic<Platform> platform;
	private MockedStatic<ServoyModel> servoyModel;
	private MockedStatic<ServoyModelFinder> finder;
	private MockedStatic<DLTKUIPlugin> dltk;
	private MockedStatic<ServoyLog> log;
	private JSUnitTestRunnerUI ui;

	private ITestSuiteElement solutionSuite;
	private ITestSuiteElement scopesSuite;
	private ITestSuiteElement globalsSuite;
	private ITestSuiteElement formSuite;
	private ITestCaseElement scopeTest;
	private ITestCaseElement formTest;

	@BeforeEach
	void setUp() {
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		doReturn(flattenedSolution).when(model).getFlattenedSolution();
		ServoyModelManager.setModelForTests(model);

		doReturn("sol").when(solution).getName();
		ServoyProject activeProject = mock(ServoyProject.class);
		doReturn(solution).when(activeProject).getSolution();
		FlattenedSolution editing = mock(FlattenedSolution.class);
		doReturn(solution).when(editing).getSolution();
		doReturn(editing).when(activeProject).getEditingFlattenedSolution();
		IServoyModel finderModel = mock(IServoyModel.class);
		doReturn(activeProject).when(finderModel).getActiveProject();
		finder = mockStatic(ServoyModelFinder.class);
		finder.when(ServoyModelFinder::getServoyModel).thenReturn(finderModel);

		platform = mockStatic(Platform.class);
		platform.when(Platform::getOS).thenReturn(Platform.OS_WIN32);
		servoyModel = mockStatic(ServoyModel.class);
		servoyModel.when(ServoyModel::getWorkspace).thenReturn(workspace);
		dltk = mockStatic(DLTKUIPlugin.class);
		dltk.when(() -> DLTKUIPlugin.getEditorInputModelElement(any(FileEditorInput.class))).thenReturn(sourceModule);
		log = mockStatic(ServoyLog.class);

		ui = new JSUnitTestRunnerUI(engine, project);

		solutionSuite = suite("Solution 'sol' tests", null);
		scopesSuite = suite("Scope tests", solutionSuite);
		globalsSuite = suite("globals", scopesSuite);
		formSuite = suite("Form 'f1' tests", solutionSuite);
		scopeTest = testCase("testA", globalsSuite);
		formTest = testCase("testB", formSuite);
	}

	@AfterEach
	void tearDown() {
		log.close();
		dltk.close();
		servoyModel.close();
		platform.close();
		finder.close();
		ServoyModelManager.setModelForTests(null);
	}

	private static ITestSuiteElement suite(String name, ITestSuiteElement parent) {
		ITestSuiteElement suite = mock(ITestSuiteElement.class);
		when(suite.getSuiteTypeName()).thenReturn(name);
		when(suite.getParentContainer()).thenReturn(parent);
		return suite;
	}

	private static ITestCaseElement testCase(String name, ITestSuiteElement parent) {
		ITestCaseElement testCase = mock(ITestCaseElement.class);
		when(testCase.getTestName()).thenReturn(name);
		when(testCase.getParentContainer()).thenReturn(parent);
		return testCase;
	}

	private IFile fileAt(String path) {
		IFile file = mock(IFile.class);
		when(workspace.getRoot().getFile(new Path(path))).thenReturn(file);
		return file;
	}

	@Nested
	class Resolve {
		@Test
		void formSuiteResolvesToTheFormScriptFile() {
			fileAt("sol/forms/f1.js");

			TestElementResolution resolution = ui.resolveElement(formSuite);

			assertSame(sourceModule, resolution.getElement());
			assertNull(resolution.getRange());
			verify(workspace.getRoot()).getFile(new Path("sol/forms/f1.js"));
		}

		@Test
		void scopeSuiteResolvesToTheScopeScriptFile() {
			fileAt("sol/globals.js");

			assertSame(sourceModule, ui.resolveElement(globalsSuite).getElement());
			verify(workspace.getRoot()).getFile(new Path("sol/globals.js"));
		}

		@Test
		void solutionSuiteAndScopesGroupAreNotResolved() {
			assertNull(ui.resolveElement(solutionSuite));
			assertNull(ui.resolveElement(scopesSuite));
			assertNull(ui.resolveElement(mock(ITestElement.class)));
		}

		@Test
		void formTestResolvesToTheMethodAndItsRange() throws Exception {
			fileAt("sol/forms/f1.js");
			IMethod method = mock(IMethod.class);
			ISourceRange range = mock(ISourceRange.class);
			when(sourceModule.getMethod("testB")).thenReturn(method);
			when(method.getSourceRange()).thenReturn(range);

			TestElementResolution resolution = ui.resolveElement(formTest);

			assertSame(method, resolution.getElement());
			assertSame(range, resolution.getRange());
			verify(workspace.getRoot()).getFile(new Path("sol/forms/f1.js"));
		}

		@Test
		void scopeTestResolvesToTheMethodInTheScopeFile() throws Exception {
			fileAt("sol/globals.js");
			IMethod method = mock(IMethod.class);
			when(sourceModule.getMethod("testA")).thenReturn(method);

			assertSame(method, ui.resolveElement(scopeTest).getElement());
			verify(workspace.getRoot()).getFile(new Path("sol/globals.js"));
		}

		@Test
		void methodWithoutSourceRangeIsLoggedAndNotResolved() throws Exception {
			fileAt("sol/globals.js");
			IMethod method = mock(IMethod.class);
			ModelException failure = new ModelException(new CoreException(Status.error("no range")));
			when(sourceModule.getMethod("testA")).thenReturn(method);
			when(method.getSourceRange()).thenThrow(failure);

			assertNull(ui.resolveElement(scopeTest));
			log.verify(() -> ServoyLog.logError(failure));
		}

		@Test
		void systemInitFailedTestIsNotResolved() {
			assertNull(ui.resolveElement(testCase("testSystemInitFailed", formSuite)));
			dltk.verify(() -> DLTKUIPlugin.getEditorInputModelElement(any()), never());
		}
	}

	/**
	 * SVY-21490: a failure of a test form or a test scope opens its file in the
	 * tests folder; production forms and scopes, and unknown ones, keep the old
	 * path.
	 */
	@Nested
	class TestsFolder {
		private ITestSuiteElement testScopeSuite;
		private ITestCaseElement testScopeTest;

		@BeforeEach
		void setUp() {
			testScopeSuite = suite("mytests", scopesSuite);
			testScopeTest = testCase("testC", testScopeSuite);
			doReturn(new String[] { "mytests" }).when(solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
		}

		private Form testForm(String name) {
			Form form = mock(Form.class);
			doReturn(name).when(form).getName();
			doReturn(Boolean.TRUE).when(form).getRuntimeProperty(Form.TEST_FORM);
			doReturn(form).when(flattenedSolution).getForm(name);
			return form;
		}

		@Test
		void testFormSuiteAndTestOpenTheFileInTestsForms() throws Exception {
			Form form = testForm("f1");
			try (MockedStatic<SolutionSerializer> serializer = mockStatic(SolutionSerializer.class)) {
				serializer.when(() -> SolutionSerializer.getScriptPath(form, false))
						.thenReturn("sol/tests/forms/f1.js");
				fileAt("sol/tests/forms/f1.js");
				IMethod method = mock(IMethod.class);
				when(sourceModule.getMethod("testB")).thenReturn(method);

				assertSame(sourceModule, ui.resolveElement(formSuite).getElement());
				assertSame(method, ui.resolveElement(formTest).getElement());
			}
			verify(workspace.getRoot(), org.mockito.Mockito.times(2)).getFile(new Path("sol/tests/forms/f1.js"));
			verify(workspace.getRoot(), never()).getFile(new Path("sol/forms/f1.js"));
		}

		@Test
		void testScopeSuiteAndTestOpenTheFileInTests() throws Exception {
			fileAt("sol/tests/mytests.js");
			IMethod method = mock(IMethod.class);
			when(sourceModule.getMethod("testC")).thenReturn(method);

			assertSame(sourceModule, ui.resolveElement(testScopeSuite).getElement());
			assertSame(method, ui.resolveElement(testScopeTest).getElement());
			verify(workspace.getRoot(), org.mockito.Mockito.times(2)).getFile(new Path("sol/tests/mytests.js"));
			verify(workspace.getRoot(), never()).getFile(new Path("sol/mytests.js"));
		}

		@Test
		void productionAndUnknownFormsAndScopesKeepTheOldPath() throws Exception {
			Form production = mock(Form.class);
			doReturn(production).when(flattenedSolution).getForm("f1");
			fileAt("sol/forms/f1.js");
			fileAt("sol/globals.js");
			ITestSuiteElement unknownForm = suite("Form 'gone' tests", solutionSuite);
			fileAt("sol/forms/gone.js");

			ui.resolveElement(formSuite);
			ui.resolveElement(globalsSuite);
			ui.resolveElement(unknownForm);

			verify(workspace.getRoot()).getFile(new Path("sol/forms/f1.js"));
			verify(workspace.getRoot()).getFile(new Path("sol/globals.js"));
			verify(workspace.getRoot()).getFile(new Path("sol/forms/gone.js"));
		}
	}

	@Nested
	class StackFrames {
		@Test
		void stackFrameLineOpensTheFileAtThatLine() throws Exception {
			assertTrue(ui.isStackFrame("C:/ws/sol/globals.js.method(file:7)"));
			IAction action = ui.createOpenEditorAction("C:/ws/sol/globals.js.method(file:7)");

			IFile file = mock(IFile.class);
			when(workspace.getRoot().getFileForLocation(new Path("C:/ws/sol/globals.js"))).thenReturn(file);
			ITextEditor editor = mock(ITextEditor.class);
			IDocumentProvider provider = mock(IDocumentProvider.class);
			IEditorInput input = mock(IEditorInput.class);
			IDocument document = mock(IDocument.class);
			when(editor.getDocumentProvider()).thenReturn(provider);
			when(editor.getEditorInput()).thenReturn(input);
			when(provider.getDocument(input)).thenReturn(document);
			when(document.getLineOffset(6)).thenReturn(120);
			when(document.getLineLength(6)).thenReturn(15);
			try (MockedStatic<EditorUtility> editors = mockStatic(EditorUtility.class)) {
				editors.when(() -> EditorUtility.openInEditor(file, true)).thenReturn(editor);
				action.run();
			}

			verify(editor).selectAndReveal(120, 15);
		}

		@Test
		void otherLinesAreNoStackFrames() {
			assertFalse(ui.isStackFrame("TypeError: bad type"));
			assertNull(ui.createOpenEditorAction("TypeError: bad type"));
		}

		@Test
		void filterStackTraceKeepsEveryLine() {
			String nl = System.lineSeparator();
			assertEquals("Error: x" + nl + "\tat C:/a.js.method(file:3)" + nl + "plain line" + nl,
					ui.filterStackTrace("Error: x\n\tat C:/a.js.method(file:3)\nplain line"));
			assertEquals("", ui.filterStackTrace(""));
			assertFalse(ui.canFilterStack());
		}
	}

	@Nested
	class Basics {
		@Test
		void exposesItsEngineProjectAndResolver() {
			when(engine.getName()).thenReturn("JSUnit");
			assertEquals("JSUnit", ui.getDisplayName());
			assertSame(engine, ui.getTestingEngine());
			assertSame(project, ui.getProject());
			assertSame(ui, ui.getAdapter(ITestElementResolver.class));
			assertNull(ui.getAdapter(String.class));
		}

		@Test
		void preferencesComeFromThePlugin() {
			Activator plugin = mock(Activator.class);
			IPreferenceStore store = mock(IPreferenceStore.class);
			doReturn(store).when(plugin).getPreferenceStore();
			try (MockedStatic<Activator> activator = mockStatic(Activator.class)) {
				activator.when(Activator::getDefault).thenReturn(plugin);
				assertSame(store, ui.getPreferenceStore());
			}
		}

		@Test
		void everyKnownSuiteAndEveryTestCanBeRerun() {
			assertTrue(ui.canRerun(formTest));
			assertTrue(ui.canRerun(scopeTest, "debug"));
			assertTrue(ui.canRerun(formSuite));
			assertTrue(ui.canRerun(globalsSuite));
			assertTrue(ui.canRerun(solutionSuite));
			assertFalse(ui.canRerun(scopesSuite));
			assertFalse(ui.canRerun(mock(ITestElement.class)));
		}
	}

	@Nested
	class Rerun {
		private final ILaunch launch = mock(ILaunch.class, RETURNS_DEEP_STUBS);
		private final IConfigurationElement element = mock(IConfigurationElement.class);
		private final ITestLaunchConfigurationProvider provider = mock(ITestLaunchConfigurationProvider.class);
		private final ILaunchConfiguration configuration = mock(ILaunchConfiguration.class, RETURNS_DEEP_STUBS);
		private MockedStatic<DebugUITools> debugUI;

		@BeforeEach
		void setUp() throws CoreException {
			when(launch.getLaunchConfiguration().getType().getIdentifier()).thenReturn("servoy.jsunit");
			IExtensionRegistry registry = mock(IExtensionRegistry.class);
			IExtensionPoint point = mock(IExtensionPoint.class);
			IExtension extension = mock(IExtension.class);
			platform.when(Platform::getExtensionRegistry).thenReturn(registry);
			when(registry.getExtensionPoint(JSUnitTestRunnerUI.LAUNCH_CONFIGURATION_FINDER_EXTENSION))
					.thenReturn(point);
			when(point.getExtensions()).thenReturn(new IExtension[] { extension });
			IConfigurationElement otherType = mock(IConfigurationElement.class);
			when(otherType.getAttribute("launchConfigurationID")).thenReturn("other.type");
			when(element.getAttribute("launchConfigurationID")).thenReturn("servoy.jsunit");
			when(extension.getConfigurationElements()).thenReturn(new IConfigurationElement[] { otherType, element });
			when(element.createExecutableExtension("class")).thenReturn(provider);
			when(configuration.getType().getSupportedModeCombinations())
					.thenReturn(Set.of(Set.of("run"), Set.of("debug")));
			debugUI = mockStatic(DebugUITools.class);
		}

		@AfterEach
		void tearDown() {
			debugUI.close();
		}

		private TestTarget rerunAndCaptureTarget(ITestElement element, String mode) throws CoreException {
			ArgumentCaptor<TestTarget> target = ArgumentCaptor.forClass(TestTarget.class);
			when(provider.findOrCreateLaunchConfiguration(target.capture(), eq(mode), eq("servoy.jsunit"), eq(launch)))
					.thenReturn(configuration);
			assertTrue(ui.rerunTest(launch, element, mode));
			return target.getValue();
		}

		@Test
		void formTestIsRelaunchedForItsMethodInTheRequestedMode() throws CoreException {
			Form form = mock(Form.class);
			ScriptMethod method = mock(ScriptMethod.class);
			doReturn(form).when(flattenedSolution).getForm("f1");
			doReturn(method).when(form).getScriptMethod("testB");

			TestTarget target = rerunAndCaptureTarget(formTest, "debug");

			assertSame(method, target.getTestMethodToTest());
			debugUI.verify(() -> DebugUITools.launch(configuration, "debug"));
		}

		@Test
		void scopeTestIsRelaunchedForItsScopeMethod() throws CoreException {
			ScriptMethod method = mock(ScriptMethod.class);
			doReturn(method).when(flattenedSolution).getScriptMethod("globals", "testA");

			assertSame(method, rerunAndCaptureTarget(scopeTest, "run").getTestMethodToTest());
			debugUI.verify(() -> DebugUITools.launch(configuration, "run"));
		}

		@Test
		void formSuiteIsRelaunchedForTheForm() throws CoreException {
			Form form = mock(Form.class);
			doReturn(form).when(flattenedSolution).getForm("f1");

			assertSame(form, rerunAndCaptureTarget(formSuite, "run").getFormToTest());
		}

		@Test
		void scopeSuiteIsRelaunchedForTheScopeOfItsSolution() throws CoreException {
			TestTarget target = rerunAndCaptureTarget(globalsSuite, "run");
			assertSame(solution, target.getGlobalScopeToTest().getLeft());
			assertEquals("globals", target.getGlobalScopeToTest().getRight());
		}

		@Test
		void solutionSuiteIsRelaunchedForTheSolution() throws CoreException {
			assertSame(solution, rerunAndCaptureTarget(solutionSuite, "run").getModuleToTest());
		}

		@Test
		void unsupportedModeFallsBackToASupportedOne() throws CoreException {
			when(configuration.getType().getSupportedModeCombinations()).thenReturn(Set.of(Set.of("run")));
			rerunAndCaptureTarget(solutionSuite, "profile");
			debugUI.verify(() -> DebugUITools.launch(configuration, "run"));
		}

		@Test
		void configurationWithoutModesIsLaunchedInTheRequestedMode() throws CoreException {
			when(configuration.getType().getSupportedModeCombinations()).thenReturn(Set.of());
			rerunAndCaptureTarget(solutionSuite, "profile");
			debugUI.verify(() -> DebugUITools.launch(configuration, "profile"));
		}

		@Test
		void noProviderConfigurationIsLogged() throws CoreException {
			CoreException failure = new CoreException(Status.error("cannot create"));
			when(element.createExecutableExtension("class")).thenThrow(failure);

			assertTrue(ui.rerunTest(launch, solutionSuite, "run"));

			log.verify(() -> ServoyLog.logError(failure));
			log.verify(() -> ServoyLog.logError(eq("Cannot find/create appropriate launch configuration for re-run."),
					isNull()));
			debugUI.verify(() -> DebugUITools.launch(any(), anyString()), never());
		}

		@Test
		void launchWithoutConfigurationIsLogged() throws CoreException {
			CoreException failure = new CoreException(new Status(IStatus.ERROR, "test", "gone"));
			ILaunch broken = mock(ILaunch.class);
			ILaunchConfiguration brokenConfiguration = mock(ILaunchConfiguration.class);
			doReturn(brokenConfiguration).when(broken).getLaunchConfiguration();
			doThrow(failure).when(brokenConfiguration).getType();

			assertTrue(ui.rerunTest(broken, solutionSuite, "run"));
			log.verify(() -> ServoyLog.logError(failure));
		}

		@Test
		void unknownElementIsNotRelaunched() throws CoreException {
			assertTrue(ui.rerunTest(launch, scopesSuite, "run"));
			verify(provider, never()).findOrCreateLaunchConfiguration(any(), anyString(), anyString(), any());
			debugUI.verify(() -> DebugUITools.launch(any(), anyString()), never());
		}
	}
}
