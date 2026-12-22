package com.servoy.eclipse.warexporter.ui.wizard;

import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.j2db.util.Utils;

final class DefaultAdminConfigurationPageLogic
{
	record Result(boolean complete, String errorMessage)
	{
	}

	private DefaultAdminConfigurationPageLogic()
	{
	}

	static Result validate(String user, String password, String repeatedPassword)
	{
		if (Utils.stringIsEmpty(user) || Utils.stringIsEmpty(password) || Utils.stringIsEmpty(repeatedPassword))
		{
			return new Result(false, null);
		}
		if (!password.equals(repeatedPassword))
		{
			return new Result(false, "Passwords are not the same");
		}
		return new Result(true, null);
	}

	static void restoreDefaults(ExportWarModel model)
	{
		model.setDefaultAdminUser(null);
		model.setDefaultAdminPassword(null);
		model.setUseAsRealAdminUser(false);
	}
}
