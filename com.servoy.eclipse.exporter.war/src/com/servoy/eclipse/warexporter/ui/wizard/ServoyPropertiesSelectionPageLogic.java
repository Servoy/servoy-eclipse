package com.servoy.eclipse.warexporter.ui.wizard;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Properties;

import org.apache.commons.lang3.StringUtils;

import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.util.Utils;

final class ServoyPropertiesSelectionPageLogic
{
	enum BrowseTarget
	{
		SERVOY_PROPERTIES("servoy.properties", "*.properties"),
		LOG4J("log4j.xml", "*.xml", "*.json", "*.jsn", "*.yaml", "*.yml", "*.properties"),
		WEB_XML("web.xml", "*.xml");

		final String defaultFileName;
		final String[] extensions;

		BrowseTarget(String defaultFileName, String... extensions)
		{
			this.defaultFileName = defaultFileName;
			this.extensions = extensions;
		}
	}

	enum LicenseWarning
	{
		NONE, INVALID, UPGRADE_NOT_SAVED
	}

	record FileDialogStart(String filterPath, String fileName)
	{
	}

	private ServoyPropertiesSelectionPageLogic()
	{
	}

	static void propertiesFileTyped(ExportWarModel model, String text)
	{
		model.setServoyPropertiesFileName(text);
		model.setOverwriteSocketFactoryProperties(false);
	}

	static String currentFile(ExportWarModel model, BrowseTarget target)
	{
		return switch (target)
		{
			case SERVOY_PROPERTIES -> model.getServoyPropertiesFileName();
			case LOG4J -> model.getLog4jConfigurationFile();
			case WEB_XML -> model.getWebXMLFileName();
		};
	}

	static FileDialogStart browseStart(ExportWarModel model, BrowseTarget target)
	{
		if (model.getWarFileName() == null) return null;
		String fileName = currentFile(model, target);
		return fileDialogStart(fileName != null ? fileName : target.defaultFileName);
	}

	static FileDialogStart fileDialogStart(String fileName)
	{
		File f = new File(fileName);
		if (f.isDirectory())
		{
			return new FileDialogStart(f.getAbsolutePath(), null);
		}
		return new FileDialogStart(f.getParent(), f.getName());
	}

	static void fileChosen(ExportWarModel model, BrowseTarget target, String chosenFileName)
	{
		switch (target)
		{
			case SERVOY_PROPERTIES -> model.setServoyPropertiesFileName(chosenFileName);
			case LOG4J -> model.setLog4jConfigurationFile(chosenFileName);
			case WEB_XML -> model.setWebXMLFileName(chosenFileName);
		}
	}

	static String checkPage(ExportWarModel model, String log4jText, String webXmlText)
	{
		if (model.getServoyPropertiesFileName() != null)
		{
			String message = checkServoyPropertiesFile(model);
			if (message != null) return message;
		}

		model.setLog4jConfigurationFile(StringUtils.defaultIfBlank(log4jText, null));
		String message = model.checkLog4jConfigurationFile();
		if (message != null) return message;

		model.setWebXMLFileName(StringUtils.defaultIfBlank(webXmlText, null));
		return model.checkWebXML();
	}

	static String checkServoyPropertiesFile(ExportWarModel model)
	{
		String checkFileMessage = model.checkServoyPropertiesFileExists();
		if (checkFileMessage != null) return checkFileMessage;

		String fileName = model.getServoyPropertiesFileName();
		try (FileInputStream fis = new FileInputStream(new File(fileName)))
		{
			Properties prop = new Properties();
			prop.load(fis);

			model.setStartRMI(false);

			String numberOfServers = prop.getProperty("ServerManager.numberOfServers");
			if (numberOfServers == null)
			{
				return "File '" + fileName +
					"' doesn't look like a valid servoy properties file; no database servers are defined (ServerManager.numberOfServers is not defined).";
			}
			int nrOfServers = Utils.getAsInteger(numberOfServers.trim(), false);
			for (int i = 0; i < nrOfServers; i++)
			{
				String serverName = prop.getProperty("server." + i + ".serverName");
				if (serverName.equals(IServer.REPOSITORY_SERVER)) return null;
			}
			return "Servoy properties file '" + fileName + "' is not valid because it doesn't contain 'repository_server' database (which is required).";
		}
		catch (IOException e)
		{
			return "Couldn't load the servoy properties file: " + fileName + ", error: " + e.getMessage();
		}
	}

	static LicenseWarning licenseWarning(Object[] upgrade)
	{
		if (upgrade == null || upgrade.length < 3) return LicenseWarning.NONE;
		return Utils.getAsBoolean(upgrade[0]) ? LicenseWarning.UPGRADE_NOT_SAVED : LicenseWarning.INVALID;
	}

	static String invalidLicenseMessage(Object[] upgrade)
	{
		return "License code '" + upgrade[1] + "' defined in the selected properties file is invalid." + (upgrade[2] != null ? upgrade[2] : "");
	}

	static String upgradeNotSavedMessage(Object[] upgrade, String propertiesFileName)
	{
		return "License code '" + upgrade[1] + "' was auto upgraded to '" + upgrade[2] +
			"' but the changes could not be written to the selected properties file. Please adjust the '" + propertiesFileName + "' file manually.";
	}

	static boolean wizardDecidesNextPage(String propertiesFileName)
	{
		return propertiesFileName == null;
	}

	static void restoreDefaults(ExportWarModel model)
	{
		model.setServoyPropertiesFileName(null);
		model.setLog4jConfigurationFile(null);
		model.setWebXMLFileName(null);
	}
}
