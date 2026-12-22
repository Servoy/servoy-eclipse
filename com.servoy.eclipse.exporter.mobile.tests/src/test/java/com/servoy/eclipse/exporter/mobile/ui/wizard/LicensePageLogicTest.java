package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.eclipse.jface.dialogs.DialogSettings;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

class LicensePageLogicTest
{
	private final IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
	private final MobileExporter exporter = mock(MobileExporter.class);

	@Test
	void licenseIsCheckedOnOpenOnlyWithACompany()
	{
		assertAll(() -> assertFalse(LicensePageLogic.checkOnOpen(null)), () -> assertFalse(LicensePageLogic.checkOnOpen("")),
			() -> assertTrue(LicensePageLogic.checkOnOpen("Comp")));
	}

	@Test
	void validLicenseSkipsConnect()
	{
		doReturn(Boolean.TRUE).when(server).checkMobileLicense("Comp", "CODE");
		assertTrue(LicensePageLogic.checkLicense(server, exporter, "Comp", "CODE"));
		verify(exporter).setSkipConnect(true);
	}

	@Test
	void invalidLicenseDoesNotSkipConnect()
	{
		assertFalse(LicensePageLogic.checkLicense(server, exporter, "Comp", "BAD"));
		verify(exporter).setSkipConnect(false);
	}

	@Test
	void companyAndLicenseAreSaved()
	{
		DialogSettings settings = new DialogSettings("test");
		LicensePageLogic.saveProperties(settings, "Comp", "CODE");
		assertAll(() -> assertEquals("Comp", settings.get(LicensePage.COMPANY_KEY)), () -> assertEquals("CODE", settings.get(LicensePage.LICENSE_KEY)));
	}
}
