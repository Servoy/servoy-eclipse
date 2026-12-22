package com.servoy.eclipse.warexporter.ui.wizard;

import java.util.Arrays;
import java.util.stream.Collectors;

import com.servoy.eclipse.warexporter.export.ExportWarModel;

final class DatabaseImportPropertiesPageLogic
{
	static final String ALLOW_DMC_TEXT = "Allow data model changes";
	static final String ALL_SERVERS_TEXT = ALLOW_DMC_TEXT + " (for all servers)";
	static final String CHECKED_SERVERS_TEXT = ALLOW_DMC_TEXT + " (only for servers checked below)";

	enum CheckAction
	{
		NONE, DISALLOW_ALL, ALLOW_ALL, ALLOW_CHECKED
	}

	record InitialState(boolean allowSelected, String label, boolean allChecked, String[] checkedServers)
	{
	}

	private DatabaseImportPropertiesPageLogic()
	{
	}

	static InitialState initialState(String allowDataModelChanges)
	{
		if ("true".equals(allowDataModelChanges))
		{
			return new InitialState(true, ALL_SERVERS_TEXT, true, null);
		}
		if ("false".equals(allowDataModelChanges))
		{
			return new InitialState(false, ALLOW_DMC_TEXT, false, null);
		}
		return new InitialState(true, CHECKED_SERVERS_TEXT, false, allowDataModelChanges.split(","));
	}

	static String globalLabel(boolean allow)
	{
		return allow ? ALL_SERVERS_TEXT : ALLOW_DMC_TEXT;
	}

	static CheckAction serversChecked(ExportWarModel model, boolean globalAllow, Object[] checkedServers, int serverCount)
	{
		if (!globalAllow) return CheckAction.NONE;
		if (checkedServers.length == 0) return CheckAction.DISALLOW_ALL;
		if (checkedServers.length == serverCount) return CheckAction.ALLOW_ALL;
		model.setAllowDataModelChanges(Arrays.stream(checkedServers).map(Object::toString).collect(Collectors.joining(",")));
		return CheckAction.ALLOW_CHECKED;
	}

	static void restoreDefaults(ExportWarModel model)
	{
		model.setAllowDataModelChanges("true");
		model.setSkipDatabaseViewsUpdate(false);
		model.setAllowSQLKeywords(false);
		model.setUpdateSequences(false);
		model.setOverrideSequenceTypes(false);
		model.setOverwriteGroups(false);
	}
}
