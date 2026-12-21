package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The package.json merge cases of {@link CypressTypeScriptScaffold} that the other scaffold tests leave out, and a stale or unreadable tsconfig. */
class CypressTypeScriptScaffoldMergeTest
{
	@TempDir
	Path tempDir;

	@Test
	void merge_ofAJsonArray_changesNothing() throws IOException
	{
		assertNull(CypressTypeScriptScaffold.mergePackageJson("[1, 2]"));
	}

	@Test
	void merge_withDevDependenciesThatAreNoObject_changesNothing() throws IOException
	{
		assertNull(CypressTypeScriptScaffold.mergePackageJson("{ \"devDependencies\": \"oops\" }"));
	}

	@Test
	void merge_withScriptsThatAreNoObject_stillAddsTheMissingDependencies() throws IOException
	{
		String merged = CypressTypeScriptScaffold.mergePackageJson("{ \"scripts\": \"oops\" }");
		assertTrue(merged.contains("\"typescript\""), merged);
		assertTrue(merged.contains("\"@types/node\""), merged);
		assertTrue(merged.contains("\"scripts\" : \"oops\""), merged);
	}

	@Test
	void merge_withScriptsThatAreNoObjectAndAllDependencies_changesNothing() throws IOException
	{
		assertNull(CypressTypeScriptScaffold.mergePackageJson(
			"{ \"devDependencies\": { \"typescript\": \"5\", \"@types/node\": \"20\" }, \"scripts\": \"oops\" }"));
	}

	@Test
	void ensureTypeScriptSupport_rewritesATsconfigWithoutCypressAndAnUnreadableOne() throws IOException
	{
		Path stale = Files.createDirectories(tempDir.resolve("stale"));
		Files.writeString(stale.resolve("tsconfig.json"), "{ \"compilerOptions\": {} }");
		CypressTypeScriptScaffold.ensureTypeScriptSupport(stale);
		assertEquals(CypressTypeScriptScaffold.tsConfigContent(), Files.readString(stale.resolve("tsconfig.json")));

		Path unreadable = Files.createDirectories(tempDir.resolve("unreadable"));
		// a directory with the name of the file cannot be read as text, and cannot be overwritten either
		Files.createDirectories(unreadable.resolve("tsconfig.json"));
		CypressTypeScriptScaffold.ensureTypeScriptSupport(unreadable);
		assertTrue(Files.isDirectory(unreadable.resolve("tsconfig.json")), "the failure is logged and swallowed");
	}
}
