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
package com.servoy.eclipse.jsunit.runner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.j2db.FlattenedSolution;

/**
 * {@link JSUnitCoverageWriter#write} writes the coverage JSON file from the hits per source. Scopes and forms whose
 * declaring solution can not be resolved are attributed to the active solution; without a flattened solution no report
 * is written (SVY-21638).
 */
class JSUnitCoverageWriterWriteTest {
	private static final String SCOPE_SOURCE = "sol/scopes/utils/f";
	private static final String FORM_SOURCE = "sol/forms/f1/onShow";
	// type -> scope/form -> source -> function -> line -> hits
	private static final Map<String, Map<String, Map<String, Map<String, Map<Integer, Integer>>>>> HITS = Map.of( //
			"scopes", Map.of("utils", Map.of(SCOPE_SOURCE, Map.of("f", Map.of(2, 1)))), //
			"forms", Map.of("f1", Map.of(FORM_SOURCE, Map.of("onShow", Map.of(5, 2)))));
	// source -> function -> reachable lines
	private static final Map<String, Map<String, Set<Integer>>> REACHABLE = Map.of( //
			SCOPE_SOURCE, Map.of("f", Set.of(2, 3)), //
			FORM_SOURCE, Map.of("onShow", Set.of(5, 6, 7)));

	@TempDir
	Path dir;
	private MockedStatic<ServoyLog> log;
	/** a flattened solution that resolves nothing: no solution names, script methods, scopes or forms */
	private FlattenedSolution unresolving;

	@BeforeEach
	void setUp() {
		log = mockStatic(ServoyLog.class);
		unresolving = mock(FlattenedSolution.class);
	}

	@AfterEach
	void tearDown() {
		log.close();
	}

	private static String withoutTimestamp(String json) {
		return json.replaceAll("\"timestamp\": \"[^\"]*\"", "\"timestamp\": \"\"");
	}

	@Test
	void writesTheJsonOfTheCoverageToTheFile() throws IOException {
		Path out = dir.resolve("jsunit-coverage.json");

		JSUnitCoverageWriter.write(HITS, REACHABLE, "sol", unresolving, out.toString());

		String written = Files.readString(out, StandardCharsets.UTF_8);
		assertEquals(withoutTimestamp(JSUnitCoverageWriter.buildJson(HITS, REACHABLE, "sol", unresolving)),
				withoutTimestamp(written));
		assertTrue(written.contains("\"summary\": { \"coveredLines\": 2, \"uncoveredLines\": 3 }"), written);
		log.verify(() -> ServoyLog.logInfo("JSUnit coverage written to: " + out));
	}

	@Test
	void unresolvedScopesAndFormsGoToTheActiveSolution() {
		String json = JSUnitCoverageWriter.buildJson(HITS, REACHABLE, "sol", unresolving);

		assertTrue(json.contains("\"name\": \"utils\",\n      \"solution\": \"sol\""), json);
		assertTrue(json.contains("\"name\": \"f1\",\n      \"solution\": \"sol\""), json);
		log.verify(() -> ServoyLog.logWarning(
				startsWith("JSUnit coverage: could not resolve declaring solution for function 'f' of scope 'utils'"),
				isNull()));
		log.verify(() -> ServoyLog.logWarning(
				startsWith("JSUnit coverage: could not resolve declaring solution for form 'f1'"), isNull()));
	}

	@Test
	void reachableLinesOfAFunctionAreTakenFromItsOwnSource() {
		// another source has a function with the same name: its lines must not be reported for this one
		Map<String, Map<String, Set<Integer>>> reachable = Map.of( //
				FORM_SOURCE, Map.of("onShow", Set.of(5, 9)), //
				"other/forms/f1/onShow", Map.of("onShow", Set.of(5, 42)));

		String json = JSUnitCoverageWriter.buildJson(
				Map.of("forms", Map.of("f1", Map.of(FORM_SOURCE, Map.of("onShow", Map.of(5, 1))))), reachable, "sol",
				unresolving);

		assertTrue(json.contains("\"coveredLines\": [5],\n          \"uncoveredLines\": [9]"), json);
	}

	@Test
	void nothingIsWrittenWithoutDataOrPath() {
		Path out = dir.resolve("none.json");
		JSUnitCoverageWriter.write(null, null, "sol", unresolving, out.toString());
		JSUnitCoverageWriter.write(HITS, REACHABLE, "sol", unresolving, null);
		JSUnitCoverageWriter.write(HITS, REACHABLE, "sol", unresolving, "");

		assertFalse(Files.exists(out));
		log.verifyNoInteractions();
	}

	@Test
	void nothingIsWrittenWithoutFlattenedSolution() {
		Path out = dir.resolve("jsunit-coverage.json");

		JSUnitCoverageWriter.write(HITS, REACHABLE, "sol", null, out.toString());

		assertFalse(Files.exists(out));
		log.verify(() -> ServoyLog.logWarning(startsWith("JSUnit coverage: no flattened solution available"), isNull()));
	}

	@Test
	void writeFailureIsLogged() {
		// a directory cannot be opened as a file
		JSUnitCoverageWriter.write(HITS, REACHABLE, "sol", unresolving, dir.toString());

		log.verify(
				() -> ServoyLog.logError(eq("Failed to write JSUnit coverage JSON to " + dir), any(IOException.class)));
	}
}
