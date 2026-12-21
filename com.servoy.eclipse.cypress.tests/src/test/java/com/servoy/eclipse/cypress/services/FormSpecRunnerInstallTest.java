package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.services.CypressToolchain.NodeTools;
import com.servoy.eclipse.model.nature.ServoyProject;

/**
 * The install steps of {@link FormSpecRunner}: the project-local package install, the fallback to the internal Cypress install, and the Cypress
 * binary install after a failed verify. A small script stands in for node and answers per command ("install" or "verify").
 */
class FormSpecRunnerInstallTest
{
	private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");

	@TempDir
	Path tempDir;

	private NodeTools tools = NodeTools.empty();

	private final FormSpecRunner runner = new FormSpecRunner()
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
	};

	/**
	 * A node stand-in. "install" exits with installExit and, when createsBinary, leaves a marker file; "verify" passes only when the marker
	 * exists.
	 */
	private void useNode(int installExit, boolean createsBinary) throws IOException
	{
		Path dir = Files.createDirectories(tempDir.resolve("tools"));
		Path marker = dir.resolve("binary.flag");
		Path script;
		if (WINDOWS)
		{
			script = dir.resolve("node.cmd");
			Files.writeString(script, "@echo off\r\n" +
				"if \"%~2\"==\"install\" (\r\n" +
				"  echo installing\r\n" +
				(createsBinary ? "  echo x> \"" + marker + "\"\r\n" : "") +
				"  exit /b " + installExit + "\r\n" +
				")\r\n" +
				"if exist \"" + marker + "\" (\r\n" +
				"  echo verified\r\n" +
				"  exit /b 0\r\n" +
				")\r\n" +
				"echo binary missing\r\n" +
				"exit /b 1\r\n", StandardCharsets.UTF_8);
		}
		else
		{
			script = dir.resolve("node");
			Files.writeString(script, "#!/bin/sh\n" +
				"if [ \"$2\" = \"install\" ]; then echo installing; " + (createsBinary ? "touch '" + marker + "'; " : "") + "exit " + installExit + "; fi\n" +
				"if [ -f '" + marker + "' ]; then echo verified; exit 0; fi\n" +
				"echo 'binary missing'; exit 1\n", StandardCharsets.UTF_8);
		}
		script.toFile().setExecutable(true);
		File npm = dir.resolve("npm-cli.js").toFile();
		tools = new NodeTools(script.toFile(), npm, null, false);
	}

	private Path projectWithCypressPackage(String name) throws IOException
	{
		Path project = tempDir.resolve(name);
		Path bin = Files.createDirectories(project.resolve("node_modules").resolve("cypress").resolve("bin"));
		Files.writeString(bin.resolve("cypress"), "// cli");
		return project;
	}

	@Test
	void ensureCypressBinary_installsTheBinaryWhenVerifyFailsAndVerifiesAgain() throws IOException
	{
		useNode(0, true);
		assertNull(runner.ensureCypressBinary(projectWithCypressPackage("p1")));
		assertTrue(Files.exists(tempDir.resolve("tools").resolve("binary.flag")), "the binary install ran");
	}

	@Test
	void ensureCypressBinary_reportsAnInstallThatLeavesNoUsableBinary() throws IOException
	{
		useNode(0, false);
		String error = runner.ensureCypressBinary(projectWithCypressPackage("p2"));
		assertTrue(error.startsWith("Error: Cypress binary install did not produce a usable binary."), error);
		assertTrue(error.contains("Install output (last lines):"), error);
		assertTrue(error.contains("Verify output (last lines):"), error);
	}

	private Path e2eProject(String packageJson) throws IOException
	{
		Path scripts = Files.createDirectories(tempDir.resolve("ws").resolve("jenkins-custom").resolve("e2e-test-scripts"));
		Files.createDirectories(scripts.resolve("cypress").resolve("e2e"));
		Files.writeString(scripts.resolve("cypress").resolve("e2e").resolve("login.cy.ts"), "// spec");
		Files.writeString(scripts.resolve("package.json"), packageJson);
		return scripts;
	}

	@Test
	void e2eRun_installsTheProjectPackagesWhenCypressIsListedButNotInstalled() throws IOException
	{
		useNode(4, false);
		e2eProject("{ \"devDependencies\": { \"cypress\": \"^15.0.0\" } }");
		String result = runner.runE2ECypressTests("login", true);
		assertTrue(result.startsWith("Error: Package install for the e2e-test-scripts project failed (exit code 4)."), result);
	}

	@Test
	void e2eRun_withoutCypressInThePackage_fallsBackToTheInternalCypressInstall() throws IOException
	{
		useNode(4, false);
		e2eProject("{ \"devDependencies\": { \"left-pad\": \"1.0.0\" } }");
		String result = runner.runE2ECypressTests("login", true);
		assertTrue(result.startsWith("Error: Cypress package install failed (exit code 4)."), result);
		Path internalDir = runner.getCypressDir(tempDir.resolve("ws"));
		assertTrue(Files.exists(internalDir.resolve("package.json")), "the internal Cypress project is created");
	}

	@Test
	void e2eRun_withAProjectThatListsTypescriptButHasNotInstalledIt_installsAgain() throws IOException
	{
		useNode(4, false);
		Path scripts = e2eProject("{ \"devDependencies\": { \"cypress\": \"^15.0.0\", \"typescript\": \"^5.0.0\" } }");
		Path bin = Files.createDirectories(scripts.resolve("node_modules").resolve(".bin"));
		Files.writeString(bin.resolve(WINDOWS ? "cypress.cmd" : "cypress"), "launcher");
		String result = runner.runE2ECypressTests("login", true);
		assertTrue(result.startsWith("Error: Package install for the e2e-test-scripts project failed"), result);
	}
}
