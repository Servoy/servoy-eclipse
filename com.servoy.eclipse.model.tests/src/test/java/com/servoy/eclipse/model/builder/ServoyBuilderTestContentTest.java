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

package com.servoy.eclipse.model.builder;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.utils.WorkspaceMarkers.RecordedMarker;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

/**
 * SVY-21490: the builder checks for test content:
 * {@link ServoyBuilderUtils#checkTestReference} (production content that
 * references test content) and
 * {@link ServoyBuilder#checkDuplicateScopes(IFile)} for a test scope with the
 * name of a root scope. Real persists from {@link RepositoryFixture}, the
 * workspace and the model are mocks; severities come from the fixture's
 * preferences.
 */
class ServoyBuilderTestContentTest {
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private IServoyModel model;
	private Solution solution;
	private Form prodForm;
	private Form testForm;
	private ScriptMethod prodFormMethod;
	private ScriptMethod testFormMethod;
	private ScriptMethod testScopeMethod;
	private ScriptMethod prodScopeMethod;
	private GraphicalComponent prodButton;
	private IFile markerResource;

	@BeforeEach
	void setUp() throws Exception {
		fixture = new RepositoryFixture();
		model = ModelTestAccess.currentModel();
		ServoyProject active = mock(ServoyProject.class);
		when(active.getProject()).thenReturn(mock(IProject.class));
		when(model.getActiveProject()).thenReturn(active);
		solution = fixture.newSolution("sol");
		prodForm = solution.createNewForm(VALIDATOR, null, "pf", null, true, new Dimension(100, 100));
		prodFormMethod = prodForm.createNewScriptMethod(VALIDATOR, "onShow");
		prodButton = prodForm.createNewGraphicalComponent(new java.awt.Point(0, 0));
		testForm = solution.createNewForm(VALIDATOR, null, "tf", null, true, new Dimension(100, 100));
		testFormMethod = testForm.createNewScriptMethod(VALIDATOR, "testForm");
		testForm.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);
		testScopeMethod = solution.createNewGlobalScriptMethod(VALIDATOR, "x", "testFoo");
		prodScopeMethod = solution.createNewGlobalScriptMethod(VALIDATOR, "y", "helper");
		solution.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, new String[] { "x" });
		markerResource = fixture.workspace().file("/sol/forms/pf.frm");
	}

	@AfterEach
	void tearDown() {
		fixture.close();
	}

	private List<RecordedMarker> markers() {
		return fixture.workspace().markers();
	}

	private RecordedMarker single() {
		assertEquals(1, markers().size(), () -> "expected exactly one marker, got " + fixture.workspace().messages());
		return markers().get(0);
	}

	@Nested
	@DisplayName("checkTestReference")
	class TestReference {
		@Test
		@DisplayName("a production form that references a test form gets the warning, on the file of the production form")
		void productionToTestForm() {
			assertTrue(ServoyBuilderUtils.checkTestReference(markerResource, testForm, prodForm));

			RecordedMarker marker = single();
			assertAll(
					() -> assertEquals(ServoyBuilder.TEST_CONTENT_REFERENCED_FROM_PRODUCTION_MARKER_TYPE,
							marker.type()),
					() -> assertEquals(MarkerMessages.TestContentReferencedFromProduction.fill("tf", "pf").getText(),
							marker.message()),
					() -> assertEquals(Integer.valueOf(IMarker.SEVERITY_WARNING), marker.severity()),
					() -> assertEquals("sol/forms/pf.frm", marker.path()));
		}

		@Test
		@DisplayName("a production element that references a method of a test scope or of a test form names scope or form and the referencing form")
		void productionToTestMethods() {
			assertTrue(ServoyBuilderUtils.checkTestReference(markerResource, testScopeMethod, prodButton));
			assertTrue(ServoyBuilderUtils.checkTestReference(markerResource, testFormMethod, prodForm));

			assertEquals(
					List.of(MarkerMessages.TestContentReferencedFromProduction.fill("x.testFoo", "pf").getText(),
							MarkerMessages.TestContentReferencedFromProduction.fill("tf.testForm", "pf").getText()),
					fixture.workspace().messages());
		}

		@Test
		@DisplayName("test content may reference anything, production content may reference production content: no marker")
		void noMarker() {
			assertAll(
					() -> assertFalse(ServoyBuilderUtils.checkTestReference(markerResource, testScopeMethod, testForm),
							"test -> test"),
					() -> assertFalse(
							ServoyBuilderUtils.checkTestReference(markerResource, testFormMethod, testFormMethod),
							"test form -> its method"),
					() -> assertFalse(ServoyBuilderUtils.checkTestReference(markerResource, prodScopeMethod, testForm),
							"test -> production"),
					() -> assertFalse(ServoyBuilderUtils.checkTestReference(markerResource, prodFormMethod, prodButton),
							"production -> production"),
					() -> assertFalse(ServoyBuilderUtils.checkTestReference(markerResource, prodForm, solution),
							"solution -> production form"));
			assertEquals(List.of(), markers());
		}

		@Test
		@DisplayName("a reference that was not found, no referencing persist or no resource gives no marker")
		void nulls() {
			assertAll(() -> assertFalse(ServoyBuilderUtils.checkTestReference(markerResource, null, prodForm)),
					() -> assertFalse(ServoyBuilderUtils.checkTestReference(markerResource, testForm, null)),
					() -> assertFalse(ServoyBuilderUtils.checkTestReference(null, testForm, prodForm)));
			assertEquals(List.of(), markers());
		}

		@Test
		@DisplayName("the first form of the solution that is a test form is reported with the solution name")
		void solutionFirstForm() {
			assertTrue(ServoyBuilderUtils.checkTestReference(markerResource, testForm, solution));

			assertEquals(MarkerMessages.TestContentReferencedFromProduction.fill("tf", "sol").getText(),
					single().message());
		}

		@Test
		@DisplayName("a production form that extends a test form is an error by default")
		void extendsDefaultsToError() {
			assertTrue(ServoyBuilderUtils.checkTestReference(markerResource, testForm, prodForm,
					ServoyBuilder.TEST_CONTENT_EXTENDED_BY_PRODUCTION));

			RecordedMarker marker = single();
			assertAll(
					() -> assertEquals(ServoyBuilder.TEST_CONTENT_REFERENCED_FROM_PRODUCTION_MARKER_TYPE,
							marker.type()),
					() -> assertEquals(Integer.valueOf(IMarker.SEVERITY_ERROR), marker.severity()));
		}

		@Test
		@DisplayName("the reference and the extends severity have their own preference keys: changing one leaves the other at its default")
		void separatePreferences() {
			assertEquals("testContentReferencedFromProduction",
					ServoyBuilder.TEST_CONTENT_REFERENCED_FROM_PRODUCTION.getLeft());
			assertEquals("testContentExtendedByProduction",
					ServoyBuilder.TEST_CONTENT_EXTENDED_BY_PRODUCTION.getLeft());

			fixture.preferences().set("testContentReferencedFromProduction", "ERROR");
			ServoyBuilderUtils.checkTestReference(markerResource, testForm, prodForm);
			ServoyBuilderUtils.checkTestReference(markerResource, testForm, prodForm,
					ServoyBuilder.TEST_CONTENT_EXTENDED_BY_PRODUCTION);
			fixture.preferences().set("testContentReferencedFromProduction", "WARNING");
			fixture.preferences().set("testContentExtendedByProduction", "WARNING");
			ServoyBuilderUtils.checkTestReference(markerResource, testForm, prodForm,
					ServoyBuilder.TEST_CONTENT_EXTENDED_BY_PRODUCTION);

			assertEquals(
					List.of(Integer.valueOf(IMarker.SEVERITY_ERROR), Integer.valueOf(IMarker.SEVERITY_ERROR),
							Integer.valueOf(IMarker.SEVERITY_WARNING)),
					markers().stream().map(RecordedMarker::severity).toList());
		}

		@Test
		@DisplayName("with the severity set to ignore the reference is still found but no marker is created")
		void ignored() {
			fixture.preferences().set("testContentReferencedFromProduction", "IGNORE");

			assertTrue(ServoyBuilderUtils.checkTestReference(markerResource, testForm, prodForm));

			assertEquals(List.of(), markers());
		}
	}

	@Nested
	@DisplayName("checkDuplicateScopes with a tests folder")
	class DuplicateScopes {
		private IProject project;
		private IFile rootX;
		private IFile testsX;
		private FlattenedSolution flattened;

		@BeforeEach
		void setUp() {
			project = fixture.workspace().project("sol");
			when(Boolean.valueOf(model.isSolutionActive("sol"))).thenReturn(Boolean.TRUE);
			ServoyProject servoyProject = mock(ServoyProject.class);
			when(servoyProject.getSolution()).thenReturn(solution);
			when(model.getServoyProject("sol")).thenReturn(servoyProject);
			flattened = mock(FlattenedSolution.class);
			doReturn(List.of()).when(flattened).getAllScopes();
			when(model.getFlattenedSolution()).thenReturn(flattened);
			IFolder tests = mock(IFolder.class);
			when(tests.getName()).thenReturn("tests");
			when(tests.getParent()).thenReturn(project);
			rootX = scriptFile("/sol/x.js", project);
			testsX = scriptFile("/sol/tests/x.js", tests);
			when(project.getFile("x.js")).thenReturn(rootX);
			when(project.getFile("tests/x.js")).thenReturn(testsX);
		}

		private IFile scriptFile(String path, org.eclipse.core.resources.IContainer parent) {
			IFile file = fixture.workspace().file(path);
			when(file.getProject()).thenReturn(project);
			when(file.getParent()).thenReturn(parent);
			org.eclipse.core.resources.IWorkspace workspace = ResourcesPlugin.getWorkspace();
			when(file.getWorkspace()).thenReturn(workspace);
			return file;
		}

		@Test
		@DisplayName("tests/x.js next to a root x.js puts the duplicate scope error on both files")
		void clashMarksBothFiles() throws Exception {
			ServoyBuilder.checkDuplicateScopes(testsX);

			String message = MarkerMessages.DuplicateScopeFound.fill("x", "sol").getText();
			assertAll(() -> assertEquals(2, markers().size(), fixture.workspace().messages().toString()),
					() -> assertEquals(List.of("/sol/tests/x.js", "/sol/x.js"),
							markers().stream().map(RecordedMarker::path).toList()),
					() -> assertTrue(markers().stream()
							.allMatch(m -> message.equals(m.message())
									&& Integer.valueOf(IMarker.SEVERITY_ERROR).equals(m.severity()))),
					() -> assertTrue(markers().stream()
							.allMatch(m -> ServoyBuilder.DUPLICATE_SCOPE_NAME_MARKER_TYPE.equals(m.type()))));
			verify(rootX).deleteMarkers(eq(ServoyBuilder.DUPLICATE_SCOPE_NAME_MARKER_TYPE), anyBoolean(), anyInt());
		}

		@Test
		@DisplayName("the root x.js is checked the same way: both files are marked")
		void clashFromRootFile() throws Exception {
			ServoyBuilder.checkDuplicateScopes(rootX);

			assertEquals(List.of("/sol/x.js", "/sol/tests/x.js"),
					markers().stream().map(RecordedMarker::path).toList());
		}

		@Test
		@DisplayName("a test scope without a root file of the same name is no duplicate")
		void noClash() {
			when(Boolean.valueOf(rootX.exists())).thenReturn(Boolean.FALSE);

			ServoyBuilder.checkDuplicateScopes(testsX);

			assertEquals(List.of(), markers());
		}

		@Test
		@DisplayName("when the root x.js is deleted the duplicate marker of tests/x.js is cleared and not added again")
		void deletedFileClearsCounterpart() throws Exception {
			when(Boolean.valueOf(rootX.exists())).thenReturn(Boolean.FALSE);

			ServoyBuilder.checkDuplicateScopes(rootX);

			assertEquals(List.of(), markers());
			verify(testsX).deleteMarkers(eq(ServoyBuilder.DUPLICATE_SCOPE_NAME_MARKER_TYPE), anyBoolean(), anyInt());
		}

		@Test
		@DisplayName("a test scope of a module with the same name is marked on the module's tests/<scope>.js file")
		void moduleTestScopeFile() throws Exception {
			when(Boolean.valueOf(testsX.exists())).thenReturn(Boolean.FALSE);
			Solution module = fixture.newSolution("mod");
			module.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, new String[] { "x" });
			doReturn(List.of(new Pair<String, IRootObject>("x", module))).when(flattened).getAllScopes();

			ServoyBuilder.checkDuplicateScopes(rootX);

			assertAll(
					() -> assertEquals(List.of("/sol/x.js", "mod/tests/x.js"),
							markers().stream().map(RecordedMarker::path).toList()),
					() -> assertEquals(MarkerMessages.DuplicateScopeFound.fill("x", "mod").getText(),
							markers().get(0).message()));
		}
	}
}
