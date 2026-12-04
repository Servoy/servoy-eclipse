package com.servoy.eclipse.cypress.plainjunit.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.services.CypressSupportScaffold;

/**
 * SVY-21802: covers {@link CypressSupportScaffold#ensureTypeDeclarations(Path)}: the ambient declarations of login, measureAtViewport and
 * measureContainer are written once, appended (sentinel merge) to a pre-existing index.d.ts without losing its content, and never duplicated.
 */
@DisplayName("CypressSupportScaffold.ensureTypeDeclarations")
class CypressSupportScaffoldTypeDeclarationsTest
{
	@TempDir
	Path supportDir;

	private String readDts() throws IOException
	{
		return Files.readString(supportDir.resolve("index.d.ts"), StandardCharsets.UTF_8);
	}

	private static int occurrences(String haystack, String needle)
	{
		int count = 0;
		int idx = 0;
		while ((idx = haystack.indexOf(needle, idx)) >= 0)
		{
			count++;
			idx += needle.length();
		}
		return count;
	}

	@Test
	@DisplayName("declares login, measureAtViewport and measureContainer on Cypress.Chainable")
	void declaresCommands() throws IOException
	{
		CypressSupportScaffold.ensureTypeDeclarations(supportDir);

		String dts = readDts();
		assertTrue(dts.contains("declare namespace Cypress"), dts);
		assertTrue(dts.contains("interface Chainable"), dts);
		assertTrue(dts.contains("login("), dts);
		assertTrue(dts.contains("measureAtViewport("), dts);
		assertTrue(dts.contains("measureContainer("), dts);
	}

	@Test
	@DisplayName("a second run leaves the file identical")
	void idempotent() throws IOException
	{
		CypressSupportScaffold.ensureTypeDeclarations(supportDir);
		String first = readDts();

		CypressSupportScaffold.ensureTypeDeclarations(supportDir);

		assertEquals(first, readDts());
		assertEquals(1, occurrences(readDts(), "measureContainer("));
	}

	@Test
	@DisplayName("appends the declarations to an existing index.d.ts and keeps its content")
	void sentinelMerge() throws IOException
	{
		String user = "declare const myGlobal: string;";
		Files.writeString(supportDir.resolve("index.d.ts"), user, StandardCharsets.UTF_8);

		CypressSupportScaffold.ensureTypeDeclarations(supportDir);

		String dts = readDts();
		assertTrue(dts.startsWith(user), dts);
		assertTrue(dts.contains("measureAtViewport("), dts);

		CypressSupportScaffold.ensureTypeDeclarations(supportDir);
		assertEquals(dts, readDts(), "merge must be idempotent");
	}
}
