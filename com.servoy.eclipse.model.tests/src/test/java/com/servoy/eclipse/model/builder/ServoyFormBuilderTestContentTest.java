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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IDataSourceManager;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.utils.TestFlattenedSolution;
import com.servoy.eclipse.model.tests.utils.WorkspaceMarkers.RecordedMarker;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * SVY-21490: the call sites of {@link ServoyBuilderUtils#checkTestReference} in
 * {@link ServoyFormBuilder#addFormMarkers}: a production form that extends a
 * test form (error, key testContentExtendedByProduction) and a production form
 * whose onShow is a method of a test scope (warning, key
 * testContentReferencedFromProduction). Test forms may extend and reference
 * test content. Real persists from {@link RepositoryFixture} in a real
 * flattened solution; the model is a mock.
 */
class ServoyFormBuilderTestContentTest {
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private ServoyProject servoyProject;
	private Form testBase;
	private ScriptMethod testScopeMethod;

	@BeforeEach
	void setUp() throws Exception {
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		IProject project = fixture.workspace().project("sol");
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getActiveProject()).thenReturn(servoyProject);
		when(model.getDataSourceManager()).thenReturn(mock(IDataSourceManager.class));

		testBase = newForm("testBase");
		testBase.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);
		testScopeMethod = solution.createNewGlobalScriptMethod(VALIDATOR, "x", "testFoo");
		testScopeMethod.setDeclaration("function testFoo() {\n}");
		solution.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, new String[] { "x" });
	}

	@AfterEach
	void tearDown() {
		fixture.close();
	}

	private Form newForm(String name) throws Exception {
		return solution.createNewForm(VALIDATOR, null, name, null, true, new Dimension(300, 200));
	}

	/**
	 * Runs the form checks and gives the test content markers that were created.
	 */
	private List<RecordedMarker> testContentMarkers(Form form) throws Exception {
		TestFlattenedSolution flattened = new TestFlattenedSolution(solution);
		when(servoyProject.getEditingFlattenedSolution()).thenReturn(flattened);
		when(ModelTestAccess.currentModel().getFlattenedSolution()).thenReturn(flattened);
		ServoyFormBuilder.addFormMarkers(servoyProject, form, new HashSet<>(), new HashMap<>());
		return fixture.workspace().markers().stream()
				.filter(m -> ServoyBuilder.TEST_CONTENT_REFERENCED_FROM_PRODUCTION_MARKER_TYPE.equals(m.type()))
				.toList();
	}

	@Test
	@DisplayName("a production form that extends a test form gets the test content error")
	void productionExtendsTestForm() throws Exception {
		Form prod = newForm("prod");
		prod.setExtendsID(testBase.getUUID().toString());

		List<RecordedMarker> markers = testContentMarkers(prod);

		String message = MarkerMessages.TestContentReferencedFromProduction.fill("testBase", "prod").getText();
		assertEquals(1,
				markers.stream()
						.filter(m -> message.equals(m.message())
								&& Integer.valueOf(IMarker.SEVERITY_ERROR).equals(m.severity()))
						.count(),
				fixture.workspace().markers().toString());
	}

	@Test
	@DisplayName("a production form whose onShow is a method of a test scope gets the test content warning")
	void productionOnShowTestScopeMethod() throws Exception {
		Form prod = newForm("prod");
		prod.setOnShowMethodID(testScopeMethod.getUUID().toString());

		List<RecordedMarker> markers = testContentMarkers(prod);

		assertEquals(1, markers.size(), fixture.workspace().markers().toString());
		assertAll(
				() -> assertEquals(
						MarkerMessages.TestContentReferencedFromProduction.fill("x.testFoo", "prod").getText(),
						markers.get(0).message()),
				() -> assertEquals(Integer.valueOf(IMarker.SEVERITY_WARNING), markers.get(0).severity()));
	}

	@Test
	@DisplayName("a test form that extends a test form and uses a test scope method as onShow gets no test content marker")
	void testFormMayUseTestContent() throws Exception {
		Form test = newForm("testSub");
		test.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);
		test.setExtendsID(testBase.getUUID().toString());
		test.setOnShowMethodID(testScopeMethod.getUUID().toString());

		assertEquals(List.of(), testContentMarkers(test), fixture.workspace().markers().toString());
	}
}
