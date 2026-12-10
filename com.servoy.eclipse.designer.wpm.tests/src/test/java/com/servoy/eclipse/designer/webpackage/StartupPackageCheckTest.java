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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IStatus;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.Package.IPackageReader;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;

/**
 * The package check of {@link Startup} when a solution is activated: a package of the solution that has no release for this Servoy version any
 * more must be updated (the user is asked, and on yes it is installed), and a package with a newer release gets a notification once per
 * version, remembered per solution in the notifications directory, which also forgets solutions that are gone. The package list of the indexes,
 * the installed packages and the solution project are mocks; the notifications directory is a temporary one.
 */
class StartupPackageCheckTest
{
	@TempDir
	File notifications;

	private MockedStatic<ServoyModelFinder> finderStatic;
	private IServoyModel model;
	private ServoyProject project;
	private final List<IPackageReader> readers = new ArrayList<>();

	@BeforeEach
	void setUp()
	{
		BaseNGPackageManager packageManager = mock(BaseNGPackageManager.class);
		when(packageManager.getAllPackageReaders()).thenReturn(readers);
		model = mock(IServoyModel.class);
		when(model.getNGPackageManager()).thenReturn(packageManager);
		IProject eclipseProject = mock(IProject.class);
		when(eclipseProject.getName()).thenReturn("sol");
		project = mock(ServoyProject.class);
		when(project.getProject()).thenReturn(eclipseProject);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private void installed(String name, String displayName, String version)
	{
		IPackageReader reader = mock(IPackageReader.class);
		when(reader.getPackageName()).thenReturn(name);
		when(reader.getPackageDisplayname()).thenReturn(displayName);
		when(reader.getVersion()).thenReturn(version);
		readers.add(reader);
	}

	/** a package of the index with its releases for this Servoy version, newest first */
	private static JSONObject index(String name, String... versions)
	{
		JSONArray releases = new JSONArray();
		for (String version : versions)
		{
			releases.put(new JSONObject().put("version", version));
		}
		return new JSONObject().put("name", name).put("releases", releases);
	}

	private Properties remembered() throws Exception
	{
		Properties properties = new Properties();
		try (var in = Files.newInputStream(new File(notifications, "sol").toPath()))
		{
			properties.load(in);
		}
		return properties;
	}

	@Test
	@DisplayName("a newer release is notified once per version and remembered for the solution; the newest installed version is the one compared")
	void notifiesNewerRelease() throws Exception
	{
		installed("grid", "Grid", "1.0.0");
		installed("grid", "Grid", "1.2.0");
		installed("button", "Buttons", "2.0.0");
		JSONArray packages = new JSONArray().put(index("grid", "1.5.0", "1.2.0")).put(index("button", "2.0.0")).put(index("notused", "9.0.0"));

		RecordingStartup first = new RecordingStartup(notifications, packages, false);
		first.check(project);
		RecordingStartup second = new RecordingStartup(notifications, packages, false);
		second.check(project);

		assertAll(() -> assertEquals(List.of("Grid - 1.2.0 -> 1.5.0\n"), first.notified), () -> assertEquals(List.of(), second.notified),
			() -> assertEquals("1.5.0", remembered().getProperty("grid")), () -> assertTrue(first.asked.isEmpty()), () -> assertTrue(first.installed.isEmpty()));
	}

	@Test
	@DisplayName("a package whose installed version is older than every release for this Servoy version must be updated; yes installs it")
	void mustUpdate() throws Exception
	{
		installed("grid", "Grid", "0.9.0");
		installed("button", "Buttons", "2.0.0");
		JSONArray packages = new JSONArray().put(index("grid", "1.5.0", "1.2.0")).put(index("button", "2.1.0", "2.0.0"));

		RecordingStartup yes = new RecordingStartup(notifications, packages, true);
		yes.check(project);
		RecordingStartup no = new RecordingStartup(notifications, packages, false);
		no.check(project);

		assertAll(() -> assertEquals(List.of("Grid - 0.9.0\n"), yes.asked), () -> assertEquals(List.of("grid"), yes.installed),
			() -> assertTrue(yes.notified.isEmpty()), () -> assertEquals(List.of("Grid - 0.9.0\n"), no.asked), () -> assertTrue(no.installed.isEmpty()),
			() -> assertFalse(new File(notifications, "sol").exists()));
	}

	@Test
	@DisplayName("package projects are not checked, and the remembered versions of solutions that are gone are removed")
	void packageProjectsAndGoneSolutions() throws Exception
	{
		BaseNGPackageManager.ContainerPackageReader packageProject = mock(BaseNGPackageManager.ContainerPackageReader.class);
		when(packageProject.getPackageName()).thenReturn("grid");
		when(packageProject.getVersion()).thenReturn("0.1.0");
		readers.add(packageProject);
		File gone = new File(notifications, "deletedSolution");
		Files.writeString(gone.toPath(), "grid=1.0.0");

		RecordingStartup check = new RecordingStartup(notifications, new JSONArray().put(index("grid", "1.5.0")), true);
		check.check(project);

		assertAll(() -> assertTrue(check.asked.isEmpty()), () -> assertTrue(check.notified.isEmpty()), () -> assertFalse(gone.exists()),
			() -> assertTrue(new File(notifications, "sol").exists()));
	}

	/**
	 * A startup whose notifications directory, package list, update question and installer are given by the test, and which records what it
	 * asked, installed and notified.
	 */
	private static final class RecordingStartup
	{
		private final File notificationsDir;
		private final JSONArray packages;
		private final boolean answerYes;

		final List<String> asked = new ArrayList<>();
		final List<String> installed = new ArrayList<>();
		final List<String> notified = new ArrayList<>();

		RecordingStartup(File notificationsDir, JSONArray packages, boolean answerYes)
		{
			this.notificationsDir = notificationsDir;
			this.packages = packages;
			this.answerYes = answerYes;
		}

		IStatus check(ServoyProject project)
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
}
