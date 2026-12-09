package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


/**
 * SVY-21802: TypeScript related behaviour of the runner and discovery. {@code FormSpecRunner.typeCheckE2E} returns its "skipped" note before any
 * node tooling is resolved when typescript is not installed. The .cy.ts over .cy.js preference inside {@code runE2ECypressTests} needs a live
 * workspace and Cypress process, so it is not covered here.
 */
@DisplayName("SVY-21802 runner and discovery")
class CypressTypeScriptRunnerAndDiscoveryTest
{
	@TempDir
	Path scriptsDir;

	@Test
	@DisplayName("typeCheckE2E reports a skipped note when typescript is not installed")
	void typeCheckSkippedWithoutTypescript() throws IOException
	{
		Files.createDirectories(scriptsDir.resolve("node_modules"));

		String result = new FormSpecRunner().typeCheckE2E(scriptsDir);

		assertTrue(result != null && result.startsWith("Type check skipped"), "unexpected result: " + result);
	}

	@Test
	@DisplayName("discovery lists foo once when foo.cy.js and foo.cy.ts both exist")
	void duplicateBaseNameListedOnce() throws Exception
	{
		Files.createFile(scriptsDir.resolve("foo.cy.js"));
		Files.createFile(scriptsDir.resolve("foo.cy.ts"));
		Files.createFile(scriptsDir.resolve("bar.cy.ts"));

		// collectE2ETestNames is package-private: the public discover* methods resolve the directory from the live workspace.
		List<String> names = new CypressTestDiscoveryService().collectE2ETestNames(scriptsDir, scriptsDir);

		assertEquals(1, names.stream().filter("foo"::equals).count(), "foo must be listed once but was " + names);
		assertTrue(names.contains("bar"), names.toString());
	}
}
