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
import java.awt.Point;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.tests.plainjunit.utils.MemoryFileAccess;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.ValueList;

/** Round trips of the persist types that live in their own file or inside a form file. */
class SolutionPersistTypesRoundTripTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	@TempDir
	Path dir;

	@Test
	@DisplayName("form elements and parts are stored in the form file and come back with their properties")
	void formElements() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(300, 200));
			GraphicalComponent label = form.createNewGraphicalComponent(new Point(10, 20));
			label.setName("lbl");
			label.setText("Hello");
			Field field = form.createNewField(new Point(10, 60));
			field.setName("fld");
			Part body = form.createNewPart(Part.BODY, 150);

			Solution read = fixture.roundTrip(solution, dir);

			assertEquals(java.util.List.of(), fixture.readErrors());
			Form readForm = read.getForm("f1");
			assertNotNull(readForm);
			GraphicalComponent readLabel = (GraphicalComponent)readForm.getChild(label.getUUID());
			Field readField = (Field)readForm.getChild(field.getUUID());
			assertNotNull(readLabel);
			assertNotNull(readField);
			assertAll(() -> assertEquals("lbl", readLabel.getName()), () -> assertEquals("Hello", readLabel.getText()),
				() -> assertEquals("fld", readField.getName()), () -> assertNotNull(readForm.getChild(body.getUUID())),
				() -> assertEquals(10, readLabel.getLocation().x), () -> assertEquals(20, readLabel.getLocation().y));
		}
	}

	@Test
	@DisplayName("a value list is written to valuelists/<name>.val and read back")
	void valueList() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
			valueList.setCustomValues("a\nb\nc");
			valueList.setValueListType(ValueList.CUSTOM_VALUES);

			MemoryFileAccess files = fixture.write(solution);
			assertTrue(files.exists("sol/valuelists/vl1.val"));

			Solution read = fixture.roundTrip(solution, dir);
			assertEquals(java.util.List.of(), fixture.readErrors());
			ValueList readList = read.getValueList("vl1");
			assertNotNull(readList);
			assertAll(() -> assertEquals("a\nb\nc", readList.getCustomValues()), () -> assertEquals(ValueList.CUSTOM_VALUES, readList.getValueListType()));
		}
	}

	@Test
	@DisplayName("a relation is written to relations/<name>.rel and read back")
	void relation() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			com.servoy.j2db.persistence.Relation relation = solution.createNewRelation(VALIDATOR, "rel1", "db:/srv/orders", "db:/srv/customers",
				com.servoy.base.query.IQueryConstants.INNER_JOIN);

			MemoryFileAccess files = fixture.write(solution);
			assertTrue(files.exists("sol/relations/rel1.rel"));

			Solution read = fixture.roundTrip(solution, dir);
			assertEquals(java.util.List.of(), fixture.readErrors());
			com.servoy.j2db.persistence.Relation readRelation = read.getRelation("rel1");
			assertNotNull(readRelation);
			assertAll(() -> assertEquals("db:/srv/orders", readRelation.getPrimaryDataSource()),
				() -> assertEquals("db:/srv/customers", readRelation.getForeignDataSource()), () -> assertEquals(relation.getUUID(), readRelation.getUUID()));
		}
	}

	@Test
	@DisplayName("a global method and a global variable are written to their scope js file and read back")
	void globals() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			solution.createNewGlobalScriptMethod(VALIDATOR, "globals", "doGlobal");
			ScriptVariable variable = solution.createNewScriptVariable(VALIDATOR, "globals", "gv", IColumnTypes.TEXT);
			variable.setDefaultValue("'x'");

			MemoryFileAccess files = fixture.write(solution);
			assertTrue(files.exists("sol/globals.js"));

			Solution read = fixture.roundTrip(solution, dir);
			assertEquals(java.util.List.of(), fixture.readErrors());
			assertAll(() -> assertNotNull(read.getScriptMethod("globals", "doGlobal")), () -> assertNotNull(read.getScriptVariable("globals", "gv")),
				() -> assertEquals("'x'", read.getScriptVariable("globals", "gv").getDefaultValue()));
		}
	}

	@Test
	@DisplayName("each scope is written to its own js file and read back, next to the default globals scope")
	void scopes() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution solution = fixture.newSolution("sol");
			solution.createNewGlobalScriptMethod(VALIDATOR, "scopeA", "a1");
			solution.createNewGlobalScriptMethod(VALIDATOR, "scopeB", "b1");

			MemoryFileAccess files = fixture.write(solution);
			assertAll(() -> assertTrue(files.exists("sol/scopeA.js")), () -> assertTrue(files.exists("sol/scopeB.js")));

			Solution read = fixture.roundTrip(solution, dir);
			assertAll(() -> assertNotNull(read.getScriptMethod("scopeA", "a1")), () -> assertNotNull(read.getScriptMethod("scopeB", "b1")),
				() -> assertEquals(java.util.List.of("globals", "scopeA", "scopeB"), new java.util.ArrayList<>(new java.util.TreeSet<>(read.getScopeNames()))));
		}
	}
}