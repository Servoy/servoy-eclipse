package com.servoy.eclipse.exporter.ngdesktop.ui.wizard;

import java.net.HttpURLConnection;
import java.util.function.Function;
import java.util.function.Predicate;

import com.servoy.j2db.util.Utils;

final class ExportNGDesktopWizardLogic
{
	static final String TITLE = "NG Desktop Export";
	static final String CLOUD_UNREACHABLE_MESSAGE = "Servoy Cloud is currently unreachable. NG Desktop export requires a cloud connection and is temporarily unavailable.";
	static final String CONNECT_ERROR = "Can't connect to the remote service.\nTry again later ...";
	static final String QUEUED_MESSAGE = "Your request has been added to the service queue.\nAn email with the download link(s) will be sent to the provided address ...";
	static final String SERVICE_ADDRESS_PROPERTY = "ngdesktop.service.address";
	static final String BUILD_START_PATH = "/build/start";

	enum LoginOutcome
	{
		PROCEED, NO_LOGIN, NO_LOGIN_CLOUD_UNREACHABLE
	}

	record FinalMessage(boolean error, String text)
	{
	}

	private ExportNGDesktopWizardLogic()
	{
	}

	static LoginOutcome loginOutcome(String loginToken, java.util.function.BooleanSupplier cloudReachable)
	{
		if (!Utils.stringIsEmpty(loginToken)) return LoginOutcome.PROCEED;
		return cloudReachable.getAsBoolean() ? LoginOutcome.NO_LOGIN : LoginOutcome.NO_LOGIN_CLOUD_UNREACHABLE;
	}

	static String serviceUrl(String currentServiceUrl, String serviceAddressProperty, Predicate<String> isValidUrl)
	{
		if (serviceAddressProperty != null && isValidUrl.test(serviceAddressProperty)) return serviceAddressProperty;
		return currentServiceUrl;
	}

	static String buildStartUrl(String serviceUrl)
	{
		return serviceUrl + BUILD_START_PATH;
	}

	static boolean handleResponse(int httpStatusCode, String platform, String content, StringBuilder errorMsg,
		Function<String, String> reasonPhrase)
	{
		switch (httpStatusCode)
		{
			case HttpURLConnection.HTTP_OK :
				return true;
			default :
				final String phrase = reasonPhrase.apply(content);
				errorMsg.append(String.format("Platform: %s\nError code: %d\n%s", platform, Integer.valueOf(httpStatusCode), phrase));
				return false;
		}
	}

	static void connectionFailed(StringBuilder errorMsg)
	{
		errorMsg.append(CONNECT_ERROR);
	}

	static FinalMessage finalMessage(CharSequence errorMsg)
	{
		if (errorMsg.length() > 0) return new FinalMessage(true, errorMsg.toString());
		return new FinalMessage(false, QUEUED_MESSAGE);
	}
}
