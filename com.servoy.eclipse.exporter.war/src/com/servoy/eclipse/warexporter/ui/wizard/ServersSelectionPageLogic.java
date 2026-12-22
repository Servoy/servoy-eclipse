package com.servoy.eclipse.warexporter.ui.wizard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SortedSet;

import com.servoy.j2db.persistence.IServer;

final class ServersSelectionPageLogic
{
	private ServersSelectionPageLogic()
	{
	}

	static String[] appendRequiredLabel(Object[] serverNames, String[] requiredServers)
	{
		ArrayList<String> appendRequiredServerNames = new ArrayList<String>();
		List<String> requiredServersAsList = requiredServers != null && requiredServers.length > 0 ? Arrays.asList(requiredServers) : null;
		if (requiredServersAsList != null)
		{
			for (String requiredServerName : requiredServersAsList)
			{
				appendRequiredServerNames.add(requiredServerName + DirectorySelectionPage.REQUIRED_LABEL);
			}
		}
		String sServerName;
		for (Object serverName : serverNames)
		{
			sServerName = serverName.toString();
			if (requiredServersAsList == null || requiredServersAsList.indexOf(sServerName) == -1) appendRequiredServerNames.add(sServerName);
		}
		return appendRequiredServerNames.toArray(new String[appendRequiredServerNames.size()]);
	}

	static String[] removeRequiredLabel(Object[] serverNames, String[] requiredServers)
	{
		ArrayList<String> removeRequiedServerNames = new ArrayList<String>();
		List<String> requiredServersAsList = requiredServers != null && requiredServers.length > 0 ? Arrays.asList(requiredServers) : null;
		String sServerName, requiredServerName;
		for (Object serverName : serverNames)
		{
			sServerName = serverName.toString();
			if (requiredServersAsList != null && sServerName.endsWith(DirectorySelectionPage.REQUIRED_LABEL))
			{
				requiredServerName = sServerName.substring(0, sServerName.length() - DirectorySelectionPage.REQUIRED_LABEL.length());
				if (requiredServersAsList.indexOf(requiredServerName) != -1) sServerName = requiredServerName;
			}
			removeRequiedServerNames.add(sServerName);
		}
		return removeRequiedServerNames.toArray(new String[removeRequiedServerNames.size()]);
	}

	static void storeSelection(SortedSet<String> selectedServers, Object[] checkedElements, String[] requiredServers)
	{
		selectedServers.clear();
		for (Object object : removeRequiredLabel(checkedElements, requiredServers))
		{
			selectedServers.add(object.toString());
		}
		if (!selectedServers.contains(IServer.REPOSITORY_SERVER)) selectedServers.add(IServer.REPOSITORY_SERVER);
	}

	static String firstServerName(SortedSet<String> selectedServers)
	{
		if (selectedServers.size() == 0) return null;
		return selectedServers.first();
	}
}
