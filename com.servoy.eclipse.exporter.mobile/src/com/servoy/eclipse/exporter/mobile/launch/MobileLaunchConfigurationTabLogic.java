package com.servoy.eclipse.exporter.mobile.launch;

import java.util.Arrays;
import java.util.function.Supplier;

import org.apache.commons.collections4.BidiMap;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;

final class MobileLaunchConfigurationTabLogic
{
	static final String INVALID_TIMEOUT_MESSAGE = "No valid timeout specified";

	interface Fields
	{
		void setSolutionName(String solutionName);

		void setServerURL(String serverURL);

		void setStartURL(String startURL);

		void setTimeout(String timeout);

		void setServiceSolution(String serviceSolution);

		void setNoDebug(boolean noDebug);

		void selectBrowser(int index);

		void setMaxWarDeploymentTime(String time);

		String getMaxWarDeploymentTime();

		void setCompanyName(String companyName);

		void setLicenseCode(String licenseCode);
	}

	record Values(String solutionName, String serverURL, String serviceSolution, String startURL, String timeout, boolean noDebug,
		String[] browserList, int browserSelectionIndex, String maxWarDeploymentTime, String companyName, String licenseCode)
	{
	}

	private MobileLaunchConfigurationTabLogic()
	{
	}

	static boolean isValidTimeout(String txt)
	{
		return !(txt == null || "".equals(txt) || (txt != null && !txt.matches("\\d+")));
	}

	static String timeoutErrorMessage(String txt)
	{
		return isValidTimeout(txt) ? null : INVALID_TIMEOUT_MESSAGE;
	}

	static String noDebugFeedback(boolean selected, String checkedText, String uncheckedText)
	{
		return selected ? checkedText : uncheckedText;
	}

	static boolean acceptsWarDeploymentTimeInput(String text)
	{
		if (text == null || text.length() == 0) return true;
		try
		{
			Integer.valueOf(text);
			return true;
		}
		catch (NumberFormatException ex)
		{
			return false;
		}
	}

	static int browserIndexToSelect(String[] browserList, String browserName)
	{
		int comboIndexToSelect = Arrays.asList(browserList).indexOf(browserName);
		return comboIndexToSelect == -1 ? 0 : comboIndexToSelect;
	}

	static String browserIdOfSelection(BidiMap<String, String> browserNames, String[] browserList, int selectionIndex)
	{
		return browserNames.getKey(browserList[selectionIndex == -1 ? 0 : selectionIndex]);
	}

	static void initialize(ILaunchConfiguration configuration, Fields fields, Supplier<String> defaultApplicationURL, BidiMap<String, String> browserNames,
		String[] browserList) throws CoreException
	{
		String solutionName = configuration.getAttribute(IMobileLaunchConstants.SOLUTION_NAME, "not defined");
		fields.setSolutionName(solutionName);
		fields.setServerURL(configuration.getAttribute(IMobileLaunchConstants.SERVER_URL, MobileExporter.getDefaultServerURL()));
		fields.setStartURL(configuration.getAttribute(IMobileLaunchConstants.APPLICATION_URL, defaultApplicationURL.get()));
		fields.setTimeout(configuration.getAttribute(IMobileLaunchConstants.TIMEOUT, IMobileLaunchConstants.DEFAULT_TIMEOUT));
		fields.setServiceSolution(configuration.getAttribute(IMobileLaunchConstants.SERVICE_SOLUTION, solutionName + "_service"));
		fields.setNoDebug(Boolean.valueOf(configuration.getAttribute(IMobileLaunchConstants.NODEBUG, "true")).booleanValue());
		String browserId = configuration.getAttribute(IMobileLaunchConstants.BROWSER_ID, "default");
		fields.selectBrowser(browserIndexToSelect(browserList, browserNames.get(browserId)));
		fields.setMaxWarDeploymentTime(
			configuration.getAttribute(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, IMobileLaunchConstants.DEFAULT_MAX_WAR_DEPLOYMENT_TIME));
		if (fields.getMaxWarDeploymentTime().length() == 0) fields.setMaxWarDeploymentTime(IMobileLaunchConstants.DEFAULT_MAX_WAR_DEPLOYMENT_TIME);
		fields.setCompanyName(configuration.getAttribute(IMobileLaunchConstants.COMPANY_NAME, ""));
		fields.setLicenseCode(configuration.getAttribute(IMobileLaunchConstants.LICENSE_CODE, ""));
	}

	static void apply(ILaunchConfigurationWorkingCopy configuration, Values values, BidiMap<String, String> browserNames)
	{
		configuration.setAttribute(IMobileLaunchConstants.SOLUTION_NAME, values.solutionName());
		configuration.setAttribute(IMobileLaunchConstants.SERVER_URL, values.serverURL());
		configuration.setAttribute(IMobileLaunchConstants.SERVICE_SOLUTION, values.serviceSolution());
		configuration.setAttribute(IMobileLaunchConstants.APPLICATION_URL, values.startURL());
		configuration.setAttribute(IMobileLaunchConstants.TIMEOUT, values.timeout());
		configuration.setAttribute(IMobileLaunchConstants.NODEBUG, Boolean.toString(values.noDebug()));
		configuration.setAttribute(IMobileLaunchConstants.BROWSER_ID,
			browserIdOfSelection(browserNames, values.browserList(), values.browserSelectionIndex()));
		configuration.setAttribute(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, values.maxWarDeploymentTime());
		configuration.setAttribute(IMobileLaunchConstants.COMPANY_NAME, values.companyName());
		configuration.setAttribute(IMobileLaunchConstants.LICENSE_CODE, values.licenseCode());
	}
}
