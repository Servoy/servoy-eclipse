package com.servoy.eclipse.exporter.ngdesktop.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;

class ExportNGDesktopWizardLogicTest
{
	@Nested
	class Login
	{
		@Test
		void tokenProceedsWithoutAskingTheCloud()
		{
			List<String> asked = new ArrayList<>();
			assertAll(
				() -> assertEquals(ExportNGDesktopWizardLogic.LoginOutcome.PROCEED, ExportNGDesktopWizardLogic.loginOutcome("token", () -> {
					asked.add("cloud");
					return false;
				})),
				() -> assertTrue(asked.isEmpty(), "the cloud reachability is not checked when there is a token"));
		}

		@ParameterizedTest
		@NullAndEmptySource
		void noTokenAndReachableCloudIsNoLogin(String token)
		{
			assertEquals(ExportNGDesktopWizardLogic.LoginOutcome.NO_LOGIN, ExportNGDesktopWizardLogic.loginOutcome(token, () -> true));
		}

		@ParameterizedTest
		@NullAndEmptySource
		void noTokenAndUnreachableCloudShowsTheMessage(String token)
		{
			assertEquals(ExportNGDesktopWizardLogic.LoginOutcome.NO_LOGIN_CLOUD_UNREACHABLE,
				ExportNGDesktopWizardLogic.loginOutcome(token, () -> false));
		}
	}

	@Nested
	class ServiceUrl
	{
		@Test
		void validPropertyReplacesTheServiceUrl()
		{
			assertEquals("http://local:8080", ExportNGDesktopWizardLogic.serviceUrl("https://default", "http://local:8080", url -> true));
		}

		@Test
		void invalidPropertyKeepsTheServiceUrl()
		{
			assertEquals("https://default", ExportNGDesktopWizardLogic.serviceUrl("https://default", "bad", url -> false));
		}

		@Test
		void missingPropertyKeepsTheServiceUrlWithoutValidation()
		{
			assertEquals("https://default", ExportNGDesktopWizardLogic.serviceUrl("https://default", null, url -> {
				throw new AssertionError("not validated");
			}));
		}

		@Test
		void buildStartPathIsAppended()
		{
			assertEquals("https://ngdesktop-builder.servoy.com/build/start",
				ExportNGDesktopWizardLogic.buildStartUrl("https://ngdesktop-builder.servoy.com"));
		}
	}

	@Nested
	class Response
	{
		@Test
		void okIsDeliveredWithoutError()
		{
			StringBuilder errorMsg = new StringBuilder();
			assertAll(
				() -> assertTrue(ExportNGDesktopWizardLogic.handleResponse(200, "win", "{}", errorMsg, content -> {
					throw new AssertionError("no reason needed");
				})),
				() -> assertEquals("", errorMsg.toString()));
		}

		@Test
		void otherStatusAppendsPlatformCodeAndReason()
		{
			StringBuilder errorMsg = new StringBuilder("prev;");
			boolean delivered = ExportNGDesktopWizardLogic.handleResponse(401, "mac", "body", errorMsg, content -> "reason of " + content);
			assertAll(
				() -> assertFalse(delivered),
				() -> assertEquals("prev;Platform: mac\nError code: 401\nreason of body", errorMsg.toString()));
		}

		@Test
		void connectionFailureAppendsTheConnectMessage()
		{
			StringBuilder errorMsg = new StringBuilder();
			ExportNGDesktopWizardLogic.connectionFailed(errorMsg);
			assertEquals("Can't connect to the remote service.\nTry again later ...", errorMsg.toString());
		}
	}

	@Nested
	class Final
	{
		@Test
		void errorsGiveAnErrorMessage()
		{
			assertEquals(new ExportNGDesktopWizardLogic.FinalMessage(true, "Platform: win"),
				ExportNGDesktopWizardLogic.finalMessage(new StringBuilder("Platform: win")));
		}

		@Test
		void noErrorsGiveTheQueuedMessage()
		{
			assertEquals(new ExportNGDesktopWizardLogic.FinalMessage(false,
				"Your request has been added to the service queue.\nAn email with the download link(s) will be sent to the provided address ..."),
				ExportNGDesktopWizardLogic.finalMessage(new StringBuilder()));
		}
	}
}
