package com.servoy.eclipse.exporter.mobile.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.Map;

import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

class MobileLaunchConfigurationTabLogicTest
{
	private static final String[] BROWSERS = { MobileLaunchConfigurationTab.DEFAULT, MobileLaunchConfigurationTab.CHROME, MobileLaunchConfigurationTab.FIREFOX };

	@Test
	void timeoutMustBeDigits()
	{
		assertTrue(MobileLaunchConfigurationTabLogic.isValidTimeout("30"));
		assertFalse(MobileLaunchConfigurationTabLogic.isValidTimeout(null));
		assertFalse(MobileLaunchConfigurationTabLogic.isValidTimeout(""));
		assertFalse(MobileLaunchConfigurationTabLogic.isValidTimeout("-1"));
		assertFalse(MobileLaunchConfigurationTabLogic.isValidTimeout("3a"));
	}

	@Test
	void timeoutErrorMessageOnlyForInvalidTimeout()
	{
		assertNull(MobileLaunchConfigurationTabLogic.timeoutErrorMessage("5"));
		assertEquals("No valid timeout specified", MobileLaunchConfigurationTabLogic.timeoutErrorMessage("x"));
	}

	@Test
	void noDebugFeedbackFollowsTheCheckbox()
	{
		assertEquals("on", MobileLaunchConfigurationTabLogic.noDebugFeedback(true, "on", "off"));
		assertEquals("off", MobileLaunchConfigurationTabLogic.noDebugFeedback(false, "on", "off"));
	}

	@Test
	void warDeploymentTimeAcceptsEmptyOrIntegerInput()
	{
		assertTrue(MobileLaunchConfigurationTabLogic.acceptsWarDeploymentTimeInput(null));
		assertTrue(MobileLaunchConfigurationTabLogic.acceptsWarDeploymentTimeInput(""));
		assertTrue(MobileLaunchConfigurationTabLogic.acceptsWarDeploymentTimeInput("12"));
		assertFalse(MobileLaunchConfigurationTabLogic.acceptsWarDeploymentTimeInput("a"));
	}

	@Test
	void browserIndexFallsBackToFirstEntry()
	{
		assertEquals(2, MobileLaunchConfigurationTabLogic.browserIndexToSelect(BROWSERS, MobileLaunchConfigurationTab.FIREFOX));
		assertEquals(0, MobileLaunchConfigurationTabLogic.browserIndexToSelect(BROWSERS, null));
	}

	@Test
	void browserIdOfSelectionUsesFirstEntryWithoutSelection()
	{
		assertEquals("org.eclipse.ui.browser.chrome",
			MobileLaunchConfigurationTabLogic.browserIdOfSelection(MobileLaunchConfigurationTab.possibleBrowsersNames, BROWSERS, 1));
		assertEquals("default", MobileLaunchConfigurationTabLogic.browserIdOfSelection(MobileLaunchConfigurationTab.possibleBrowsersNames, BROWSERS, -1));
	}

	private MockedStatic<ApplicationServerRegistry> registry;

	@BeforeEach
	void setUp()
	{
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		doReturn(Integer.valueOf(8183)).when(appServer).getWebServerPort();
		registry = mockStatic(ApplicationServerRegistry.class);
		registry.when(ApplicationServerRegistry::get).thenReturn(appServer);
	}

	@AfterEach
	void tearDown()
	{
		registry.close();
	}

	private static ILaunchConfiguration configuration(Map<String, String> values) throws Exception
	{
		ILaunchConfiguration configuration = mock(ILaunchConfiguration.class);
		org.mockito.Mockito.when(configuration.getAttribute(anyString(), (String)org.mockito.ArgumentMatchers.any())).thenAnswer(
			inv -> values.containsKey(inv.getArgument(0)) ? values.get(inv.getArgument(0)) : inv.getArgument(1));
		return configuration;
	}

	@Test
	void initializeFillsFieldsFromConfigurationInOrder() throws Exception
	{
		ILaunchConfiguration configuration = configuration(Map.of(IMobileLaunchConstants.SOLUTION_NAME, "sol", IMobileLaunchConstants.SERVER_URL,
			"http://s", IMobileLaunchConstants.APPLICATION_URL, "http://a", IMobileLaunchConstants.TIMEOUT, "12", IMobileLaunchConstants.NODEBUG, "false",
			IMobileLaunchConstants.BROWSER_ID, "org.eclipse.ui.browser.firefox", IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, "45",
			IMobileLaunchConstants.COMPANY_NAME, "comp", IMobileLaunchConstants.LICENSE_CODE, "lic"));
		MobileLaunchConfigurationTabLogic.Fields fields = mock(MobileLaunchConfigurationTabLogic.Fields.class);
		doReturn("45").when(fields).getMaxWarDeploymentTime();

		MobileLaunchConfigurationTabLogic.initialize(configuration, fields, () -> "http://default", MobileLaunchConfigurationTab.possibleBrowsersNames,
			BROWSERS);

		InOrder order = inOrder(fields);
		order.verify(fields).setSolutionName("sol");
		order.verify(fields).setServerURL("http://s");
		order.verify(fields).setStartURL("http://a");
		order.verify(fields).setTimeout("12");
		order.verify(fields).setServiceSolution("sol_service");
		order.verify(fields).setNoDebug(false);
		order.verify(fields).selectBrowser(2);
		order.verify(fields).setMaxWarDeploymentTime("45");
		order.verify(fields).setCompanyName("comp");
		order.verify(fields).setLicenseCode("lic");
		verify(fields, never()).setMaxWarDeploymentTime(IMobileLaunchConstants.DEFAULT_MAX_WAR_DEPLOYMENT_TIME);
	}

	@Test
	void initializeUsesDefaultsAndRestoresEmptyDeploymentTime() throws Exception
	{
		ILaunchConfiguration configuration = configuration(Map.of(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, ""));
		MobileLaunchConfigurationTabLogic.Fields fields = mock(MobileLaunchConfigurationTabLogic.Fields.class);
		doReturn("").when(fields).getMaxWarDeploymentTime();

		MobileLaunchConfigurationTabLogic.initialize(configuration, fields, () -> "http://default", MobileLaunchConfigurationTab.possibleBrowsersNames,
			BROWSERS);

		verify(fields).setSolutionName("not defined");
		verify(fields).setServerURL("http://localhost:8183");
		verify(fields).setStartURL("http://default");
		verify(fields).setTimeout(IMobileLaunchConstants.DEFAULT_TIMEOUT);
		verify(fields).setServiceSolution("not defined_service");
		verify(fields).setNoDebug(true);
		verify(fields).selectBrowser(0);
		InOrder order = inOrder(fields);
		order.verify(fields).setMaxWarDeploymentTime("");
		order.verify(fields).setMaxWarDeploymentTime(IMobileLaunchConstants.DEFAULT_MAX_WAR_DEPLOYMENT_TIME);
		verify(fields).setCompanyName("");
		verify(fields).setLicenseCode("");
	}

	@Test
	void applyWritesAllValues()
	{
		ILaunchConfigurationWorkingCopy configuration = mock(ILaunchConfigurationWorkingCopy.class);

		MobileLaunchConfigurationTabLogic.apply(configuration, new MobileLaunchConfigurationTabLogic.Values("sol", "http://s", "svc", "http://a", "12",
			false, BROWSERS, 2, "45", "comp", "lic"), MobileLaunchConfigurationTab.possibleBrowsersNames);

		verify(configuration).setAttribute(IMobileLaunchConstants.SOLUTION_NAME, "sol");
		verify(configuration).setAttribute(IMobileLaunchConstants.SERVER_URL, "http://s");
		verify(configuration).setAttribute(IMobileLaunchConstants.SERVICE_SOLUTION, "svc");
		verify(configuration).setAttribute(IMobileLaunchConstants.APPLICATION_URL, "http://a");
		verify(configuration).setAttribute(IMobileLaunchConstants.TIMEOUT, "12");
		verify(configuration).setAttribute(IMobileLaunchConstants.NODEBUG, "false");
		verify(configuration).setAttribute(IMobileLaunchConstants.BROWSER_ID, "org.eclipse.ui.browser.firefox");
		verify(configuration).setAttribute(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, "45");
		verify(configuration).setAttribute(IMobileLaunchConstants.COMPANY_NAME, "comp");
		verify(configuration).setAttribute(IMobileLaunchConstants.LICENSE_CODE, "lic");
	}
}
