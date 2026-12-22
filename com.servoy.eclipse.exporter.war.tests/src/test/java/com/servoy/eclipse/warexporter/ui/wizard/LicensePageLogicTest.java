package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.eclipse.jface.dialogs.IMessageProvider;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.eclipse.warexporter.ui.wizard.LicensePageLogic.SaveResult;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Pair;

class LicensePageLogicTest
{
	private final ExportWarModel model = mock(ExportWarModel.class);
	private final IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);

	private static void assertResult(SaveResult result, String message, int type, boolean addNew, String upgradedCode)
	{
		assertAll(() -> assertEquals(message, result.message()), () -> assertEquals(type, result.messageType()),
			() -> assertEquals(addNew, result.addNewLicenseFields()), () -> assertEquals(upgradedCode, result.upgradedCode()));
	}

	@Test
	void buttonsNeedAllThreeFieldsAndNoError()
	{
		assertAll(() -> assertTrue(LicensePageLogic.buttonsEnabled("c", "l", "1", null)),
			() -> assertTrue(LicensePageLogic.buttonsEnabled("c", "l", "1", "")),
			() -> assertFalse(LicensePageLogic.buttonsEnabled(" ", "l", "1", null)),
			() -> assertFalse(LicensePageLogic.buttonsEnabled("c", " ", "1", null)),
			() -> assertFalse(LicensePageLogic.buttonsEnabled("c", "l", " ", null)),
			() -> assertFalse(LicensePageLogic.buttonsEnabled("c", "l", "1", "error")));
	}

	@Test
	void duplicateLicenseMessage()
	{
		when(model.containsLicense("A")).thenReturn(true);
		assertAll(() -> assertEquals("License A already exists.", LicensePageLogic.duplicateLicenseMessage(model, "A")),
			() -> assertNull(LicensePageLogic.duplicateLicenseMessage(model, "B")));
	}

	@Test
	void validNewLicenseIsSavedWithTrimmedCount()
	{
		when(server.checkClientLicense("comp", "CODE", "5")).thenReturn(true);
		assertResult(LicensePageLogic.saveLicense(model, server, "comp", "CODE", " 5 "), "License CODE was saved.", IMessageProvider.INFORMATION, true,
			null);
		verify(model).addLicense(argThat(l -> "comp".equals(l.getCompanyKey()) && "CODE".equals(l.getCode()) && "5".equals(l.getNumberOfLicenses())));
	}

	@Test
	void validExistingLicenseIsSavedSilently()
	{
		when(server.checkClientLicense("comp", "CODE", "5")).thenReturn(true);
		when(model.containsLicense("CODE")).thenReturn(true);
		assertResult(LicensePageLogic.saveLicense(model, server, "comp", "CODE", "5"), null, IMessageProvider.NONE, false, null);
		verify(model).addLicense(any());
	}

	@Test
	void upgradedLicenseReplacesTheCodeAndAddsFields()
	{
		when(server.upgradeLicense("comp", "OLD", "5")).thenReturn(new Pair<>(Boolean.TRUE, "NEW"));
		assertResult(LicensePageLogic.saveLicense(model, server, "comp", "OLD", "5"), "License comp OLD was auto upgraded to NEW",
			IMessageProvider.INFORMATION, true, "NEW");
		verify(model).replaceLicenseCode(argThat(l -> "OLD".equals(l.getCode())), eq("NEW"));
		verify(model, never()).addLicense(any());
	}

	@Test
	void upgradedLicenseAlreadyKnownAddsNoFields()
	{
		when(server.upgradeLicense("comp", "OLD", "5")).thenReturn(new Pair<>(Boolean.TRUE, "NEW"));
		when(model.containsLicense("OLD")).thenReturn(true);
		assertResult(LicensePageLogic.saveLicense(model, server, "comp", "OLD", "5"), "License comp OLD was auto upgraded to NEW",
			IMessageProvider.INFORMATION, false, "NEW");
	}

	@Test
	void upgradedCodeAlreadyKnownAddsNoFields()
	{
		when(server.upgradeLicense("comp", "OLD", "5")).thenReturn(new Pair<>(Boolean.TRUE, "NEW"));
		when(model.containsLicense("NEW")).thenReturn(true);
		assertResult(LicensePageLogic.saveLicense(model, server, "comp", "OLD", "5"), "License comp OLD was auto upgraded to NEW",
			IMessageProvider.INFORMATION, false, "NEW");
	}

	@Test
	void upgradeToTheSameCodeDoesNothing()
	{
		when(server.upgradeLicense("comp", "OLD", "5")).thenReturn(new Pair<>(Boolean.TRUE, "OLD"));
		assertResult(LicensePageLogic.saveLicense(model, server, "comp", "OLD", "5"), null, IMessageProvider.NONE, false, null);
		verify(model, never()).replaceLicenseCode(any(), anyString());
	}

	@Test
	void failedUpgradeReportsTheReason()
	{
		when(server.upgradeLicense("comp", "OLD", "5")).thenReturn(new Pair<>(Boolean.FALSE, " expired"));
		assertResult(LicensePageLogic.saveLicense(model, server, "comp", "OLD", "5"), "License OLD invalid. expired", IMessageProvider.ERROR, false,
			null);
	}

	@Test
	void noUpgradeAnswerReportsInvalid()
	{
		assertResult(LicensePageLogic.saveLicense(model, server, "comp", "OLD", "5"), "License OLD invalid.", IMessageProvider.ERROR, false, null);
		verify(model, never()).addLicense(any());
	}
}
