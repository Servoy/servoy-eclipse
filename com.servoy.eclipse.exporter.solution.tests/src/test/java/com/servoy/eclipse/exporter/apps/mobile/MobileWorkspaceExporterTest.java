package com.servoy.eclipse.exporter.apps.mobile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.eclipse.equinox.app.IApplicationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.exporter.apps.common.AbstractWorkspaceExporter;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;

class MobileWorkspaceExporterTest
{
	static class Exposed extends MobileWorkspaceExporter
	{
		Integer code()
		{
			return exitCode;
		}

		void resetCode()
		{
			exitCode = EXIT_OK;
		}
	}

	private final ByteArrayOutputStream err = new ByteArrayOutputStream();
	private PrintStream originalErr;
	private Exposed exporter;
	private IServoyModel model;
	private ServoyProject active;
	private Solution solution;

	@BeforeEach
	void setUp()
	{
		originalErr = System.err;
		System.setErr(new PrintStream(err, true));
		exporter = new Exposed();
		exporter.resetCode();
		model = mock(IServoyModel.class);
		active = mock(ServoyProject.class);
		solution = mock(Solution.class);
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn("proj");
		when(active.getProject()).thenReturn(project);
		when(active.getSolution()).thenReturn(solution);
		when(solution.getName()).thenReturn("sol");
		when(model.getActiveProject()).thenReturn(active);
	}

	@AfterEach
	void tearDown()
	{
		System.setErr(originalErr);
	}

	private MobileArgumentChest chest()
	{
		return new MobileArgumentChest(new String[] { "-s", "sol", "-o", "outdir", "-server_url", "http://srv", "-service_solution", "svc", "-sync_timeout", "7" });
	}

	@Test
	void createArgumentChestReadsApplicationArguments()
	{
		IApplicationContext context = mock(IApplicationContext.class);
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(IApplicationContext.APPLICATION_ARGS, new String[] { "-s", "mysol", "-o", "dir" });
		when(context.getArguments()).thenReturn(arguments);

		assertEquals("mysol", exporter.createArgumentChest(context).getSolutionNamesAsString());
	}

	@Test
	void invalidSolutionFailsExport()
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
	void nonMobileSolutionFailsExport()
	{
		when(solution.getSolutionType()).thenReturn(SolutionMetaData.SOLUTION);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);

			exporter.exportActiveSolution(chest());

			assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
			assertTrue(err.toString().contains("is not a mobile solution."));
		}
	}

	@Test
	void mobileSolutionIsExportedWithConfiguredOptions() throws Exception
	{
		when(solution.getSolutionType()).thenReturn(SolutionMetaData.MOBILE);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class);
			MockedConstruction<MobileExporter> construction = mockConstruction(MobileExporter.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);

			exporter.exportActiveSolution(chest());

			MobileExporter mobile = construction.constructed().get(0);
			verify(mobile).setSolutionName("sol");
			verify(mobile).setOutputFolder(new File("outdir"));
			verify(mobile).setServerURL("http://srv");
			verify(mobile).setTimeout(7);
			verify(mobile).setServiceSolutionName("svc");
			verify(mobile).doExport(org.mockito.ArgumentMatchers.eq(false), any());
			assertEquals(AbstractWorkspaceExporter.EXIT_OK, exporter.code());
		}
	}

	@Test
	void mobileExportExceptionIsMappedToFailure() throws Exception
	{
		when(solution.getSolutionType()).thenReturn(SolutionMetaData.MOBILE);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class);
			MockedConstruction<MobileExporter> construction = mockConstruction(MobileExporter.class,
				(mock, ctx) -> org.mockito.Mockito.doThrow(new IllegalStateException("boom")).when(mock).doExport(org.mockito.ArgumentMatchers.anyBoolean(), any())))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);

			exporter.exportActiveSolution(chest());

			assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
			assertTrue(err.toString().contains("Error while exporting solution - 'proj': boom"));
		}
	}
}
