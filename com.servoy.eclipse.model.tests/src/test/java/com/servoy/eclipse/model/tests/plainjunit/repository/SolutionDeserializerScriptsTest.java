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

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;

/**
 * Reading hand-written scope js files (no @properties doc): the variable type is inferred from the initializer, the method and variable
 * names, the default values and the generated uuids come from the parsed script.
 */
class SolutionDeserializerScriptsTest
{
	@TempDir
	Path dir;

	/** Writes a solution with one empty global method, replaces its globals.js with the given script and reads the solution back. */
	private Solution readGlobalsScript(RepositoryFixture fixture, String script) throws Exception
	{
		Solution solution = fixture.newSolution("sol");
		solution.createNewGlobalScriptMethod(new ScriptNameValidator(), "globals", "placeholder");
		RepositoryFixture.copyTo(fixture.write(solution), dir);
		Files.writeString(dir.resolve("sol/globals.js"), script);
		return fixture.read("sol", (SolutionMetaData)solution.getRootObjectMetaData(), dir);
	}

	private static ScriptVariable variable(Solution solution, String name)
	{
		ScriptVariable variable = solution.getScriptVariable("globals", name);
		assertNotNull(variable, "variable " + name);
		return variable;
	}

	@Test
	@DisplayName("the variable type is inferred from literal initializers")
	void literalTypes() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution read = readGlobalsScript(fixture, String.join("\n", "var anInt = 5;", "var aNegative = -3;", "var aDouble = 1.5;", "var aString = 'text';",
				"var aBoolean = true;", "var aNull = null;", "var anObject = {};", "var anArray = [];", ""));

			assertEquals(java.util.List.of(), fixture.readErrors());
			assertAll(() -> assertEquals(IColumnTypes.INTEGER, variable(read, "anInt").getVariableType()),
				() -> assertEquals("5", variable(read, "anInt").getDefaultValue()),
				() -> assertEquals(IColumnTypes.INTEGER, variable(read, "aNegative").getVariableType()),
				() -> assertEquals(IColumnTypes.NUMBER, variable(read, "aDouble").getVariableType()),
				() -> assertEquals(IColumnTypes.TEXT, variable(read, "aString").getVariableType()),
				() -> assertEquals("'text'", variable(read, "aString").getDefaultValue()),
				() -> assertEquals(IColumnTypes.MEDIA, variable(read, "aBoolean").getVariableType()),
				() -> assertEquals(IColumnTypes.MEDIA, variable(read, "aNull").getVariableType()),
				() -> assertEquals(IColumnTypes.MEDIA, variable(read, "anObject").getVariableType()),
				() -> assertEquals(IColumnTypes.MEDIA, variable(read, "anArray").getVariableType()));
		}
	}

	@Test
	@DisplayName("the variable type is inferred from constructor calls and binary operations")
	void expressionTypes() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution read = readGlobalsScript(fixture, String.join("\n", "var aDate = new Date();", "var aWrappedString = new String('x');", "var anArrayObject = new Array();",
				"var someObject = new Object();", "var concat = 'a' + 'b';", "var sum = 1 + 2;", "var called = something();", ""));

			assertEquals(java.util.List.of(), fixture.readErrors());
			assertAll(() -> assertEquals(IColumnTypes.DATETIME, variable(read, "aDate").getVariableType()),
				() -> assertEquals(IColumnTypes.TEXT, variable(read, "aWrappedString").getVariableType()),
				() -> assertEquals(IColumnTypes.MEDIA, variable(read, "anArrayObject").getVariableType()),
				() -> assertEquals(IColumnTypes.MEDIA, variable(read, "someObject").getVariableType()),
				() -> assertEquals(IColumnTypes.TEXT, variable(read, "concat").getVariableType()),
				() -> assertEquals(IColumnTypes.NUMBER, variable(read, "sum").getVariableType()),
				() -> assertEquals(IColumnTypes.MEDIA, variable(read, "called").getVariableType()));
		}
	}

	@Test
	@DisplayName("functions of a hand-written scope file become global methods with their code")
	void methods() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution read = readGlobalsScript(fixture, String.join("\n", "function first(a, b) { return a + b; }", "", "function second() {}", ""));

			assertEquals(java.util.List.of(), fixture.readErrors());
			assertNotNull(read.getScriptMethod("globals", "first"));
			assertNotNull(read.getScriptMethod("globals", "second"));
			assertEquals("return a + b;", read.getScriptMethod("globals", "first").getMethodCode().trim(), "the method code is the function body");
		}
	}
}