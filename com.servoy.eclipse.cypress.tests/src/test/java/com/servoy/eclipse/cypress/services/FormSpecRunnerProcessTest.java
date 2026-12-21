package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.services.CypressToolchain.NodeTools;
import com.servoy.eclipse.model.nature.ServoyProject;

/**
 * Drives the process, install and E2E-run code of {@link FormSpecRunner} with the seams for the workspace root, cache folder, node tools, active
 * project and web server port replaced, and a tiny script standing in for node and for the Cypress launcher.
 */
class FormSpecRunnerProcessTest
{
	private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");

	@TempDir
	Path tempDir;

	private NodeTools tools = NodeTools.empty();

	private final class StubRunner extends FormSpecRunner
	{
		@Override
		Path getWorkspaceRoot()
		{
			return tempDir.resolve("ws");
		}

		@Override
		Path resolveCacheFolder()
		{
			return tempDir.resolve("cache");
		}

		@Override
		NodeTools resolveNodeTools()
		{
			return tools;
		}

		@Override
		ServoyProject getActiveProject()
		{
			return null;
		}

		@Override
		int getWebServerPort()
		{
			return 8183;
		}
	}

	private FormSpecRunner runner;

	@BeforeEach
	void setUp()
	{
		runner = new StubRunner();
	}

	/** Writes an executable script that prints the given line and exits with the given code; returns it. */
	private static Path script(Path dir, String name, String printedLine, int exitCode) throws IOException
	{
		Files.createDirectories(dir);
		Path file = dir.resolve(WINDOWS ? name + ".cmd" : name);
		String body = WINDOWS
			? "@echo off\r\necho " + printedLine + "\r\nexit /b " + exitCode + "\r\n"
			: "#!/bin/sh\necho '" + printedLine + "'\nexit " + exitCode + "\n";
		Files.writeString(file, body, StandardCharsets.UTF_8);
		file.toFile().setExecutable(true);
		return file;
	}

	private void useNode(int exitCode, String printedLine) throws IOException
	{
		File node = script(tempDir.resolve("tools"), "node", printedLine, exitCode).toFile();
		tools = new NodeTools(node, tempDir.resolve("tools").resolve("npm-cli.js").toFile(), null, false);
	}

	private Path projectWithCypressPackage(String name) throws IOException
	{
		Path project = tempDir.resolve(name);
		Path bin = Files.createDirectories(project.resolve("node_modules").resolve("cypress").resolve("bin"));
		Files.writeString(bin.resolve("cypress"), "// cli", StandardCharsets.UTF_8);
		return project;
	}

	@Test
	void ensureCypressBinary_withoutThePackage_reportsItIsNotInstalled()
	{
		String error = runner.ensureCypressBinary(tempDir.resolve("empty"));
		assertTrue(error.startsWith("Error: Cypress package not installed in "), error);
	}

	@Test
	void ensureCypressBinary_withoutNode_reportsNodeMissing() throws IOException
	{
		String error = runner.ensureCypressBinary(projectWithCypressPackage("p1"));
		assertTrue(error.startsWith("Error: Node.js is not available"), error);
	}

	@Test
	void ensureCypressBinary_whenVerifySucceeds_returnsNullAndCachesTheResult() throws IOException
	{
		useNode(0, "verified");
		Path project = projectWithCypressPackage("p2");
		assertNull(runner.ensureCypressBinary(project));
		// the second call is answered from the verified cache, so a node that now fails does not matter
		useNode(5, "broken");
		assertNull(runner.ensureCypressBinary(project));
		assertTrue(Files.isDirectory(tempDir.resolve("cache")), "the cache folder is created");
	}

	@Test
	void ensureCypressBinary_whenVerifyAndInstallFail_returnsTheInstallFailure() throws IOException
	{
		useNode(3, "no binary");
		String error = runner.ensureCypressBinary(projectWithCypressPackage("p3"));
		assertNotNull(error);
		assertTrue(error.startsWith("Error"), error);
		assertTrue(error.contains("Cypress binary install"), error);
	}

	@Test
	void ensureCypressInstalled_withoutNode_reportsNodeMissing()
	{
		String error = runner.ensureCypressInstalled(tempDir.resolve("fresh"));
		assertTrue(error.startsWith("Error: Node.js is not available"), error);
	}

	@Test
	void ensureCypressInstalled_writesPackageJsonAndReportsAFailingInstall() throws IOException
	{
		useNode(4, "install broke");
		Path dir = tempDir.resolve("fresh2");
		String error = runner.ensureCypressInstalled(dir);
		assertNotNull(error);
		String packageJson = Files.readString(dir.resolve("package.json"), StandardCharsets.UTF_8);
		assertTrue(packageJson.contains("\"cypress\": \"" + FormSpecRunner.DEFAULT_CYPRESS_VERSION + "\""), packageJson);
		assertTrue(error.contains("Cypress package install"), error);
	}

	@Test
	void ensureCypressInstalled_withMatchingInstalledPackage_skipsTheInstall() throws IOException
	{
		useNode(0, "ok");
		Path project = projectWithCypressPackage("p4");
		Files.writeString(project.resolve("node_modules").resolve("cypress").resolve("package.json"), "{ \"version\": \"15.0.0\" }",
			StandardCharsets.UTF_8);
		assertNull(runner.ensureCypressInstalled(project));
		assertTrue(Files.notExists(project.resolve("package.json")), "no install means no generated package.json");
	}

	@Test
	void ensureCypressInstalled_withOtherMajorVersion_installsAgain() throws IOException
	{
		useNode(0, "ok");
		Path project = projectWithCypressPackage("p5");
		Files.writeString(project.resolve("node_modules").resolve("cypress").resolve("package.json"), "{ \"version\": \"9.1.0\" }",
			StandardCharsets.UTF_8);
		assertNull(runner.ensureCypressInstalled(project));
		assertTrue(Files.exists(project.resolve("package.json")), "an old major version triggers a new install");
	}

	@Test
	void typeCheckE2E_reportsSuccessFailureAndBlankFailure() throws IOException
	{
		Path scripts = tempDir.resolve("scripts");
		Path tsc = Files.createDirectories(scripts.resolve("node_modules").resolve("typescript").resolve("bin")).resolve("tsc");
		Files.writeString(tsc, "// tsc", StandardCharsets.UTF_8);
		useNode(0, "fine");
		assertNull(runner.typeCheckE2E(scripts));
		useNode(2, "error TS1: bad");
		String diagnostics = runner.typeCheckE2E(scripts);
		assertTrue(diagnostics.contains("error TS1: bad"), diagnostics);
	}

	@Test
	void getNodePath_returnsTheResolvedNode() throws IOException
	{
		useNode(0, "x");
		assertEquals(tools.node(), runner.getNodePath());
	}

	@Test
	void configureCypressEnvironment_setsTheCacheFolder() throws IOException
	{
		useNode(0, "x");
		ProcessBuilder pb = new ProcessBuilder("irrelevant");
		runner.configureCypressEnvironment(pb, tempDir.resolve("proj"));
		assertEquals(tempDir.resolve("cache").toString(), pb.environment().get("CYPRESS_CACHE_FOLDER"));
		assertTrue(Files.isDirectory(tempDir.resolve("cache")));
	}

	/** Builds the e2e-test-scripts tree with a local Cypress launcher that prints the line and exits with the code. */
	private Path e2eProject(String printedLine, int exitCode) throws IOException
	{
		Path scripts = tempDir.resolve("ws").resolve("jenkins-custom").resolve("e2e-test-scripts");
		Files.createDirectories(scripts.resolve("cypress").resolve("e2e"));
		Files.writeString(scripts.resolve("cypress").resolve("e2e").resolve("login.cy.ts"), "// spec", StandardCharsets.UTF_8);
		script(scripts.resolve("node_modules").resolve(".bin"), "cypress", printedLine, exitCode);
		Path bin = Files.createDirectories(scripts.resolve("node_modules").resolve("cypress").resolve("bin"));
		Files.writeString(bin.resolve("cypress"), "// cli", StandardCharsets.UTF_8);
		return scripts;
	}

	@Test
	void runE2ECypressTests_passingRun_reportsSuccessAndMeasuredLayout() throws IOException
	{
		useNode(0, "verified");
		Path scripts = e2eProject(FormSpecRunner.SVY_MEASURE_MARKER + " width=800", 0);
		String result = runner.runE2ECypressTests("login", true);
		assertTrue(result.startsWith("**E2E Spec Results: login**"), result);
		assertTrue(result.contains("**Measured layout:**"), result);
		assertTrue(result.contains("width=800"), result);
		assertTrue(result.contains("All tests passed!"), result);
		String config = Files.readString(scripts.resolve("cypress.config.js"), StandardCharsets.UTF_8);
		assertTrue(config.contains("baseUrl: 'http://localhost:8183'"), config);
	}

	@Test
	void runE2ECypressTests_failingRun_reportsFailure() throws IOException
	{
		useNode(0, "verified");
		e2eProject("boom", 1);
		String result = runner.runE2ECypressTests("login", false);
		assertTrue(result.startsWith("**E2E Spec Results: login**"), result);
		assertTrue(result.contains("Some tests failed:"), result);
		assertTrue(result.contains("boom"), result);
	}

	@Test
	void runE2ECypressTests_withoutTheSpec_reportsItIsMissing() throws IOException
	{
		useNode(0, "verified");
		e2eProject("x", 0);
		String result = runner.runE2ECypressTests("doesNotExist", true);
		assertTrue(result.startsWith("Error: E2E spec file not found for 'doesNotExist'."), result);
	}

	@Test
	void runE2ECypressTests_findsASpecInASubfolderByItsBareName() throws IOException
	{
		useNode(0, "verified");
		Path scripts = e2eProject("ok", 0);
		Files.createDirectories(scripts.resolve("cypress").resolve("e2e").resolve("appB"));
		Files.writeString(scripts.resolve("cypress").resolve("e2e").resolve("appB").resolve("orders.cy.js"), "// spec", StandardCharsets.UTF_8);
		String result = runner.runE2ECypressTests("orders", true);
		assertTrue(result.contains("All tests passed!"), result);
	}

	@Test
	void runFormCypressTests_withoutAnActiveProject_reportsIt()
	{
		assertEquals("Error: No active Servoy project.", runner.runFormCypressTests("f", true));
		assertEquals("Error: Form name must not be null or empty.", runner.runFormCypressTests(" ", true));
	}
}
