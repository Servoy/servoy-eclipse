package com.servoy.eclipse.exporter.mobile.launch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.Map;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

class MobileLaunchConfigurationDelegateLogicTest
{
	@TempDir
	File tmp;

	private static ILaunchConfiguration configuration(Map<String, String> values) throws Exception
	{
		ILaunchConfiguration configuration = mock(ILaunchConfiguration.class);
		when(configuration.getAttribute(anyString(), (String)any())).thenAnswer(
			inv -> values.containsKey(inv.getArgument(0)) ? values.get(inv.getArgument(0)) : inv.getArgument(1));
		return configuration;
	}

	@Test
	void maxWaitTimeIsConfiguredSecondsInMillis() throws Exception
	{
		assertEquals(45000,
			MobileLaunchConfigurationDelegateLogic.maxWaitTimeMillis(configuration(Map.of(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, "45"))));
	}

	@Test
	void maxWaitTimeFallsBackToDefaultWhenMissingOrInvalid() throws Exception
	{
		assertEquals(30000, MobileLaunchConfigurationDelegateLogic.maxWaitTimeMillis(configuration(Map.of())));
		assertEquals(30000,
			MobileLaunchConfigurationDelegateLogic.maxWaitTimeMillis(configuration(Map.of(IMobileLaunchConstants.MAX_WAR_DEPLOYMENT_TIME, "x"))));
	}

	@Test
	void deploymentPathsAreDerivedFromTheWarName()
	{
		MobileLaunchConfigurationDelegateLogic.DeploymentPaths paths = MobileLaunchConfigurationDelegateLogic.deploymentPaths(tmp, "sol.war");

		assertEquals(new File(tmp, "sol.war"), paths.finalWarFile());
		assertEquals(new File(tmp, "sol"), paths.finalWarDir());
		assertEquals(new File(tmp, "../work/Catalina/localhost/sol"), paths.trackingDir());
	}

	@Test
	void undeployWaitsWhileAnyDeploymentFolderExistsWithinTime()
	{
		assertTrue(MobileLaunchConfigurationDelegateLogic.keepWaitingForUndeploy(true, false, 10, 100));
		assertTrue(MobileLaunchConfigurationDelegateLogic.keepWaitingForUndeploy(false, true, 10, 100));
		assertFalse(MobileLaunchConfigurationDelegateLogic.keepWaitingForUndeploy(false, false, 10, 100));
		assertFalse(MobileLaunchConfigurationDelegateLogic.keepWaitingForUndeploy(true, true, 100, 100));
	}

	@Test
	void deployWaitsUntilTrackingFolderExistsWithinTime()
	{
		assertTrue(MobileLaunchConfigurationDelegateLogic.keepWaitingForDeploy(false, 10, 100));
		assertFalse(MobileLaunchConfigurationDelegateLogic.keepWaitingForDeploy(true, 10, 100));
		assertFalse(MobileLaunchConfigurationDelegateLogic.keepWaitingForDeploy(false, 100, 100));
	}

	@Test
	void timeoutMessagesShowSeconds()
	{
		assertEquals("Timed out undeploying old war - after: 30 seconds.", MobileLaunchConfigurationDelegateLogic.undeployTimeoutMessage(30000));
		assertEquals("War deployment timeout after: 30 seconds. You can increase that if needed from the toolbar launch icon drop-down -> Organize...",
			MobileLaunchConfigurationDelegateLogic.deployTimeoutMessage(30000));
		assertEquals(
			"War deployment http check failed after: 30 seconds. You can increase that if needed from the toolbar launch icon drop-down -> Organize...",
			MobileLaunchConfigurationDelegateLogic.httpCheckFailedMessage(30000));
	}

	@Test
	void httpCheckFailureDecisionKeepsTheOriginalOperatorPrecedence()
	{
		IProgressMonitor running = mock(IProgressMonitor.class);
		IProgressMonitor canceled = mock(IProgressMonitor.class);
		doReturn(Boolean.TRUE).when(canceled).isCanceled();

		assertTrue(MobileLaunchConfigurationDelegateLogic.httpCheckFailed(false, null));
		assertFalse(MobileLaunchConfigurationDelegateLogic.httpCheckFailed(false, running));
		assertFalse(MobileLaunchConfigurationDelegateLogic.httpCheckFailed(true, running));
		assertTrue(MobileLaunchConfigurationDelegateLogic.httpCheckFailed(true, canceled));
		assertThrows(NullPointerException.class, () -> MobileLaunchConfigurationDelegateLogic.httpCheckFailed(true, null));
	}

	@Test
	void serviceSolutionDefaultsToSolutionNameWithServiceSuffix() throws Exception
	{
		assertEquals("sol_service",
			MobileLaunchConfigurationDelegateLogic.serviceSolutionName(configuration(Map.of(IMobileLaunchConstants.SOLUTION_NAME, "sol"))));
		assertEquals("svc", MobileLaunchConfigurationDelegateLogic.serviceSolutionName(
			configuration(Map.of(IMobileLaunchConstants.SOLUTION_NAME, "sol", IMobileLaunchConstants.SERVICE_SOLUTION, "svc"))));
	}

	@Test
	void noDebugIsTrueByDefault() throws Exception
	{
		assertTrue(MobileLaunchConfigurationDelegateLogic.isNoDebug(configuration(Map.of())));
		assertFalse(MobileLaunchConfigurationDelegateLogic.isNoDebug(configuration(Map.of(IMobileLaunchConstants.NODEBUG, "false"))));
	}

	@Test
	void applicationUrlGetsNodebugParameterOnlyWhenNeeded() throws Exception
	{
		assertEquals("http://h/x?nodebug=true",
			MobileLaunchConfigurationDelegateLogic.applicationURL(configuration(Map.of(IMobileLaunchConstants.APPLICATION_URL, "http://h/x"))));
		assertEquals("http://h/x?a=b&nodebug=true",
			MobileLaunchConfigurationDelegateLogic.applicationURL(configuration(Map.of(IMobileLaunchConstants.APPLICATION_URL, "http://h/x?a=b"))));
		assertEquals("http://h/x?nodebug=true", MobileLaunchConfigurationDelegateLogic
			.applicationURL(configuration(Map.of(IMobileLaunchConstants.APPLICATION_URL, "http://h/x?nodebug=true"))));
		assertEquals("http://h/x", MobileLaunchConfigurationDelegateLogic
			.applicationURL(configuration(Map.of(IMobileLaunchConstants.APPLICATION_URL, "http://h/x", IMobileLaunchConstants.NODEBUG, "false"))));
	}

	@Test
	void prepareExporterCopiesConfigurationAndLicenseCheck() throws Exception
	{
		MobileExporter exporter = mock(MobileExporter.class);
		IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
		doReturn(Boolean.TRUE).when(server).checkMobileLicense("comp", "lic");

		MobileLaunchConfigurationDelegateLogic.prepareExporter(exporter, tmp,
			configuration(Map.of(IMobileLaunchConstants.SOLUTION_NAME, "sol", IMobileLaunchConstants.SERVER_URL, "http://s",
				IMobileLaunchConstants.SERVICE_SOLUTION, "svc", IMobileLaunchConstants.TIMEOUT, "7", IMobileLaunchConstants.COMPANY_NAME, "comp",
				IMobileLaunchConstants.LICENSE_CODE, "lic")),
			server);

		verify(exporter).setSolutionName("sol");
		verify(exporter).setOutputFolder(tmp);
		verify(exporter).setServerURL("http://s");
		verify(exporter).setServiceSolutionName("svc");
		verify(exporter).setTimeout(7);
		verify(exporter).setSkipConnect(true);
	}
}
