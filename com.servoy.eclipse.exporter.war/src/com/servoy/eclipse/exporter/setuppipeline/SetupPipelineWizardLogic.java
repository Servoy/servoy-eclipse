package com.servoy.eclipse.exporter.setuppipeline;

import java.net.URI;
import java.net.http.HttpRequest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import org.json.JSONObject;

import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.eclipse.model.war.exporter.IWarExportModel;

final class SetupPipelineWizardLogic
{
	static final String PIPELINE_EXISTS_TITLE = "Pipeline Exists";
	static final String PIPELINE_EXISTS_MESSAGE = "A pipeline with this job name already exists in the namespace.";
	static final String ERROR_TITLE = "Error";

	record Outcome(boolean success, String title, String message)
	{
	}

	interface LicenseChecker
	{
		boolean isValid(String companyKey, String code, String numberOfLicenses);
	}

	private SetupPipelineWizardLogic()
	{
	}

	static String appUrl(String applicationJobName, String namespace)
	{
		return String.format("https://%s-dev.%s.servoy-cloud.eu", applicationJobName, namespace);
	}

	static HttpRequest buildRequest(String url, String loginToken, JSONObject setupPipelineJson)
	{
		return HttpRequest.newBuilder()
			.uri(URI.create(url))
			.header("Content-Type", "application/json")
			.header("Authorization", "Bearer " + loginToken)
			.POST(HttpRequest.BodyPublishers.ofString(setupPipelineJson.toString()))
			.build();
	}

	static Outcome outcome(int statusCode)
	{
		if (statusCode >= 400)
		{
			switch (statusCode)
			{
				case 401 :
					return new Outcome(false, "Pipeline Error", "Failed to set up pipeline: Unauthorized (401). Please check your login token.");
				case 409 :
					return new Outcome(false, "Pipeline Error",
						"Failed to set up pipeline: Conflict (409). A pipeline with the same name may already exist.");
				default :
					return new Outcome(false, "Pipeline Error",
						"Failed to set up pipeline. Please check your details and try again. If this problem persists, please create a support ticket.");
			}
		}
		return new Outcome(true, "Pipeline Created", "Servoy Cloud pipeline has been successfully set up.");
	}

	static String failureMessage(Exception e)
	{
		return "Failed to set up pipeline: " + e.getMessage();
	}

	static boolean canFinish(String servoyPropsPath, BooleanSupplier pagesComplete)
	{
		String propsPath = servoyPropsPath.trim();
		if (!propsPath.isEmpty())
		{
			return new java.io.File(propsPath).exists();
		}
		return pagesComplete.getAsBoolean();
	}

	static boolean isSet(String value)
	{
		return value != null && !value.isEmpty();
	}

	static List<String> nonDefault(List<String> selected, List<String> defaults)
	{
		return selected.stream().filter(p -> !defaults.contains(p)).collect(Collectors.toList());
	}

	static boolean shouldEncrypt(String key)
	{
		String lcKey = key.toLowerCase();
		return lcKey.indexOf("password") != -1 || lcKey.indexOf("passphrase") != -1;
	}

	static boolean needsEncryption(String key, String value)
	{
		return shouldEncrypt(key) && !value.startsWith(IWarExportModel.enc_prefix);
	}

	static boolean hasUserHome(String userHome)
	{
		return userHome != null && userHome.trim().length() > 0;
	}

	static boolean shouldMergeLicenses(Map<String, String> upgradedLicenses, Collection<License> exportLicenses)
	{
		return upgradedLicenses != null && (!exportLicenses.isEmpty() || !upgradedLicenses.isEmpty());
	}

	static List<License> mergeLicenses(Properties properties, Collection<License> exportLicenses, Map<String, String> upgradedLicenses,
		UnaryOperator<String> decrypt, LicenseChecker checker)
	{
		List<License> licenses = new ArrayList<>();
		Set<String> codes = new HashSet<String>();
		if (properties.get("licenseManager.numberOfLicenses") != null)
		{
			int totalLicenses = Integer.parseInt(properties.getProperty("licenseManager.numberOfLicenses"));
			for (int i = 0; i < totalLicenses; i++)
			{
				String code = properties.getProperty("license." + i + ".code", "");
				if (code.startsWith(IWarExportModel.enc_prefix)) code = decrypt.apply(code);
				codes.add(code);
				licenses.add(new License(properties.getProperty("license." + i + ".company_name"), code,
					properties.getProperty("license." + i + ".licenses")));
			}
		}

		for (License license : exportLicenses)
		{
			if (checker.isValid(license.getCompanyKey(), license.getCode(), license.getNumberOfLicenses()))
			{
				if (codes.contains(license.getCode()))
				{
					ServoyLog.logInfo("Duplicate license for license key " + license.getCode().substring(0, 4) +
						"**-******-******. Please check the servoy.properties file");
					continue;
				}
				licenses.add(license);
			}
			else
			{
				ServoyLog.logError(new Exception("The license \"" + license.getCompanyKey() + ", " + license.getCode().substring(0, 4) +
					"**-******-******," + license.getNumberOfLicenses() + "\" is not valid"));
			}
		}

		for (License license : licenses)
		{
			if (upgradedLicenses.containsKey(license.getCode()))
			{
				license.setCode(upgradedLicenses.get(license.getCode()));
			}
		}
		return licenses;
	}
}
