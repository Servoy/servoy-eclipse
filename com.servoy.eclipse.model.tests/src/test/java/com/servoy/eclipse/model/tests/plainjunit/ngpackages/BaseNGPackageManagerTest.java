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

package com.servoy.eclipse.model.tests.plainjunit.ngpackages;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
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

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyNGPackageProject;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager.ContainerPackageReader;
import com.servoy.eclipse.model.ngpackages.IAvailableNGPackageProjectsListener;
import com.servoy.eclipse.model.ngpackages.ILoadedNGPackagesListener;
import com.servoy.eclipse.model.ngpackages.ILoadedNGPackagesListener.CHANGE_REASON;
import com.servoy.eclipse.model.ngpackages.TestNGPackageManager;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.j2db.util.Pair;

/**
 * {@link BaseNGPackageManager}: it keeps the web packages of the active solution, its modules and the resources project, tells the listeners when
 * they changed, and hands them to the {@link ResourceProvider}. The packages are real zip files and directories in a temp directory, the
 * workspace resources that point to them and the model are mocks, and the resource provider (a static singleton) is mocked.
 */
class BaseNGPackageManagerTest
{
	@TempDir
	Path temp;

	private IServoyModel model;
	private MockedStatic<ResourceProvider> provider;
	private MockedStatic<ResourcesPlugin> resources;
	private TestNGPackageManager manager;

	@BeforeEach
	void setUp()
	{
		model = ModelTestAccess.installMockServoyModel();
		// the resource change listener of the manager reads the projects of the workspace when it is created
		IWorkspace workspace = mock(IWorkspace.class);
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		when(root.getProjects()).thenReturn(new IProject[0]);
		when(workspace.getRoot()).thenReturn(root);
		resources = Mockito.mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		provider = Mockito.mockStatic(ResourceProvider.class);
		provider.when(ResourceProvider::getDefaultPackageNames).thenReturn(Set.of("enabled", "disabled"));
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);
		manager = new TestNGPackageManager(model);
	}

	/** the manager runs jobs with the resource (or its parent) as scheduling rule, so a mocked resource must contain and conflict with itself */
	private static <R extends IResource> R asRule(R resource)
	{
		when(resource.contains(resource)).thenReturn(Boolean.TRUE);
		when(resource.isConflicting(resource)).thenReturn(Boolean.TRUE);
		IWorkspace workspace = mock(IWorkspace.class);
		when(workspace.getRoot()).thenReturn(mock(IWorkspaceRoot.class));
		when(resource.getWorkspace()).thenReturn(workspace);
		IFolder parent = mock(IFolder.class);
		when(parent.contains(parent)).thenReturn(Boolean.TRUE);
		when(parent.isConflicting(parent)).thenReturn(Boolean.TRUE);
		when(resource.getParent()).thenReturn(parent);
		return resource;
	}

	@AfterEach
	void tearDown()
	{
		TestNGPackageManager.disabledDefaultPackages.clear();
		provider.close();
		resources.close();
		ModelTestAccess.reset();
	}

	private static IPackageReader reader(String type, String name, File resource)
	{
		IPackageReader reader = mock(IPackageReader.class);
		when(reader.getPackageType()).thenReturn(type);
		when(reader.getPackageName()).thenReturn(name);
		when(reader.getResource()).thenReturn(resource);
		return reader;
	}

	private Pair<Set<IPackageReader>, Set<IPackageReader>> changes(Set<IPackageReader> unload, Set<IPackageReader> load)
	{
		return new Pair<>(unload, load);
	}

	@Test
	@DisplayName("the manager listens to resource changes of the model and gives the disabled default packages to the resource provider")
	void constructor()
	{
		verify(model).addResourceChangeListener(any(),
			eq(IResourceChangeEvent.POST_CHANGE | IResourceChangeEvent.PRE_CLOSE | IResourceChangeEvent.PRE_DELETE));
		provider.verify(() -> ResourceProvider.setRemovedPackages(List.of()));

		TestNGPackageManager.disabledDefaultPackages.add("disabled");
		manager.reloadAllNGPackages(CHANGE_REASON.RELOAD, mock(IProgressMonitor.class));

		provider.verify(() -> ResourceProvider.setRemovedPackages(List.of("disabled")));
	}

	@Test
	@DisplayName("disposing stops listening and unloads all packages")
	void dispose()
	{
		manager.dispose();

		verify(model).removeResourceChangeListener(any());
		provider.verify(() -> ResourceProvider.setPackages(argThat((Collection<List<IPackageReader>> packages) -> packages.isEmpty())));
	}

	@Test
	@DisplayName("loaded package listeners are told about changes until they are removed")
	void loadedListeners()
	{
		ILoadedNGPackagesListener listener = mock(ILoadedNGPackagesListener.class);
		manager.addLoadedNGPackagesListener(listener);

		manager.ngPackagesChanged(CHANGE_REASON.MODULES_UPDATED, true);
		manager.removeLoadedNGPackagesListener(listener);
		manager.ngPackagesChanged(CHANGE_REASON.RELOAD, false);

		verify(listener).ngPackagesChanged(CHANGE_REASON.MODULES_UPDATED, true);
		verify(listener, never()).ngPackagesChanged(CHANGE_REASON.RELOAD, false);
	}

	@Test
	@DisplayName("available package project listeners are told about changes until they are removed")
	void availableListeners()
	{
		IAvailableNGPackageProjectsListener listener = mock(IAvailableNGPackageProjectsListener.class);
		manager.addAvailableNGPackageProjectsListener(listener);

		manager.ngPackageProjectListChanged(true);
		manager.removeAvailableNGPackageProjectsListener(listener);
		manager.ngPackageProjectListChanged(false);

		verify(listener).ngPackageProjectListChanged(true);
		verify(listener, never()).ngPackageProjectListChanged(false);
	}

	@Test
	@DisplayName("the referenced package projects are those of the active solution and its modules, each once, and cached until cleared")
	void referencedPackageProjects()
	{
		ServoyNGPackageProject shared = mock(ServoyNGPackageProject.class);
		ServoyNGPackageProject onlyActive = mock(ServoyNGPackageProject.class);
		ServoyNGPackageProject onlyModule = mock(ServoyNGPackageProject.class);
		ServoyProject active = mock(ServoyProject.class);
		when(active.getNGPackageProjects()).thenReturn(new ServoyNGPackageProject[] { shared, onlyActive });
		ServoyProject module = mock(ServoyProject.class);
		when(module.getNGPackageProjects()).thenReturn(new ServoyNGPackageProject[] { shared, onlyModule });
		when(model.getActiveProject()).thenReturn(active);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { module });

		assertEquals(Set.of(shared, onlyActive, onlyModule), Set.of(manager.getReferencedNGPackageProjects()));
		assertEquals(3, manager.getReferencedNGPackageProjects().length);

		when(model.getActiveProject()).thenReturn(null);
		assertEquals(3, manager.getReferencedNGPackageProjects().length); // cached
		assertEquals(3, manager.referencedProjectsCount());

		manager.clearReferencedNGPackageProjectsCache();
		assertEquals(0, manager.getReferencedNGPackageProjects().length);
	}

	@Test
	@DisplayName("without a loaded cache the internal list of referenced projects is empty")
	void referencedProjectsInternalEmpty()
	{
		assertEquals(0, manager.referencedProjectsCount());
	}

	@Test
	@DisplayName("a package that is available both as a source container and as a zip is listed once, as the source")
	void allPackageReadersDropsDuplicates() throws Exception
	{
		File dir = temp.resolve("dup").toFile();
		writePackageManifest(dir, "Web-Component");
		IFolder container = mock(IFolder.class);
		ContainerPackageReader source = new ContainerPackageReader(dir, container);
		String name = source.getPackageName();
		IPackageReader zip = reader(IPackageReader.WEB_COMPONENT, name, new File("dup.zip"));
		IPackageReader other = reader(IPackageReader.WEB_SERVICE, "other", new File("other.zip"));
		SpecProviderState components = mock(SpecProviderState.class);
		when(components.getAllPackageReaders()).thenReturn(new IPackageReader[] { zip, source });
		SpecProviderState services = mock(SpecProviderState.class);
		when(services.getAllPackageReaders()).thenReturn(new IPackageReader[] { other });

		try (MockedStatic<WebComponentSpecProvider> componentProvider = Mockito.mockStatic(WebComponentSpecProvider.class);
			MockedStatic<WebServiceSpecProvider> serviceProvider = Mockito.mockStatic(WebServiceSpecProvider.class))
		{
			componentProvider.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(components);
			serviceProvider.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(services);

			List<IPackageReader> all = manager.getAllPackageReaders();

			assertEquals(List.of(source, other), all);
		}
	}

	@Test
	@DisplayName("without source packages all readers of components and services are listed")
	void allPackageReadersWithoutSources()
	{
		IPackageReader zip = reader(IPackageReader.WEB_COMPONENT, "a", new File("a.zip"));
		IPackageReader service = reader(IPackageReader.WEB_SERVICE, "b", new File("b.zip"));
		SpecProviderState components = mock(SpecProviderState.class);
		when(components.getAllPackageReaders()).thenReturn(new IPackageReader[] { zip });
		SpecProviderState services = mock(SpecProviderState.class);
		when(services.getAllPackageReaders()).thenReturn(new IPackageReader[] { service });

		try (MockedStatic<WebComponentSpecProvider> componentProvider = Mockito.mockStatic(WebComponentSpecProvider.class);
			MockedStatic<WebServiceSpecProvider> serviceProvider = Mockito.mockStatic(WebServiceSpecProvider.class))
		{
			componentProvider.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(components);
			serviceProvider.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(services);

			assertEquals(List.of(zip, service), manager.getAllPackageReaders());
		}
	}

	private static void writePackageManifest(File dir, String packageType) throws IOException
	{
		File manifest = new File(dir, "META-INF/MANIFEST.MF");
		manifest.getParentFile().mkdirs();
		Files.writeString(manifest.toPath(), "Manifest-Version: 1.0\nPackage-Type: " + packageType + "\n", StandardCharsets.UTF_8);
	}

	private static File writeZipPackage(File file, String packageType) throws IOException
	{
		file.getParentFile().mkdirs();
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		manifest.getMainAttributes().putValue("Package-Type", packageType);
		try (JarOutputStream out = new JarOutputStream(new FileOutputStream(file), manifest))
		{
			// the manifest is all that is needed
		}
		return file;
	}

	/** a workspace file that points to the given file on disk */
	private IFile workspaceFile(File file, IProject project)
	{
		IFile resource = mock(IFile.class);
		when(resource.getName()).thenReturn(file.getName());
		when(resource.getType()).thenReturn(Integer.valueOf(IResource.FILE));
		when(resource.getLocationURI()).thenReturn(file.toURI());
		when(resource.getProject()).thenReturn(project);
		return asRule(resource);
	}

	private IProject solutionProject(String name, IResource... ngPackages) throws Exception
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn(name);
		IFolder folder = mock(IFolder.class);
		when(folder.exists()).thenReturn(Boolean.TRUE);
		when(folder.members()).thenReturn(ngPackages);
		when(project.getFolder(SolutionSerializer.NG_PACKAGES_DIR_NAME)).thenReturn(folder);
		return project;
	}

	@Test
	@DisplayName("a resource that is a zip with a package type is read as a package, a zip without package type and a plain file are not")
	void readPackageResource() throws Exception
	{
		IProject project = mock(IProject.class);
		IFile good = workspaceFile(writeZipPackage(temp.resolve("good.zip").toFile(), "Web-Component"), project);
		IFile noType = workspaceFile(writeZipPackage(temp.resolve("notype.zip").toFile(), "Something-Else"), project);
		IFile text = workspaceFile(temp.resolve("readme.txt").toFile(), project);

		IPackageReader reader = manager.read(good);

		assertNotNull(reader);
		assertEquals("good", reader.getPackageName());
		assertEquals(IPackageReader.WEB_COMPONENT, reader.getPackageType());
		assertNull(manager.read(noType));
		assertNull(manager.read(text));
	}

	@Test
	@DisplayName("a folder with a manifest is read as a source package, a folder without one is not")
	void readPackageContainer() throws Exception
	{
		File dir = temp.resolve("srcpkg").toFile();
		writePackageManifest(dir, "Web-Service");
		IFolder withManifest = asRule(mock(IFolder.class));
		IFile manifestFile = asRule(mock(IFile.class));
		when(manifestFile.exists()).thenReturn(Boolean.TRUE);
		when(withManifest.getFile(any(org.eclipse.core.runtime.IPath.class))).thenReturn(manifestFile);
		when(withManifest.getLocationURI()).thenReturn(dir.toURI());
		when(withManifest.getName()).thenReturn("srcpkg");
		IFolder withoutManifest = asRule(mock(IFolder.class));
		when(withoutManifest.getFile(any(org.eclipse.core.runtime.IPath.class))).thenReturn(mock(IFile.class));
		when(withoutManifest.getName()).thenReturn("empty");

		IPackageReader reader = manager.read(withManifest);

		assertTrue(reader instanceof ContainerPackageReader);
		assertEquals("srcpkg", ((ContainerPackageReader)reader).getContainerName());
		assertEquals(IPackageReader.WEB_SERVICE, reader.getPackageType());
		assertNull(manager.read(withoutManifest));
	}

	@Test
	@DisplayName("a reload collects the zip packages of the modules and gives them to the resource provider and the listeners")
	void reloadCollectsModulePackages() throws Exception
	{
		IProject project = solutionProject("module1");
		IFile zip = workspaceFile(writeZipPackage(temp.resolve("modpkg.zip").toFile(), "Web-Component"), project);
		IFile ignored = workspaceFile(temp.resolve("notes.txt").toFile(), project);
		IProject moduleProject = solutionProject("module1", ignored, zip);
		ServoyProject module = mock(ServoyProject.class);
		when(module.getProject()).thenReturn(moduleProject);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { module });
		ILoadedNGPackagesListener listener = mock(ILoadedNGPackagesListener.class);
		manager.addLoadedNGPackagesListener(listener);

		manager.reloadAllNGPackages(CHANGE_REASON.ACTIVE_PROJECT_CHANGED, mock(IProgressMonitor.class));

		@SuppressWarnings("unchecked")
		ArgumentCaptor<Collection<List<IPackageReader>>> packages = ArgumentCaptor.forClass(Collection.class);
		provider.verify(() -> ResourceProvider.setPackages(packages.capture()), Mockito.atLeastOnce());
		List<IPackageReader> loaded = packages.getValue().stream().flatMap(List::stream).toList();
		assertEquals(List.of("modpkg"), loaded.stream().map(IPackageReader::getPackageName).toList());
		verify(listener).ngPackagesChanged(CHANGE_REASON.ACTIVE_PROJECT_CHANGED, false);
		assertEquals(List.of("module1"), manager.getReferencingProjectsThatLoaded("modpkg", loaded.get(0).getResource()));
		assertEquals(1, manager.getReferencingProjectsThatLoaded("modpkg").size());
		assertEquals("module1", manager.getReferencingProjectsThatLoaded("modpkg").get(0).getLeft());
		assertEquals(List.of(), manager.getReferencingProjectsThatLoaded("modpkg", new File("elsewhere.zip")));
		assertEquals(List.of(), manager.getReferencingProjectsThatLoaded("unknown"));
	}

	@Test
	@DisplayName("a reload collects the packages of the active resources project")
	void reloadCollectsResourcesProjectPackages() throws Exception
	{
		File zipFile = writeZipPackage(temp.resolve("components/respkg.zip").toFile(), "Web-Component");
		IProject resourcesProject = mock(IProject.class);
		when(resourcesProject.getName()).thenReturn("resources");
		IFile zip = workspaceFile(zipFile, resourcesProject);
		IFile ignored = workspaceFile(temp.resolve("components/license.txt").toFile(), resourcesProject);
		IFolder components = mock(IFolder.class);
		when(components.exists()).thenReturn(Boolean.TRUE);
		when(components.members()).thenReturn(new IResource[] { ignored, zip });
		IFolder services = mock(IFolder.class);
		when(services.exists()).thenReturn(Boolean.FALSE);
		when(resourcesProject.getFolder(SolutionSerializer.COMPONENTS_DIR_NAME)).thenReturn(components);
		when(resourcesProject.getFolder(SolutionSerializer.SERVICES_DIR_NAME)).thenReturn(services);
		ServoyResourcesProject servoyResources = mock(ServoyResourcesProject.class);
		when(servoyResources.getProject()).thenReturn(resourcesProject);
		when(model.getActiveResourcesProject()).thenReturn(servoyResources);

		manager.reloadAllNGPackages(CHANGE_REASON.RELOAD, mock(IProgressMonitor.class));

		@SuppressWarnings("unchecked")
		ArgumentCaptor<Collection<List<IPackageReader>>> packages = ArgumentCaptor.forClass(Collection.class);
		provider.verify(() -> ResourceProvider.setPackages(packages.capture()), Mockito.atLeastOnce());
		assertEquals(List.of("respkg"), packages.getValue().stream().flatMap(List::stream).map(IPackageReader::getPackageName).toList());
		assertEquals("resources", manager.getReferencingProjectsThatLoaded("respkg").get(0).getLeft());
	}

	@Test
	@DisplayName("the used package projects of a solution project are the loaded packages that are projects, not the binary packages")
	void oldUsedPackageProjects() throws Exception
	{
		IProject project = solutionProject("module1");
		IFile zip = workspaceFile(writeZipPackage(temp.resolve("modpkg.zip").toFile(), "Web-Component"), project);
		IProject moduleProject = solutionProject("module1", zip);
		ServoyProject module = mock(ServoyProject.class);
		when(module.getProject()).thenReturn(moduleProject);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { module });
		manager.reloadAllNGPackages(CHANGE_REASON.RELOAD, mock(IProgressMonitor.class));
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		IProject packageProject = mock(IProject.class);
		when(packageProject.getName()).thenReturn("pkgproject");
		when(root.findContainersForLocationURI(any())).thenReturn(new org.eclipse.core.resources.IContainer[] { packageProject });

		assertEquals(List.of("pkgproject"), manager.getOldUsedPackageProjectsList("module1", root));

		when(root.findContainersForLocationURI(any())).thenReturn(new org.eclipse.core.resources.IContainer[] { mock(IFolder.class) });
		assertEquals(List.of(), manager.getOldUsedPackageProjectsList("module1", root));
		assertEquals(List.of(), manager.getOldUsedPackageProjectsList("unknown", root));
	}

	@Test
	@DisplayName("no changes from the resource change listener do not reload anything and tell nobody")
	void updateWithoutChanges()
	{
		ILoadedNGPackagesListener listener = mock(ILoadedNGPackagesListener.class);
		manager.addLoadedNGPackagesListener(listener);

		manager.update(null);
		manager.update(new HashMap<>());

		provider.verify(() -> ResourceProvider.updatePackageResources(any(), any(), any(), any()), never());
		verify(listener, never()).ngPackagesChanged(any(), anyBoolean());
	}

	@Test
	@DisplayName("a changed component and service package is loaded in its own kind, and the listeners are told that something really changed")
	void updateLoadsPackages()
	{
		IPackageReader component = reader(IPackageReader.WEB_COMPONENT, "comp", new File("comp.zip"));
		IPackageReader layout = reader(IPackageReader.WEB_LAYOUT, "layout", new File("layout.zip"));
		IPackageReader service = reader(IPackageReader.WEB_SERVICE, "svc", new File("svc.zip"));
		ILoadedNGPackagesListener listener = mock(ILoadedNGPackagesListener.class);
		manager.addLoadedNGPackagesListener(listener);
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> changes = new HashMap<>();
		changes.put("module1", changes(Set.of(), new HashSet<>(java.util.Arrays.asList(component, layout, service, null))));

		manager.update(changes);

		provider.verify(() -> ResourceProvider.updatePackageResources(argThat((Collection<IPackageReader> c) -> c.isEmpty()),
			argThat((Collection<IPackageReader> c) -> c.size() == 2 && c.contains(component) && c.contains(layout)),
			argThat((Collection<IPackageReader> c) -> c.isEmpty()), argThat((Collection<IPackageReader> c) -> c.size() == 1 && c.contains(service))));
		verify(listener).ngPackagesChanged(CHANGE_REASON.RELOAD, false);
	}

	@Test
	@DisplayName("an unloaded component or layout package goes to the components, a service to the services")
	void updateUnloadsPackages()
	{
		IPackageReader component = reader(IPackageReader.WEB_COMPONENT, "comp", new File("comp.zip"));
		IPackageReader service = reader(IPackageReader.WEB_SERVICE, "svc", new File("svc.zip"));
		ILoadedNGPackagesListener listener = mock(ILoadedNGPackagesListener.class);
		manager.addLoadedNGPackagesListener(listener);
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> changes = new HashMap<>();
		changes.put("module1", changes(Set.of(component, service), Set.of()));

		manager.update(changes);

		provider.verify(() -> ResourceProvider.updatePackageResources(argThat((Collection<IPackageReader> c) -> c.size() == 1 && c.contains(component)),
			argThat((Collection<IPackageReader> c) -> c.isEmpty()), argThat((Collection<IPackageReader> c) -> c.size() == 1 && c.contains(service)),
			argThat((Collection<IPackageReader> c) -> c.isEmpty())));
		verify(listener).ngPackagesChanged(CHANGE_REASON.RELOAD, false);
	}

	@Test
	@DisplayName("unloading and loading the same package in one change gives it to the resource provider once for each")
	void updateUnloadAndLoadSamePackage()
	{
		IPackageReader component = reader(IPackageReader.WEB_COMPONENT, "comp", new File("comp.zip"));
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> first = new HashMap<>();
		first.put("module1", changes(Set.of(), Set.of(component)));
		manager.update(first);
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> second = new HashMap<>();
		second.put("module1", changes(Set.of(component), Set.of(component)));

		manager.update(second);

		provider.verify(() -> ResourceProvider.updatePackageResources(argThat((Collection<IPackageReader> c) -> c.size() == 1 && c.contains(component)),
			argThat((Collection<IPackageReader> c) -> c.size() == 1 && c.contains(component)), any(), any()));
	}

	@Test
	@DisplayName("a package that module1 already loaded is not loaded again when module2 references it too, but both projects are recorded as loading it")
	void updateSecondProjectDoesNotLoadAgain()
	{
		IPackageReader component = reader(IPackageReader.WEB_COMPONENT, "comp", new File("comp.zip"));
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> first = new HashMap<>();
		first.put("module1", changes(Set.of(), Set.of(component)));
		manager.update(first);
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> second = new HashMap<>();
		second.put("module2", changes(Set.of(), Set.of(component)));
		ILoadedNGPackagesListener listener = mock(ILoadedNGPackagesListener.class);
		manager.addLoadedNGPackagesListener(listener);

		manager.update(second);

		provider.verify(() -> ResourceProvider.updatePackageResources(any(), argThat((Collection<IPackageReader> c) -> c.contains(component)), any(), any()),
			Mockito.times(1));
		assertEquals(List.of("module1", "module2"),
			manager.getReferencingProjectsThatLoaded("comp").stream().map(Pair::getLeft).sorted().toList());
		verify(listener).ngPackagesChanged(CHANGE_REASON.RELOAD, true); // nothing really changed, only the referencing modules
	}

	@Test
	@DisplayName("a package that two modules reference is not unloaded when only one of them drops it")
	void updateKeepsPackageUsedByAnotherProject()
	{
		IPackageReader component = reader(IPackageReader.WEB_COMPONENT, "comp", new File("comp.zip"));
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> load = new HashMap<>();
		load.put("module1", changes(Set.of(), Set.of(component)));
		manager.update(load);
		load.clear();
		load.put("module2", changes(Set.of(), Set.of(component)));
		manager.update(load);
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> drop = new HashMap<>();
		drop.put("module1", changes(Set.of(component), Set.of()));

		manager.update(drop);

		provider.verify(() -> ResourceProvider.updatePackageResources(argThat((Collection<IPackageReader> c) -> c.contains(component)), any(), any(), any()),
			Mockito.never());
	}

	@Test
	@DisplayName("a package that is dropped by every project that references it is unloaded")
	void updateUnloadsPackageDroppedEverywhere()
	{
		IPackageReader component = reader(IPackageReader.WEB_COMPONENT, "comp", new File("comp.zip"));
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> load = new HashMap<>();
		load.put("module1", changes(Set.of(), Set.of(component)));
		manager.update(load);
		load.clear();
		load.put("module2", changes(Set.of(), Set.of(component)));
		manager.update(load);
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> drop = new HashMap<>();
		drop.put("module1", changes(Set.of(component), Set.of()));
		drop.put("module2", changes(Set.of(component), Set.of()));

		manager.update(drop);

		provider.verify(() -> ResourceProvider.updatePackageResources(argThat((Collection<IPackageReader> c) -> c.contains(component)), any(), any(), any()),
			Mockito.atLeastOnce());
	}
}
