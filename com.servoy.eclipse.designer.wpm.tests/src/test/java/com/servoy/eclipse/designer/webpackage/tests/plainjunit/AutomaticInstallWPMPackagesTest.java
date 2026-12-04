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

package com.servoy.eclipse.designer.webpackage.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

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
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.designer.webpackage.AutomaticInstallWPMPackages;
import com.servoy.eclipse.designer.webpackage.endpoint.WpmTestAccess;
import com.servoy.eclipse.designer.webpackage.endpoint.WpmTestAccess.RecordingInstallEnvironment;
import com.servoy.eclipse.designer.webpackage.tests.plainjunit.utils.PackageIndexServer;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyNGPackageProject;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.FlattenedSolution;

/**
 * {@link AutomaticInstallWPMPackages}: the packages a new solution or a wizard asks for are looked up by name in the selected index (served from
 * localhost) and installed with their latest release into the ng packages folder of the active solution; a package given with a version is
 * installed with that version, and a download that fails is logged instead of thrown.
 */
class AutomaticInstallWPMPackagesTest
{
	private PackageIndexServer server;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<WebComponentSpecProvider> componentsStatic;
	private MockedStatic<WebServiceSpecProvider> servicesStatic;
	private RecordingInstallEnvironment environment;
	private final Map<String, byte[]> created = new HashMap<>();

	@BeforeEach
	void setUp() throws Exception
	{
		server = new PackageIndexServer();
		IFolder folder = mock(IFolder.class);
		when(Boolean.valueOf(folder.exists())).thenReturn(Boolean.TRUE);
		when(folder.getFile(anyString())).thenAnswer(invocation -> file(invocation.getArgument(0)));
		IProject project = mock(IProject.class);
		when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(folder);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getNGPackageProjects()).thenReturn(new ServoyNGPackageProject[0]);
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(flattened.getName()).thenReturn("main");
		IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject(anyString())).thenReturn(servoyProject);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		SpecProviderState noSpecs = mock(SpecProviderState.class);
		componentsStatic = Mockito.mockStatic(WebComponentSpecProvider.class, Mockito.CALLS_REAL_METHODS);
		componentsStatic.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(noSpecs);
		servicesStatic = Mockito.mockStatic(WebServiceSpecProvider.class, Mockito.CALLS_REAL_METHODS);
		servicesStatic.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(noSpecs);
		environment = new RecordingInstallEnvironment();
		WpmTestAccess.useInstallEnvironment(environment);
	}

	@AfterEach
	void tearDown()
	{
		WpmTestAccess.resetInstallEnvironment();
		WpmTestAccess.resetSelectedWebPackageIndex();
		servicesStatic.close();
		componentsStatic.close();
		finderStatic.close();
		server.close();
	}

	private IFile file(String name) throws Exception
	{
		IFile file = mock(IFile.class);
		doAnswer(invocation -> {
			try (InputStream in = invocation.getArgument(0))
			{
				created.put(name, in.readAllBytes());
			}
			return null;
		}).when(file).create(any(InputStream.class), anyInt(), any());
		return file;
	}

	private static byte[] zipOf(String name, String version) throws Exception
	{
		return PackageIndexServer.zip("META-INF/MANIFEST.MF", name + " " + version);
	}

	/** a web component package with the given releases, newest first, each zip served from localhost */
	private JSONObject pkg(String name, String... versions) throws Exception
	{
		JSONArray releases = new JSONArray();
		for (String version : versions)
		{
			String path = "/zips/" + name + "-" + version + ".zip";
			server.serve(path, zipOf(name, version));
			releases.put(new JSONObject().put("version", version).put("url", server.url(path)));
		}
		return new JSONObject().put("name", name).put("displayName", name).put("packageType", "Web-Component").put("releases", releases);
	}

	/** selects an index at the given path that lists the given packages */
	private void selectIndex(String path, JSONObject... packages)
	{
		JSONArray entries = new JSONArray();
		for (JSONObject pck : packages)
		{
			String packagePath = path + "/packages/" + pck.getString("name") + ".json";
			server.serve(packagePath, pck.toString());
			entries.put(new JSONObject().put("url", server.url(packagePath)));
		}
		server.serve(path, entries.toString());
		WpmTestAccess.selectWebPackageIndex(server.url(path));
	}

	@Test
	@DisplayName("a package asked for by name is installed with its latest release; the other packages of the index are not")
	void importByName() throws Exception
	{
		selectIndex("/index-name", pkg("grid", "2.0.0", "1.0.0"), pkg("chart", "1.0.0"));

		new AutomaticInstallWPMPackages().importPackage("grid");

		assertAll(() -> assertEquals(Set.of("grid.zip"), created.keySet()), () -> assertArrayEquals(zipOf("grid", "2.0.0"), created.get("grid.zip")));
	}

	@Test
	@DisplayName("the default responsive packages are bootstrapcomponents and 12grid")
	void defaultResponsivePackages() throws Exception
	{
		selectIndex("/index-responsive", pkg("bootstrapcomponents", "1.0.0"), pkg("12grid", "1.0.0"), pkg("grid", "1.0.0"));

		new AutomaticInstallWPMPackages().importDefaultResponsivePackages();

		assertEquals(Set.of("bootstrapcomponents.zip", "12grid.zip"), created.keySet());
	}

	@Test
	@DisplayName("a name the index does not list installs nothing")
	void unknownName() throws Exception
	{
		selectIndex("/index-unknown", pkg("grid", "1.0.0"));

		new AutomaticInstallWPMPackages().importPackage("missing");

		assertTrue(created.isEmpty());
	}

	@Test
	@DisplayName("a package given with a version is installed with that release")
	void importWithVersion() throws Exception
	{
		new AutomaticInstallWPMPackages().importPackage(pkg("grid", "2.0.0", "1.0.0"), "1.0.0");

		assertArrayEquals(zipOf("grid", "1.0.0"), created.get("grid.zip"));
	}

	@Test
	@DisplayName("a release that cannot be downloaded is shown and logged, not thrown")
	void downloadError() throws Exception
	{
		JSONObject broken = new JSONObject().put("name", "grid").put("packageType", "Web-Component").put("releases",
			new JSONArray().put(new JSONObject().put("version", "1.0.0").put("url", server.url("/missing/grid-1.0.0.zip"))));

		new AutomaticInstallWPMPackages().importPackage(broken, "1.0.0");

		assertAll(() -> assertTrue(created.isEmpty()), () -> assertEquals(1, environment.errors.size()));
	}
}
