package com.servoy.eclipse.exporter.apps.common;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.HashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.servoy.j2db.dataprocessing.IDataServerInternal;
import com.servoy.j2db.util.ILogLevel;

class AbstractArgumentChestTest
{
	static class TestChest extends AbstractArgumentChest
	{
		int sampleCount = -1;

		@Override
		protected void parseArguments(HashMap<String, String> argsMap)
		{
			if (argsMap.containsKey("sdcount")) sampleCount = parseSampleDataCount(argsMap);
		}

		@Override
		public String getHelpMessage()
		{
			return getHelpMessageCore() + getHelpMessageExitCodes();
		}

		String mandatory(boolean multi)
		{
			return getMandatoryArgumentsMessage(multi);
		}
	}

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

	private static TestChest chest(String... args)
	{
		TestChest c = new TestChest();
		c.initialize(args);
		return c;
	}

	@Test
	void noArgumentsShowsHelp()
	{
		TestChest c = chest();
		assertTrue(c.mustShowHelp());
		assertFalse(c.isInvalid());
	}

	@ParameterizedTest
	@CsvSource({ "-help", "-?", "/?" })
	void helpFlagsShowHelp(String flag)
	{
		TestChest c = chest(flag);
		assertTrue(c.mustShowHelp());
	}

	@Test
	void missingMandatoryArgumentsAreInvalid()
	{
		TestChest c = chest("-verbose");
		assertTrue(c.isInvalid());
		assertFalse(c.mustShowHelp());
		String printed = out.toString();
		assertTrue(printed.contains("Solution name(s) was(were) not specified after '-s' argument."), printed);
		assertTrue(printed.contains("Export file path was not specified after '-o' argument."), printed);
	}

	@Test
	void defaultsWhenOnlyMandatoryArgumentsGiven()
	{
		TestChest c = chest("-s", "sol", "-o", "outdir");
		assertFalse(c.isInvalid());
		assertEquals("../../application_server", c.getAppServerDir());
		assertNull(c.getSettingsFileName());
		assertFalse(c.isVerbose());
		assertFalse(c.shouldAggregateWorkspace());
		assertFalse(c.shouldExportUsingDbiFileInfoOnly());
		assertFalse(c.shouldIgnoreBuildErrors());
		assertFalse(c.skipBuild());
		assertEquals("outdir", c.getExportFilePath());
		assertEquals("sol", c.getSolutionNamesAsString());
	}

	@Test
	void allOptionalFlagsAreRead()
	{
		TestChest c = chest("-s", "a,b", "-o", "out", "-verbose", "-p", "my.properties", "-as", "appdir", "-pl", "-dbi", "-ie", "-sb");
		assertFalse(c.isInvalid());
		assertTrue(c.isVerbose());
		assertEquals("my.properties", c.getSettingsFileName());
		assertEquals("appdir", c.getAppServerDir());
		assertTrue(c.shouldAggregateWorkspace());
		assertTrue(c.shouldExportUsingDbiFileInfoOnly());
		assertTrue(c.shouldIgnoreBuildErrors());
		assertTrue(c.skipBuild());
		assertArrayEquals(new String[] { "a", "b" }, c.getSolutionNames());
	}

	@Test
	void dbdAlsoMeansDbiOnly()
	{
		assertTrue(chest("-s", "a", "-o", "out", "-dbd").shouldExportUsingDbiFileInfoOnly());
	}

	@Test
	void appServerWithoutValueIsInvalid()
	{
		TestChest c = chest("-s", "a", "-o", "out", "-as");
		assertTrue(c.isInvalid());
		assertNull(c.getAppServerDir());
	}

	@Test
	void propertiesFileWithoutValueIsInvalid()
	{
		TestChest c = chest("-s", "a", "-o", "out", "-p");
		assertTrue(c.isInvalid());
		assertTrue(out.toString().contains("Properties file was not specified after '-p' argument."));
	}

	@Test
	void sampleDataCountNumber()
	{
		assertEquals(25, chest("-s", "a", "-o", "o", "-sdcount", "25").sampleCount);
	}

	@Test
	void sampleDataCountAll()
	{
		assertEquals(IDataServerInternal.MAX_ROWS_TO_RETRIEVE, chest("-s", "a", "-o", "o", "-sdcount", "all").sampleCount);
	}

	@Test
	void sampleDataCountBelowOneIsCorrected()
	{
		TestChest c = chest("-s", "a", "-o", "o", "-sdcount", "0");
		assertEquals(1, c.sampleCount);
		assertFalse(c.isInvalid());
		assertTrue(out.toString().contains("cannot be < 1"));
	}

	@Test
	void sampleDataCountAboveMaxIsCorrected()
	{
		TestChest c = chest("-s", "a", "-o", "o", "-sdcount", String.valueOf(IDataServerInternal.MAX_ROWS_TO_RETRIEVE + 1));
		assertEquals(IDataServerInternal.MAX_ROWS_TO_RETRIEVE, c.sampleCount);
		assertTrue(out.toString().contains("cannot be > "));
	}

	@Test
	void sampleDataCountNotANumberIsInvalid()
	{
		TestChest c = chest("-s", "a", "-o", "o", "-sdcount", "abc");
		assertTrue(c.isInvalid());
		assertEquals(0, c.sampleCount);
		assertTrue(out.toString().contains("is not an integer value"));
	}

	@Test
	void sampleDataCountWithoutValueIsInvalid()
	{
		TestChest c = chest("-s", "a", "-o", "o", "-sdcount");
		assertTrue(c.isInvalid());
		assertTrue(out.toString().contains("was not specified after '-sdcount'"));
	}

	@Test
	void infoPrintsErrorsAlwaysAndLowPriorityOnlyWhenVerbose()
	{
		TestChest quiet = chest("-s", "a", "-o", "o");
		quiet.info("hidden", ILogLevel.INFO);
		quiet.clientInfo("shown", ILogLevel.ERROR);
		assertFalse(out.toString().contains("hidden"));
		assertTrue(out.toString().contains("shown"));

		TestChest loud = chest("-s", "a", "-o", "o", "-verbose");
		loud.info("visible", ILogLevel.INFO);
		assertTrue(out.toString().contains("visible"));
	}

	@Test
	void helpMessageListsOptionsAndExitCodes()
	{
		String help = chest().getHelpMessage();
		assertTrue(help.contains("-verbose"));
		assertTrue(help.contains("-as <app_server_dir>"));
		assertTrue(help.contains("-dbi"));
		assertTrue(help.contains("EXIT codes: 0 - normal, 1 - export stopped by user, 2 - export failed, 3 - invalid arguments"));
		assertTrue(help.contains("-s <solutions_separated_by_comma> -o <out_dir> -data <workspace_location>"));
	}

	@Test
	void mandatoryMessageSingularForm()
	{
		assertTrue(chest().mandatory(false).contains("-s <solution_name>"));
	}
}
