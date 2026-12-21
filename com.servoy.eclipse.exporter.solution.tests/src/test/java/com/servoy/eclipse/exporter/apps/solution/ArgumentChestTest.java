package com.servoy.eclipse.exporter.apps.solution;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.export.IExportSolutionModel;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Solution;

class ArgumentChestTest
{
	private final ByteArrayOutputStream out = new ByteArrayOutputStream();
	private PrintStream originalOut;

	@BeforeEach
	void captureOut()
	{
		originalOut = System.out;
		System.setOut(new PrintStream(out, true));
	}

	@AfterEach
	void restoreOut()
	{
		System.setOut(originalOut);
	}

	private static ArgumentChest chest(String... extra)
	{
		List<String> args = new ArrayList<>(Arrays.asList("-s", "sol", "-o", "outdir"));
		args.addAll(Arrays.asList(extra));
		return new ArgumentChest(args.toArray(new String[0]));
	}

	@Test
	void defaults()
	{
		ArgumentChest c = chest();
		assertFalse(c.isInvalid());
		assertFalse(c.isExportSampleData());
		assertFalse(c.isExportI18NData());
		assertFalse(c.isExportUsers());
		assertFalse(c.isExportReferencedModules());
		assertFalse(c.isExportAllTablesFromReferencedServers());
		assertFalse(c.getExportAllTablesFromReferencedServers());
		assertFalse(c.isProtectWithPassword());
		assertFalse(c.useImportSettings());
		assertFalse(c.isDBMetaDataExport());
		assertTrue(c.isExportMetaData());
		assertFalse(c.isExportReferencedWebPackages());
		assertTrue(c.isCheckMetadataTables());
		assertNull(c.getProtectionPassword());
		assertNull(c.getPassword());
		assertEquals(IExportSolutionModel.DEFAULT_NUMBER_OF_SAMPLE_DATA_ROWS_IF_DATA_IS_EXPORTED, c.getNumberOfSampleDataExported());
	}

	@Test
	void flagsAreRead()
	{
		ArgumentChest c = chest("-sd", "-sdcount", "7", "-i18n", "-users", "-tables", "-pwd", "secret", "-dbi");
		assertTrue(c.isExportSampleData());
		assertEquals(7, c.getNumberOfSampleDataExported());
		assertTrue(c.isExportI18NData());
		assertTrue(c.isExportUsers());
		assertTrue(c.isExportAllTablesFromReferencedServers());
		assertTrue(c.getExportAllTablesFromReferencedServers());
		assertTrue(c.isProtectWithPassword());
		assertEquals("secret", c.getPassword());
		assertEquals("secret", c.getProtectionPassword());
		assertTrue(c.isExportUsingDbiFileInfoOnly());
	}

	@ParameterizedTest
	@CsvSource({ "ws,true,false", "db,true,true", "none,false,false", "both,true,true" })
	void metadataSource(String value, boolean exportMetaData, boolean dbExport)
	{
		ArgumentChest c = chest("-md", value);
		assertFalse(c.isInvalid());
		assertEquals(exportMetaData, c.isExportMetaData());
		assertEquals(dbExport, c.isDBMetaDataExport());
	}

	@Test
	void unknownMetadataSourceIsInvalid()
	{
		ArgumentChest c = chest("-md", "xyz");
		assertTrue(c.isInvalid());
		assertTrue(out.toString().contains("unknown meta data source 'xyz'"));
	}

	@Test
	void metadataWithoutValueIsInvalid()
	{
		ArgumentChest c = chest("-md");
		assertTrue(c.isInvalid());
		assertTrue(out.toString().contains("meta data source was not specified"));
	}

	@Test
	void passwordWithoutValueIsInvalid()
	{
		assertTrue(chest("-pwd").isInvalid());
	}

	@Test
	void importOptionsFileWithoutValueIsInvalid()
	{
		assertTrue(chest("-isf").isInvalid());
	}

	@Test
	void modulesFlagWithoutListExportsAllModules()
	{
		ArgumentChest c = chest("-modules");
		assertTrue(c.isExportReferencedModules());
		List<String> all = new ArrayList<>(Arrays.asList("m1", "m2"));
		assertSame(all, c.getModuleIncludeList(all));
		assertEquals(Arrays.asList("m1", "m2"), all);
	}

	@Test
	void moduleListRestrictsModules()
	{
		ArgumentChest c = chest("-modules", "m2");
		List<String> all = new ArrayList<>(Arrays.asList("m1", "m2"));
		assertEquals(Arrays.asList("m2"), c.getModuleIncludeList(all));
	}

	@Test
	void moduleListWithUnknownModuleReturnsNull()
	{
		ArgumentChest c = chest("-modules", "m2 other");
		List<String> all = new ArrayList<>(Arrays.asList("m1", "m2"));
		assertNull(c.getModuleIncludeList(all));
		assertTrue(out.toString().contains("Some of the modules specified for export where not actually modules"));
	}

	@Test
	void importSettingsAreReadFromFile(@TempDir Path dir) throws IOException
	{
		File f = dir.resolve("import.json").toFile();
		Files.writeString(f.toPath(), "{\"a\":1}");
		ArgumentChest c = chest("-isf", f.getAbsolutePath());
		assertTrue(c.useImportSettings());
		assertEquals(f.getAbsolutePath(), c.getImportOptionsFile());
		assertEquals(1, c.getImportSettings().getInt("a"));
	}

	@Test
	void importSettingsNullWithoutFile()
	{
		assertNull(chest().getImportSettings());
	}

	@Test
	void fileNameUsesActiveSolutionName()
	{
		ServoyProject project = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		when(project.getSolution()).thenReturn(solution);
		when(solution.getName()).thenReturn("mysol");
		IServoyModel model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(project);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			assertEquals(new File("outdir", "mysol.servoy").getAbsolutePath(), chest().getFileName());
		}
	}

	@Test
	void fileNameNullWithoutActiveProject()
	{
		IServoyModel model = mock(IServoyModel.class);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			assertNull(chest().getFileName());
		}
	}

	@Test
	void modulesToExportNullWhenModulesNotRequested()
	{
		ServoyProject project = mock(ServoyProject.class);
		when(project.getSolution()).thenReturn(mock(Solution.class));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(project);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			assertNull(chest().getModulesToExport());
		}
	}

	@Test
	void modulesToExportAreFilteredByModuleList() throws Exception
	{
		ServoyProject project = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		org.mockito.Mockito.doAnswer(inv -> {
			java.util.Map<String, Solution> map = inv.getArgument(0);
			map.put("m1", mock(Solution.class));
			map.put("m2", mock(Solution.class));
			return null;
		}).when(solution).getReferencedModulesRecursive(org.mockito.ArgumentMatchers.anyMap());
		when(project.getSolution()).thenReturn(solution);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getActiveProject()).thenReturn(project);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			assertArrayEquals(new String[] { "m2" }, chest("-modules", "m2").getModulesToExport());
		}
	}

	@Test
	void tableMetaDataFailsWithoutDataModelManager()
	{
		IServoyModel model = mock(IServoyModel.class);
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			IOException e = assertThrows(IOException.class, () -> chest().getTableMetaData(null));
			assertTrue(e.getMessage().contains("Cannot find internal data model manager"));
		}
	}

	@Test
	void displayWarningMessagePrintsToConsole()
	{
		chest().displayWarningMessage("T", "M", false);
		assertTrue(out.toString().contains("WARNING: T M"));
	}

	@Test
	void helpMessageListsAllOptions()
	{
		String help = chest().getHelpMessage();
		for (String option : new String[] { "-md ws|db|none|both", "-sd", "-sdcount", "-i18n", "-users", "-tables", "-pwd", "-modules", "-isf", "EXIT codes" })
		{
			assertTrue(help.contains(option), option);
		}
	}
}
