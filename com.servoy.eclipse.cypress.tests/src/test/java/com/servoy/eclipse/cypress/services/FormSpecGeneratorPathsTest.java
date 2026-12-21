package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The spec and setup file lookups of {@link FormSpecGenerator}, with the cy-form and cy-form-spec folders replaced through the test seams. */
class FormSpecGeneratorPathsTest
{
	@TempDir
	Path tempDir;

	private Path specDir;
	private Path setupDir;
	private FormSpecGenerator generator;

	@BeforeEach
	void setUp() throws IOException
	{
		specDir = Files.createDirectories(tempDir.resolve("cy-form"));
		setupDir = Files.createDirectories(tempDir.resolve("cy-form-spec"));
		generator = new FormSpecGenerator()
		{
			@Override
			Path resolveFormSpecDir()
			{
				return specDir;
			}

			@Override
			Path resolveFormSetupDir()
			{
				return setupDir;
			}
		};
	}

	private static Path touch(Path dir, String name) throws IOException
	{
		return Files.writeString(dir.resolve(name), "//");
	}

	@Test
	void getFormSpecDir_returnsTheSpecFolder()
	{
		assertEquals(specDir, generator.getFormSpecDir());
	}

	@Test
	void specExists_needsBothTheSpecAndTheSetupFile() throws IOException
	{
		assertFalse(generator.specExists("orders", "sol"));
		touch(specDir, "sol.orders.spec.cy.js");
		assertFalse(generator.specExists("orders", "sol"), "the setup file is still missing");
		touch(setupDir, "sol.orders.spec.ts");
		assertTrue(generator.specExists("orders", "sol"));
	}

	@Test
	void specExists_acceptsTheOldUnprefixedFiles() throws IOException
	{
		touch(specDir, "orders.spec.cy.ts");
		touch(setupDir, "orders.spec.js");
		assertTrue(generator.specExists("orders", "sol"));
	}

	@Test
	void getSpecFilePath_returnsTheExistingFileOrANewJsPath() throws IOException
	{
		assertEquals(specDir.resolve("sol.orders.spec.cy.js"), generator.getSpecFilePath("orders", "sol"));
		Path existing = touch(specDir, "sol.orders.spec.cy.ts");
		assertEquals(existing, generator.getSpecFilePath("orders", "sol"));
	}

	@Test
	void getSpecFilePath_usesTsForANewSpecWhenTsSpecsDominate() throws IOException
	{
		touch(specDir, "sol.a.spec.cy.ts");
		touch(specDir, "sol.b.spec.cy.ts");
		touch(specDir, "sol.c.spec.cy.js");
		assertEquals(specDir.resolve("sol.orders.spec.cy.ts"), generator.getSpecFilePath("orders", "sol"));
	}

	@Test
	void getSetupFilePath_returnsTheExistingFileOrANewJsPath() throws IOException
	{
		assertEquals(setupDir.resolve("sol.orders.spec.js"), generator.getSetupFilePath("orders", "sol"));
		Path existing = touch(setupDir, "sol.orders.spec.ts");
		assertEquals(existing, generator.getSetupFilePath("orders", "sol"));
	}

	@Test
	void findExistingSpecFile_prefersThePrefixedFileAndFallsBackToTheUnprefixedOne() throws IOException
	{
		assertNull(generator.findExistingSpecFile("orders", "sol"));
		Path unprefixed = touch(specDir, "orders.spec.cy.js");
		assertEquals(unprefixed, generator.findExistingSpecFile("orders", "sol"));
		Path prefixed = touch(specDir, "sol.orders.spec.cy.js");
		assertEquals(prefixed, generator.findExistingSpecFile("orders", "sol"));
	}

	@Test
	void findExistingSetupFile_prefersThePrefixedFileAndFallsBackToTheUnprefixedOne() throws IOException
	{
		assertNull(generator.findExistingSetupFile("orders", "sol"));
		Path unprefixed = touch(setupDir, "orders.spec.js");
		assertEquals(unprefixed, generator.findExistingSetupFile("orders", "sol"));
		Path prefixed = touch(setupDir, "sol.orders.spec.ts");
		assertEquals(prefixed, generator.findExistingSetupFile("orders", "sol"));
	}
}
