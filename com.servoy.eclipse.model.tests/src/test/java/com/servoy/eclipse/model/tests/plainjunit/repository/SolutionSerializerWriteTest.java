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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.nio.file.Path;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.repository.RepositoryTestAccess;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.tests.plainjunit.utils.MemoryFileAccess;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.persistence.TableNode;
import com.servoy.j2db.util.ServoyJSONObject;

/**
 * The writing of {@link SolutionSerializer#writePersist}: which files are written, kept or deleted, the form less file, the root meta data, the
 * medias list, the comments that were in a script file, and the generated script variables and methods with their javadoc.
 */
class SolutionSerializerWriteTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	@TempDir
	Path dir;

	@Test
	@DisplayName("the root meta data is written with the solution type, the file version and the must authenticate flag, and only written again when it changed")
	void rootMetaData() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			((SolutionMetaData)solution.getRootObjectMetaData()).setSolutionType(SolutionMetaData.MOBILE);
			((SolutionMetaData)solution.getRootObjectMetaData()).setMustAuthenticate(true);
			MemoryFileAccess files = new MemoryFileAccess();

			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, false, true);
			JSONObject meta = new JSONObject(files.contents().get("sol/" + SolutionSerializer.ROOT_METADATA));

			assertAll(() -> assertEquals(SolutionMetaData.MOBILE, meta.getInt("solutionType")), () -> assertTrue(meta.getBoolean("mustAuthenticate")),
				() -> assertEquals(solution.getUUID().toString(), meta.getString("uuid")), () -> assertTrue(meta.has("fileVersion")),
				() -> assertFalse(solution.getSolutionMetaData().isChanged(), "the changed flag is cleared by writing"));

			files.setUTF8Contents("sol/" + SolutionSerializer.ROOT_METADATA, "kept");
			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, false, true);
			assertEquals("kept", files.contents().get("sol/" + SolutionSerializer.ROOT_METADATA));
		}
	}

	@Test
	@DisplayName("an existing file is kept when overwriting is not wanted, and replaced when it is")
	void overwriteExisting() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			MemoryFileAccess files = new MemoryFileAccess();
			files.setUTF8Contents("sol/forms/f1.frm", "old");

			SolutionSerializer.writePersist(solution, files, fixture.repository(), false, false, true);
			assertEquals("old", files.contents().get("sol/forms/f1.frm"));

			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, false, true);
			assertTrue(files.contents().get("sol/forms/f1.frm").contains("\"name\""));
		}
	}

	@Test
	@DisplayName("only the changed persists are written when that is asked for")
	void onlyChanged() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form changed = solution.createNewForm(VALIDATOR, null, "changed", null, true, new Dimension(100, 100));
			Form untouched = solution.createNewForm(VALIDATOR, null, "untouched", null, true, new Dimension(100, 100));
			untouched.clearChanged();
			changed.flagChanged();
			MemoryFileAccess files = new MemoryFileAccess();

			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, true, true);

			assertAll(() -> assertNotNull(files.contents().get("sol/forms/changed.frm")), () -> assertNull(files.contents().get("sol/forms/untouched.frm")));
		}
	}

	@Test
	@DisplayName("the form css is written to the less file next to the form when everything is written, not when only changes are")
	void formLess() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			form.setFormCss(".a { color: red; }");
			MemoryFileAccess files = new MemoryFileAccess();

			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, true, true);
			assertNull(files.contents().get("sol/forms/f1.less"));

			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, false, true);
			assertEquals(".a { color: red; }", files.contents().get("sol/forms/f1.less"));
		}
	}

	@Test
	@DisplayName("the medias are listed in the medias file with their name and mime type, and the file is removed when no medias are left")
	void mediaList() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Media media = solution.createNewMedia(VALIDATOR, "pic.png");
			media.setMimeType("image/png");
			media.setPermMediaData(new byte[] { 1, 2, 3 });
			MemoryFileAccess files = new MemoryFileAccess();

			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, false, true);
			JSONArray list = new JSONArray(files.contents().get("sol/" + SolutionSerializer.MEDIAS_FILE));

			assertAll(() -> assertEquals(1, list.length()), () -> assertEquals("pic.png", list.getJSONObject(0).getString("name")),
				() -> assertEquals("image/png", list.getJSONObject(0).getString("mimeType")), () -> assertNotNull(files.contents().get("sol/medias/pic.png")));

			solution.removeChild(media);
			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, false, true);
			assertNull(files.contents().get("sol/" + SolutionSerializer.MEDIAS_FILE));
		}
	}

	@Test
	@DisplayName("a table node is written to the datasources folder of its server, with its calculations and foundset methods in their own script files")
	void tableNode() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			TableNode node = solution.getOrCreateTableNode("db:/srv/orders");
			ScriptMethod method = node.createNewFoundsetMethod(VALIDATOR, "byName", null);
			method.setDeclaration("function byName() { }");
			MemoryFileAccess files = new MemoryFileAccess();

			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, false, true);

			assertAll(() -> assertNotNull(files.contents().get("sol/datasources/srv/orders.tbl")),
				() -> assertTrue(files.contents().get("sol/datasources/srv/orders_entity.js").contains("function byName()"), files.contents().keySet().toString()));
		}
	}

	@Test
	@DisplayName("a script variable with a comment, keyword, default value and type is written back the way it was read; a number with a comma is written with a dot and now becomes a date")
	void scriptVariables() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			ScriptVariable text = form.createNewScriptVariable(VALIDATOR, "text", IColumnTypes.TEXT);
			ScriptVariable number = form.createNewScriptVariable(VALIDATOR, "number", IColumnTypes.NUMBER);
			number.setDefaultValue("1,5");
			ScriptVariable date = form.createNewScriptVariable(VALIDATOR, "created", IColumnTypes.DATETIME);
			date.setDefaultValue("now");
			ScriptVariable fixed = form.createNewScriptVariable(VALIDATOR, "fixed", IColumnTypes.INTEGER);
			fixed.setKeyword("const");
			fixed.setDefaultValue("5");
			ScriptVariable commented = form.createNewScriptVariable(VALIDATOR, "commented", IColumnTypes.INTEGER);
			commented.setComment("/**\n * my own text\n * @type {Number}\n */");

			String script = SolutionSerializer.generateScriptFile(form, SolutionSerializer.getScriptPath(text, false), fixture.repository(), "the template line");

			assertAll(() -> assertTrue(script.contains("var text = '';"), script), () -> assertTrue(script.contains("var number = 1.5;"), script),
				() -> assertTrue(script.contains("var created = new Date();"), script), () -> assertTrue(script.contains("const fixed = 5;"), script),
				() -> assertTrue(script.contains("my own text"), script), () -> assertTrue(script.contains("@type {Number}"), script));
		}
	}

	@Test
	@DisplayName("a method that has no declaration gets a default function and javadoc with the template lines, one with a declaration keeps it")
	void methodDeclarations() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			ScriptMethod empty = form.createNewScriptMethod(VALIDATOR, "empty");
			empty.setDeclaration("");
			ScriptMethod declared = form.createNewScriptMethod(VALIDATOR, "declared");
			declared.setDeclaration("/**\n * @properties={}\n */\nfunction declared(a) { return a; }");

			String script = SolutionSerializer.generateScriptFile(form, SolutionSerializer.getScriptPath(empty, false), fixture.repository(), "line one\nline two");

			assertAll(() -> assertTrue(script.contains(" * line one\n * line two\n"), script), () -> assertTrue(script.contains("function empty()\n{\n}"), script),
				() -> assertTrue(script.contains("function declared(a) { return a; }"), script));
		}
	}

	@Test
	@DisplayName("the extra comments of a script file that was read are written back between the methods")
	void extraComments() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			solution.createNewGlobalScriptMethod(VALIDATOR, "globals", "first").setDeclaration("function first() { }");
			ScriptMethod second = solution.createNewGlobalScriptMethod(VALIDATOR, "globals", "second");
			second.setDeclaration("function second() { }");
			JSONArray comments = new JSONArray();
			comments.put(new JSONObject().put("start", 0).put("end", 20).put("text", "/* header comment */").put("linenr", 1));
			comments.put(new JSONObject().put("start", 5000).put("end", 5020).put("text", "// trailing comment").put("linenr", 400));
			RepositoryTestAccess.setExtraDocComments(solution.getScriptMethod("globals", "first"), comments.toString());
			MemoryFileAccess files = new MemoryFileAccess();

			SolutionSerializer.writePersist(solution, files, fixture.repository(), true, false, true);
			String script = files.contents().get("sol/globals.js");

			assertAll(() -> assertTrue(script.indexOf("/* header comment */") < script.indexOf("function first()"), script),
				() -> assertTrue(script.indexOf("function second()") < script.indexOf("// trailing comment"), "the last comment goes after the methods: " + script));
		}
	}

	@Test
	@DisplayName("generating the json of a persist with an object that does not belong to it, and a media that is written as bytes")
	void serializePersistKinds() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Media media = solution.createNewMedia(VALIDATOR, "pic.png");
			media.setPermMediaData(new byte[] { 7, 8 });
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));

			Object mediaContent = SolutionSerializer.serializePersist(media, false, fixture.repository(), null);
			Object formContent = SolutionSerializer.serializePersist(form, false, fixture.repository(), null);
			ServoyJSONObject json = SolutionSerializer.generateJSONObject(form, true, false, fixture.repository(), true, null);

			assertAll(() -> assertEquals(2, ((byte[])mediaContent).length), () -> assertTrue(formContent.toString().contains("\"name\":\"f1\"")),
				() -> assertEquals("f1", json.getString("name")), () -> assertEquals(form.getUUID().toString(), json.getString("uuid")));
		}
	}

}
