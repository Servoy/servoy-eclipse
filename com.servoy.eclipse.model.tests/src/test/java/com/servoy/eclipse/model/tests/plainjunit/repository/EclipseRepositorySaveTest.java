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

package com.servoy.eclipse.model.tests.plainjunit.repository;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link com.servoy.eclipse.model.repository.EclipseRepository} saving a solution to the workspace through the synchronous updateNode / updateNodes.
 * updateNodesInWorkspace / updateRootObject save in a WorkspaceJob, which runs on another thread where the static workspace mocks are not visible,
 * so they cannot be asserted in a plain test.
 */
class EclipseRepositorySaveTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	@Test
	@DisplayName("updateNode of the solution writes the solution files and its forms to the workspace, recursively")
	void saveSolution() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			form.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);

			fixture.repository().updateNode(solution, true);

			assertAll(() -> assertNotNull(fixture.workspace().content("sol/solution_settings.obj")), () -> assertNotNull(fixture.workspace().content("sol/forms/f1.frm")),
				() -> assertTrue(fixture.workspace().content("sol/forms/f1.js").contains("var counter;")));
		}
	}

	@Test
	@DisplayName("after saving, the changed flags of the saved persists are cleared")
	void clearsChangedFlags() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			assertTrue(form.isChanged());

			fixture.repository().updateNode(solution, true);

			assertFalse(form.isChanged());
		}
	}

	@Test
	@DisplayName("updateNodes saves the root object and then the node")
	void updateNodes() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));

			fixture.repository().updateNodes(new com.servoy.j2db.persistence.IPersist[] { form }, true);

			assertNotNull(fixture.workspace().content("sol/forms/f1.frm"));
		}
	}

	@Test
	@DisplayName("a deleted form has its file removed from the workspace on the next save")
	void deletedForm() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			fixture.repository().updateNode(solution, true);
			assertNotNull(fixture.workspace().content("sol/forms/f1.frm"));

			fixture.repository().deleteObject(form);
			fixture.repository().updateNode(solution, true);

			assertNull(fixture.workspace().content("sol/forms/f1.frm"));
		}
	}

	@Test
	@DisplayName("updateNodesInWorkspace without nodes does nothing")
	void noNodes() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			fixture.repository().updateNodesInWorkspace(null, true);
			fixture.repository().updateNodesInWorkspace(new com.servoy.j2db.persistence.IPersist[0], true);

			assertNull(fixture.workspace().content("sol/solution_settings.obj"));
		}
	}
}
