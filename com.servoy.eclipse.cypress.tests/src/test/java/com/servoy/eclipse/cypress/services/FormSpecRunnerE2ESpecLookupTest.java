package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.services.CypressToolchain.NodeTools;
import com.servoy.eclipse.model.nature.ServoyProject;

/**
 * How {@link FormSpecRunner#runE2ECypressTests} finds the spec when the active solution has its own folder under cypress/e2e: first in that
 * folder, then relative to the e2e folder, then by a recursive search that prefers .cy.ts. The local Cypress launcher prints its arguments, so the
 * chosen spec shows in the output.
 */
class FormSpecRunnerE2ESpecLookupTest
{
	private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");

	@TempDir
	Path tempDir;

	private NodeTools tools;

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
			IProject project = mock(IProject.class);
			doReturn("mysol").when(project).getName();
			return new ServoyProject()
			{
				@Override
				public IProject getProject()
				{
					return project;
				}
			};
		}

		@Override
		int getWebServerPort()
		{
			return 8183;
		}
	};

	private static void script(Path dir, String name, String body) throws IOException
	{
		Files.createDirectories(dir);
		Path file = dir.resolve(WINDOWS ? name + ".cmd" : name);
		Files.writeString(file, WINDOWS ? "@echo off\r\n" + body + "\r\nexit /b 0\r\n" : "#!/bin/sh\n" + body + "\nexit 0\n", StandardCharsets.UTF_8);
		file.toFile().setExecutable(true);
	}

	private Path e2eDir() throws IOException
	{
		Path scripts = tempDir.resolve("ws").resolve("jenkins-custom").resolve("e2e-test-scripts");
		script(scripts.resolve("node_modules").resolve(".bin"), "cypress",
			WINDOWS ? "echo ARGS %*\r\necho All tests passed!" : "echo ARGS \"$@\"\necho 'All tests passed!'");
		Path cli = Files.createDirectories(scripts.resolve("node_modules").resolve("cypress").resolve("bin"));
		Files.writeString(cli.resolve("cypress"), "// cli");
		script(tempDir.resolve("tools"), "node", "echo verified");
		tools = new NodeTools(tempDir.resolve("tools").resolve(WINDOWS ? "node.cmd" : "node").toFile(), tempDir.resolve("tools").resolve("npm-cli.js").toFile(),
			null, false);
		return Files.createDirectories(scripts.resolve("cypress").resolve("e2e"));
	}

	private static Path spec(Path dir, String relative) throws IOException
	{
		Path file = dir.resolve(relative);
		Files.createDirectories(file.getParent());
		return Files.writeString(file, "// spec");
	}

	private String runAndExpectSpec(String target, Path expected)
	{
		String result = runner.runE2ECypressTests(target, true);
		assertTrue(result.contains("All tests passed!"), result);
		assertTrue(result.contains("--spec " + expected), "expected spec " + expected + " in " + result);
		return result;
	}

	@Test
	void specInTheSolutionFolder_isUsedFirst() throws IOException
	{
		Path e2e = e2eDir();
		spec(e2e, "login.cy.js");
		Path own = spec(e2e, "mysol/login.cy.ts");
		runAndExpectSpec("login", own);
	}

	@Test
	void pathRelativeToTheE2EFolder_isFoundOutsideTheSolutionFolder() throws IOException
	{
		Path e2e = e2eDir();
		Path other = spec(e2e, "appB/orders.cy.js");
		runAndExpectSpec("appB/orders.cy.js", other);
	}

	@Test
	void bareNameInTheE2EFolder_prefersTypeScript() throws IOException
	{
		Path e2e = e2eDir();
		spec(e2e, "orders.cy.js");
		Path ts = spec(e2e, "orders.cy.ts");
		runAndExpectSpec("orders", ts);
	}

	@Test
	void bareNameInTheE2EFolder_usesJavaScriptWhenThereIsNoTypeScript() throws IOException
	{
		Path e2e = e2eDir();
		Path js = spec(e2e, "orders.cy.js");
		runAndExpectSpec("orders", js);
	}

	@Test
	void recursiveSearch_prefersTypeScriptThenThePath() throws IOException
	{
		Path e2e = e2eDir();
		spec(e2e, "a/customers.cy.js");
		Path ts = spec(e2e, "z/customers.cy.ts");
		spec(e2e, "b/customers.cy.js");
		runAndExpectSpec("customers", ts);
	}

	@Test
	void recursiveSearch_withOnlyJavaScript_takesTheFirstPath() throws IOException
	{
		Path e2e = e2eDir();
		spec(e2e, "b/customers.cy.js");
		Path first = spec(e2e, "a/customers.cy.js");
		runAndExpectSpec("customers", first);
	}
}
