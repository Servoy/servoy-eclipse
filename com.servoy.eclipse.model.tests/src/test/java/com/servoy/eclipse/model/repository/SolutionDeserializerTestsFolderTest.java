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

package com.servoy.eclipse.model.repository;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.tests.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.util.PersistHelper;

/**
 * SVY-21490: {@link SolutionDeserializer} reads the tests folder of a solution
 * (tests/&lt;scope&gt;.js and tests/forms/) and marks what it reads as test
 * content, through a full write/read round trip on a temp solution folder.
 */
class SolutionDeserializerTestsFolderTest {
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	@TempDir
	Path dir;

	private RepositoryFixture fixture;

	@BeforeEach
	void setUp() {
		fixture = new RepositoryFixture();
	}

	@AfterEach
	void tearDown() {
		fixture.close();
	}

	/**
	 * A solution with production form pf + scope y, test form tf (extends nothing)
	 * and test scope x, all written to dir/sol.
	 */
	private Solution writeSolutionWithTests() throws Exception {
		Solution solution = fixture.newSolution("sol");
		Form pf = solution.createNewForm(VALIDATOR, null, "pf", null, true, new Dimension(100, 100));
		pf.createNewScriptMethod(VALIDATOR, "onShow");
		Form tf = solution.createNewForm(VALIDATOR, null, "tf", null, true, new Dimension(100, 100));
		tf.createNewScriptMethod(VALIDATOR, "testForm");
		tf.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);
		tf.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);
		solution.createNewGlobalScriptMethod(VALIDATOR, "x", "testFoo");
		solution.createNewGlobalScriptMethod(VALIDATOR, "y", "helper");
		solution.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, new String[] { "x" });
		RepositoryFixture.copyTo(fixture.write(solution), dir);
		return solution;
	}

	private Solution read(Solution written) throws Exception {
		return fixture.read("sol", (SolutionMetaData) written.getRootObjectMetaData(), dir);
	}

	private Path solutionDir() {
		return dir.resolve("sol");
	}

	private static ScriptMethod globalMethod(Solution solution, String name) {
		return solution.getAllObjectsAsList().stream().filter(ScriptMethod.class::isInstance)
				.map(ScriptMethod.class::cast).filter(m -> m.getName().equals(name)).findFirst().orElse(null);
	}

	@Test
	@DisplayName("the written files of test content are in tests/ and tests/forms/, production content in the root and forms/")
	void writtenLayout() throws Exception {
		writeSolutionWithTests();

		assertAll(() -> assertTrue(Files.isRegularFile(solutionDir().resolve("tests/x.js"))),
				() -> assertTrue(Files.isRegularFile(solutionDir().resolve("tests/forms/tf.frm"))),
				() -> assertTrue(Files.isRegularFile(solutionDir().resolve("tests/forms/tf.js"))),
				() -> assertTrue(Files.isRegularFile(solutionDir().resolve("forms/pf.frm"))),
				() -> assertTrue(Files.isRegularFile(solutionDir().resolve("y.js"))),
				() -> assertFalse(Files.exists(solutionDir().resolve("x.js"))),
				() -> assertFalse(Files.exists(solutionDir().resolve("forms/tf.frm"))));
	}

	@Test
	@DisplayName("a test scope read from tests/x.js has its methods in scope x, and x is a test scope")
	void testScopeIsRead() throws Exception {
		Solution read = read(writeSolutionWithTests());

		ScriptMethod testFoo = globalMethod(read, "testFoo");
		assertNotNull(testFoo, "the method of tests/x.js is read");
		assertAll(() -> assertEquals("x", testFoo.getScopeName()),
				() -> assertArrayEquals(new String[] { "x" }, read.getRuntimeProperty(Solution.TEST_SCOPE_NAMES)),
				() -> assertTrue(PersistHelper.isTestPersist(testFoo)));
	}

	@Test
	@DisplayName("a test form read from tests/forms has the test marker and its methods and variables")
	void testFormIsRead() throws Exception {
		Solution read = read(writeSolutionWithTests());

		Form tf = read.getForm("tf");
		assertNotNull(tf, "the form of tests/forms/tf.frm is read");
		assertAll(() -> assertEquals(Boolean.TRUE, tf.getRuntimeProperty(Form.TEST_FORM)),
				() -> assertNotNull(tf.getScriptMethod("testForm")),
				() -> assertNotNull(tf.getScriptVariable("counter")),
				() -> assertTrue(PersistHelper.isTestPersist(tf.getScriptMethod("testForm"))));
	}

	@Test
	@DisplayName("production forms and scopes next to the tests folder are read as before and are not test content")
	void productionUnaffected() throws Exception {
		Solution read = read(writeSolutionWithTests());

		Form pf = read.getForm("pf");
		ScriptMethod helper = globalMethod(read, "helper");
		assertAll(() -> assertNotNull(pf), () -> assertNull(pf.getRuntimeProperty(Form.TEST_FORM)),
				() -> assertNotNull(pf.getScriptMethod("onShow")), () -> assertNotNull(helper),
				() -> assertEquals("y", helper.getScopeName()), () -> assertFalse(PersistHelper.isTestPersist(helper)),
				() -> assertFalse(PersistHelper.isTestPersist(pf)));
	}

	@Test
	@DisplayName("other folders inside tests/ are not read")
	void otherTestsSubfoldersIgnored() throws Exception {
		Solution written = writeSolutionWithTests();
		Form pf = written.getForm("pf");
		String json = Files.readString(solutionDir().resolve("forms/pf.frm"));
		Path other = solutionDir().resolve("tests/other/zz.frm");
		Files.createDirectories(other.getParent());
		Files.writeString(other,
				json.replace(pf.getUUID().toString(), com.servoy.j2db.util.UUID.randomUUID().toString())
						.replace("\"pf\"", "\"zz\""));
		Path nestedScope = solutionDir().resolve("tests/other/nested.js");
		Files.copy(solutionDir().resolve("tests/x.js"), nestedScope);
		Files.delete(solutionDir().resolve("tests/x.js"));

		Solution read = read(written);

		assertAll(() -> assertNull(read.getForm("zz")),
				() -> assertNull(globalMethod(read, "testFoo"), "tests/other/nested.js is not a scope file"),
				() -> assertNotNull(read.getForm("tf")));
	}

	@Test
	@DisplayName("a root x.js next to tests/x.js is a clash: x is not a test scope")
	void clashingRootScopeIsNotATestScope() throws Exception {
		Solution written = writeSolutionWithTests();
		Files.writeString(solutionDir().resolve("x.js"), "");

		Solution read = read(written);

		assertAll(() -> assertArrayEquals(new String[0], read.getRuntimeProperty(Solution.TEST_SCOPE_NAMES)),
				() -> assertFalse(PersistHelper.isTestScope(read, "x")));
	}

	@Test
	@DisplayName("a solution without a tests folder is read as before and has no test scope names")
	void withoutTestsFolder() throws Exception {
		Solution solution = fixture.newSolution("sol");
		solution.createNewForm(VALIDATOR, null, "tf", null, true, new Dimension(100, 100));
		solution.createNewGlobalScriptMethod(VALIDATOR, "x", "testFoo");

		Solution read = fixture.roundTrip(solution, dir);

		assertAll(() -> assertFalse(Files.exists(solutionDir().resolve("tests"))),
				() -> assertNull(read.getRuntimeProperty(Solution.TEST_SCOPE_NAMES)),
				() -> assertNull(read.getForm("tf").getRuntimeProperty(Form.TEST_FORM)),
				() -> assertEquals("x", globalMethod(read, "testFoo").getScopeName()),
				() -> assertFalse(PersistHelper.isTestPersist(globalMethod(read, "testFoo"))));
	}

	@Test
	@DisplayName("writing back a read test form and test scope writes them to tests/ again, nothing goes to the root or forms/")
	void roundTripKeepsTestsFolder() throws Exception {
		Solution read = read(writeSolutionWithTests());

		Set<String> paths = fixture.write(read).contents().keySet();

		assertAll(() -> assertTrue(paths.contains("sol/tests/x.js"), paths.toString()),
				() -> assertTrue(paths.contains("sol/tests/forms/tf.frm")),
				() -> assertTrue(paths.contains("sol/tests/forms/tf.js")),
				() -> assertTrue(paths.contains("sol/forms/pf.frm")), () -> assertTrue(paths.contains("sol/y.js")),
				() -> assertFalse(paths.contains("sol/x.js")), () -> assertFalse(paths.contains("sol/forms/tf.frm")),
				() -> assertFalse(paths.contains("sol/forms/tf.js")),
				() -> assertEquals(List.of(), fixture.readErrors()));
	}
}
