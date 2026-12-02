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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IResourceDeltaVisitor;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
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

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyNGPackageProject;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageResourcesChangedListener;
import com.servoy.eclipse.model.ngpackages.IAvailableNGPackageProjectsListener;
import com.servoy.eclipse.model.ngpackages.ILoadedNGPackagesListener;
import com.servoy.eclipse.model.ngpackages.ILoadedNGPackagesListener.CHANGE_REASON;
import com.servoy.eclipse.model.ngpackages.TestNGPackageManager;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.j2db.util.Pair;

/**
 * {@link BaseNGPackageResourcesChangedListener}: the workspace resource changes of web packages (a zip in a module, a file of a package project or in
 * the resources project, a change of the references of a solution, a package project that is added, removed or deleted) are turned into packages that
 * are unloaded and loaded in the {@link TestNGPackageManager}. The listener is the one the manager registers with the model; resources, deltas and
 * events are mocks, the files the package readers point to are real.
 */
class BaseNGPackageResourcesChangedListenerTest
{
	@TempDir
	Path temp;

	private IServoyModel model;
	private MockedStatic<ResourceProvider> provider;
	private MockedStatic<ResourcesPlugin> resources;
	private TestNGPackageManager manager;
	private IResourceChangeListener listener;
	private IProject cachedPackageProject;
	private File cachedPackageDir;
	private boolean lastVisit;

	@BeforeEach
	void setUp() throws Exception
	{
		model = ModelTestAccess.installMockServoyModel();
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);
		cachedPackageDir = temp.resolve("cached").toFile();
		assertTrue(cachedPackageDir.mkdirs());
		cachedPackageProject = project("cached", ServoyNGPackageProject.NATURE_ID);
		when(cachedPackageProject.getLocationURI()).thenReturn(cachedPackageDir.toURI());
		IWorkspace workspace = mock(IWorkspace.class);
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		when(root.getProjects()).thenReturn(new IProject[] { cachedPackageProject });
		when(workspace.getRoot()).thenReturn(root);
		resources = Mockito.mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		provider = Mockito.mockStatic(ResourceProvider.class);
		provider.when(ResourceProvider::getDefaultPackageNames).thenReturn(Set.of());
		manager = new TestNGPackageManager(model);
		ArgumentCaptor<IResourceChangeListener> captor = ArgumentCaptor.forClass(IResourceChangeListener.class);
		verify(model).addResourceChangeListener(captor.capture(), anyInt());
		listener = captor.getValue();
	}

	@AfterEach
	void tearDown()
	{
		provider.close();
		resources.close();
		ModelTestAccess.reset();
	}

	private IProject project(String name, String... natures) throws CoreException
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn(name);
		when(project.isAccessible()).thenReturn(Boolean.TRUE);
		for (String nature : natures)
		{
			when(project.hasNature(nature)).thenReturn(Boolean.TRUE);
		}
		IWorkspace workspace = mock(IWorkspace.class);
		when(workspace.getRoot()).thenReturn(mock(IWorkspaceRoot.class));
		when(project.getWorkspace()).thenReturn(workspace);
		return project;
	}

	private static IPackageReader reader(String type, String name, File resource)
	{
		IPackageReader reader = mock(IPackageReader.class);
		when(reader.getPackageType()).thenReturn(type);
		when(reader.getPackageName()).thenReturn(name);
		when(reader.getResource()).thenReturn(resource);
		return reader;
	}

	private IResourceDelta delta(IResource resource, int kind, int flags) throws CoreException
	{
		IResourceDelta delta = mock(IResourceDelta.class);
		when(delta.getResource()).thenReturn(resource);
		when(delta.getKind()).thenReturn(Integer.valueOf(kind));
		when(delta.getFlags()).thenReturn(Integer.valueOf(flags));
		doAnswer(invocation -> {
			IResourceDeltaVisitor visitor = invocation.getArgument(0);
			lastVisit = visitor.visit(delta);
			return null;
		}).when(delta).accept(any(IResourceDeltaVisitor.class));
		return delta;
	}

	private static IResourceChangeEvent event(int type, IResourceDelta delta, IResource resource)
	{
		IResourceChangeEvent event = mock(IResourceChangeEvent.class);
		when(event.getType()).thenReturn(Integer.valueOf(type));
		when(event.getDelta()).thenReturn(delta);
		when(event.getResource()).thenReturn(resource);
		return event;
	}

	private void postChange(IResource resource, int kind, int flags) throws CoreException
	{
		listener.resourceChanged(event(IResourceChangeEvent.POST_CHANGE, delta(resource, kind, flags), null));
	}

	/** the module project of the active solution, with an ng-packages folder and a zip in it */
	private IFile zipInModule(IProject module, String name) throws Exception
	{
		ServoyProject servoyModule = mock(ServoyProject.class);
		when(servoyModule.getProject()).thenReturn(module);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { servoyModule });
		IFolder folder = mock(IFolder.class);
		when(folder.getName()).thenReturn(SolutionSerializer.NG_PACKAGES_DIR_NAME);
		when(folder.getParent()).thenReturn(module);
		IFile zip = mock(IFile.class);
		when(zip.getName()).thenReturn(name);
		when(zip.getParent()).thenReturn(folder);
		when(zip.getProject()).thenReturn(module);
		when(zip.getLocationURI()).thenReturn(temp.resolve(name).toFile().toURI());
		return zip;
	}

	/** the collections the resource provider was given so far: [components removed, components added, services removed, services added] per call */
	@SuppressWarnings("unchecked")
	private java.util.List<java.util.List<Collection<IPackageReader>>> providerCalls()
	{
		ArgumentCaptor<Collection<IPackageReader>> componentsRemoved = ArgumentCaptor.forClass(Collection.class);
		ArgumentCaptor<Collection<IPackageReader>> componentsAdded = ArgumentCaptor.forClass(Collection.class);
		ArgumentCaptor<Collection<IPackageReader>> servicesRemoved = ArgumentCaptor.forClass(Collection.class);
		ArgumentCaptor<Collection<IPackageReader>> servicesAdded = ArgumentCaptor.forClass(Collection.class);
		provider.verify(() -> ResourceProvider.updatePackageResources(componentsRemoved.capture(), componentsAdded.capture(), servicesRemoved.capture(),
			servicesAdded.capture()), Mockito.atLeastOnce());
		java.util.List<java.util.List<Collection<IPackageReader>>> calls = new java.util.ArrayList<>();
		for (int i = 0; i < componentsRemoved.getAllValues().size(); i++)
		{
			calls.add(java.util.List.of(componentsRemoved.getAllValues().get(i), componentsAdded.getAllValues().get(i), servicesRemoved.getAllValues().get(i),
				servicesAdded.getAllValues().get(i)));
		}
		return calls;
	}

	private boolean providerGot(IPackageReader reader, int firstIndex)
	{
		return providerCalls().stream().anyMatch(call -> call.get(firstIndex).contains(reader) || call.get(firstIndex + 2).contains(reader));
	}

	private void verifyLoaded(IPackageReader reader)
	{
		assertTrue(providerGot(reader, 1), "the package should have been loaded");
	}

	private void verifyUnloaded(IPackageReader reader)
	{
		assertTrue(providerGot(reader, 0), "the package should have been unloaded");
	}

	private void verifyNothingUnloaded(IPackageReader reader)
	{
		assertFalse(providerGot(reader, 0), "the package should not have been unloaded");
	}

	@Test
	@DisplayName("a zip package that is added to an active module is loaded, and the listeners are told")
	void zipAdded() throws Exception
	{
		IProject module = project("module1", ServoyProject.NATURE_ID);
		IFile zip = zipInModule(module, "added.zip");
		IPackageReader added = reader(IPackageReader.WEB_COMPONENT, "added", temp.resolve("added.zip").toFile());
		manager.readers.put(zip, added);
		ILoadedNGPackagesListener loaded = mock(ILoadedNGPackagesListener.class);
		manager.addLoadedNGPackagesListener(loaded);

		postChange(zip, IResourceDelta.ADDED, 0);

		verifyLoaded(added);
		verify(loaded).ngPackagesChanged(CHANGE_REASON.RELOAD, false);
	}

	@Test
	@DisplayName("a zip package that is removed from an active module is unloaded")
	void zipRemoved() throws Exception
	{
		IProject module = project("module1", ServoyProject.NATURE_ID);
		IFile zip = zipInModule(module, "gone.zip");
		IPackageReader loaded = reader(IPackageReader.WEB_COMPONENT, "gone", temp.resolve("gone.zip").toFile());
		provider.when(() -> ResourceProvider.getComponentPackageReader(any(File.class))).thenReturn(loaded);

		postChange(zip, IResourceDelta.REMOVED, 0);

		verifyUnloaded(loaded);
	}

	@Test
	@DisplayName("a zip package that changed is unloaded as it was and loaded as it is now")
	void zipChanged() throws Exception
	{
		IProject module = project("module1", ServoyProject.NATURE_ID);
		IFile zip = zipInModule(module, "changed.zip");
		IPackageReader old = reader(IPackageReader.WEB_SERVICE, "changed", temp.resolve("changed.zip").toFile());
		IPackageReader now = reader(IPackageReader.WEB_SERVICE, "changed", temp.resolve("changed.zip").toFile());
		provider.when(() -> ResourceProvider.getServicePackageReader(any(File.class))).thenReturn(old);
		manager.readers.put(zip, now);

		postChange(zip, IResourceDelta.CHANGED, IResourceDelta.CONTENT);

		verifyUnloaded(old);
		verifyLoaded(now);
	}

	@Test
	@DisplayName("a zip in a project that is not an active module is ignored")
	void zipOfOtherProject() throws Exception
	{
		IProject module = project("module1", ServoyProject.NATURE_ID);
		IFile zip = zipInModule(module, "other.zip");
		ServoyProject unrelated = mock(ServoyProject.class);
		IProject unrelatedProject = project("unrelated", ServoyProject.NATURE_ID);
		when(unrelated.getProject()).thenReturn(unrelatedProject);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { unrelated });
		ILoadedNGPackagesListener loaded = mock(ILoadedNGPackagesListener.class);
		manager.addLoadedNGPackagesListener(loaded);

		postChange(zip, IResourceDelta.ADDED, 0);

		provider.verify(() -> ResourceProvider.updatePackageResources(any(), any(), any(), any()), never());
		verify(loaded, never()).ngPackagesChanged(any(), anyBoolean());
	}

	@Test
	@DisplayName("a change that only touches markers is ignored")
	void markerOnlyChange() throws Exception
	{
		IProject module = project("module1", ServoyProject.NATURE_ID);
		IFile zip = zipInModule(module, "markers.zip");
		manager.readers.put(zip, reader(IPackageReader.WEB_COMPONENT, "markers", temp.resolve("markers.zip").toFile()));

		postChange(zip, IResourceDelta.CHANGED, IResourceDelta.MARKERS);

		provider.verify(() -> ResourceProvider.updatePackageResources(any(), any(), any(), any()), never());
	}

	@Test
	@DisplayName("the content of a node_modules folder is not visited, other folders are")
	void nodeModulesIsSkipped() throws Exception
	{
		IFolder nodeModules = mock(IFolder.class);
		when(nodeModules.getName()).thenReturn("node_modules");
		IFolder other = mock(IFolder.class);
		when(other.getName()).thenReturn("src");

		postChange(nodeModules, IResourceDelta.CHANGED, IResourceDelta.CONTENT);
		assertFalse(lastVisit);

		postChange(other, IResourceDelta.CHANGED, IResourceDelta.CONTENT);
		assertTrue(lastVisit);
	}

	@Test
	@DisplayName("a file of a package project that an active solution references reloads that package for the solution")
	void fileInPackageProject() throws Exception
	{
		IProject packageProject = project("pkgproject", ServoyNGPackageProject.NATURE_ID);
		File dir = temp.resolve("pkgproject").toFile();
		when(packageProject.getLocationURI()).thenReturn(dir.toURI());
IProject solution = project("sol", ServoyProject.NATURE_ID);
		IProject plain = project("plain");
		when(packageProject.getReferencingProjects()).thenReturn(new IProject[] { plain, solution });
		when(model.isSolutionActive("sol")).thenReturn(Boolean.TRUE);
		IFile source = mock(IFile.class);
		when(source.getName()).thenReturn("component.js");
		when(source.getProject()).thenReturn(packageProject);
		IPackageReader old = reader(IPackageReader.WEB_COMPONENT, "pkg", dir);
		IPackageReader now = reader(IPackageReader.WEB_COMPONENT, "pkg", dir);
		provider.when(() -> ResourceProvider.getComponentPackageReader(any(File.class))).thenReturn(old);
		manager.readers.put(packageProject, now);

		postChange(source, IResourceDelta.CHANGED, IResourceDelta.CONTENT);

		verifyUnloaded(old);
		verifyLoaded(now);
	}

	@Test
	@DisplayName("a file of a package project that no active solution references changes nothing")
	void fileInUnreferencedPackageProject() throws Exception
	{
		IProject packageProject = project("pkgproject", ServoyNGPackageProject.NATURE_ID);
		when(packageProject.getLocationURI()).thenReturn(temp.resolve("pkgproject").toFile().toURI());
		IProject solution = project("sol", ServoyProject.NATURE_ID);
		when(packageProject.getReferencingProjects()).thenReturn(new IProject[] { solution });
		when(model.isSolutionActive("sol")).thenReturn(Boolean.FALSE);
		IFile source = mock(IFile.class);
		when(source.getName()).thenReturn("component.js");
		when(source.getProject()).thenReturn(packageProject);

		postChange(source, IResourceDelta.CHANGED, IResourceDelta.CONTENT);

		provider.verify(() -> ResourceProvider.updatePackageResources(any(), any(), any(), any()), never());
	}

	@Test
	@DisplayName("a file in a package folder of the resources project reloads that package")
	void fileInResourcesProject() throws Exception
	{
		IProject resourcesProject = project("resources", ServoyResourcesProject.NATURE_ID);
		ServoyResourcesProject active = mock(ServoyResourcesProject.class);
		when(active.getProject()).thenReturn(resourcesProject);
		when(model.getActiveResourcesProject()).thenReturn(active);
		IFolder components = mock(IFolder.class);
		IFolder services = mock(IFolder.class);
		when(resourcesProject.getFolder(SolutionSerializer.COMPONENTS_DIR_NAME)).thenReturn(components);
		when(resourcesProject.getFolder(SolutionSerializer.SERVICES_DIR_NAME)).thenReturn(services);
		File dir = temp.resolve("respkg").toFile();
		IFolder packageDir = mock(IFolder.class);
		when(packageDir.getParent()).thenReturn(components);
		when(packageDir.getLocationURI()).thenReturn(dir.toURI());
		IFile source = mock(IFile.class);
		when(source.getName()).thenReturn("spec.json");
		when(source.getProject()).thenReturn(resourcesProject);
		when(source.getParent()).thenReturn(packageDir);
		IPackageReader old = reader(IPackageReader.WEB_COMPONENT, "respkg", dir);
		IPackageReader now = reader(IPackageReader.WEB_COMPONENT, "respkg", dir);
		provider.when(() -> ResourceProvider.getComponentPackageReader(any(File.class))).thenReturn(old);
		manager.readers.put(packageDir, now);

		postChange(source, IResourceDelta.CHANGED, IResourceDelta.CONTENT);

		verifyUnloaded(old);
		verifyLoaded(now);
	}

	@Test
	@DisplayName("a package project that a solution starts to reference is loaded for that solution")
	void referenceAdded() throws Exception
	{
		IProject solution = project("sol", ServoyProject.NATURE_ID);
		IProject packageProject = project("pkgproject", ServoyNGPackageProject.NATURE_ID);
		IProjectDescription description = mock(IProjectDescription.class);
		IProject plain = project("plain");
		when(description.getReferencedProjects()).thenReturn(new IProject[] { packageProject, plain });
		when(solution.getDescription()).thenReturn(description);
		IPackageReader added = reader(IPackageReader.WEB_COMPONENT, "pkg", temp.resolve("pkgproject").toFile());
		manager.readers.put(packageProject, added);

		postChange(solution, IResourceDelta.CHANGED, IResourceDelta.DESCRIPTION);

		verifyLoaded(added);
	}

	@Test
	@DisplayName("a package project that a solution no longer references is unloaded for that solution")
	void referenceRemoved() throws Exception
	{
		IProject solution = project("sol", ServoyProject.NATURE_ID);
		IProject packageProject = project("pkgproject", ServoyNGPackageProject.NATURE_ID);
		File dir = temp.resolve("pkgproject").toFile();
		assertTrue(dir.mkdirs());
		when(packageProject.getLocationURI()).thenReturn(dir.toURI());
		IPackageReader loaded = reader(IPackageReader.WEB_COMPONENT, "pkg", dir);
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> initial = new HashMap<>();
		initial.put("sol", new Pair<>(Set.of(), Set.of(loaded)));
		manager.update(initial);
		IWorkspaceRoot root = solution.getWorkspace().getRoot();
		when(root.findContainersForLocationURI(any())).thenReturn(new IContainer[] { packageProject });
		when(root.getProject("pkgproject")).thenReturn(packageProject);
		IProjectDescription description = mock(IProjectDescription.class);
		when(description.getReferencedProjects()).thenReturn(new IProject[0]);
		when(solution.getDescription()).thenReturn(description);
		provider.when(() -> ResourceProvider.getComponentPackageReader(dir)).thenReturn(loaded);

		postChange(solution, IResourceDelta.CHANGED, IResourceDelta.DESCRIPTION);

		verifyUnloaded(loaded);
	}

	@Test
	@DisplayName("a new package project that an active solution references is loaded and the available projects listeners are told")
	void packageProjectAdded() throws Exception
	{
		IProject packageProject = project("newpkg", ServoyNGPackageProject.NATURE_ID);
		IProject solution = project("sol", ServoyProject.NATURE_ID);
		when(packageProject.getReferencingProjects()).thenReturn(new IProject[] { solution });
		when(model.isSolutionActive("sol")).thenReturn(Boolean.TRUE);
		IPackageReader added = reader(IPackageReader.WEB_COMPONENT, "newpkg", temp.resolve("newpkg").toFile());
		manager.readers.put(packageProject, added);
		IAvailableNGPackageProjectsListener available = mock(IAvailableNGPackageProjectsListener.class);
		manager.addAvailableNGPackageProjectsListener(available);

		postChange(packageProject, IResourceDelta.ADDED, 0);

		verifyLoaded(added);
		verify(available).ngPackageProjectListChanged(true);
	}

	@Test
	@DisplayName("a new package project that no active solution references is only announced as available")
	void packageProjectAddedUnreferenced() throws Exception
	{
		IProject packageProject = project("newpkg", ServoyNGPackageProject.NATURE_ID);
		when(packageProject.getReferencingProjects()).thenReturn(new IProject[0]);
		IAvailableNGPackageProjectsListener available = mock(IAvailableNGPackageProjectsListener.class);
		manager.addAvailableNGPackageProjectsListener(available);

		postChange(packageProject, IResourceDelta.ADDED, 0);

		verify(available).ngPackageProjectListChanged(false);
		provider.verify(() -> ResourceProvider.updatePackageResources(any(), any(), any(), any()), never());
	}

	/** the cached package project is referenced by the active solution, which loaded its package */
	private IPackageReader loadedCachedPackage() throws Exception
	{
		ServoyNGPackageProject referenced = mock(ServoyNGPackageProject.class);
		when(referenced.getProject()).thenReturn(cachedPackageProject);
		ServoyProject active = mock(ServoyProject.class);
		when(active.getNGPackageProjects()).thenReturn(new ServoyNGPackageProject[] { referenced });
		when(model.getActiveProject()).thenReturn(active);
		IPackageReader loaded = reader(IPackageReader.WEB_COMPONENT, "cachedpkg", cachedPackageDir);
		Map<String, Pair<Set<IPackageReader>, Set<IPackageReader>>> initial = new HashMap<>();
		initial.put("sol", new Pair<>(Set.of(), Set.of(loaded)));
		manager.update(initial);
		provider.when(() -> ResourceProvider.getComponentPackageReader(cachedPackageDir)).thenReturn(loaded);
		return loaded;
	}

	@Test
	@DisplayName("deleting a referenced package project is applied at the next post change event, not right away")
	void packageProjectDeleted() throws Exception
	{
		IPackageReader loaded = loadedCachedPackage();
		IAvailableNGPackageProjectsListener available = mock(IAvailableNGPackageProjectsListener.class);
		manager.addAvailableNGPackageProjectsListener(available);

		listener.resourceChanged(event(IResourceChangeEvent.PRE_DELETE, null, cachedPackageProject));

		verifyNothingUnloaded(loaded);
		verify(available, never()).ngPackageProjectListChanged(anyBoolean());

		IFolder unrelated = mock(IFolder.class);
		when(unrelated.getName()).thenReturn("src");
		postChange(unrelated, IResourceDelta.CHANGED, IResourceDelta.CONTENT);

		verifyUnloaded(loaded);
		verify(available).ngPackageProjectListChanged(true);
	}

	@Test
	@DisplayName("a pending delete is dropped when everything was reloaded in the meantime")
	void pendingChangesDroppedByReload() throws Exception
	{
		IPackageReader loaded = loadedCachedPackage();
		listener.resourceChanged(event(IResourceChangeEvent.PRE_CLOSE, null, cachedPackageProject));

		manager.reloadAllNGPackages(CHANGE_REASON.RELOAD, mock(IProgressMonitor.class));
		IFolder unrelated = mock(IFolder.class);
		when(unrelated.getName()).thenReturn("src");
		postChange(unrelated, IResourceDelta.CHANGED, IResourceDelta.CONTENT);

		verifyNothingUnloaded(loaded);
	}
}
