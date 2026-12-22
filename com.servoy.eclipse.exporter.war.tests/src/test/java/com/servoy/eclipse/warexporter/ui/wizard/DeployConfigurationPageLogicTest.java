package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.eclipse.warexporter.ui.wizard.DeployConfigurationPageLogic.FileDialogStart;
import com.servoy.j2db.util.Settings;

class DeployConfigurationPageLogicTest
{
	@TempDir
	Path tmp;

	@ParameterizedTest
	@CsvSource(value = { "sourcemaps,1", "dev,2", "true,0", "false,0", "NULL,0" }, nullValues = "NULL")
	void titaniumModeIndex(String mode, int index)
	{
		assertEquals(index, DeployConfigurationPageLogic.titaniumModeIndex(mode));
	}

	@ParameterizedTest
	@CsvSource({ "0,true", "1,sourcemaps", "2,dev", "-1,true" })
	void titaniumModeArgument(int index, String argument)
	{
		assertEquals(argument, DeployConfigurationPageLogic.titaniumModeArgument(index));
	}

	@Test
	void contextXmlDialogStartsAtDefaultName()
	{
		FileDialogStart start = DeployConfigurationPageLogic.contextXmlDialogStart(null);
		assertAll(() -> assertNull(start.filterPath()), () -> assertEquals("context.xml", start.fileName()),
			() -> assertArrayEquals(new String[] { "*.xml" }, DeployConfigurationPageLogic.CONTEXT_XML_EXTENSIONS));
	}

	@Test
	void contextXmlDialogStartsAtTheCurrentFile()
	{
		FileDialogStart start = DeployConfigurationPageLogic.contextXmlDialogStart(tmp.resolve("ctx.xml").toString());
		assertAll(() -> assertEquals(tmp.toString(), start.filterPath()), () -> assertEquals("ctx.xml", start.fileName()));
	}

	@Test
	void contextXmlDialogOnADirectoryHasNoFileName()
	{
		FileDialogStart start = DeployConfigurationPageLogic.contextXmlDialogStart(tmp.toString());
		assertAll(() -> assertEquals(tmp.toFile().getAbsolutePath(), start.filterPath()), () -> assertNull(start.fileName()));
	}

	@Test
	void userHomeIsReadFromTheProperties() throws IOException
	{
		Path props = Files.writeString(tmp.resolve("servoy.properties"), Settings.USER_HOME + "=/srv/home\n");
		assertEquals("/srv/home", DeployConfigurationPageLogic.userHomeFromProperties(props.toString()));
	}

	@Test
	void userHomeIsNullWhenNotInTheProperties() throws IOException
	{
		Path props = Files.writeString(tmp.resolve("servoy.properties"), "a=b\n");
		assertNull(DeployConfigurationPageLogic.userHomeFromProperties(props.toString()));
	}

	@Test
	void missingPropertiesFileThrows()
	{
		String missing = tmp.resolve("missing.properties").toString();
		assertThrows(IOException.class, () -> DeployConfigurationPageLogic.userHomeFromProperties(missing));
	}

	@Test
	void restoreDefaults()
	{
		ExportWarModel model = mock(ExportWarModel.class);
		DeployConfigurationPageLogic.restoreDefaults(model);
		verify(model).setOverwriteDeployedDBServerProperties(true);
		verify(model).setOverwriteDeployedServoyProperties(false);
		verify(model).setUserHome(null);
		verify(model).setAutomaticallyUpgradeRepository(false);
		verify(model).setTomcatContextXMLFileName("");
		verify(model).setCreateTomcatContextXML(false);
		verify(model).setAntiResourceLocking(false);
		verify(model).setClearReferencesStatic(false);
		verify(model).setClearReferencesStopThreads(false);
		verify(model).setClearReferencesStopTimerThreads(false);
		verify(model).setExportNG2Mode("true");
		verify(model).setPrecompressBrotli(false);
		verify(model).setPrecompressGzip(false);
		verify(model).setInjectTomcatPrecompressed(false);
	}
}
