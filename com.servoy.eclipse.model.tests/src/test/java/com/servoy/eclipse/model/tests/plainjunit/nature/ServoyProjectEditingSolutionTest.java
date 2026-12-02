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

package com.servoy.eclipse.model.tests.plainjunit.nature;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.awt.Dimension;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;

/**
 * The editing solution of a {@link ServoyProject}: a working copy of the real solution that is updated from it and saved back through the
 * repository. The solutions and their copy are real persists (the real repository of the fixture creates the copy), only the developer repository
 * that the project asks for the solution and saves through is a mock.
 */
class ServoyProjectEditingSolutionTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private Form form;
	private EclipseRepository developerRepository;
	private ServoyProject servoyProject;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(300, 200));
		developerRepository = mock(EclipseRepository.class);
		when(ApplicationServerRegistry.get().getDeveloperRepository()).thenReturn(developerRepository);
		doReturn(solution).when(developerRepository).getActiveRootObject("sol", IRepository.SOLUTIONS);
		servoyProject = new ServoyProject();
		servoyProject.setProject(fixture.workspace().project("sol"));
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	@Test
	@DisplayName("the editing solution is a copy of the solution with the same content, created once")
	void editingSolutionIsACopy()
	{
		Solution editing = servoyProject.getEditingSolution();

		assertNotNull(editing);
		assertNotSame(solution, editing);
		assertEquals("sol", editing.getName());
		assertEquals(form.getUUID(), editing.getForm("f1").getUUID());
		assertNotSame(form, editing.getForm("f1"));
		assertSame(editing, servoyProject.getEditingSolution());
	}

	@Test
	@DisplayName("the editing persist is found by uuid, an unknown uuid gives none")
	void editingPersist()
	{
		assertSame(servoyProject.getEditingSolution().getForm("f1"), servoyProject.getEditingPersist(form.getUUID()));
		assertNull(servoyProject.getEditingPersist(com.servoy.j2db.util.UUID.randomUUID()));
	}

	@Test
	@DisplayName("a change in the solution is pushed to the editing copy")
	void updateEditingPersist() throws Exception
	{
		Solution editing = servoyProject.getEditingSolution();
		form.setStyleName("mystyle");

		IPersist updated = servoyProject.updateEditingPersist(form, false);

		assertSame(editing.getForm("f1"), updated);
		assertEquals("mystyle", editing.getForm("f1").getStyleName());
	}

	@Test
	@DisplayName("a persist that was deleted from the solution is removed from the editing copy")
	void updateEditingPersistDeleted() throws Exception
	{
		Solution editing = servoyProject.getEditingSolution();
		solution.removeChild(form);

		servoyProject.updateEditingPersist(form, false);

		assertNull(editing.getForm("f1"));
	}

	@Test
	@DisplayName("a persist that is new in the solution is copied to the editing copy")
	void updateEditingPersistNew() throws Exception
	{
		Solution editing = servoyProject.getEditingSolution();
		Form added = solution.createNewForm(VALIDATOR, null, "f2", null, true, new Dimension(100, 100));

		IPersist updated = servoyProject.updateEditingPersist(added, false);

		assertNotNull(updated);
		assertEquals(added.getUUID(), editing.getForm("f2").getUUID());
	}

	@Test
	@DisplayName("saving editing nodes lets the repository update them in the workspace, or directly without a job")
	void saveEditingSolutionNodes() throws Exception
	{
		IPersist[] nodes = { servoyProject.getEditingSolution().getForm("f1") };

		servoyProject.saveEditingSolutionNodes(nodes, true);
		servoyProject.saveEditingSolutionNodes(nodes, false, false);

		verify(developerRepository).updateNodesInWorkspace(nodes, true);
		verify(developerRepository).updateNodes(nodes, false);
	}

	@Test
	@DisplayName("saving no nodes does nothing")
	void saveNoNodes() throws Exception
	{
		servoyProject.saveEditingSolutionNodes(null, true);

		verifyNoInteractions(developerRepository);
	}

	@Test
	@DisplayName("a node of the real solution instead of the editing copy is out of sync")
	void saveOutOfSync()
	{
		servoyProject.getEditingSolution();

		RepositoryException e = assertThrows(RepositoryException.class, () -> servoyProject.saveEditingSolutionNodes(new IPersist[] { form }, true));

		assertEquals("Object to save is out of sync", e.getMessage());
	}

	@Test
	@DisplayName("saving when the solution cannot be loaded fails")
	void saveWithoutSolution() throws Exception
	{
		doReturn(null).when(developerRepository).getActiveRootObject("sol", IRepository.SOLUTIONS);

		RepositoryException e = assertThrows(RepositoryException.class, () -> servoyProject.saveEditingSolutionNodes(new IPersist[] { form }, true));

		assertEquals("Cannot load solution", e.getMessage());
	}
}
