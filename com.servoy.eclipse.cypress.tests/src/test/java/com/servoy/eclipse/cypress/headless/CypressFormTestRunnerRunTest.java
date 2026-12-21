package com.servoy.eclipse.cypress.headless;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.equinox.app.IApplicationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.cypress.services.CypressTestDiscoveryService;
import com.servoy.eclipse.cypress.services.FormSpecGenerator;
import com.servoy.eclipse.cypress.services.FormSpecRunner;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.query.ColumnType;
import com.servoy.j2db.server.extensions.ServoyServiceLoader;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.server.starter.IWebServerStarter;
import com.servoy.j2db.util.Settings;

/**
 * The headless run of {@link CypressFormTestRunner} after the solution is activated: testing mode, licenses, web server start and wait, the form
 * test run, the report and the exit code; plus the driver-aware class loader and the in-memory test table auto-create. The application server, web
 * server starter, DataModelManager and executor are replaced through the test seams.
 */
class CypressFormTestRunnerRunTest
{
	private static final String TESTING_MODE = "servoy.ngclient.testingMode";

	@TempDir
	Path tempDir;

	private final List<String> out = new ArrayList<>();
	private final List<String> err = new ArrayList<>();
	private final List<String> calls = new ArrayList<>();
	private ServerSocket httpServer;

	@AfterEach
	void cleanUp() throws IOException
	{
		Settings.getInstance().remove(TESTING_MODE);
		ServoyServiceLoader.setClassLoader(null);
		if (httpServer != null) httpServer.close();
	}

	/** A runner whose seams answer from the test, and which collects its output. */
	private final class TestRunner extends CypressFormTestRunner
	{
		IApplicationServerSingleton applicationServer;
		IWebServerStarter webServerStarter;
		DataModelManager dataModelManager;
		Map<String, String> formOutputs = Map.of();

		@Override
		protected IApplicationServerSingleton getApplicationServer()
		{
			return applicationServer;
		}

		@Override
		IWebServerStarter getWebServerStarter()
		{
			return webServerStarter;
		}

		@Override
		DataModelManager getDataModelManager()
		{
			return dataModelManager;
		}

		@Override
		HeadlessFormTestExecutor createExecutor(CypressFormTestArgumentChest configuration)
		{
			FormSpecRunner runner = new FormSpecRunner()
			{
				@Override
				public String runFormCypressTests(String formName, boolean headless, int timeoutSeconds, String extraCypressArgs)
				{
					return formOutputs.get(formName);
				}
			};
			return new HeadlessFormTestExecutor(configuration, this::output, this::outputExtra, new FormSpecGenerator(), runner,
				new CypressTestDiscoveryService(new FormSpecGenerator()
				{
					@Override
					public Path getFormSpecDir()
					{
						return tempDir.resolve("no-specs");
					}
				}));
		}

		@Override
		public void output(String msg)
		{
			out.add(msg);
		}

		@Override
		public void outputExtra(String msg)
		{
			out.add(msg);
		}

		@Override
		public void outputError(String msg)
		{
			err.add(msg);
		}

		void run(CypressFormTestArgumentChest configuration)
		{
			exportActiveSolution(configuration);
		}

		void solutionActivated()
		{
			afterSolutionActivated(null, "sol");
		}

		Integer exit()
		{
			return exitCode;
		}
	}

	/** A local HTTP server that answers every request with 200, so waitForWebServer finds the web server up. */
	private int startHttpServer() throws IOException
	{
		httpServer = new ServerSocket(0);
		Thread responder = new Thread(() -> {
			while (!httpServer.isClosed())
			{
				try (Socket client = httpServer.accept())
				{
					client.getInputStream().read(new byte[2048]);
					client.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
				}
				catch (IOException e)
				{
					// closed at the end of the test
				}
			}
		});
		responder.setDaemon(true);
		responder.start();
		return httpServer.getLocalPort();
	}

	private IApplicationServerSingleton applicationServer(int port, IServerManagerInternal serverManager, ClassLoader driverClassLoader)
	{
		IApplicationServerSingleton applicationServer = mock(IApplicationServerSingleton.class);
		doReturn(Integer.valueOf(port)).when(applicationServer).getWebServerPort();
		doAnswer(invocation -> {
			calls.add("license " + invocation.getArgument(0) + " " + invocation.getArgument(1) + " " + invocation.getArgument(2));
			return Boolean.valueOf(((String)invocation.getArgument(1)).startsWith("GOOD"));
		}).when(applicationServer).checkClientLicense(anyString(), anyString(), anyString());
		doReturn(serverManager != null ? serverManager : serverManager(driverClassLoader, Map.of())).when(applicationServer).getServerManager();
		doReturn(getClass().getClassLoader()).when(applicationServer).getBaseClassLoader();
		return applicationServer;
	}

	private IWebServerStarter webServerStarter()
	{
		return () -> calls.add("web server started");
	}

	private TestRunner runner(int port)
	{
		TestRunner runner = new TestRunner();
		runner.applicationServer = applicationServer(port, null, null);
		runner.webServerStarter = webServerStarter();
		return runner;
	}

	private CypressFormTestArgumentChest configuration(String... extra)
	{
		List<String> args = new ArrayList<>(List.of("-s", "sol", "-o", tempDir.toString(), "-outputDir", tempDir.resolve("report").toString()));
		args.addAll(List.of(extra));
		return new CypressFormTestArgumentChest(args.toArray(String[]::new));
	}

	@Test
	void passingRun_startsTheWebServerRunsTheTestsAndWritesTheReport() throws IOException
	{
		int port = startHttpServer();
		TestRunner runner = runner(port);
		runner.formOutputs = Map.of("a", "All tests passed!", "b", "All tests passed!");

		runner.run(configuration("-forms", "a,b"));

		assertNull(runner.exit(), "an all-green run keeps the exit code");
		assertEquals("true", Settings.getInstance().getProperty(TESTING_MODE));
		assertTrue(calls.contains("web server started"), calls.toString());
		assertTrue(out.contains("Application server ready on port " + port), out.toString());
		assertTrue(out.contains("Total:   2"), out.toString());
		assertTrue(out.contains("Passed:  2"), out.toString());
		assertTrue(Files.list(tempDir.resolve("report")).anyMatch(p -> p.getFileName().toString().endsWith(".xml")), "the JUnit report is written");
		assertTrue(err.isEmpty(), err.toString());
	}

	@Test
	void failingRun_exitsWithTheTestsFailedCode() throws IOException
	{
		TestRunner runner = runner(startHttpServer());
		runner.formOutputs = Map.of("a", "All tests passed!", "b", "Some tests failed:");

		runner.run(configuration("-forms", "a,b"));

		assertEquals(Integer.valueOf(1), runner.exit());
		assertEquals(List.of("One or more Cypress form tests failed."), err);
	}

	@Test
	void erroredRun_exitsWithTheExportFailedCode() throws IOException
	{
		TestRunner runner = runner(startHttpServer());
		runner.formOutputs = Map.of("a", "Error: Spec file not found", "b", "Some tests failed:");

		runner.run(configuration("-forms", "a,b"));

		assertEquals(Integer.valueOf(2), runner.exit());
		assertEquals(List.of("One or more Cypress form tests could not be executed."), err);
	}

	@Test
	void runWithoutTests_isAPassAndStillWritesTheReport() throws IOException
	{
		TestRunner runner = runner(startHttpServer());

		runner.run(configuration());

		assertNull(runner.exit());
		assertTrue(out.contains("No form tests were discovered."), out.toString());
		assertTrue(Files.isDirectory(tempDir.resolve("report")));
	}

	@Test
	void withoutAWebServerStarter_reportsItAndStillWaitsForTheServer() throws IOException
	{
		TestRunner runner = runner(startHttpServer());
		runner.webServerStarter = null;

		runner.run(configuration());

		assertTrue(err.contains("No IWebServerStarter registered - cannot start the embedded web server."), err.toString());
		assertFalse(calls.contains("web server started"));
	}

	@Test
	void withoutAnApplicationServer_theRunFailsWithTheExportFailedCode()
	{
		TestRunner runner = new TestRunner();
		runner.webServerStarter = webServerStarter();

		runner.run(configuration());

		assertEquals(Integer.valueOf(2), runner.exit());
		assertTrue(err.stream().anyMatch(e -> e.startsWith("Cypress form test run failed: ")), err.toString());
	}

	@Test
	void licenses_areActivatedAndAnInvalidOneIsReportedWithAMaskedCode() throws IOException
	{
		TestRunner runner = runner(startHttpServer());

		runner.run(configuration("-license.1.company_name", "ACME", "-license.1.code", "GOOD-1111-2222-3333", "-license.1.licenses", "5",
			"-license.2.company_name", "Other", "-license.2.code", "BAD1-1111-2222-3333", "-license.2.licenses", "SERVER"));

		assertTrue(calls.contains("license ACME GOOD-1111-2222-3333 5"), calls.toString());
		assertTrue(out.contains("Activated client license for 'ACME'."), out.toString());
		assertTrue(err.contains("Invalid client license for 'Other' (code BAD1-****-****-****). NG clients may fail to register with 'No more licenses'."),
			err.toString());
	}

	@Test
	void createArgumentChest_readsTheApplicationArguments()
	{
		IApplicationContext context = mock(IApplicationContext.class);
		doReturn(Map.of(IApplicationContext.APPLICATION_ARGS, new String[] { "-s", "sol", "-o", "out", "-timeout", "45" })).when(context).getArguments();
		assertEquals(45, new TestRunner().createArgumentChest(context).getTimeout());
	}

	@Test
	void driverAwareClassLoader_isInstalledOnlyWithAnApplicationServerAndADriverClassLoader() throws Exception
	{
		TestRunner runner = new TestRunner();
		runner.installDriverAwareServiceClassLoader();
		assertEquals(List.of("Cannot install driver-aware classloader: application server not started."), err);

		runner.applicationServer = applicationServer(0, null, null);
		runner.installDriverAwareServiceClassLoader();
		assertTrue(out.contains("No driver classloader available; leaving default service classloader in place."), out.toString());

		ClassLoader drivers = new ClassLoader(null)
		{
			@Override
			protected Class< ? > findClass(String name) throws ClassNotFoundException
			{
				if ("only.in.Drivers".equals(name)) return String.class;
				throw new ClassNotFoundException(name);
			}
		};
		runner.applicationServer = applicationServer(0, null, drivers);
		runner.installDriverAwareServiceClassLoader();
		assertTrue(out.contains("Installed driver-aware service classloader for headless DB access."), out.toString());
	}

	private static IServerManagerInternal serverManager(ClassLoader driverClassLoader, Map<String, IServerInternal> servers)
	{
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		doReturn(driverClassLoader).when(serverManager).getClassLoader();
		doReturn(servers.keySet().toArray(String[]::new)).when(serverManager).getServerNames(anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean());
		try
		{
			doAnswer(invocation -> servers.get(invocation.getArgument(0))).when(serverManager).getServer(anyString(), anyBoolean(), anyBoolean());
		}
		catch (Exception e)
		{
			throw new AssertionError(e);
		}
		return serverManager;
	}

	private static ServerConfig config(String name, String driver)
	{
		return new ServerConfig(name, "sa", "", "jdbc:x", Map.of(), driver, null, null, 10, 5, 5, 0, null, null, true, false, false, false, 0, null, null,
			List.of(), false, null, null);
	}

	/** A server with the given config and existing tables; it records the tables it creates. */
	private IServerInternal server(String name, String driver, List<String> existingTables) throws Exception
	{
		ITable table = mock(ITable.class);
		doAnswer(invocation -> new Column(table, invocation.getArgument(1), invocation.getArgument(2), false)).when(table)
			.createNewColumn(any(IValidateName.class), anyString(), any(ColumnType.class));
		// a real server implements both interfaces: the manager hands out an IServer that the runner casts to IServerInternal
		IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		doReturn(config(name, driver)).when(server).getConfig();
		doReturn(name).when(server).getName();
		doReturn(existingTables).when(server).getTableNames(anyBoolean());
		doAnswer(invocation -> {
			calls.add("create " + name + "." + invocation.getArgument(1));
			return table;
		}).when(server).createNewTable(any(IValidateName.class), anyString(), anyBoolean(), anyBoolean());
		doReturn(Boolean.TRUE).when(server).supportsSequenceType(anyInt(), any());
		return server;
	}

	private static IResource resource(String name, String extension)
	{
		IResource resource = mock(IResource.class);
		doReturn(name).when(resource).getName();
		doReturn(extension).when(resource).getFileExtension();
		return resource;
	}

	private static IFolder folderWith(IResource... children) throws CoreException
	{
		IFolder folder = mock(IFolder.class);
		doReturn(Boolean.TRUE).when(folder).exists();
		doAnswer(invocation -> {
			IResourceVisitor visitor = invocation.getArgument(0);
			for (IResource child : children)
			{
				visitor.visit(child);
			}
			return null;
		}).when(folder).accept(any(IResourceVisitor.class));
		return folder;
	}

	private static IFile dbiFile(String content) throws CoreException
	{
		IFile file = mock(IFile.class);
		doReturn(Boolean.TRUE).when(file).exists();
		doReturn(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8))).when(file).getContents(anyBoolean());
		return file;
	}

	private static String dbi(String table)
	{
		return "{\"name\":\"" + table +
			"\",\"tableType\":0,\"columns\":[{\"name\":\"id\",\"creationOrderIndex\":0,\"dataType\":4,\"allowNull\":false,\"flags\":1}]}";
	}

	@Test
	void autoCreate_withoutADataModelManager_skipsIt()
	{
		TestRunner runner = new TestRunner();
		runner.applicationServer = applicationServer(0, serverManager(null, Map.of()), null);
		runner.solutionActivated();
		assertEquals(List.of("No active resources project's DataModelManager available; skipping in-memory test table auto-create."), out);
	}

	@Test
	void autoCreate_createsTheTablesOfAnEmptyInMemoryServerOnly() throws Exception
	{
		Map<String, IServerInternal> servers = new java.util.LinkedHashMap<>();
		servers.put("servoy_test", server("servoy_test", "org.hsqldb.jdbcDriver", List.of()));
		servers.put("filled_mem", server("filled_mem", "org.h2.Driver", List.of("existing")));
		servers.put("crm", server("crm", "org.postgresql.Driver", List.of()));
		IServerManagerInternal serverManager = serverManager(null, servers);

		IFolder folder = folderWith(resource("orders.dbi", "dbi"), resource("notes.txt", "txt"));
		IFile dbi = dbiFile(dbi("orders"));
		TestRunner runner = new TestRunner();
		runner.applicationServer = applicationServer(0, serverManager, null);
		// the constructor registers listeners on every server of its manager, so it gets an empty one
		runner.dataModelManager = new DataModelManager(null, serverManager(null, Map.of()))
		{
			@Override
			public IFolder getServerInformationFolder(String serverName)
			{
				return folder;
			}

			@Override
			public IFile getDBIFile(String serverName, String tableName)
			{
				return dbi;
			}
		};

		runner.solutionActivated();

		assertEquals(List.of("create servoy_test.orders"), calls, "output: " + out);
		assertTrue(out.contains("Auto-created in-memory test table 'orders' on server 'servoy_test'."), out.toString());
	}

	@Test
	void autoCreate_reportsAFailingServerAndGoesOn()
	{
		Map<String, IServerInternal> servers = new java.util.LinkedHashMap<>();
		servers.put("broken", null);
		IServerManagerInternal serverManager = serverManager(null, servers);
		TestRunner runner = new TestRunner();
		runner.applicationServer = applicationServer(0, serverManager, null);
		runner.dataModelManager = new DataModelManager(null, serverManager(null, Map.of()));

		runner.solutionActivated();

		assertTrue(out.stream().anyMatch(l -> l.startsWith("Failed to auto-create in-memory test tables for server 'broken': ")), out.toString());
	}
}
