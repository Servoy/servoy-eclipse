package com.servoy.eclipse.warexporter.ui.wizard;

import java.io.File;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.eclipse.model.war.exporter.WarExporter;
import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Pair;
import com.servoy.j2db.util.Utils;

final class ExportWarWizardLogic
{
	static final String DEFAULT_VALIDATORS_JAR = "default_validators.jar";
	static final String CONVERTERS_JAR = "converters.jar";
	static final String NO_VALIDATORS_OR_CONVERTERS_QUESTION_KEY = "export.no_validators_or_converters.question";
	static final String DEFAULT_PROPERTIES_FILE_NAME = "servoy.properties";
	static final String POINT_TO_SAVED_PROPERTIES_INFO = "Please point (using the -pfw arg) to the location of the previously saved servoy.properties file when executing this command.";

	enum PropertiesLicenseStep
	{
		NONE, INVALID, AUTO_UPGRADED
	}

	private ExportWarWizardLogic()
	{
	}

	static boolean nonActiveSolutionsDialogPending(boolean exportNonActiveSolutions, boolean dialogPending)
	{
		return exportNonActiveSolutions && dialogPending;
	}

	static boolean hasAvailableWebObjects(String[] availableComponents, String[] availableServices)
	{
		return availableComponents.length > 0 || availableServices.length > 0;
	}

	static PropertiesLicenseStep propertiesLicenseStep(Object[] upgrade)
	{
		if (upgrade == null || upgrade.length < 3) return PropertiesLicenseStep.NONE;
		return Utils.getAsBoolean(upgrade[0]) ? PropertiesLicenseStep.AUTO_UPGRADED : PropertiesLicenseStep.INVALID;
	}

	static String invalidPropertiesLicenseMessage(Object[] upgrade)
	{
		return "License code '" + upgrade[1] + "' defined in the selected properties file is invalid." + (upgrade[2] != null ? upgrade[2] : "");
	}

	static String autoUpgradedPropertiesLicenseMessage(Object[] upgrade, String propertiesFileName)
	{
		return "License code '" + upgrade[1] + "' was auto upgraded to '" + upgrade[2] +
			"'. The export contains the new license code, but the changes could not be written to the selected properties file. Please adjust the '" +
			propertiesFileName + "' file manually.";
	}

	static String notUpgradableLicenseMessage(String code)
	{
		return "License " + code + " is not valid and cannot be auto upgraded.";
	}

	static boolean missingConvertersOrValidators(List<String> plugins)
	{
		return !plugins.contains(CONVERTERS_JAR) || !plugins.contains(DEFAULT_VALIDATORS_JAR);
	}

	static void addConvertersAndValidators(List<String> plugins)
	{
		if (!plugins.contains(CONVERTERS_JAR)) plugins.add(CONVERTERS_JAR);
		if (!plugins.contains(DEFAULT_VALIDATORS_JAR)) plugins.add(DEFAULT_VALIDATORS_JAR);
	}

	static void addJasperReportsRequiredPlugins(List<String> plugins)
	{
		if (plugins.contains(WarExporter.JASPERREPORTS_JAR))
		{
			for (String requiredPlugin : WarExporter.JASPERREPORTS_REQUIRED_PLUGINS)
			{
				if (!plugins.contains(requiredPlugin)) plugins.add(requiredPlugin);
			}
		}
	}

	static String checkAndAutoUpgradeLicenses(Collection<License> licenses, IApplicationServerSingleton server, ExportWarModel exportModel,
		Consumer<String> errorReporter)
	{
		for (License l : licenses)
		{
			if (!server.checkClientLicense(l.getCompanyKey(), l.getCode(), l.getNumberOfLicenses()))
			{
				Pair<Boolean, String> code = server.upgradeLicense(l.getCompanyKey(), l.getCode(), l.getNumberOfLicenses());
				if (code == null || !code.getLeft().booleanValue())
				{
					if (code != null)
					{
						errorReporter.accept("License " + l.getCode() + (!code.getLeft().booleanValue() ? " error: " + code.getRight() : " is not valid."));
					}
					return l.getCode();
				}
				else if (code.getLeft().booleanValue() && !l.getCode().equals(code.getRight()))
				{
					exportModel.replaceLicenseCode(l, code.getRight());
				}
			}
		}
		return null;
	}

	static String propertiesSaveDialogFilterPath(String previouslyUsedPath)
	{
		if (previouslyUsedPath != null)
		{
			File previouslyUsedSaveLocation = new File(previouslyUsedPath);
			if (previouslyUsedSaveLocation.exists()) return previouslyUsedSaveLocation.getAbsolutePath();
		}
		return null;
	}

	static String commandLinePropertiesFile(String chosenPath)
	{
		return chosenPath != null ? chosenPath : DEFAULT_PROPERTIES_FILE_NAME;
	}
}
