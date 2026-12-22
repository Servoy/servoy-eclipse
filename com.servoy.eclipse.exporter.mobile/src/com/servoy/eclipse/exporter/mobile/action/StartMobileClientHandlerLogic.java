package com.servoy.eclipse.exporter.mobile.action;

import com.servoy.eclipse.exporter.mobile.launch.IMobileLaunchConstants;

final class StartMobileClientHandlerLogic
{
	static final String LAUNCH_CONFIG_KEY = "com.servoy.eclipse.mobile.launch.config";

	private StartMobileClientHandlerLogic()
	{
	}

	static String launchConfigToStart(String eventParameter, String rememberedConfig)
	{
		return eventParameter != null ? eventParameter : rememberedConfig;
	}

	static boolean isOrganize(String launchConfig)
	{
		return StartMobileClientContribution.ORGANIZE.equals(launchConfig);
	}

	static String configName(String launchConfig, String solutionName)
	{
		return launchConfig == null
			? StartMobileClientContribution.getDefaultConfigName(solutionName, IMobileLaunchConstants.LAUNCH_CONFIGURATION_TYPE_ID, true) : launchConfig;
	}
}
