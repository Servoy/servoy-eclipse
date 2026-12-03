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

package com.servoy.eclipse.model.tests.plainjunit.builder;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.DeveloperFlattenedSolution;
import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.ValueList;

/**
 * The solution wide duplicate checks of {@link ServoyBuilder} (names and uuids): they read the duplicate maps of the developer flattened
 * solution (mocked here, the index itself is covered by DeveloperPersistIndexDuplicateUUIDTest) and mark every persist that is in a duplicate.
 */
class ServoyBuilderDuplicatesTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private Solution other;
	private DeveloperFlattenedSolution flattenedSolution;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		other = fixture.newSolution("other");
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		IProject workspaceProject = fixture.workspace().project("sol");
		ServoyProject project = mock(ServoyProject.class);
		when(project.getProject()).thenReturn(workspaceProject);
		when(model.getActiveProject()).thenReturn(project);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { project });
		flattenedSolution = mock(DeveloperFlattenedSolution.class);
		when(model.getFlattenedSolution()).thenReturn(flattenedSolution);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> messages()
	{
		return fixture.workspace().messages();
	}

	@Test
	@DisplayName("two forms, relations and valuelists with the same name are each marked as a duplicate entity")
	void duplicateNames() throws Exception
	{
		Form form1 = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		Form form2 = other.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		Relation relation1 = solution.createNewRelation(VALIDATOR, "rel", "db:/srv/a", "db:/srv/b", com.servoy.base.query.IQueryConstants.INNER_JOIN);
		Relation relation2 = other.createNewRelation(VALIDATOR, "rel", "db:/srv/a", "db:/srv/b", com.servoy.base.query.IQueryConstants.INNER_JOIN);
		ValueList list1 = solution.createNewValueList(VALIDATOR, "vl");
		ValueList list2 = other.createNewValueList(VALIDATOR, "vl");
		Map<String, Map<String, List<IPersist>>> duplicates = new java.util.LinkedHashMap<>();
		duplicates.put("f1", Map.of("forms", List.of(form1, form2)));
		duplicates.put("rel", Map.of("relations", List.of(relation1, relation2)));
		duplicates.put("vl", Map.of("valuelists", List.of(list1, list2)));
		doReturn(duplicates).when(flattenedSolution).getDuplicateNamesList();

		ServoyBuilder.checkPersistDuplicateName();

		List<String> messages = messages();
		assertAll(() -> assertEquals(6, messages.size(), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.DuplicateEntityFound.fill("form", "f1", "sol").getText())),
			() -> assertTrue(messages.contains(MarkerMessages.DuplicateEntityFound.fill("form", "f1", "other").getText())),
			() -> assertTrue(messages.contains(MarkerMessages.DuplicateEntityFound.fill("relation", "rel", "sol").getText())),
			() -> assertTrue(messages.contains(MarkerMessages.DuplicateEntityFound.fill("valuelist", "vl", "other").getText())));
	}

	@Test
	@DisplayName("a name that is used only once is not a duplicate")
	void singleName() throws Exception
	{
		Form form1 = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		doReturn(Map.of("f1", Map.of("forms", List.of(form1)))).when(flattenedSolution).getDuplicateNamesList();

		ServoyBuilder.checkPersistDuplicateName();

		assertEquals(List.of(), messages());
	}

	@Test
	@DisplayName("two persists with the same uuid are each marked, naming the other one")
	void duplicateUuids() throws Exception
	{
		Form form1 = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		Form form2 = other.createNewForm(VALIDATOR, null, "f2", null, true, new Dimension(100, 100));
		doReturn(Map.of(form1.getUUID(), List.<IPersist> of(form1, form2))).when(flattenedSolution).getDuplicateUUIDList();

		ServoyBuilder.checkPersistDuplicateUUID();

		List<String> messages = messages();
		assertAll(() -> assertEquals(2, messages.size(), messages.toString()),
			() -> assertTrue(messages.get(0).startsWith("UUID duplicate found \"" + form1.getUUID() + "\""), messages.get(0)),
			() -> assertTrue(messages.stream().anyMatch(m -> m.contains("sol/forms/f1.frm")), messages.toString()),
			() -> assertTrue(messages.stream().anyMatch(m -> m.contains("other/forms/f2.frm")), messages.toString()));
	}

	@Test
	@DisplayName("without duplicates in the index there are no uuid markers")
	void noDuplicateUuids() throws Exception
	{
		doReturn(Map.of()).when(flattenedSolution).getDuplicateUUIDList();

		ServoyBuilder.checkPersistDuplicateUUID();

		assertEquals(List.of(), messages());
	}

	@Test
	@DisplayName("a global scope file with the name of a scope of another solution is reported on both files")
	void duplicateScope() throws Exception
	{
		IServoyModel model = ModelTestAccess.currentModel();
		IProject workspaceProject = fixture.workspace().project("sol");
		when(model.isSolutionActive("sol")).thenReturn(Boolean.TRUE);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getServoyProject("sol")).thenReturn(servoyProject);
		doReturn(List.of(new com.servoy.j2db.util.Pair<String, com.servoy.j2db.persistence.IRootObject>("shared", other))).when(flattenedSolution).getAllScopes();
		org.eclipse.core.resources.IFile script = fixture.workspace().file("/sol/shared.js");
		when(script.getProject()).thenReturn(workspaceProject);
		when(script.getParent()).thenReturn(workspaceProject);
		org.eclipse.core.resources.IWorkspace workspace = org.eclipse.core.resources.ResourcesPlugin.getWorkspace();
		when(script.getWorkspace()).thenReturn(workspace);

		ServoyBuilder.checkDuplicateScopes(script);

		assertAll(() -> assertTrue(messages().contains(MarkerMessages.DuplicateScopeFound.fill("shared", "other").getText()), messages().toString()),
			() -> assertTrue(messages().contains(MarkerMessages.DuplicateScopeFound.fill("shared", "sol").getText()), messages().toString()));
	}

	@Test
	@DisplayName("the globals scope, and a scope of a solution that is not active, are never reported as duplicate")
	void duplicateScopeIgnored() throws Exception
	{
		IServoyModel model = ModelTestAccess.currentModel();
		IProject workspaceProject = fixture.workspace().project("sol");
		doReturn(List.of(new com.servoy.j2db.util.Pair<String, com.servoy.j2db.persistence.IRootObject>("globals", other))).when(flattenedSolution).getAllScopes();
		org.eclipse.core.resources.IFile globals = fixture.workspace().file("/sol/globals.js");
		when(globals.getProject()).thenReturn(workspaceProject);
		when(globals.getParent()).thenReturn(workspaceProject);

		when(model.isSolutionActive("sol")).thenReturn(Boolean.FALSE);
		ServoyBuilder.checkDuplicateScopes(globals);
		when(model.isSolutionActive("sol")).thenReturn(Boolean.TRUE);
		ServoyBuilder.checkDuplicateScopes(globals);

		assertEquals(List.of(), messages());
	}
}
