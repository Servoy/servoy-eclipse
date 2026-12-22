/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 */

package com.servoy.eclipse.exporter.mobile.ui.wizard;

import java.io.File;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathExpression;
import javax.xml.xpath.XPathFactory;

import org.eclipse.jface.dialogs.IDialogSettings;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

import com.servoy.j2db.util.Utils;

final class PhoneGapApplicationPageLogic
{
	record PhoneGapFields(String applicationName, String description, String version, boolean publicApplication, String icon)
	{
	}

	record PageProperties(boolean useConfigXml, String configPath, String applicationName, String description, String version,
		boolean publicApplication, String icon, String[] certificates, boolean openPhoneGapBuildPage)
	{
	}

	private PhoneGapApplicationPageLogic()
	{
	}

	static String orEmpty(String value)
	{
		return value != null ? value : "";
	}

	static boolean hasConfigXml(IDialogSettings settings, String solutionName)
	{
		String hasConfig = settings.get(PhoneGapApplicationPage.HAS_CONFIG_FILE_KEY + solutionName);
		return hasConfig != null ? Utils.getAsBoolean(hasConfig) : true;
	}

	static PhoneGapFields phoneGapFields(IDialogSettings settings, String solutionName)
	{
		String applicationName = settings.get(PhoneGapApplicationPage.APPLICATION_NAME_KEY + solutionName);
		String description = settings.get(PhoneGapApplicationPage.APPLICATION_DESCRIPTION_KEY + solutionName);
		String version = settings.get(PhoneGapApplicationPage.APPLICATION_VERSION_KEY + solutionName);
		String icon = settings.get(PhoneGapApplicationPage.APPLICATION_ICON_KEY + solutionName);
		return new PhoneGapFields(orEmpty(applicationName), orEmpty(description), orEmpty(version),
			settings.getBoolean(PhoneGapApplicationPage.IS_APPLICATION_PUBLIC_KEY + solutionName), orEmpty(icon));
	}

	static String[] selectedCertificates(IDialogSettings settings, String solutionName)
	{
		String certificates = settings.get(PhoneGapApplicationPage.CERTIFICATES_KEY + solutionName);
		if (certificates != null)
		{
			return certificates.split(",");
		}
		return null;
	}

	static String[] certificatesOrEmpty(String[] certificates)
	{
		return (certificates != null) ? certificates : new String[] { };
	}

	static PhoneGapApplication application(boolean usePhoneGap, String applicationName, String version, String description, String icon,
		File configFile, String[] certificates, boolean publicApplication) throws Exception
	{
		String appName = null;
		String appVersion = null;
		String appDescription = null;
		String path = null;
		if (usePhoneGap)
		{
			appName = applicationName;
			appVersion = version;
			appDescription = description;
			path = icon;
		}
		else
		{
			appName = configApplicationName(configFile);
		}
		return new PhoneGapApplication(appName, appVersion, appDescription, publicApplication, path, certificates);
	}

	static String configApplicationName(File configFile) throws Exception
	{
		try
		{
			DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
			Document document = dbf.newDocumentBuilder().parse(configFile);
			XPathFactory xpf = XPathFactory.newInstance();
			XPath xpath = xpf.newXPath();
			XPathExpression expression = xpath.compile("/widget/name");

			Node node = (Node)expression.evaluate(document, XPathConstants.NODE);
			if (node == null || node.getTextContent() == null || "".equals(node.getTextContent()))
			{
				throw new Exception("The XML configuration file does not specify the application name.");
			}
			else
			{
				return node.getTextContent();
			}
		}
		catch (SAXException e)
		{
			throw new Exception("The XML configuration file cannot be parsed: " + e.getMessage());
		}
	}

	static String errorMessage(boolean isWarExport, boolean usePhoneGap, String applicationName, boolean useConfigXml, String configPath)
	{
		if (isWarExport) return null;

		if (usePhoneGap && (applicationName == null || "".equals(applicationName)))
		{
			return "No PhoneGap application name specified.";
		}
		if (useConfigXml && (configPath == null || "".equals(configPath)))
		{
			return "No config.xml file specified.";
		}
		return null;
	}

	static File configFile(boolean useConfigXml, String configPath)
	{
		return (useConfigXml && "".equals(configPath)) ? null : new File(configPath);
	}

	static void saveProperties(IDialogSettings settings, String solutionName, PageProperties properties)
	{
		settings.put(PhoneGapApplicationPage.HAS_CONFIG_FILE_KEY + solutionName, properties.useConfigXml());
		settings.put(PhoneGapApplicationPage.CONFIG_FILE_PATH_KEY + solutionName, properties.configPath());
		settings.put(PhoneGapApplicationPage.APPLICATION_NAME_KEY + solutionName, properties.applicationName());
		settings.put(PhoneGapApplicationPage.APPLICATION_DESCRIPTION_KEY + solutionName, properties.description());
		settings.put(PhoneGapApplicationPage.APPLICATION_VERSION_KEY + solutionName, properties.version());
		settings.put(PhoneGapApplicationPage.IS_APPLICATION_PUBLIC_KEY + solutionName, properties.publicApplication());
		settings.put(PhoneGapApplicationPage.APPLICATION_ICON_KEY + solutionName, properties.icon());
		String certificates = String.join(",", properties.certificates());
		if (!certificates.equals(""))
		{
			settings.put(PhoneGapApplicationPage.CERTIFICATES_KEY + solutionName, certificates);
		}
		settings.put(PhoneGapApplicationPage.OPEN_PHONEGAP_BUILD_PAGE_KEY, properties.openPhoneGapBuildPage());
	}
}
