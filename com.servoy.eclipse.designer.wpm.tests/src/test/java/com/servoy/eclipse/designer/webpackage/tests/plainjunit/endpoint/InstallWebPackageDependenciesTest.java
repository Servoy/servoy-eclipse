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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit.endpoint;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.webpackage.endpoint.InstallWebPackageHandler;
import com.servoy.eclipse.designer.webpackage.endpoint.WpmTestAccess;
import com.servoy.eclipse.designer.webpackage.endpoint.WpmTestAccess.RecordingInstallEnvironment;
import com.servoy.eclipse.designer.webpackage.tests.plainjunit.utils.PackageIndexServer;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyNGPackageProject;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.FlattenedSolution;

/**
 * {@link InstallWebPackageHandler} beyond a single zip: the dependencies a release names are installed too (the latest release when nothing is
 * installed, a matching one when the installed version does not fit, after asking), a solution package is imported as module of the solution it
 * is installed in, a main solution is imported and activated, and a download that fails is shown and answered as an install error. The zips are
 * served from localhost; the workspace folder and the model are mocks; the import wizard and the dialogs are recorded by the test environment.
 */
class InstallWebPackageDependenciesTest
{
	private PackageIndexServer server;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private IServoyModel model;
	private RecordingInstallEnvironment environment;
	private final Map<String, IFile> files = new HashMap<>();
	private final Map<String, byte[]> created = new HashMap<>();

	@BeforeEach
	void setUp() throws Exception
	{
		server = new PackageIndexServer();
		IFolder folder = mock(IFolder.class);
		when(Boolean.valueOf(folder.exists())).thenReturn(Boolean.TRUE);
		when(folder.getFile(org.mockito.ArgumentMatchers.anyString())).thenAnswer(invocation -> files.computeIfAbsent(invocation.getArgument(0), this::file));
		IProject project = mock(IProject.class);
		when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(folder);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getNGPackageProjects()).thenReturn(new ServoyNGPackageProject[0]);
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(flattened.getName()).thenReturn("main");
		model = mock(IServoyModel.class);
		when(model.getServoyProject(org.mockito.ArgumentMatchers.anyString())).thenReturn(servoyProject);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		environment = new RecordingInstallEnvironment();
		WpmTestAccess.useInstallEnvironment(environment);
	}

	@AfterEach
	void tearDown()
	{
		WpmTestAccess.resetInstallEnvironment();
		finderStatic.close();
		server.close();
	}

	private IFile file(String name)
	{
		IFile file = mock(IFile.class);
		try
		{
			doAnswer(invocation -> {
				try (InputStream in = invocation.getArgument(0))
				{
					created.put(name, in.readAllBytes());
				}
				return null;
			}).when(file).create(any(InputStream.class), anyInt(), any());
		}
		catch (Exception e)
		{
			throw new IllegalStateException(e);
		}
		return file;
	}

	private static byte[] zipOf(String name, String version) throws Exception
	{
		return PackageIndexServer.zip("META-INF/MANIFEST.MF", name + " " + version);
	}

	private JSONObject release(String name, String version, String dependency) throws Exception
	{
		String path = "/" + name + "-" + version + ".zip";
		server.serve(path, zipOf(name, version));
		JSONObject release = new JSONObject().put("version", version).put("url", server.url(path));
		if (dependency != null) release.put("dependency", dependency);
		return release;
	}

	/** a package with its releases, newest first */
	private static JSONObject pkg(String name, String type, JSONObject... releases)
	{
		JSONArray all = new JSONArray();
		for (JSONObject release : releases)
		{
			all.put(release);
		}
		return new JSONObject().put("name", name).put("packageType", type).put("releases", all);
	}

	/** the dependency as the package list of all repositories shows it, with what is installed of it */
	private JSONObject available(String installed) throws Exception
	{
		JSONObject dep = pkg("dep", "Web-Component", release("dep", "2.1.0", null), release("dep", "2.0.0", null), release("dep", "1.0.0", null));
		if (installed != null) dep.put("installed", installed);
		environment.allPackages = new JSONArray().put(dep);
		return dep;
	}

	@Test
	@DisplayName("a dependency that is not installed is installed with its latest release, next to the package")
	void installsMissingDependency() throws Exception
	{
		available("");
		JSONObject grid = pkg("grid", "Web-Component", release("grid", "1.0.0", "dep"));

		InstallWebPackageHandler.importPackage(grid, "1.0.0");

		assertAll(() -> assertArrayEquals(zipOf("grid", "1.0.0"), created.get("grid.zip")), () -> assertArrayEquals(zipOf("dep", "2.1.0"), created.get("dep.zip")),
			() -> assertTrue(environment.questions.isEmpty()), () -> assertTrue(environment.imported.isEmpty()));
	}

	@Test
	@DisplayName("an installed dependency that does not fit asks to overwrite it; yes installs the first matching release, no keeps it")
	void overwriteDependency() throws Exception
	{
		available("1.0.0");
		InstallWebPackageHandler.importPackage(pkg("grid", "Web-Component", release("grid", "1.0.0", "dep#>=2.0.0")), "1.0.0");
		boolean keptWhenNo = !created.containsKey("dep.zip");
		String question = environment.questions.get(0);

		environment.overwrite = true;
		created.clear();
		InstallWebPackageHandler.importPackage(pkg("grid", "Web-Component", release("grid", "1.0.0", "dep#>2.0.0")), "1.0.0");

		assertAll(() -> assertTrue(keptWhenNo), () -> assertTrue(question.contains("'grid' requires 'dep' version 2.1.0, but you have version 1.0.0"), question),
			() -> assertArrayEquals(zipOf("dep", "2.1.0"), created.get("dep.zip")), () -> assertEquals(2, environment.questions.size()));
	}

	@Test
	@DisplayName("an installed dependency that fits is not installed again and no question is asked")
	void fittingDependency() throws Exception
	{
		available("2.0.0");

		InstallWebPackageHandler.importPackage(pkg("grid", "Web-Component", release("grid", "1.0.0", "dep#=2.0.0")), "1.0.0");

		assertAll(() -> assertFalse(created.containsKey("dep.zip")), () -> assertTrue(environment.questions.isEmpty()),
			() -> assertTrue(created.containsKey("grid.zip")));
	}

	@Test
	@DisplayName("a solution package is imported as module of the solution it is installed in; it gets no zip in the packages folder")
	void solutionModule() throws Exception
	{
		JSONObject module = pkg("helpers", "Solution", release("helpers", "1.0.0", null)).put("activeSolution", "main");

		InstallWebPackageHandler.importPackage(module, "1.0.0");

		assertAll(() -> assertEquals(List.of("helpers"), environment.imported), () -> assertEquals(List.of("main"), environment.importTargets),
			() -> assertEquals(List.of("helpers"), environment.modules), () -> assertTrue(environment.activated.isEmpty()),
			() -> assertTrue(created.isEmpty()));
	}

	@Test
	@DisplayName("a main solution is imported on its own, closes the resources project of the last one, and is activated")
	void mainSolution() throws Exception
	{
		JSONObject main = pkg("shop", "Solution-Main", release("shop", "3.0.0", null));

		InstallWebPackageHandler.importPackage(main, null);

		assertAll(() -> assertEquals(List.of("shop"), environment.imported), () -> assertEquals(List.of("null"), environment.importTargets),
			() -> assertEquals(List.of("null"), environment.modules), () -> assertEquals(Boolean.FALSE, environment.keepResourcesProjectOpen.get("shop")),
			() -> assertEquals(List.of("shop"), environment.activated));
	}

	@Test
	@DisplayName("a release that cannot be downloaded is shown as an error and the install answers with it")
	void downloadError() throws Exception
	{
		JSONObject broken = new JSONObject().put("name", "grid").put("packageType", "Web-Component").put("selected", "1.0.0").put("releases",
			new JSONArray().put(new JSONObject().put("version", "1.0.0").put("url", server.url("/missing/grid-1.0.0.zip"))));

		JSONObject answer = new InstallWebPackageHandler().executeMethod(new JSONObject().put("method", "install").put("package", broken));

		assertAll(() -> assertTrue(answer.getString("err").contains("IOException"), answer.toString()), () -> assertEquals(1, environment.errors.size()),
			() -> assertTrue(created.isEmpty()));
	}
}
