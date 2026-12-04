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

package com.servoy.eclipse.designer.webpackage.endpoint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.json.JSONArray;

import com.servoy.eclipse.ui.wizards.NewSolutionWizard.SolutionPackageInstallInfo;

/**
 * Test-side access to the package private constructors of the web package manager endpoint classes (this test bundle is a fragment of the wpm
 * bundle): a service handler with given services and an endpoint with a given service handler.
 */
public final class WpmTestAccess
{
	private WpmTestAccess()
	{
	}

	public static WebPackagesServiceHandler serviceHandler(Map<String, IDeveloperService> services)
	{
		return new WebPackagesServiceHandler(services);
	}

	/**
	 * What an install does in the running developer (import wizard, dialogs, package list, activation), recorded instead; and the answer to the
	 * "overwrite the installed version?" question.
	 */
	public static final class RecordingInstallEnvironment extends InstallWebPackageHandler.InstallEnvironment
	{
		public final List<String> imported = new ArrayList<>();
		public final List<String> importTargets = new ArrayList<>();
		public final List<String> modules = new ArrayList<>();
		public final List<String> activated = new ArrayList<>();
		public final List<String> errors = new ArrayList<>();
		public final List<String> questions = new ArrayList<>();
		public final Map<String, Boolean> keepResourcesProjectOpen = new LinkedHashMap<>();
		public boolean overwrite;
		public JSONArray allPackages = new JSONArray();

		@Override
		void importSolutions(Map<String, SolutionPackageInstallInfo> solutions, String targetSolution, String moduleName)
		{
			imported.addAll(solutions.keySet());
			solutions.forEach((name, info) -> keepResourcesProjectOpen.put(name, Boolean.valueOf(info.keepResourcesProjectOpen)));
			importTargets.add(String.valueOf(targetSolution));
			modules.add(String.valueOf(moduleName));
		}

		@Override
		void activate(String solutionName)
		{
			activated.add(solutionName);
		}

		@Override
		void showError(String message)
		{
			errors.add(message);
		}

		@Override
		boolean askToOverwrite(String message)
		{
			questions.add(message);
			return overwrite;
		}

		@Override
		JSONArray getAllInstalledPackages(boolean ignoreActiveSolution)
		{
			return allPackages;
		}
	}

	/** installs use the given environment until {@link #resetInstallEnvironment()} */
	public static void useInstallEnvironment(InstallWebPackageHandler.InstallEnvironment environment)
	{
		InstallWebPackageHandler.environment = environment;
	}

	public static void resetInstallEnvironment()
	{
		InstallWebPackageHandler.environment = new InstallWebPackageHandler.InstallEnvironment();
	}

	/** selects the given index, without reading it */
	public static void selectWebPackageIndex(String url)
	{
		GetAllInstalledPackages.selectWebPackageIndex(url);
	}

	/** selects the Servoy default index again, without reading it */
	public static void resetSelectedWebPackageIndex()
	{
		GetAllInstalledPackages.selectWebPackageIndex(GetAllInstalledPackages.MAIN_WEBPACKAGEINDEX);
	}

	public static WebPackageManagerEndpoint endpoint(Function<WebPackageManagerEndpoint, WebPackagesServiceHandler> serviceHandlerFactory)
	{
		return new WebPackageManagerEndpoint(serviceHandlerFactory);
	}
}
