package com.servoy.eclipse.exporter.apps.solution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.equinox.app.IApplicationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.exporter.apps.common.AbstractWorkspaceExporter;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.util.TableDefinitionUtils;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

class WorkspaceExporterTest
{
	static class Exposed extends WorkspaceExporter
	{
		Integer code()
		{
			return exitCode;
		}

		void setCode(Integer c)
		{
			exitCode = c;
		}
	}

	private final ByteArrayOutputStream out = new ByteArrayOutputStream();
	private final ByteArrayOutputStream err = new ByteArrayOutputStream();
	private PrintStream originalOut;
	private PrintStream originalErr;
	private Exposed exporter;
	private IServoyModel model;
	private ServoyProject active;
	private Solution solution;
	private IProject iproject;

	@BeforeEach
	void setUp()
	{
		originalOut = System.out;
		originalErr = System.err;
		System.setOut(new PrintStream(out, true));
		System.setErr(new PrintStream(err, true));
		exporter = new Exposed();
		exporter.setCode(AbstractWorkspaceExporter.EXIT_OK);
		model = mock(IServoyModel.class);
		active = mock(ServoyProject.class);
		solution = mock(Solution.class);
		iproject = mock(IProject.class);
		when(active.getSolution()).thenReturn(solution);
		when(active.getProject()).thenReturn(iproject);
		when(iproject.getName()).thenReturn("proj");
		when(solution.getName()).thenReturn("sol");
		when(solution.getVersion()).thenReturn("1.0");
		when(model.getActiveProject()).thenReturn(active);
	}

	@AfterEach
	void tearDown()
	{
		System.setOut(originalOut);
		System.setErr(originalErr);
	}

	private ArgumentChest chest(String... extra)
	{
		List<String> args = new ArrayList<>(Arrays.asList("-s", "sol", "-o", "outdir"));
		args.addAll(Arrays.asList(extra));
		return new ArgumentChest(args.toArray(new String[0]));
	}

	@Test
	void createArgumentChestReadsApplicationArguments()
	{
		IApplicationContext context = mock(IApplicationContext.class);
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(IApplicationContext.APPLICATION_ARGS, new String[] { "-s", "mysol", "-o", "dir" });
		when(context.getArguments()).thenReturn(arguments);

		ArgumentChest created = exporter.createArgumentChest(context);

		assertEquals("mysol", created.getSolutionNamesAsString());
		assertEquals("dir", created.getExportFilePath());
	}

	@Test
	void invalidSolutionIsReportedAndExportFails()
	{
		when(active.getSolution()).thenReturn(null);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);

			exporter.exportActiveSolution(chest());

			assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
			assertTrue(err.toString().contains("Solution in project 'proj' is not valid."));
		}
	}

	@Test
	void exportExceptionIsMappedToFailureExitCode()
	{
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			when(model.getServoyProject("sol")).thenReturn(active);

			exporter.exportActiveSolution(chest());

			assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
			assertTrue(err.toString().contains("Exception while exporting solution."));
		}
	}

	@Test
	void versionsCheckPassesWhenAllHaveVersion()
	{
		when(model.getServoyProject("sol")).thenReturn(active);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);

			assertTrue(exporter.checkExportedSolutionsVersions(chest(), model));
			assertEquals("", out.toString());
		}
	}

	@Test
	void versionsCheckWarnsWhenVersionMissing()
	{
		when(solution.getVersion()).thenReturn("");
		when(model.getServoyProject("sol")).thenReturn(active);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);

			assertFalse(exporter.checkExportedSolutionsVersions(chest(), model));
			String printed = out.toString();
			assertTrue(printed.contains("Missing version: sol"), printed);
			assertTrue(printed.contains("WARNING! For using the exported file with SERVOY DEVELOPER"), printed);
			assertTrue(printed.contains("You can set the solution versions in the developer properties view."), printed);
		}
	}

	@Test
	void versionsCheckLooksAtModules() throws Exception
	{
		ServoyProject moduleProject = mock(ServoyProject.class);
		Solution moduleSolution = mock(Solution.class);
		when(moduleProject.getSolution()).thenReturn(moduleSolution);
		when(moduleSolution.getVersion()).thenReturn(null);
		when(model.getServoyProject("sol")).thenReturn(active);
		when(model.getServoyProject("mod")).thenReturn(moduleProject);
		ArgumentChest c = chest("-modules", "mod");
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			try
			{
				org.mockito.Mockito.doAnswer(inv -> {
					Map<String, Solution> m = inv.getArgument(0);
					m.put("mod", moduleSolution);
					return null;
				}).when(solution).getReferencedModulesRecursive(any());
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}

			assertFalse(exporter.checkExportedSolutionsVersions(c, model));
			assertTrue(out.toString().contains("Missing version: mod"));
		}
	}

	@Test
	void markerCheckCoversActiveProjectAndIncludedModulesOnly()
	{
		ServoyProject m1 = mock(ServoyProject.class);
		ServoyProject m2 = mock(ServoyProject.class);
		IProject p1 = mock(IProject.class);
		IProject p2 = mock(IProject.class);
		when(m1.getProject()).thenReturn(p1);
		when(m2.getProject()).thenReturn(p2);
		when(p1.getName()).thenReturn("m1");
		when(p2.getName()).thenReturn("m2");
		when(model.getServoyProject("m1")).thenReturn(m1);
		when(model.getServoyProject("m2")).thenReturn(m2);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			try
			{
				when(iproject.findMarkers(any(), anyBoolean(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(new IMarker[0]);
				when(p1.findMarkers(any(), anyBoolean(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(new IMarker[0]);
				when(p2.findMarkers(any(), anyBoolean(), org.mockito.ArgumentMatchers.anyInt())).thenThrow(new IllegalStateException("m2 must not be checked"));
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}

			exporter.checkProjectMarkers(new ServoyProject[] { active, m1, m2 }, new ArrayList<>(), new ArrayList<>(), chest("-modules", "m1"));

			assertEquals("", err.toString());
		}
	}

	@Test
	void markerCheckReportsModulesThatAreNotRealModules()
	{
		ServoyProject m1 = mock(ServoyProject.class);
		IProject p1 = mock(IProject.class);
		when(m1.getProject()).thenReturn(p1);
		when(p1.getName()).thenReturn("m1");
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			try
			{
				when(iproject.findMarkers(any(), anyBoolean(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(new IMarker[0]);
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}

			exporter.checkProjectMarkers(new ServoyProject[] { active, m1 }, new ArrayList<>(), new ArrayList<>(), chest("-modules", "unknown"));

			assertTrue(err.toString().contains("Cannot check for error markes in all listed modules"));
		}
	}

	@Test
	void inaccessibleServerFailureMessageForSampleDataOnly()
	{
		exporter.markExportAsFailedDueToInaccessibleServer(chest("-sd"), "srv", "valid and started");

		assertTrue(err.toString().contains("to export the sample data. Make sure it is valid and started"));
	}

	@Test
	void dbCheckIsSkippedWhenNoDatabaseDataIsExported() throws Exception
	{
		exporter.checkDBsForDataExport(chest(), solution);

		assertEquals(AbstractWorkspaceExporter.EXIT_OK, exporter.code());
	}

	private static IServerInternal serverMock()
	{
		return mock(IServerInternal.class, org.mockito.Mockito.withSettings().extraInterfaces(com.servoy.j2db.persistence.IServer.class));
	}

	private void withServers(Map<String, IServerInternal> servers, Runnable body) throws Exception
	{
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		Map<String, java.util.List<com.servoy.j2db.persistence.ITable>> needed = new HashMap<>();
		for (Map.Entry<String, IServerInternal> e : servers.entrySet())
		{
			needed.put(e.getKey(), new ArrayList<>());
			org.mockito.Mockito.doReturn(e.getValue()).when(serverManager).getServer(e.getKey(), true, false);
		}
		try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class);
			MockedStatic<TableDefinitionUtils> utils = mockStatic(TableDefinitionUtils.class))
		{
			registry.when(ApplicationServerRegistry::get).thenReturn(appServer);
			utils.when(() -> TableDefinitionUtils.getNeededServerTables(any(), anyBoolean(), anyBoolean())).thenReturn(needed);
			body.run();
		}
	}

	@Test
	void dbCheckFailsForDisabledServer() throws Exception
	{
		Map<String, IServerInternal> servers = new HashMap<>();
		servers.put("disabledSrv", null);
		withServers(servers, () -> {
			try
			{
				exporter.checkDBsForDataExport(chest("-sd"), solution);
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}
		});

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
		assertTrue(err.toString().contains("'disabledSrv'"));
		assertTrue(err.toString().contains("Make sure it is enabled"));
	}

	@Test
	void dbCheckFailsWhenConnectionCannotBeOpened() throws Exception
	{
		IServerInternal server = serverMock();
		org.mockito.Mockito.doThrow(new SQLException("down")).when(server).getConnection();
		Map<String, IServerInternal> servers = new HashMap<>();
		servers.put("srv", server);
		withServers(servers, () -> {
			try
			{
				exporter.checkDBsForDataExport(chest("-sd"), solution);
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}
		});

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
		assertTrue(err.toString().contains("Make sure it is valid and started"));
	}

	@Test
	void dbCheckPassesWhenConnectionWorks() throws Exception
	{
		IServerInternal server = serverMock();
		com.servoy.j2db.util.ITransactionConnection connection = mock(com.servoy.j2db.util.ITransactionConnection.class);
		org.mockito.Mockito.doReturn(connection).when(server).getConnection();
		Map<String, IServerInternal> servers = new HashMap<>();
		servers.put("srv", server);
		withServers(servers, () -> {
			try
			{
				exporter.checkDBsForDataExport(chest("-sd"), solution);
			}
			catch (Exception e)
			{
				throw new IllegalStateException(e);
			}
		});

		assertEquals(AbstractWorkspaceExporter.EXIT_OK, exporter.code());
		assertNotNull(connection);
	}
}
