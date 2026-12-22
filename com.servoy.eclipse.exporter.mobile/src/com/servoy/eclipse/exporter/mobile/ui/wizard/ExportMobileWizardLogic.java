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
import java.util.function.BooleanSupplier;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.jface.wizard.IWizardPage;

import com.servoy.eclipse.exporter.mobile.Activator;
import com.servoy.eclipse.exporter.mobile.ui.wizard.ExportMobileWizard.IMobileExportPropertiesPage;
import com.servoy.eclipse.model.mobile.exporter.MobileExporter;

final class ExportMobileWizardLogic
{
	static final String CAN_FINISH = "canFinish_";

	private ExportMobileWizardLogic()
	{
	}

	static String canFinishKey(String solutionName)
	{
		return CAN_FINISH + solutionName;
	}

	static boolean saveProperties(IWizardPage[] pages)
	{
		boolean saved = true;
		for (IWizardPage page : pages)
		{
			if (page instanceof IMobileExportPropertiesPage)
			{
				saved = saved && ((IMobileExportPropertiesPage)page).saveProperties();
			}
		}
		return saved;
	}

	static boolean canFinish(boolean finishedBefore, BooleanSupplier onLastPage, IWizardPage[] pages)
	{
		if (finishedBefore || onLastPage.getAsBoolean())
		{
			for (IWizardPage page : pages)
			{
				if (page.getErrorMessage() != null || !page.isPageComplete())
				{
					return false;
				}
			}
			return true;
		}
		return false;
	}

	static IStatus uploadToPhoneGap(PhoneGapConnector connector, String username, String password, PhoneGapApplication app, MobileExporter exporter,
		File configFile, boolean openPhoneGapUrl, Runnable openBuildPage)
	{
		String error = connector.createOrUpdatePhoneGapApplication(username, password, app, exporter, configFile);
		if (error != null)
		{
			return new Status(IStatus.ERROR, Activator.PLUGIN_ID, error);
		}
		if (openPhoneGapUrl)
		{
			openBuildPage.run();
		}
		return Status.OK_STATUS;
	}
}
