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

package com.servoy.eclipse.designer.webpackage;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.IStatus;
import org.json.JSONArray;
import org.json.JSONObject;

import com.servoy.eclipse.model.nature.ServoyProject;

/**
 * Test-side access to the package private check of {@link Startup} (this test bundle is a fragment of the wpm bundle): a startup whose
 * notifications directory, package list, update question and installer are given by the test, and which records what it asked, installed and
 * notified.
 */
public final class StartupTestAccess
{
	private final File notificationsDir;
	private final JSONArray packages;
	private final boolean answerYes;

	public final List<String> asked = new ArrayList<>();
	public final List<String> installed = new ArrayList<>();
	public final List<String> notified = new ArrayList<>();

	public StartupTestAccess(File notificationsDir, JSONArray packages, boolean answerYes)
	{
		this.notificationsDir = notificationsDir;
		this.packages = packages;
		this.answerYes = answerYes;
	}

	public IStatus check(ServoyProject project)
	{
		return new Startup()
		{
			@Override
			protected File getNotificationsDir()
			{
				return notificationsDir;
			}

			@Override
			protected JSONArray getAllInstalledPackages()
			{
				return packages;
			}

			@Override
			protected boolean askToUpdate(ServoyProject servoyProject, String mustUpdatePackagesNames)
			{
				asked.add(mustUpdatePackagesNames);
				return answerYes;
			}

			@Override
			protected void installPackage(JSONObject pck) throws IOException
			{
				installed.add(pck.getString("name"));
			}

			@Override
			protected void showUpdateNotification(ServoyProject servoyProject, String updatedPackagesNames)
			{
				notified.add(updatedPackagesNames);
			}
		}.checkForUpdatedPackagesNow(project);
	}
}
