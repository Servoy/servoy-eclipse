package com.servoy.eclipse.warexporter.ui.wizard;

import java.util.SortedSet;

import com.servoy.j2db.persistence.ServerConfig;

final class ServerConfigurationPageLogic
{
	record ValidationTypeChoice(int type, Boolean validationQueryEnabled)
	{
	}

	private ServerConfigurationPageLogic()
	{
	}

	static String nextServerName(SortedSet<String> selectedServerNames, String currentServerName)
	{
		boolean next = false;
		for (String serverName : selectedServerNames)
		{
			if (next)
			{
				return serverName;
			}
			if (currentServerName.equals(serverName))
			{
				next = true;
			}
		}
		return null;
	}

	static ValidationTypeChoice validationTypeFor(String valType)
	{
		if (ServerConfig.getConnectionValidationTypeAsString(ServerConfig.CONNECTION_EXCEPTION_VALIDATION).equals(valType))
		{
			return new ValidationTypeChoice(ServerConfig.CONNECTION_EXCEPTION_VALIDATION, Boolean.FALSE);
		}
		if (ServerConfig.getConnectionValidationTypeAsString(ServerConfig.CONNECTION_METADATA_VALIDATION).equals(valType))
		{
			return new ValidationTypeChoice(ServerConfig.CONNECTION_METADATA_VALIDATION, Boolean.FALSE);
		}
		if (ServerConfig.getConnectionValidationTypeAsString(ServerConfig.CONNECTION_QUERY_VALIDATION).equals(valType))
		{
			return new ValidationTypeChoice(ServerConfig.CONNECTION_QUERY_VALIDATION, Boolean.TRUE);
		}
		if (ServerConfig.getConnectionValidationTypeAsString(ServerConfig.CONNECTION_DRIVER_VALIDATION).equals(valType))
		{
			return new ValidationTypeChoice(ServerConfig.CONNECTION_DRIVER_VALIDATION, Boolean.FALSE);
		}
		return new ValidationTypeChoice(ServerConfig.VALIDATION_TYPE_DEFAULT, null);
	}

	static String defaultUrl(String serverName)
	{
		return "jdbc:postgresql://localhost:5432/" + serverName;
	}
}
