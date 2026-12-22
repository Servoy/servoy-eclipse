package com.servoy.eclipse.warexporter.ui.wizard;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Properties;

import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.j2db.util.Settings;
import com.servoy.j2db.util.SortedProperties;

final class DeployConfigurationPageLogic
{
	static final String[] CONTEXT_XML_EXTENSIONS = { "*.xml" };

	record FileDialogStart(String filterPath, String fileName)
	{
	}

	private DeployConfigurationPageLogic()
	{
	}

	static int titaniumModeIndex(String exportNG2Mode)
	{
		if ("sourcemaps".equals(exportNG2Mode)) return 1;
		if ("dev".equals(exportNG2Mode)) return 2;
		return 0;
	}

	static String titaniumModeArgument(int selectionIndex)
	{
		return switch (selectionIndex)
		{
			case 1 -> "sourcemaps";
			case 2 -> "dev";
			default -> "true";
		};
	}

	static FileDialogStart contextXmlDialogStart(String currentFileName)
	{
		File f = new File(currentFileName != null ? currentFileName : "context.xml");
		if (f.isDirectory())
		{
			return new FileDialogStart(f.getAbsolutePath(), null);
		}
		return new FileDialogStart(f.getParent(), f.getName());
	}

	static String userHomeFromProperties(String servoyPropertiesFileName) throws IOException
	{
		try (FileInputStream fis = new FileInputStream(new File(servoyPropertiesFileName)))
		{
			Properties properties = new SortedProperties();
			properties.load(fis);
			return properties.getProperty(Settings.USER_HOME);
		}
	}

	static void restoreDefaults(ExportWarModel model)
	{
		model.setOverwriteDeployedDBServerProperties(true);
		model.setOverwriteDeployedServoyProperties(false);
		model.setUserHome(null);
		model.setAutomaticallyUpgradeRepository(false);
		model.setTomcatContextXMLFileName("");
		model.setCreateTomcatContextXML(false);
		model.setAntiResourceLocking(false);
		model.setClearReferencesStatic(false);
		model.setClearReferencesStopThreads(false);
		model.setClearReferencesStopTimerThreads(false);
		model.setExportNG2Mode("true");
		model.setPrecompressBrotli(false);
		model.setPrecompressGzip(false);
		model.setInjectTomcatPrecompressed(false);
	}
}
