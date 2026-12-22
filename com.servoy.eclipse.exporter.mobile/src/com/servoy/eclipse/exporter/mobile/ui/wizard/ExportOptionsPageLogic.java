/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2026 Servoy BV

 This program is free software; you can redistribute it and/or modify it under
 the terms of the GNU Affero General Public License as published by the Free
 Software Foundation; either version 3 of the License, or (at your option) any
 later version.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE. See the GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License along
 with this program; if not, see http://www.gnu.org/licenses or write to the Free
 Software Foundation,Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301
 */

package com.servoy.eclipse.exporter.mobile.ui.wizard;

import java.util.function.Supplier;

import org.eclipse.jface.dialogs.IDialogSettings;

final class ExportOptionsPageLogic
{
	static final String DEFAULT_TIMEOUT = "30";

	private ExportOptionsPageLogic()
	{
	}

	static String initialServerUrl(IDialogSettings settings, Supplier<String> defaultServerUrl)
	{
		String defaultServerURL = settings.get(ExportOptionsPage.SERVER_URL_KEY);
		if (defaultServerURL == null)
		{
			defaultServerURL = defaultServerUrl.get();
		}
		return defaultServerURL;
	}

	static String serverUrl(String text)
	{
		return "".equals(text) ? null : text;
	}

	static String initialServiceSolutionName(IDialogSettings settings, String solutionName)
	{
		String defaultServiceSolutionName = settings.get(ExportOptionsPage.SERVICE_SOLUTION_KEY_PREFIX + solutionName);
		if (defaultServiceSolutionName == null)
		{
			defaultServiceSolutionName = solutionName + "_service";
		}
		return defaultServiceSolutionName;
	}

	static String initialTimeout(IDialogSettings settings)
	{
		String defaultTimeout = settings.get(ExportOptionsPage.TIMEOUT_KEY);
		if (defaultTimeout == null)
		{
			defaultTimeout = DEFAULT_TIMEOUT;
		}
		return defaultTimeout;
	}

	static String errorMessage(String serviceSolutionName, String timeout)
	{
		if (serviceSolutionName == null || "".equals(serviceSolutionName))
		{
			return "No service solution specified";
		}
		if (timeout == null || "".equals(timeout) || (timeout != null && !timeout.matches("\\d+")))
		{
			return "No valid timeout specified";
		}
		return null;
	}

	static void saveProperties(IDialogSettings settings, String solutionName, String serverUrl, String serviceSolutionName, String timeout)
	{
		settings.put(ExportOptionsPage.SERVER_URL_KEY, serverUrl);
		settings.put(ExportOptionsPage.SERVICE_SOLUTION_KEY_PREFIX + solutionName, serviceSolutionName);
		settings.put(ExportOptionsPage.TIMEOUT_KEY, timeout);
	}
}
