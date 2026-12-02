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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.tests.plainjunit.utils.MemoryFileAccess;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * Solution round trips through the real {@link com.servoy.eclipse.model.repository.SolutionSerializer} and
 * {@link com.servoy.eclipse.model.repository.SolutionDeserializer}, using the {@link RepositoryFixture}.
 */
class SolutionRoundTripTest
{
	@TempDir
	Path dir;

	@Test
	@DisplayName("a solution with a form, a form variable and a form method is written to the expected files")
	void writesFiles() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(new ScriptNameValidator(), null, "f1", null, true, new Dimension(100, 100));
			form.createNewScriptVariable(new ScriptNameValidator(), "counter", IColumnTypes.INTEGER);
			form.createNewScriptMethod(new ScriptNameValidator(), "doIt");

			MemoryFileAccess files = fixture.write(solution);

			assertAll(() -> assertTrue(files.exists("sol/rootmetadata.obj")), () -> assertTrue(files.exists("sol/solution_settings.obj")),
				() -> assertTrue(files.exists("sol/forms/f1.frm")), () -> assertTrue(files.exists("sol/forms/f1.js")),
				() -> assertTrue(files.contents().get("sol/forms/f1.js").contains("function doIt")),
				() -> assertTrue(files.contents().get("sol/forms/f1.js").contains("counter")));
		}
	}

	@Test
	@DisplayName("a written solution is read back with its form, variable and method")
	void roundTrip() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(new ScriptNameValidator(), null, "f1", null, true, new Dimension(100, 100));
			form.createNewScriptVariable(new ScriptNameValidator(), "counter", IColumnTypes.INTEGER);
			form.createNewScriptMethod(new ScriptNameValidator(), "doIt");

			Solution read = fixture.roundTrip(solution, dir);
			assertEquals(java.util.List.of(), fixture.readErrors(), "the written files must be readable without problems");

			Form readForm = read.getForm("f1");
			assertNotNull(readForm);
			assertAll(() -> assertEquals("sol", read.getName()), () -> assertNotNull(readForm.getScriptMethod("doIt")),
				() -> assertNotNull(readForm.getScriptVariable("counter")), () -> assertEquals(form.getUUID(), readForm.getUUID()));
		}
	}
}