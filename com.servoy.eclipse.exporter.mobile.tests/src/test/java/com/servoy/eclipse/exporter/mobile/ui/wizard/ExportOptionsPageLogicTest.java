package com.servoy.eclipse.exporter.mobile.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.eclipse.jface.dialogs.DialogSettings;
import org.junit.jupiter.api.Test;

class ExportOptionsPageLogicTest
{
	private final DialogSettings settings = new DialogSettings("test");

	@Test
	void initialValuesHaveDefaults()
	{
		assertAll(() -> assertEquals("http://default", ExportOptionsPageLogic.initialServerUrl(settings, () -> "http://default")),
			() -> assertEquals("sol_service", ExportOptionsPageLogic.initialServiceSolutionName(settings, "sol")),
			() -> assertEquals("30", ExportOptionsPageLogic.initialTimeout(settings)));
	}

	@Test
	void initialValuesComeFromTheSettings()
	{
		settings.put(ExportOptionsPage.SERVER_URL_KEY, "http://saved");
		settings.put(ExportOptionsPage.SERVICE_SOLUTION_KEY_PREFIX + "sol", "svc");
		settings.put(ExportOptionsPage.TIMEOUT_KEY, "45");
		assertAll(() -> assertEquals("http://saved", ExportOptionsPageLogic.initialServerUrl(settings, () -> "http://default")),
			() -> assertEquals("svc", ExportOptionsPageLogic.initialServiceSolutionName(settings, "sol")),
			() -> assertEquals("other_service", ExportOptionsPageLogic.initialServiceSolutionName(settings, "other")),
			() -> assertEquals("45", ExportOptionsPageLogic.initialTimeout(settings)));
	}

	@Test
	void emptyServerUrlIsNull()
	{
		assertAll(() -> assertNull(ExportOptionsPageLogic.serverUrl("")), () -> assertEquals("http://x", ExportOptionsPageLogic.serverUrl("http://x")));
	}

	@Test
	void errorMessagesInOrder()
	{
		assertAll(() -> assertEquals("No service solution specified", ExportOptionsPageLogic.errorMessage(null, "x")),
			() -> assertEquals("No service solution specified", ExportOptionsPageLogic.errorMessage("", "30")),
			() -> assertEquals("No valid timeout specified", ExportOptionsPageLogic.errorMessage("svc", null)),
			() -> assertEquals("No valid timeout specified", ExportOptionsPageLogic.errorMessage("svc", "")),
			() -> assertEquals("No valid timeout specified", ExportOptionsPageLogic.errorMessage("svc", "3s")),
			() -> assertEquals("No valid timeout specified", ExportOptionsPageLogic.errorMessage("svc", "-1")),
			() -> assertNull(ExportOptionsPageLogic.errorMessage("svc", "30")));
	}

	@Test
	void propertiesAreSaved()
	{
		ExportOptionsPageLogic.saveProperties(settings, "sol", "", "svc", "abc");
		assertAll(() -> assertEquals("", settings.get(ExportOptionsPage.SERVER_URL_KEY)),
			() -> assertEquals("svc", settings.get(ExportOptionsPage.SERVICE_SOLUTION_KEY_PREFIX + "sol")),
			() -> assertEquals("abc", settings.get(ExportOptionsPage.TIMEOUT_KEY)));
	}
}
