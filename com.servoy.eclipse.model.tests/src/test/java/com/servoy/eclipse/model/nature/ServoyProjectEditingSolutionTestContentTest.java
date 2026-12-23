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

package com.servoy.eclipse.model.nature;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.model.tests.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.util.PersistHelper;

/**
 * SVY-21490 (spec open question "does the editing copy keep the markers"): the
 * editing solution of a {@link ServoyProject} and the editing copies of its
 * forms carry the test markers of the real solution. The solutions are real
 * persists, the developer repository is a mock.
 */
class ServoyProjectEditingSolutionTestContentTest {
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private ServoyProject servoyProject;

	@BeforeEach
	void setUp() throws Exception {
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		solution.createNewForm(VALIDATOR, null, "pf", null, true, new Dimension(100, 100));
		Form testForm = solution.createNewForm(VALIDATOR, null, "tf", null, true, new Dimension(100, 100));
		testForm.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);
		solution.createNewGlobalScriptMethod(VALIDATOR, "x", "testFoo");
		solution.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, new String[] { "x" });
		EclipseRepository developerRepository = mock(EclipseRepository.class);
		when(ApplicationServerRegistry.get().getDeveloperRepository()).thenReturn(developerRepository);
		doReturn(solution).when(developerRepository).getActiveRootObject("sol", IRepository.SOLUTIONS);
		servoyProject = new ServoyProject();
		servoyProject.setProject(fixture.workspace().project("sol"));
	}

	@AfterEach
	void tearDown() {
		fixture.close();
	}

	@Test
	@DisplayName("the editing solution has the test scope names and the editing copy of a test form is a test form")
	void editingCopyKeepsMarkers() {
		Solution editing = servoyProject.getEditingSolution();

		Form editingTestForm = editing.getForm("tf");
		assertNotSame(solution.getForm("tf"), editingTestForm);
		assertArrayEquals(new String[] { "x" }, editing.getRuntimeProperty(Solution.TEST_SCOPE_NAMES));
		assertEquals(Boolean.TRUE, editingTestForm.getRuntimeProperty(Form.TEST_FORM));
		assertEquals(Boolean.TRUE, Boolean.valueOf(PersistHelper.isTestScope(editing, "x")));
		assertNull(editing.getForm("pf").getRuntimeProperty(Form.TEST_FORM), "a production form stays production");
	}

	@Test
	@DisplayName("a test form that is added later to the real solution is copied to the editing solution as a test form")
	void addedTestFormKeepsMarker() throws Exception {
		Solution editing = servoyProject.getEditingSolution();
		Form added = solution.createNewForm(VALIDATOR, null, "tf2", null, true, new Dimension(100, 100));
		added.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);

		servoyProject.updateEditingPersist(added, false);

		assertEquals(Boolean.TRUE, editing.getForm("tf2").getRuntimeProperty(Form.TEST_FORM));
	}

	@Test
	@DisplayName("updating a test form in the editing solution keeps it a test form, and clearing the marker on the real form clears the copy")
	void updatedFormFollowsMarker() throws Exception {
		Solution editing = servoyProject.getEditingSolution();
		Form real = solution.getForm("tf");
		real.setStyleName("changed");

		servoyProject.updateEditingPersist(real, false);
		assertEquals(Boolean.TRUE, editing.getForm("tf").getRuntimeProperty(Form.TEST_FORM));

		real.setRuntimeProperty(Form.TEST_FORM, null);
		servoyProject.updateEditingPersist(real, false);
		assertNull(editing.getForm("tf").getRuntimeProperty(Form.TEST_FORM));
	}

	@Test
	@DisplayName("a solution without test scope names gives an editing solution without them")
	void noTestScopeNames() throws Exception {
		solution.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, null);

		assertNull(servoyProject.getEditingSolution().getRuntimeProperty(Solution.TEST_SCOPE_NAMES));
	}
}
