package com.servoy.eclipse.exporter.mobile.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StartMobileClientHandlerLogicTest
{
	@Test
	void eventParameterWinsOverRememberedConfig()
	{
		assertEquals("fromEvent", StartMobileClientHandlerLogic.launchConfigToStart("fromEvent", "remembered"));
	}

	@Test
	void rememberedConfigIsUsedWithoutEventParameter()
	{
		assertEquals("remembered", StartMobileClientHandlerLogic.launchConfigToStart(null, "remembered"));
		assertNull(StartMobileClientHandlerLogic.launchConfigToStart(null, null));
	}

	@Test
	void organizeOpensTheLaunchDialog()
	{
		assertTrue(StartMobileClientHandlerLogic.isOrganize(StartMobileClientContribution.ORGANIZE));
		assertFalse(StartMobileClientHandlerLogic.isOrganize("Run mobile client - sol"));
		assertFalse(StartMobileClientHandlerLogic.isOrganize(null));
	}

	@Test
	void withoutConfigTheDefaultNoDebugConfigOfTheSolutionIsStarted()
	{
		assertEquals("Run mobile client - sol", StartMobileClientHandlerLogic.configName(null, "sol"));
		assertEquals("mine", StartMobileClientHandlerLogic.configName("mine", "sol"));
	}

	@Test
	void dialogSettingsKeyIsTheCommandParameterId()
	{
		assertEquals("com.servoy.eclipse.mobile.launch.config", StartMobileClientHandlerLogic.LAUNCH_CONFIG_KEY);
	}
}
