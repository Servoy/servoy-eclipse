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

import java.io.File;
import java.util.function.Supplier;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.operation.IRunnableWithProgress;

import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.j2db.util.Debug;

final class WarExportPageLogic
{
	static final long LOCAL_DEPLOY_OPEN_URL_DELAY = 3000;

	interface ProgressRunner
	{
		void run(IRunnableWithProgress runnable) throws Exception;
	}

	interface AccountFields
	{
		void addAccount(String email);

		void selectAccount(String email);

		void setAccountText(String email);

		void selectFirstAccount();

		String getAccountText();

		void setPassword(String password);
	}

	private WarExportPageLogic()
	{
	}

	static String initialOutputPath(IDialogSettings settings, Supplier<String> serverDirectory)
	{
		String defaultPath = settings.get(WarExportPage.OUTPUT_PATH_KEY);
		if (defaultPath != null)
		{
			return defaultPath;
		}
		return new File(serverDirectory.get(), "server/webapps").getAbsolutePath();
	}

	static boolean isWarExport(IDialogSettings settings)
	{
		return settings.get(WarExportPage.WAR_EXPORT_TYPE_KEY) != null ? settings.getBoolean(WarExportPage.WAR_EXPORT_TYPE_KEY) : true;
	}

	static ISecurePreferences loadPhoneGapAccounts(ISecurePreferences securePreferences, String lastEmail, AccountFields fields)
	{
		if (securePreferences.nodeExists(WarExportPage.SECURE_STORAGE_ACCOUNTS_NODE))
		{
			ISecurePreferences node = securePreferences.node(WarExportPage.SECURE_STORAGE_ACCOUNTS_NODE);
			try
			{
				boolean foundLastAccountUsed = false;
				for (String emailKey : node.keys())
				{
					String password = node.get(emailKey, null);
					if (password != null) fields.addAccount(emailKey);
					if (lastEmail != null && lastEmail.equals(emailKey))
					{
						fields.selectAccount(emailKey);
						fields.setPassword(node.get(emailKey, null));
						foundLastAccountUsed = true;
					}
				}
				if (!foundLastAccountUsed)
				{
					if (lastEmail != null)
					{
						fields.setAccountText(lastEmail);
					}
					else
					{
						fields.selectFirstAccount();
						if (fields.getAccountText() != null) fields.setPassword(node.get(fields.getAccountText(), null));
					}
				}
			}
			catch (StorageException e)
			{
				Debug.error(e);
			}
			return node;
		}
		if (lastEmail != null)
		{
			fields.setAccountText(lastEmail);
		}
		return null;
	}

	static String loadPhoneGapAccount(ProgressRunner runner, PhoneGapConnector connector, String username, String password)
	{
		final String[] errorMessage = new String[1];
		try
		{
			runner.run(monitor -> errorMessage[0] = connector.loadPhoneGapAcount(username, password));
		}
		catch (Exception ex)
		{
			ServoyLog.logError(ex);
			errorMessage[0] = ex.getMessage();
		}
		return errorMessage[0];
	}

	static boolean isLocalDeploy(String servoyApplicationServerDirectory, String outputFolder)
	{
		String serverDir = servoyApplicationServerDirectory;
		if (!serverDir.endsWith(File.separator)) serverDir = serverDir + File.separator;
		serverDir = new StringBuilder(serverDir).append("server").append(File.separator).append("webapps").append(File.separator).toString();
		String output = outputFolder;
		if (!output.endsWith(File.pathSeparator)) output = output + File.separator;
		return serverDir.equalsIgnoreCase(output);
	}

	static long exportDelay(boolean isLocalDeploy, boolean openUrl)
	{
		return isLocalDeploy && openUrl ? LOCAL_DEPLOY_OPEN_URL_DELAY : 0;
	}

	static String localApplicationUrl(int webServerPort, String solutionName)
	{
		return new StringBuilder("http://localhost:").append(webServerPort).append("/").append(solutionName).append("/index.html").toString();
	}

	static String exportResultMessage(String error, MobileExporter exporter)
	{
		return error == null
			? "War file was successfully exported to: " +
				new File(exporter.getOutputFolder().getAbsolutePath(), exporter.getSolutionName() + ".war").getAbsolutePath()
			: "Unexpected exception while exporting war file: " + error;
	}

	static String export(MobileExporter exporter, long delayAfterExport, ProgressRunner runner)
	{
		final String[] errorMessage = new String[1];
		try
		{
			runner.run(monitor -> {
				try
				{
					exporter.doExport(false, monitor);
				}
				catch (Exception ex)
				{
					ServoyLog.logError(ex);
					errorMessage[0] = ex.getMessage();
				}
				if (delayAfterExport > 0) Thread.sleep(delayAfterExport);
			});
		}
		catch (Exception e)
		{
			ServoyLog.logError(e);
		}
		return errorMessage[0];
	}

	static String errorMessage(boolean isWarExport, String outputFolder, String username, String password)
	{
		if (isWarExport)
		{
			if (outputFolder == null || "".equals(outputFolder))
			{
				return "No output directory specified";
			}
			File outputFile = new File(outputFolder);
			if (!outputFile.exists())
			{
				return "Output folder doesn't exist.";
			}
			if (!outputFile.isDirectory())
			{
				return "Output path is not a folder.";
			}
			if (!outputFile.canWrite())
			{
				return "Output folder cannot be written.";
			}
		}
		else
		{
			if (username == null || "".equals(username))
			{
				return "No PhoneGap username specified.";
			}
			if (password == null || "".equals(password))
			{
				return "No PhoneGap password specified.";
			}
		}
		return null;
	}

	static String saveProperties(IDialogSettings settings, Supplier<ISecurePreferences> securePreferences, boolean isWarExport, String outputFolder,
		String username, String password, boolean savePassword)
	{
		if (isWarExport)
		{
			settings.put(WarExportPage.OUTPUT_PATH_KEY, outputFolder);
		}
		else
		{
			settings.put(WarExportPage.PHONEGAP_EMAIL, username);
			settings.put(WarExportPage.IN_SECURE_STORE, savePassword);
			if (savePassword)
			{
				ISecurePreferences node = securePreferences.get().node(WarExportPage.SECURE_STORAGE_ACCOUNTS_NODE);
				try
				{
					if (!password.equals(node.get(username, null)))
					{
						node.put(username, password, true);
					}
				}
				catch (StorageException e)
				{
					Debug.error(e);
					return "Cannot save the password to Secure Storage: " + e.getMessage() + " Please check your Secure Storage settings.";
				}
			}
		}
		return null;
	}
}
