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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.io.File;
import java.io.FileInputStream;
import java.io.ObjectInputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import org.eclipse.core.resources.IResource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.servoy.eclipse.model.tests.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ISupportName;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.PersistHelper;
import com.servoy.j2db.util.UUID;

/**
 * SVY-21490: the test content (tests/ folder) support of
 * {@link SolutionSerializer}: the path helpers, the clash rule and the runtime
 * solution that never contains test scopes and test forms.
 */
class SolutionSerializerTestsFolderTest {
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	@TempDir
	Path dir;

	private RepositoryFixture fixture;
	private Solution solution;
	private Form prodForm;
	private Form testForm;
	private ScriptMethod prodFormMethod;
	private ScriptMethod testFormMethod;
	private ScriptMethod testScopeMethod;
	private ScriptMethod prodScopeMethod;

	@BeforeEach
	void setUp() throws Exception {
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		prodForm = solution.createNewForm(VALIDATOR, null, "pf", null, true, new Dimension(100, 100));
		prodFormMethod = prodForm.createNewScriptMethod(VALIDATOR, "onShow");
		testForm = solution.createNewForm(VALIDATOR, null, "tf", null, true, new Dimension(100, 100));
		testFormMethod = testForm.createNewScriptMethod(VALIDATOR, "testForm");
		testForm.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);
		testScopeMethod = solution.createNewGlobalScriptMethod(VALIDATOR, "x", "testFoo");
		solution.createNewScriptVariable(VALIDATOR, "x", "testVar", IColumnTypes.INTEGER);
		prodScopeMethod = solution.createNewGlobalScriptMethod(VALIDATOR, "y", "helper");
		solution.createNewScriptVariable(VALIDATOR, "y", "prodVar", IColumnTypes.INTEGER);
		solution.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, new String[] { "x" });
	}

	@AfterEach
	void tearDown() {
		fixture.close();
	}

	private static IResource resource(String projectRelativePath) {
		IResource resource = mock(IResource.class);
		when(resource.getProjectRelativePath()).thenReturn(new org.eclipse.core.runtime.Path(projectRelativePath));
		return resource;
	}

	@Nested
	@DisplayName("getScopeNameFromFile")
	class ScopeNameFromFile {
		@ParameterizedTest
		@CsvSource({ "x.js,x", "tests/x.js,x", "globals.js,globals" })
		@DisplayName("a js file in the solution root or in tests/ is a scope file")
		void scopeFiles(String path, String scope) {
			assertEquals(scope, SolutionSerializer.getScopeNameFromFile(resource(path)));
		}

		@ParameterizedTest
		@ValueSource(strings = { "forms/x.js", "tests/forms/x.js", "tests/a/x.js", "x.txt", "tests/x.frm", "tests/x",
				"a/b/c/x.js" })
		@DisplayName("every other path is not a scope file")
		void otherFiles(String path) {
			assertNull(SolutionSerializer.getScopeNameFromFile(resource(path)));
		}

		@Test
		@DisplayName("no resource gives no scope")
		void nullResource() {
			assertNull(SolutionSerializer.getScopeNameFromFile(null));
		}
	}

	@Nested
	@DisplayName("getFormNameFromFile")
	class FormNameFromFile {
		@ParameterizedTest
		@CsvSource({ "forms/f.js,f", "forms/f.frm,f", "tests/forms/f.js,f", "tests/forms/f.frm,f" })
		@DisplayName("a js or frm file in forms/ or tests/forms/ gives the form name")
		void formFiles(String path, String form) {
			assertEquals(form, SolutionSerializer.getFormNameFromFile(resource(path)));
		}

		@ParameterizedTest
		@ValueSource(strings = { "f.js", "tests/f.js", "forms/sub/f.js", "tests/forms/sub/f.js", "other/forms/f.js",
				"forms/f.less", "tests/forms/f.less", "tests/other/f.js" })
		@DisplayName("every other path gives no form")
		void otherFiles(String path) {
			assertNull(SolutionSerializer.getFormNameFromFile(resource(path)));
		}

		@Test
		@DisplayName("no resource gives no form")
		void nullResource() {
			assertNull(SolutionSerializer.getFormNameFromFile(null));
		}
	}

	@Nested
	@DisplayName("paths of persists")
	class Paths {
		@Test
		@DisplayName("a test form is stored under tests/forms, with its methods in tests/forms/<form>.js")
		void testForm() {
			assertAll(() -> assertEquals("sol/tests/forms/", SolutionSerializer.getRelativePath(testForm, false)),
					() -> assertEquals("sol/tests/forms/tf.frm",
							SolutionSerializer.getRelativeFilePath(testForm, false)),
					() -> assertEquals("tf.frm", SolutionSerializer.getFileName(testForm, false)),
					() -> assertEquals("tf.js", SolutionSerializer.getScriptName(testFormMethod, false)),
					() -> assertEquals("sol/tests/forms/tf.js",
							SolutionSerializer.getScriptPath(testFormMethod, false)),
					() -> assertEquals("sol/tests/forms/tf.js", SolutionSerializer.getScriptPath(testForm, false)),
					() -> assertEquals("sol/tests/forms/tf.js",
							SolutionSerializer.getRelativeFilePath(testFormMethod, false)));
		}

		@Test
		@DisplayName("methods and variables of a test scope are stored in tests/<scope>.js")
		void testScope() {
			ScriptVariable variable = solution.getScriptVariable("x", "testVar");
			assertNotNull(variable);
			assertAll(() -> assertEquals("x.js", SolutionSerializer.getScriptName(testScopeMethod, false)),
					() -> assertEquals("x.js", SolutionSerializer.getFileName(testScopeMethod, false)),
					() -> assertEquals("sol/tests/x.js", SolutionSerializer.getScriptPath(testScopeMethod, false)),
					() -> assertEquals("sol/tests/x.js",
							SolutionSerializer.getRelativeFilePath(testScopeMethod, false)),
					() -> assertEquals("sol/tests/x.js", SolutionSerializer.getScriptPath(variable, false)));
		}

		@Test
		@DisplayName("production forms and scopes keep their paths next to test content")
		void production() {
			ScriptVariable variable = solution.getScriptVariable("y", "prodVar");
			assertAll(() -> assertEquals("sol/forms/", SolutionSerializer.getRelativePath(prodForm, false)),
					() -> assertEquals("sol/forms/pf.frm", SolutionSerializer.getRelativeFilePath(prodForm, false)),
					() -> assertEquals("sol/forms/pf.js", SolutionSerializer.getScriptPath(prodFormMethod, false)),
					() -> assertEquals("sol/y.js", SolutionSerializer.getScriptPath(prodScopeMethod, false)),
					() -> assertEquals("sol/y.js", SolutionSerializer.getScriptPath(variable, false)),
					() -> assertEquals("y.js", SolutionSerializer.getScriptName(prodScopeMethod, false)));
		}

		@Test
		@DisplayName("a solution without test markers, or with an empty test scope list, has the paths it always had")
		void withoutMarkers() throws Exception {
			Solution plain = fixture.newSolution("plain");
			Form form = plain.createNewForm(VALIDATOR, null, "tf", null, true, new Dimension(100, 100));
			ScriptMethod formMethod = form.createNewScriptMethod(VALIDATOR, "testForm");
			ScriptMethod scopeMethod = plain.createNewGlobalScriptMethod(VALIDATOR, "x", "testFoo");
			String[] noTestScopes = new String[0];

			assertAll(() -> assertEquals("plain/forms/tf.frm", SolutionSerializer.getRelativeFilePath(form, false)),
					() -> assertEquals("plain/forms/tf.js", SolutionSerializer.getScriptPath(formMethod, false)),
					() -> assertEquals("plain/x.js", SolutionSerializer.getScriptPath(scopeMethod, false)));

			plain.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, noTestScopes);
			assertEquals("plain/x.js", SolutionSerializer.getScriptPath(scopeMethod, false));
		}

		@Test
		@DisplayName("getScopeScriptPath gives <sol>/<scope>.js for a production scope and <sol>/tests/<scope>.js for a test scope")
		void scopeScriptPath() {
			assertAll(() -> assertEquals("sol/y.js", SolutionSerializer.getScopeScriptPath(solution, "y")),
					() -> assertEquals("sol/tests/x.js", SolutionSerializer.getScopeScriptPath(solution, "x")));
		}
	}

	@Nested
	@DisplayName("removeClashingTestScopes")
	class ClashingScopes {
		@Test
		@DisplayName("a name that also exists as a root <name>.js is removed, the others stay in order")
		void removesClashes() {
			List<String> names = new ArrayList<>(List.of("a", "b", "c"));

			SolutionSerializer.removeClashingTestScopes(names, Set.of("b.js")::contains);

			assertEquals(List.of("a", "c"), names);
		}

		@Test
		@DisplayName("without a root file with the same name nothing is removed")
		void noClash() {
			List<String> names = new ArrayList<>(List.of("a", "b"));

			SolutionSerializer.removeClashingTestScopes(names, name -> false);

			assertEquals(List.of("a", "b"), names);
		}
	}

	@Nested
	@DisplayName("writeRuntimeSolution")
	class RuntimeSolution {
		record Written(Solution solution, Solution[] modules) {
		}

		private Written writeAndRead(Solution toWrite, Solution... modules) throws Exception {
			File file = dir.resolve(toWrite.getName() + ".runtime").toFile();
			SolutionSerializer.writeRuntimeSolution(null, file, toWrite, fixture.repository(),
					modules.length == 0 ? null : modules);
			try (ObjectInputStream in = new ObjectInputStream(new GZIPInputStream(new FileInputStream(file)))) {
				Solution read = (Solution) in.readObject();
				int count = in.readInt();
				Solution[] readModules = count > 0 ? (Solution[]) in.readObject() : new Solution[0];
				return new Written(read, readModules);
			}
		}

		private List<String> names(com.servoy.j2db.persistence.AbstractBase s, Class<? extends IPersist> type) {
			return s.getAllObjectsAsList().stream().filter(type::isInstance).map(p -> ((ISupportName) p).getName())
					.toList();
		}

		@Test
		@DisplayName("the written solution has no test forms and no test scope methods and variables, but all production content")
		void testContentIsOmitted() throws Exception {
			Solution read = writeAndRead(solution).solution();

			assertAll(() -> assertNotNull(read.getForm("pf")), () -> assertNull(read.getForm("tf")),
					() -> assertEquals(List.of("helper"), names(read, ScriptMethod.class)),
					() -> assertEquals(List.of("prodVar"), names(read, ScriptVariable.class)),
					() -> assertEquals(List.of("onShow"), names(read.getForm("pf"), ScriptMethod.class)));
		}

		@Test
		@DisplayName("the live solution is not changed by the write: same children, same parents, same repository")
		void liveSolutionIsNotMutated() throws Exception {
			List<IPersist> before = new ArrayList<>(solution.getAllObjectsAsList());
			int formChildren = testForm.getAllObjectsAsList().size();

			writeAndRead(solution);

			assertAll(() -> assertEquals(before, solution.getAllObjectsAsList()),
					() -> assertSame(testForm, solution.getForm("tf")),
					() -> assertSame(solution, testForm.getParent()),
					() -> assertSame(solution, testScopeMethod.getParent()),
					() -> assertEquals(formChildren, testForm.getAllObjectsAsList().size()),
					() -> assertNotNull(solution.getRepository()), () -> assertTrue(java.util.Arrays
							.asList(solution.getRuntimeProperty(Solution.TEST_SCOPE_NAMES)).contains("x")));
		}

		@Test
		@DisplayName("a solution without test content is written completely")
		void withoutTestContent() throws Exception {
			Solution plain = fixture.newSolution("plain");
			plain.createNewForm(VALIDATOR, null, "tf", null, true, new Dimension(100, 100));
			plain.createNewGlobalScriptMethod(VALIDATOR, "x", "testFoo");
			int children = plain.getAllObjectsAsList().size();

			Solution read = writeAndRead(plain).solution();

			assertAll(() -> assertNotNull(read.getForm("tf")),
					() -> assertEquals(List.of("testFoo"), names(read, ScriptMethod.class)),
					() -> assertEquals(children, read.getAllObjectsAsList().size()));
		}

		@Test
		@DisplayName("the written production children keep their order and have the read solution as parent")
		void childrenOrderAndParent() throws Exception {
			List<IPersist> production = solution.getAllObjectsAsList().stream()
					.filter(p -> !PersistHelper.isTestPersist(p)).toList();

			Solution read = writeAndRead(solution).solution();

			List<IPersist> readChildren = read.getAllObjectsAsList();
			assertAll(() -> assertEquals(production.stream().map(IPersist::getUUID).toList(),
					readChildren.stream().map(IPersist::getUUID).toList()),
					() -> assertTrue(readChildren.stream().allMatch(child -> child.getParent() == read)),
					() -> assertSame(read.getForm("pf"), read.getForm("pf").getScriptMethod("onShow").getParent()),
					() -> assertNull(read.getChild(testForm.getUUID())),
					() -> assertNull(read.getChild(testScopeMethod.getUUID())),
					() -> assertNotNull(read.getChild(prodForm.getUUID())));
		}

		@Test
		@DisplayName("the registered new objects of the written solution contain no test persists")
		void registeredNewObjectsHaveNoTestContent() throws Exception {
			List<UUID> testUuids = List.of(testForm.getUUID(), testFormMethod.getUUID(), testScopeMethod.getUUID(),
					solution.getScriptVariable("x", "testVar").getUUID());
			assertTrue(solution.isRegisteredNew(testForm), "precondition: the fixture registers created persists as new");

			Solution read = writeAndRead(solution).solution();

			List<UUID> readNew = new ArrayList<>();
			read.getRegisteredNewObjects().forEachRemaining(p -> readNew.add(p.getUUID()));
			assertAll(() -> assertTrue(readNew.contains(prodForm.getUUID())),
					() -> assertTrue(readNew.contains(prodFormMethod.getUUID())),
					() -> assertTrue(testUuids.stream().noneMatch(readNew::contains), () -> "new objects: " + readNew),
					() -> assertTrue(solution.isRegisteredNew(testForm)));
		}

		@Test
		@DisplayName("a solution where every child is test content is written without children")
		void onlyTestContent() throws Exception {
			Solution onlyTests = fixture.newSolution("onlytests");
			Form form = onlyTests.createNewForm(VALIDATOR, null, "t1", null, true, new Dimension(100, 100));
			form.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);
			onlyTests.createNewGlobalScriptMethod(VALIDATOR, "tx", "testOnly");
			onlyTests.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, new String[] { "tx" });

			Solution read = writeAndRead(onlyTests).solution();

			assertAll(() -> assertEquals("onlytests", read.getName()),
					() -> assertTrue(read.getAllObjectsAsList().isEmpty()),
					() -> assertEquals(2, onlyTests.getAllObjectsAsList().size()));
		}

		@Test
		@DisplayName("a solution without children is written without children")
		void noChildren() throws Exception {
			Solution empty = fixture.newSolution("empty");

			Solution read = writeAndRead(empty).solution();

			assertAll(() -> assertEquals("empty", read.getName()),
					() -> assertTrue(read.getAllObjectsAsList().isEmpty()));
		}

		@Test
		@DisplayName("test content of a module solution is omitted as well, and the live module is not changed")
		void moduleTestContentIsOmitted() throws Exception {
			Solution module = fixture.newSolution("mod");
			module.createNewForm(VALIDATOR, null, "mp", null, true, new Dimension(100, 100));
			Form moduleTestForm = module.createNewForm(VALIDATOR, null, "mt", null, true, new Dimension(100, 100));
			moduleTestForm.setRuntimeProperty(Form.TEST_FORM, Boolean.TRUE);
			module.createNewGlobalScriptMethod(VALIDATOR, "mx", "testMod");
			module.createNewGlobalScriptMethod(VALIDATOR, "mo", "modHelper");
			module.setRuntimeProperty(Solution.TEST_SCOPE_NAMES, new String[] { "mx" });
			List<IPersist> before = new ArrayList<>(module.getAllObjectsAsList());

			Written written = writeAndRead(solution, module);

			Solution readModule = written.modules()[0];
			assertAll(() -> assertEquals(1, written.modules().length), () -> assertEquals("mod", readModule.getName()),
					() -> assertNotNull(readModule.getForm("mp")), () -> assertNull(readModule.getForm("mt")),
					() -> assertEquals(List.of("modHelper"), names(readModule, ScriptMethod.class)),
					() -> assertNull(written.solution().getForm("tf")),
					() -> assertEquals(before, module.getAllObjectsAsList()),
					() -> assertSame(moduleTestForm, module.getForm("mt")),
					() -> assertNotNull(module.getRepository()));
		}
	}
}
