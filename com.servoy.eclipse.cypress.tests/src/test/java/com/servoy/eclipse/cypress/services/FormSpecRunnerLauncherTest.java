package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FormSpecRunnerLauncherTest
{
	@TempDir
	Path tempDir;

	private final FormSpecRunner runner = new FormSpecRunner();

	@Test
	void resolveLocalCypressCmd_returnsNullWhenNoLauncherExists()
	{
		assertNull(runner.resolveLocalCypressCmd(tempDir));
	}

	@Test
	void resolveLocalCypressCmd_findsUnixLauncher() throws IOException
	{
		Path launcher = Files.createFile(tempDir.resolve("cypress"));
		assertEquals(launcher.toString(), runner.resolveLocalCypressCmd(tempDir));
	}

	@Test
	void resolveLocalCypressCmd_prefersCmdLauncherOverUnixLauncher() throws IOException
	{
		Files.createFile(tempDir.resolve("cypress"));
		Path cmd = Files.createFile(tempDir.resolve("cypress.cmd"));
		assertEquals(cmd.toString(), runner.resolveLocalCypressCmd(tempDir));
	}

	@Test
	void executeTestSetup_requiresAllArguments()
	{
		String expected = "Error: serverName, tableName, and columnValues are required.";
		assertEquals(expected, runner.executeTestSetup(null, "t", Map.of("a", 1)));
		assertEquals(expected, runner.executeTestSetup("s", null, Map.of("a", 1)));
		assertEquals(expected, runner.executeTestSetup("s", "t", null));
		assertEquals(expected, runner.executeTestSetup("s", "t", Map.of()));
	}

	@Test
	void executeTestSetup_withoutApplicationServer_reportsItIsNotRunning()
	{
		assertEquals("Error: Servoy application server is not running.", runner.executeTestSetup("s", "t", Map.of("a", 1)));
	}

	@Test
	void executeTestTeardown_requiresAllArguments()
	{
		String expected = "Error: serverName, tableName, whereColumn, and whereValue are required.";
		assertEquals(expected, runner.executeTestTeardown(null, "t", "c", 1));
		assertEquals(expected, runner.executeTestTeardown("s", null, "c", 1));
		assertEquals(expected, runner.executeTestTeardown("s", "t", null, 1));
		assertEquals(expected, runner.executeTestTeardown("s", "t", "c", null));
	}

	@Test
	void executeTestTeardown_withoutApplicationServer_reportsItIsNotRunning()
	{
		assertEquals("Error: Servoy application server is not running.", runner.executeTestTeardown("s", "t", "c", 1));
	}

	@Test
	void typeCheckE2E_withoutInstalledTypescript_isSkipped()
	{
		String result = runner.typeCheckE2E(tempDir);
		assertTrue(result.startsWith("Type check skipped: dependencies not installed"), result);
	}

	@Test
	void typeCheckE2E_withTypescriptButNoNode_isSkipped() throws IOException
	{
		Path bin = Files.createDirectories(tempDir.resolve("node_modules").resolve("typescript").resolve("bin"));
		Files.createFile(bin.resolve("tsc"));
		assertEquals("Type check skipped: Node.js is not available", runner.typeCheckE2E(tempDir));
	}

	@Test
	void cancel_withoutRunningProcess_doesNothing()
	{
		assertDoesNotThrow(runner::cancel);
	}
}
