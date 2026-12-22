package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.servoy.eclipse.warexporter.export.ExportWarModel;

class DefaultAdminConfigurationPageLogicTest
{
	@ParameterizedTest
	@CsvSource({ ",p,p", "u,,p", "u,p," })
	void emptyFieldMakesPageIncompleteWithoutError(String user, String password, String repeated)
	{
		DefaultAdminConfigurationPageLogic.Result result = DefaultAdminConfigurationPageLogic.validate(user, password, repeated);
		assertAll(() -> assertFalse(result.complete()), () -> assertNull(result.errorMessage()));
	}

	@Test
	void differentPasswordsAreAnError()
	{
		DefaultAdminConfigurationPageLogic.Result result = DefaultAdminConfigurationPageLogic.validate("u", "p", "q");
		assertAll(() -> assertFalse(result.complete()), () -> assertEquals("Passwords are not the same", result.errorMessage()));
	}

	@Test
	void matchingPasswordsComplete()
	{
		DefaultAdminConfigurationPageLogic.Result result = DefaultAdminConfigurationPageLogic.validate("u", "p", "p");
		assertAll(() -> assertTrue(result.complete()), () -> assertNull(result.errorMessage()));
	}

	@Test
	void restoreDefaults()
	{
		ExportWarModel model = mock(ExportWarModel.class);
		DefaultAdminConfigurationPageLogic.restoreDefaults(model);
		verify(model).setDefaultAdminUser(null);
		verify(model).setDefaultAdminPassword(null);
		verify(model).setUseAsRealAdminUser(false);
	}
}
