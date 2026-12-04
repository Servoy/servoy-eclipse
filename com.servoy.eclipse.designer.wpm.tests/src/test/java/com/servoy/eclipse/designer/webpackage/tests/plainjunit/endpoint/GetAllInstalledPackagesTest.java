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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.jobs.Job;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.Package.IPackageReader;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.designer.webpackage.endpoint.GetAllInstalledPackages;
import com.servoy.eclipse.designer.webpackage.endpoint.WebPackageManagerEndpoint;
import com.servoy.eclipse.designer.webpackage.endpoint.WpmTestAccess;
import com.servoy.eclipse.designer.webpackage.tests.plainjunit.utils.PackageIndexServer;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link GetAllInstalledPackages}: the package list of the web package manager. The packages of the selected index (here served from localhost)
 * are filtered to the releases that fit this Servoy version, sorted with the top packages first, and each is marked with what is installed in
 * the active solution: the version and zip of an installed web package, the wpm.properties or solution version of an installed solution.
 */
class GetAllInstalledPackagesTest
{
	@TempDir
	File directory;

	private PackageIndexServer server;
	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<WebComponentSpecProvider> componentsStatic;
	private MockedStatic<WebServiceSpecProvider> servicesStatic;
	private MockedStatic<ResourcesPlugin> workspaceStatic;
	private IDeveloperServoyModel model;
	private FlattenedSolution flattened;
	private Solution main;
	private SpecProviderState components;
	private IWorkspaceRoot root;
	private final List<GetAllInstalledPackages> services = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		server = new PackageIndexServer();
		main = mock(Solution.class);
		when(main.getName()).thenReturn("main");
		flattened = mock(FlattenedSolution.class);
		when(flattened.getName()).thenReturn("main");
		when(flattened.getSolution()).thenReturn(main);
		model = mock(IDeveloperServoyModel.class);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		components = mock(SpecProviderState.class);
		SpecProviderState noServices = mock(SpecProviderState.class);
		componentsStatic = Mockito.mockStatic(WebComponentSpecProvider.class, Mockito.CALLS_REAL_METHODS);
		componentsStatic.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(components);
		servicesStatic = Mockito.mockStatic(WebServiceSpecProvider.class, Mockito.CALLS_REAL_METHODS);
		servicesStatic.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(noServices);
		root = mock(IWorkspaceRoot.class);
		when(root.findFilesForLocationURI(any())).thenReturn(new IFile[0]);
		IWorkspace workspace = mock(IWorkspace.class);
		when(workspace.getRoot()).thenReturn(root);
		workspaceStatic = Mockito.mockStatic(ResourcesPlugin.class);
		workspaceStatic.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
	}

	@AfterEach
	void tearDown() throws Exception
	{
		for (GetAllInstalledPackages service : services)
		{
			service.dispose();
		}
		Job.getJobManager().join(null, null);
		WpmTestAccess.resetSelectedWebPackageIndex();
		workspaceStatic.close();
		servicesStatic.close();
		componentsStatic.close();
		finderStatic.close();
		server.close();
	}

	private GetAllInstalledPackages service()
	{
		GetAllInstalledPackages service = new GetAllInstalledPackages(null)
		{
			@Override
			protected IDeveloperServoyModel getDeveloperServoyModel()
			{
				return model;
			}
		};
		services.add(service);
		return service;
	}

	private static JSONObject release(String version, String servoyVersion)
	{
		JSONObject release = new JSONObject().put("version", version).put("url", "https://example.com/" + version + ".zip");
		if (servoyVersion != null) release.put("servoy-version", servoyVersion);
		return release;
	}

	private static JSONObject pkg(String name, String displayName, String type, JSONObject... releases)
	{
		JSONArray all = new JSONArray();
		for (JSONObject release : releases)
		{
			all.put(release);
		}
		return new JSONObject().put("name", name).put("displayName", displayName).put("packageType", type).put("releases", all);
	}

	/** an index at the given path listing the given packages, each served under /packages/<name>.json */
	private String index(String path, JSONObject... packages)
	{
		JSONArray entries = new JSONArray();
		for (JSONObject pck : packages)
		{
			String packagePath = path + "/packages/" + pck.getString("name") + ".json";
			server.serve(packagePath, pck.toString());
			JSONObject entry = new JSONObject().put("url", server.url(packagePath));
			if (pck.optBoolean("top")) entry.put("top", true);
			pck.remove("top");
			entries.put(entry);
		}
		server.serve(path, entries.toString());
		return server.url(path);
	}

	private static List<String> names(JSONArray packages)
	{
		List<String> names = new ArrayList<>();
		for (int i = 0; i < packages.length(); i++)
		{
			names.add(packages.getJSONObject(i).getString("name"));
		}
		return names;
	}

	private static JSONObject named(JSONArray packages, String name)
	{
		for (int i = 0; i < packages.length(); i++)
		{
			if (name.equals(packages.getJSONObject(i).getString("name"))) return packages.getJSONObject(i);
		}
		return null;
	}

	private static List<String> versions(JSONObject pck)
	{
		List<String> versions = new ArrayList<>();
		JSONArray releases = pck.getJSONArray("releases");
		for (int i = 0; i < releases.length(); i++)
		{
			versions.add(releases.getJSONObject(i).getString("version"));
		}
		return versions;
	}

	@Test
	@DisplayName("only releases for this Servoy version are kept, newest first; packages without one are left out, top packages come first")
	void releasesAndOrder()
	{
		JSONObject grid = pkg("grid", "Grid", "Web-Component", release("0.9.0", "2020.1.0 - 2021.1.0"), release("1.0.0", "2025.1.0"),
			release("1.5.0", null), release("9.0.0", "2099.1.0"));
		JSONObject future = pkg("future", "Future", "Web-Component", release("1.0.0", "2099.1.0"));
		JSONObject alpha = pkg("alpha", "Alpha", "Web-Service", release("1.0.0", null));
		JSONObject zeta = pkg("zeta", "Zeta", "Web-Component", release("1.0.0", null)).put("top", true);
		String url = index("/index-order", grid, future, alpha, zeta);

		JSONArray packages = service().setSelectedWebPackageIndex(url);

		assertAll(() -> assertEquals(List.of("zeta", "alpha", "grid"), names(packages)),
			() -> assertEquals(List.of("1.5.0", "1.0.0"), versions(named(packages, "grid"))),
			() -> assertEquals("main", named(packages, "alpha").getString("activeSolution")),
			() -> assertFalse(named(packages, "alpha").has("installed")),
			() -> assertEquals(url, GetAllInstalledPackages.getSelectedWebPackageIndex()));
	}

	@Test
	@DisplayName("an installed web package shows its version, its zip and its project; a zip in the ng packages folder of a module is a wpa")
	void installedWebPackage() throws Exception
	{
		File projectDir = new File(directory, "main");
		File packagesDir = new File(projectDir, SolutionSerializer.NG_PACKAGES_DIR_NAME);
		packagesDir.mkdirs();
		File zip = new File(packagesDir, "grid-1.0.0.zip");
		Files.writeString(zip.toPath(), "zip");
		IProject project = mock(IProject.class);
		when(project.getLocation()).thenReturn(new Path(projectDir.getAbsolutePath()));
		when(project.getName()).thenReturn("main");
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { servoyProject });
		IPackageReader reader = mock(IPackageReader.class);
		when(reader.getVersion()).thenReturn("1.0.0");
		when(reader.getResource()).thenReturn(zip);
		when(components.getPackageReaderForWpm("grid")).thenReturn(reader);
		IFile workspaceFile = mock(IFile.class);
		when(Boolean.valueOf(workspaceFile.exists())).thenReturn(Boolean.TRUE);
		when(workspaceFile.getProject()).thenReturn(project);
		IPath longPath = new Path("/main/" + SolutionSerializer.NG_PACKAGES_DIR_NAME + "/grid-1.0.0.zip");
		when(workspaceFile.getFullPath()).thenReturn(longPath);
		when(root.findFilesForLocationURI(zip.toURI())).thenReturn(new IFile[] { workspaceFile });
		String url = index("/index-installed", pkg("grid", "Grid", "Web-Component", release("1.0.0", null)));

		JSONObject grid = service().setSelectedWebPackageIndex(url).getJSONObject(0);

		assertAll(() -> assertEquals("1.0.0", grid.getString("installed")), () -> assertTrue(grid.getBoolean("installedIsWPA")),
			() -> assertEquals("grid-1.0.0.zip", grid.getString("installedResource")), () -> assertEquals("main", grid.getString("activeSolution")));
	}

	private ServoyProject solutionProject(String name, String version, String wpmVersion) throws Exception
	{
		File projectDir = new File(directory, name);
		projectDir.mkdirs();
		if (wpmVersion != null) Files.writeString(new File(projectDir, "wpm.properties").toPath(), "version=" + wpmVersion + "\n");
		IProject project = mock(IProject.class);
		when(project.getLocation()).thenReturn(new Path(projectDir.getAbsolutePath()));
		Solution solution = mock(Solution.class);
		when(solution.getName()).thenReturn(name);
		when(solution.getVersion()).thenReturn(version);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getServoyProject(name)).thenReturn(servoyProject);
		return servoyProject;
	}

	@Test
	@DisplayName("an installed solution module shows the wpm.properties version, else the solution version, else unknown; a main solution its own")
	void installedSolutions() throws Exception
	{
		when(main.getModulesNames()).thenReturn("withWpm,mid");
		solutionProject("withWpm", "", "3.1.0");
		ServoyProject mid = solutionProject("mid", "", null);
		when(mid.getSolution().getModulesNames()).thenReturn("versioned,unversioned");
		solutionProject("versioned", "2.0.0", null);
		solutionProject("unversioned", "", null);
		solutionProject("mainSol", "", null);
		String url = index("/index-solutions", pkg("withWpm", "A", "Solution", release("1.0.0", null)),
			pkg("versioned", "B", "Solution", release("1.0.0", null)), pkg("unversioned", "C", "Solution", release("1.0.0", null)),
			pkg("notModule", "D", "Solution", release("1.0.0", null)), pkg("mainSol", "E", "Solution-Main", release("1.0.0", null)));

		JSONArray packages = service().setSelectedWebPackageIndex(url);

		assertAll(() -> assertEquals("3.1.0", named(packages, "withWpm").getString("installed")),
			() -> assertEquals("main", named(packages, "withWpm").getString("activeSolution")),
			() -> assertEquals("2.0.0", named(packages, "versioned").getString("installed")),
			() -> assertEquals("mid", named(packages, "versioned").getString("activeSolution")),
			() -> assertEquals(GetAllInstalledPackages.UNKNOWN_VERSION, named(packages, "unversioned").getString("installed")),
			() -> assertFalse(named(packages, "notModule").has("installed")),
			() -> assertEquals(GetAllInstalledPackages.UNKNOWN_VERSION, named(packages, "mainSol").getString("installed")));
	}

	@Test
	@DisplayName("without an active solution only main solutions are listed; ignoring the active solution lists everything unmarked")
	void noActiveSolution()
	{
		String url = index("/index-none", pkg("grid", "Grid", "Web-Component", release("1.0.0", null)),
			pkg("mainSol", "Main", "Solution-Main", release("1.0.0", null)));
		GetAllInstalledPackages service = service();
		service.setSelectedWebPackageIndex(url);
		when(flattened.getName()).thenReturn(null);

		JSONArray withoutActive = service.setSelectedWebPackageIndex(url);
		JSONArray ignoring = GetAllInstalledPackages.getAllInstalledPackages(true, false);

		assertAll(() -> assertEquals(List.of("mainSol"), names(withoutActive)), () -> assertEquals(List.of("grid", "mainSol"), names(ignoring)),
			() -> assertFalse(named(ignoring, "grid").has("activeSolution")));
	}

	@Test
	@DisplayName("an index that cannot be read gives an empty list, a package whose json cannot be read is skipped")
	void unreachable()
	{
		JSONArray entries = new JSONArray().put(new JSONObject().put("url", server.url("/missing.json")));
		server.serve("/index-broken", entries.toString());

		JSONArray none = service().setSelectedWebPackageIndex(server.url("/no-index"));
		JSONArray skipped = service().setSelectedWebPackageIndex(server.url("/index-broken"));

		assertAll(() -> assertEquals(0, none.length()), () -> assertEquals(0, skipped.length()),
			() -> assertTrue(server.requested().contains("/missing.json"), server.requested().toString()));
	}

	@Test
	@DisplayName("the list of an index is cached: asking for it again does not read the index again; the service listens to the active project")
	void cache() throws Exception
	{
		String url = index("/index-cache", pkg("grid", "Grid", "Web-Component", release("1.0.0", null)));
		GetAllInstalledPackages service = service();

		JSONArray first = service.setSelectedWebPackageIndex(url);
		JSONArray second = service.setSelectedWebPackageIndex(url);

		long reads = server.requested().stream().filter("/index-cache"::equals).count();
		assertAll(() -> assertEquals(1, reads), () -> assertEquals(List.of("grid"), names(first)), () -> assertEquals(List.of("grid"), names(second)),
			() -> verify(model).addActiveProjectListener(service));
	}

	private GetAllInstalledPackages serviceFor(WebPackageManagerEndpoint endpoint)
	{
		GetAllInstalledPackages service = new GetAllInstalledPackages(endpoint)
		{
			@Override
			protected IDeveloperServoyModel getDeveloperServoyModel()
			{
				return model;
			}
		};
		services.add(service);
		return service;
	}

	private static List<String> sentMethods(WebPackageManagerEndpoint endpoint)
	{
		ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
		verify(endpoint, Mockito.atLeast(0)).send(sent.capture());
		return sent.getAllValues().stream().map(m -> new JSONObject(m).getString("method")).toList();
	}

	@Test
	@DisplayName("with the page open the index is read again in the background; a changed index asks the page to refresh, an unchanged one does not")
	void refreshWhenIndexChanges() throws Exception
	{
		String url = index("/index-refresh", pkg("grid", "Grid", "Web-Component", release("1.0.0", null)));
		WebPackageManagerEndpoint endpoint = mock(WebPackageManagerEndpoint.class);
		GetAllInstalledPackages service = serviceFor(endpoint);

		service.setSelectedWebPackageIndex(url);
		Job.getJobManager().join(null, null);
		List<String> unchanged = sentMethods(endpoint);
		index("/index-refresh", pkg("grid", "Grid", "Web-Component", release("1.0.0", null)), pkg("chart", "Chart", "Web-Component", release("1.0.0", null)));
		JSONArray stillCached = service.setSelectedWebPackageIndex(url);
		Job.getJobManager().join(null, null);
		JSONArray reread = service.setSelectedWebPackageIndex(url);

		assertAll(() -> assertEquals(List.of(), unchanged), () -> assertEquals(List.of("grid"), names(stillCached)),
			() -> assertEquals(List.of(GetAllInstalledPackages.REFRESH_REMOTE_PACKAGES_METHOD), sentMethods(endpoint)),
			() -> assertEquals(List.of("chart", "grid"), names(reread)));
	}

	@Test
	@DisplayName("an index that is empty when it is read again in the background tells the page that there is no content")
	void contentNotAvailable() throws Exception
	{
		String url = index("/index-emptied", pkg("grid", "Grid", "Web-Component", release("1.0.0", null)));
		WebPackageManagerEndpoint endpoint = mock(WebPackageManagerEndpoint.class);
		GetAllInstalledPackages service = serviceFor(endpoint);
		service.setSelectedWebPackageIndex(url);
		Job.getJobManager().join(null, null);
		server.serve("/index-emptied", "[]");

		service.setSelectedWebPackageIndex(url);
		Job.getJobManager().join(null, null);

		assertEquals(List.of(GetAllInstalledPackages.CONTENT_NOT_AVAILABLE_METHOD), sentMethods(endpoint));
	}

	@Test
	@DisplayName("the package list of the selected index is also what the page gets when it asks for the installed packages")
	void executeMethod() throws Exception
	{
		String url = index("/index-execute", pkg("grid", "Grid", "Web-Component", release("1.0.0", null)));
		GetAllInstalledPackages service = service();
		service.setSelectedWebPackageIndex(url);

		assertAll(() -> assertEquals(List.of("grid"), names(service.executeMethod(new JSONObject()))),
			() -> assertEquals(List.of("grid"), GetAllInstalledPackages.getRemotePackages().stream().map(p -> p.getString("name")).toList()));
	}

	@Test
	@DisplayName("activating the import placeholder solution does not reload the package list")
	void importPlaceholder() throws Exception
	{
		ServoyProject placeholder = solutionProject("import_placeholder", "", null);
		WebPackageManagerEndpoint endpoint = mock(WebPackageManagerEndpoint.class);

		serviceFor(endpoint).activeProjectChanged(placeholder);
		Job.getJobManager().join(null, null);

		verify(endpoint, never()).send(anyString());
	}

	@Test
	@DisplayName("a package file of the index that is not a package (no releases) is left out; the other packages are still listed")
	void brokenPackageFile() throws Exception
	{
		String url = index("/index-broken", pkg("grid", "Grid", "Web-Component", release("1.0.0", null)), pkg("broken", "Broken", "Web-Component"));
		server.serve("/index-broken/packages/broken.json", "{\"name\":\"broken\"}");

		assertEquals(List.of("grid"), names(service().setSelectedWebPackageIndex(url)));
	}
}
