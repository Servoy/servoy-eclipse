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
import java.io.File;
import java.io.FileInputStream;
import java.io.ObjectInputStream;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/** The script file generation and the runtime export of {@link SolutionSerializer}. */
class SolutionSerializerScriptsTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	@TempDir
	Path dir;

	@Test
	@DisplayName("generateScriptFile gives the variables and methods of the script path, variables first")
	void generateScriptFile() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			ScriptMethod method = form.createNewScriptMethod(VALIDATOR, "doIt");
			form.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);

			String script = SolutionSerializer.generateScriptFile(form, SolutionSerializer.getScriptPath(method, false), fixture.repository(), null);

			assertAll(() -> assertTrue(script.contains("var counter;"), script), () -> assertTrue(script.contains("function doIt()"), script),
				() -> assertTrue(script.indexOf("var counter;") < script.indexOf("function doIt()"), "variables are written before methods"));
		}
	}

	@Test
	@DisplayName("generateScriptFile gives an empty string for a path without script elements")
	void emptyScriptFile() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));

			assertEquals("", SolutionSerializer.generateScriptFile(form, "sol/forms/unknown.js", fixture.repository(), null));
		}
	}

	@Test
	@DisplayName("writeRuntimeSolution writes a gzipped object stream with the solution and the module count")
	void runtimeSolution() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			File file = dir.resolve("sol.runtime").toFile();

			// without properties nothing is written for them: the stream starts with the solution
			SolutionSerializer.writeRuntimeSolution(null, file, solution, fixture.repository(), null);

			try (ObjectInputStream in = new ObjectInputStream(new GZIPInputStream(new FileInputStream(file))))
			{
				Object readSolution = in.readObject();
				int modules = in.readInt();
				assertAll(() -> assertEquals("sol", ((Solution)readSolution).getName()), () -> assertNotNull(((Solution)readSolution).getForm("f1")),
					() -> assertEquals(0, modules));
			}
			assertNotNull(solution.getRepository(), "the repository that was cleared for the export is restored");
		}
	}
}