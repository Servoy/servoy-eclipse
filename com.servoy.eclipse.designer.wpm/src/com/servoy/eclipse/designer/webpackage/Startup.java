/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2019 Servoy BV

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
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.PlatformUI;
import org.json.JSONArray;
import org.json.JSONObject;
import org.sablo.specification.Package.IPackageReader;

import com.servoy.eclipse.core.IActiveProjectListener;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.util.SemVerComparator;
import com.servoy.eclipse.core.util.ServoyMessageDialog;
import com.servoy.eclipse.core.util.UIUtils;
import com.servoy.eclipse.designer.webpackage.endpoint.GetAllInstalledPackages;
import com.servoy.eclipse.designer.webpackage.endpoint.InstallWebPackageHandler;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.eclipse.model.util.ServoyLog;
import com.servoy.eclipse.notification.INotification;
import com.servoy.eclipse.notification.NotificationPopUpUI;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.wizards.NewSolutionWizardDefaultPackages;
import com.servoy.j2db.util.Pair;

/**
 * Used for caching wpm entries, download New Solution Wizard default packages and check for
 * updated packages in the active solution
 *
 * @author gboros
 *
 */
public class Startup implements IStartup
{

	@Override
	public void earlyStartup()
	{
		try
		{
			NewSolutionWizardDefaultPackages.getInstance().setup(GetAllInstalledPackages.getRemotePackages());
			checkForUpdatedPackages(ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject());
			ServoyModelManager.getServoyModelManager().getServoyModel().addActiveProjectListener(new IActiveProjectListener()
			{

				@Override
				public boolean activeProjectWillChange(ServoyProject activeProject, ServoyProject toProject)
				{
					return true;
				}

				@Override
				public void activeProjectChanged(ServoyProject activeProject)
				{
					checkForUpdatedPackages(activeProject);
				}

				@Override
				public void activeProjectUpdated(ServoyProject activeProject, int updateInfo)
				{
				}

			});
		}
		catch (Exception ex)
		{
			ServoyLog.logError(ex);
		}
	}

	private void checkForUpdatedPackages(final ServoyProject servoyProject)
	{
		if (servoyProject != null)
		{
			Job checkForUpdatedPackagesJob = new Job("Checking for updated packages on '" + servoyProject.getProject().getName() + "'")
			{
				@Override
				protected IStatus run(IProgressMonitor monitor)
				{
					return checkForUpdatedPackagesNow(servoyProject);
				}
			};
			checkForUpdatedPackagesJob.schedule();
		}
	}

	/**
	 * Compares the packages of the project with the ones of the package indexes: packages that have no release for this Servoy version any more
	 * must be updated (the user is asked), packages with a newer release get a notification, once per version. What was notified is remembered
	 * per solution in the notifications directory. Runs in a job; a plain unit test calls it directly.
	 */
	IStatus checkForUpdatedPackagesNow(final ServoyProject servoyProject)
	{
		try
		{
			BaseNGPackageManager packageManager = ServoyModelFinder.getServoyModel().getNGPackageManager();
			List<IPackageReader> packageReaders = packageManager.getAllPackageReaders();
			TreeMap<String, Pair<String, String>> projectPackages = new TreeMap<String, Pair<String, String>>();
			for (IPackageReader packageReader : packageReaders)
			{
				// skip package projects
				if (packageReader instanceof BaseNGPackageManager.ContainerPackageReader)
				{
					continue;
				}
				// skip older versions
				if (projectPackages.containsKey(packageReader.getPackageName()) &&
					packageReader.getVersion().compareTo(projectPackages.get(packageReader.getPackageName()).getRight()) < 0)
					continue;

				projectPackages.put(packageReader.getPackageName(),
					new Pair<String, String>(packageReader.getPackageDisplayname(), packageReader.getVersion()));
			}

			File SPMNotifications = getNotificationsDir();
			if (!SPMNotifications.exists()) SPMNotifications.mkdir();
			File solutionSPMNotifications = new File(SPMNotifications, servoyProject.getProject().getName());
			Properties solutionSPMNotificationsVersions = new Properties();
			if (solutionSPMNotifications.exists())
			{
				try (InputStreamReader is = new InputStreamReader(solutionSPMNotifications.toURI().toURL().openStream()))
				{
					solutionSPMNotificationsVersions.load(is);
				}
			}

			StringBuilder mustUpdatePackagesNames = new StringBuilder();
			List<JSONObject> mustUpdatePackages = new ArrayList<JSONObject>();
			StringBuilder updatedPackagesNames = new StringBuilder();
			Set<String> projectPackagesNames = projectPackages.keySet();
			JSONArray remotePackages = getAllInstalledPackages();
			for (Object remotePackageObj : remotePackages)
			{
				if (remotePackageObj instanceof JSONObject)
				{
					JSONObject p = (JSONObject)remotePackageObj;
					String name = p.optString("name");
					if (name != null)
					{
						if (projectPackagesNames.contains(name))
						{
							JSONArray releases = p.optJSONArray("releases");
							if (releases != null && releases.length() > 0)
							{
								String projectVersion = projectPackages.get(name).getRight();

								// check for must update packages
								boolean mustUpdate = false;
								for (int i = releases.length() - 1; i >= 0; i--)
								{
									JSONObject releasePackage = releases.optJSONObject(i);
									if (releasePackage != null)
									{
										String version = releasePackage.optString("version");
										if (version != null)
										{
											// we have at least one version we could update to
											if (!mustUpdate) mustUpdate = true;

											if (SemVerComparator.compare(version, projectVersion) <= 0)
											{
												// project version is the same or better then a compatible one, so update can be skipped
												mustUpdate = false;
												break;
											}
										}
									}
								}
								if (mustUpdate)
								{
									mustUpdatePackagesNames.append(projectPackages.get(name).getLeft()).append(" - ")
										.append(projectVersion).append('\n');
									mustUpdatePackages.add(p);
								}

								// add notification for latest release
								JSONObject latestRelease = releases.optJSONObject(0);
								if (latestRelease != null)
								{
									String version = latestRelease.optString("version");
									if (version != null && SemVerComparator.compare(version, projectVersion) > 0)
									{
										String alreadyNotifiedVersion = solutionSPMNotificationsVersions.getProperty(name);
										if (alreadyNotifiedVersion == null || !alreadyNotifiedVersion.equals(version))
										{
											updatedPackagesNames.append(projectPackages.get(name).getLeft()).append(" - ")
												.append(projectVersion).append(" -> ").append(version).append('\n');
											solutionSPMNotificationsVersions.setProperty(name, version);
										}
									}
								}
							}
						}
					}
				}
			}

			// the following packages needs to be updated
			if (mustUpdatePackages.size() > 0)
			{
				if (askToUpdate(servoyProject, mustUpdatePackagesNames.toString()))
				{
					// do update
					for (JSONObject p : mustUpdatePackages)
					{
						try
						{
							installPackage(p);
						}
						catch (IOException ex)
						{
							ServoyLog.logError(ex);
						}
					}
				}
				return Status.OK_STATUS;
			}

			if (updatedPackagesNames.length() > 0)
			{
				showUpdateNotification(servoyProject, updatedPackagesNames.toString());
			}
			// save shown versions
			try (FileOutputStream fos = new FileOutputStream(solutionSPMNotifications))
			{
				solutionSPMNotificationsVersions.store(fos, "SPM notifications last shown versions");
			}
			// remove saved notifications for already deleted projects
			for (File file : SPMNotifications.listFiles())
			{
				if (file.isFile())
				{
					ServoyProject p = ServoyModelFinder.getServoyModel().getServoyProject(file.getName());
					if (p == null)
					{
						file.delete();
					}
				}
			}
		}
		catch (Exception ex)
		{
			ServoyLog.logError(ex);
		}
		return Status.OK_STATUS;
	}

	/*
	 * The lookups below are the seams of the check: each wraps one call into the running developer (its state directory, the package indexes, a dialog, a
	 * notification popup, the installer) so that a plain unit test can override it. The behaviour is the same as the inline code they replace.
	 */

	protected File getNotificationsDir()
	{
		return new File(Activator.getDefault().getStateLocation().toFile(), "SPMNotifications");
	}

	protected JSONArray getAllInstalledPackages()
	{
		return GetAllInstalledPackages.getAllInstalledPackages(false, true);
	}

	protected void installPackage(JSONObject pck) throws IOException
	{
		InstallWebPackageHandler.importPackage(pck, null);
	}

	/**
	 * Asks, while the project is still the active one, whether the packages that are not compatible with this Servoy version must be updated now.
	 */
	protected boolean askToUpdate(ServoyProject servoyProject, String mustUpdatePackagesNames)
	{
		final boolean doMustUpdate[] = { false };
		PlatformUI.getWorkbench().getDisplay().syncExec(() -> {
			ServoyProject activeProject = ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject();
			if (servoyProject == activeProject)
			{
				Shell activeShell = UIUtils.getActiveShell();
				doMustUpdate[0] = ServoyMessageDialog.openQuestion(activeShell, "SPM",
					"The following packages are not compatible with this Servoy version and must be updated.\n\n" +
						mustUpdatePackagesNames +
						"\nClick Yes to update them now.");
			}
		});
		return doMustUpdate[0];
	}

	/**
	 * Shows, while the project is still the active one, the notification that the given packages have updates.
	 */
	protected void showUpdateNotification(ServoyProject servoyProject, String updatedPackagesNames)
	{
		final ArrayList<INotification> notifications = new ArrayList<INotification>();
		notifications.add(new INotification()
		{
			public String getTitle()
			{
				return "Open SPM";
			}

			public String getDescription()
			{
				return "The following packages have updates.\n\n" + updatedPackagesNames + "\nOpen SPM to update them.";
			}

			public String getLink()
			{
				return "com.servoy.eclipse.designer.wpm.open";
			}

			public Date getDate()
			{
				return null;
			}

			public boolean isCommand()
			{
				return true;
			}
		});

		PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
			ServoyProject activeProject = ServoyModelManager.getServoyModelManager().getServoyModel().getActiveProject();
			if (servoyProject == activeProject)
			{
				NotificationPopUpUI notificationPopUpUI = new NotificationPopUpUI(Display.getCurrent(), notifications, null);
				notificationPopUpUI.setDelayClose(0);
				notificationPopUpUI.open();
			}
		});
	}
}
