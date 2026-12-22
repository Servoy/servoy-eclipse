package com.servoy.eclipse.exporter.mobile.launch;

import java.io.File;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.debug.core.ILaunchConfiguration;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

final class MobileLaunchConfigurationDelegateLogic
{
	static final String INCREASE_HINT = " seconds. You can increase that if needed from the toolbar launch icon drop-down -> Organize...";

	record DeploymentPaths(File finalWarFile, File finalWarDir, File trackingDir)
	{
	}

	private MobileLaunchConfigurationDelegateLogic()
	{
	}

	static int maxWaitTimeMillis(ILaunchConfiguration configuration) throws CoreException
	{
		int maxWaitTime;
		try
		{
			maxWaitTime = Integer.parseInt(configuration.getAttribute(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME,
				IMobileLaunchConstants.DEFAULT_MAX_WAR_DEPLOYMENT_TIME));
		}
		catch (NumberFormatException ex)
		{
			maxWaitTime = Integer.parseInt(IMobileLaunchConstants.DEFAULT_MAX_WAR_DEPLOYMENT_TIME);
		}
		return maxWaitTime * 1000;
	}

	static DeploymentPaths deploymentPaths(File warFinalLocation, String warFileName)
	{
		String dirName = warFileName.substring(0, warFileName.length() - 4);
		return new DeploymentPaths(new File(warFinalLocation, warFileName), new File(warFinalLocation, dirName),
			new File(warFinalLocation, "../work/Catalina/localhost/" + dirName));
	}

	static boolean keepWaitingForUndeploy(boolean trackingDirExists, boolean finalWarDirExists, long elapsedMillis, int maxWaitTime)
	{
		return (trackingDirExists || finalWarDirExists) && elapsedMillis < maxWaitTime;
	}

	static boolean keepWaitingForDeploy(boolean trackingDirExists, long elapsedMillis, int maxWaitTime)
	{
		return !trackingDirExists && elapsedMillis < maxWaitTime;
	}

	static String undeployTimeoutMessage(int maxWaitTime)
	{
		return "Timed out undeploying old war - after: " + (maxWaitTime / 1000) + " seconds.";
	}

	static String deployTimeoutMessage(int maxWaitTime)
	{
		return "War deployment timeout after: " + (maxWaitTime / 1000) + INCREASE_HINT;
	}

	static String httpCheckFailedMessage(int maxWaitTime)
	{
		return "War deployment http check failed after: " + (maxWaitTime / 1000) + INCREASE_HINT;
	}

	static boolean httpCheckFailed(boolean httpOK, IProgressMonitor monitor)
	{
		return !httpOK && monitor == null || monitor.isCanceled();
	}

	static boolean isNoDebug(ILaunchConfiguration configuration) throws CoreException
	{
		return Boolean.valueOf(configuration.getAttribute(IMobileLaunchConstants.NODEBUG, "true")).booleanValue();
	}

	static String serviceSolutionName(ILaunchConfiguration configuration) throws CoreException
	{
		String solutionName = configuration.getAttribute(IMobileLaunchConstants.SOLUTION_NAME, "");
		return configuration.getAttribute(IMobileLaunchConstants.SERVICE_SOLUTION, solutionName + "_service");
	}

	static String applicationURL(ILaunchConfiguration configuration) throws CoreException
	{
		boolean nodebug = isNoDebug(configuration);
		String mobileClientURL = configuration.getAttribute(IMobileLaunchConstants.APPLICATION_URL, "");
		if (nodebug && !mobileClientURL.contains("nodebug=true"))
		{
			mobileClientURL = mobileClientURL + ((mobileClientURL.indexOf('?') != -1) ? '&' : '?') + "nodebug=true";
		}
		return mobileClientURL;
	}

	static void prepareExporter(MobileExporter exporter, File exportFolder, ILaunchConfiguration configuration, IApplicationServerSingleton server)
		throws CoreException
	{
		String solutionName = configuration.getAttribute(IMobileLaunchConstants.SOLUTION_NAME, "");
		String serverUrl = configuration.getAttribute(IMobileLaunchConstants.SERVER_URL, "");
		String serviceSolutionName = configuration.getAttribute(IMobileLaunchConstants.SERVICE_SOLUTION, (String)null);
		int timeout = Integer.valueOf(configuration.getAttribute(IMobileLaunchConstants.TIMEOUT, IMobileLaunchConstants.DEFAULT_TIMEOUT)).intValue();
		String company = configuration.getAttribute(IMobileLaunchConstants.COMPANY_NAME, "");
		String license = configuration.getAttribute(IMobileLaunchConstants.LICENSE_CODE, "");
		boolean validLicense = server.checkMobileLicense(company, license);

		exporter.setSolutionName(solutionName);
		exporter.setOutputFolder(exportFolder);
		exporter.setServerURL(serverUrl);
		exporter.setServiceSolutionName(serviceSolutionName);
		exporter.setTimeout(timeout);
		exporter.setSkipConnect(validLicense);
	}
}
