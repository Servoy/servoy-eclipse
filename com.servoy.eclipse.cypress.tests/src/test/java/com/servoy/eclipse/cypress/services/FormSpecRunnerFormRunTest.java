package com.servoy.eclipse.cypress.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.services.CypressToolchain.NodeTools;
import com.servoy.j2db.persistence.IServerInternal;

/**
 * The form-spec run of {@link FormSpecRunner#runFormCypressTests(String, boolean, int, String)}, the artifact preservation on a failed run and the
 * database setup/teardown helpers, with the Eclipse, model and application-server lookups replaced through the test seams.
 */
class FormSpecRunnerFormRunTest
{
	private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");

	@TempDir
	Path tempDir;

	private NodeTools tools = NodeTools.empty();
	private String solutionName = "sol";
	private Path specFile;
	private boolean serverRunning = true;
	private IServerInternal server;

	private final FormSpecGenerator generator = new FormSpecGenerator()
	{
		@Override
		public String resolveOwnerSolutionName(String formName)
		{
			return "owner";
		}

		@Override
		public Path findExistingSpecFile(String formName, String solution)
		{
			return "owner".equals(solution) ? null : specFile;
		}
	};

	private final FormSpecRunner runner = new FormSpecRunner(generator)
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
		String getActiveSolutionName()
		{
			return solutionName;
		}

		@Override
		int getWebServerPort()
		{
			return 8085;
		}

		@Override
		boolean isApplicationServerRunning()
		{
			return serverRunning;
		}

		@Override
		IServerInternal getServer(String serverName)
		{
			return server;
		}
	};

	/** Writes a script that prints the line, then its arguments, and exits with the code. */
	private static Path script(Path dir, String name, String printedLine, int exitCode) throws IOException
	{
		Files.createDirectories(dir);
		Path file = dir.resolve(WINDOWS ? name + ".cmd" : name);
		String body = WINDOWS ? "@echo off\r\necho " + printedLine + "\r\necho ARGS %*\r\nexit /b " + exitCode + "\r\n"
			: "#!/bin/sh\necho '" + printedLine + "'\necho ARGS \"$@\"\nexit " + exitCode + "\n";
		Files.writeString(file, body, StandardCharsets.UTF_8);
		file.toFile().setExecutable(true);
		return file;
	}

	private Path scriptsRoot()
	{
		return tempDir.resolve("ws").resolve("jenkins-custom").resolve("e2e-test-scripts");
	}

	/** A form spec, a local Cypress launcher with the given result, and a node that verifies the binary. */
	private void formProject(String printedLine, int exitCode) throws IOException
	{
		Path scripts = scriptsRoot();
		specFile = Files.createDirectories(scripts.resolve("cypress").resolve("cy-form")).resolve("sol.orders.spec.cy.js");
		Files.writeString(specFile, "// spec");
		script(scripts.resolve("node_modules").resolve(".bin"), "cypress", printedLine, exitCode);
		Path bin = Files.createDirectories(scripts.resolve("node_modules").resolve("cypress").resolve("bin"));
		Files.writeString(bin.resolve("cypress"), "// cli");
		File node = script(tempDir.resolve("tools"), "node", "verified", 0).toFile();
		tools = new NodeTools(node, tempDir.resolve("tools").resolve("npm-cli.js").toFile(), null, false);
	}

	@Test
	void runFormCypressTests_withoutTheSpec_reportsItIsMissing()
	{
		String result = runner.runFormCypressTests("orders", true);
		assertTrue(result.startsWith("Error: Spec file not found: jenkins-custom/e2e-test-scripts/cypress/cy-form/orders.spec.cy.js"), result);
	}

	@Test
	void runFormCypressTests_withoutAnActiveSolution_reportsIt()
	{
		solutionName = null;
		assertEquals("Error: No active Servoy project.", runner.runFormCypressTests("orders", true));
	}

	@Test
	void runFormCypressTests_passingRun_passesTheSpecConfigAndExtraArguments() throws IOException
	{
		formProject("all green", 0);
		String result = runner.runFormCypressTests("orders", false, 30, " --browser   chrome ");
		assertTrue(result.startsWith("**Form Spec Results: orders**"), result);
		assertTrue(result.contains("All tests passed!"), result);
		assertTrue(result.contains("--spec " + specFile), result);
		assertTrue(result.contains("--config-file " + scriptsRoot().resolve("cypress.config.js")), result);
		assertTrue(result.contains("--headed"), result);
		assertTrue(result.contains("--browser chrome"), result);
		String config = Files.readString(scriptsRoot().resolve("cypress.config.js"));
		assertTrue(config.contains("baseUrl: 'http://localhost:8085'"), config);
		assertTrue(Files.exists(scriptsRoot().resolve("cypress").resolve("support").resolve("e2e.js")), "the measurement support is scaffolded");
	}

	@Test
	void runFormCypressTests_failingRun_preservesTheVideoAndScreenshot() throws IOException
	{
		formProject("one failed", 2);
		Path cypressDir = scriptsRoot().resolve("cypress");
		Files.createDirectories(cypressDir.resolve("videos"));
		Files.writeString(cypressDir.resolve("videos").resolve("sol.orders.spec.cy.js.mp4"), "video");
		Path shots = Files.createDirectories(cypressDir.resolve("screenshots").resolve("sol.orders.spec.cy.js"));
		Files.writeString(shots.resolve("orders -- fails (failed).png"), "png");

		String result = runner.runFormCypressTests("orders", true);
		assertTrue(result.contains("Some tests failed:"), result);
		assertTrue(result.contains("one failed"), result);
		assertTrue(!result.contains("--headed"), result);

		Path preservedRoot = cypressDir.resolve("preserved-artifacts");
		List<Path> copies;
		try (var walk = Files.walk(preservedRoot))
		{
			copies = walk.filter(Files::isRegularFile).toList();
		}
		Path video = copies.stream().filter(p -> p.getFileName().toString().equals("video.mp4")).findFirst().orElseThrow();
		Path shot = copies.stream().filter(p -> p.getFileName().toString().equals("screenshot.png")).findFirst().orElseThrow();
		assertEquals("video", Files.readString(video));
		assertEquals("png", Files.readString(shot));
		assertTrue(result.contains(FormSpecRunner.PRESERVED_VIDEO_MARKER + video), result);
		assertTrue(result.contains(FormSpecRunner.PRESERVED_SCREENSHOT_MARKER + shot), result);
	}

	@Test
	void runFormCypressTests_withoutNode_reportsIt() throws IOException
	{
		formProject("x", 0);
		tools = NodeTools.empty();
		String result = runner.runFormCypressTests("orders", true);
		assertTrue(result.startsWith("Error: Node.js is not available"), result);
	}

	/** Records the SQL, the parameters and the commit of a fake JDBC connection. */
	private static final class Jdbc
	{
		final List<String> sql = new ArrayList<>();
		final List<Object> parameters = new ArrayList<>();
		boolean committed;
		int updateCount = 1;
		boolean autoCommit;

		Connection connection()
		{
			PreparedStatement statement = (PreparedStatement)Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),
				new Class< ? >[] { PreparedStatement.class }, (proxy, method, args) -> {
					switch (method.getName())
					{
						case "setObject" :
							parameters.add(args[1]);
							return null;
						case "executeUpdate" :
							return Integer.valueOf(updateCount);
						default :
							return null;
					}
				});
			return (Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class< ? >[] { Connection.class },
				(proxy, method, args) -> {
					switch (method.getName())
					{
						case "prepareStatement" :
							sql.add((String)args[0]);
							return statement;
						case "getAutoCommit" :
							return Boolean.valueOf(autoCommit);
						case "commit" :
							committed = true;
							return null;
						default :
							return null;
					}
				});
		}
	}

	private static IServerInternal serverWith(Connection connection)
	{
		return (IServerInternal)Proxy.newProxyInstance(IServerInternal.class.getClassLoader(), new Class< ? >[] { IServerInternal.class },
			(proxy, method, args) -> {
				if ("getRawConnection".equals(method.getName()))
				{
					if (connection == null) throw new SQLException("connection refused");
					return connection;
				}
				return null;
			});
	}

	@Test
	void executeTestSetup_insertsOneRowWithAllColumnsAndCommits()
	{
		Jdbc jdbc = new Jdbc();
		server = serverWith(jdbc.connection());
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("id", Integer.valueOf(7));
		values.put("name", "Ann");
		assertEquals("Test setup: inserted 1 row into db.orders", runner.executeTestSetup("db", "orders", values));
		assertEquals(List.of("INSERT INTO orders (id, name) VALUES (?, ?)"), jdbc.sql);
		assertEquals(List.of(Integer.valueOf(7), "Ann"), jdbc.parameters);
		assertTrue(jdbc.committed);
	}

	@Test
	void executeTestSetup_withAutoCommit_doesNotCommitItself()
	{
		Jdbc jdbc = new Jdbc();
		jdbc.autoCommit = true;
		server = serverWith(jdbc.connection());
		runner.executeTestSetup("db", "orders", Map.of("id", Integer.valueOf(1)));
		assertTrue(!jdbc.committed);
	}

	@Test
	void executeTestSetup_reportsAnUnknownServerAndAStoppedApplicationServer()
	{
		assertEquals("Error: Database server 'db' not found.", runner.executeTestSetup("db", "orders", Map.of("id", Integer.valueOf(1))));
		serverRunning = false;
		assertEquals("Error: Servoy application server is not running.", runner.executeTestSetup("db", "orders", Map.of("id", Integer.valueOf(1))));
	}

	@Test
	void executeTestSetup_reportsADatabaseError()
	{
		server = serverWith(null);
		assertEquals("Error in test setup: connection refused", runner.executeTestSetup("db", "orders", Map.of("id", Integer.valueOf(1))));
	}

	@Test
	void executeTestTeardown_deletesTheMatchingRowsAndReportsTheCount()
	{
		Jdbc jdbc = new Jdbc();
		jdbc.updateCount = 3;
		server = serverWith(jdbc.connection());
		assertEquals("Test teardown: deleted 3 row(s) from db.orders where status = 'done'", runner.executeTestTeardown("db", "orders", "status", "done"));
		assertEquals(List.of("DELETE FROM orders WHERE status = ?"), jdbc.sql);
		assertEquals(List.of("done"), jdbc.parameters);
		assertTrue(jdbc.committed);
	}

	@Test
	void executeTestTeardown_reportsAnUnknownServerAndADatabaseError()
	{
		assertEquals("Error: Database server 'db' not found.", runner.executeTestTeardown("db", "orders", "id", Integer.valueOf(1)));
		server = serverWith(null);
		assertEquals("Error in test teardown: connection refused", runner.executeTestTeardown("db", "orders", "id", Integer.valueOf(1)));
	}
}
