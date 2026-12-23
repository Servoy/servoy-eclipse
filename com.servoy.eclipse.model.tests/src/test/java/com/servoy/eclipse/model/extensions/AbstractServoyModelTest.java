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

package com.servoy.eclipse.model.extensions;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.IncrementalProjectBuilder;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.inmemory.MemServer;
import com.servoy.eclipse.model.inmemory.MemTable;
import com.servoy.eclipse.model.inmemory.MenuTable;
import com.servoy.eclipse.model.nature.ServoyDeveloperProject;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.view.ViewFoundsetTable;
import com.servoy.eclipse.model.view.ViewFoundsetsServer;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.Messages;
import com.servoy.j2db.persistence.IActiveSolutionHandler;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * {@link com.servoy.eclipse.model.extensions.AbstractServoyModel}: the Servoy projects of the workspace (cached until refreshed), the active project
 * with its modules and import hooks, the flattened solution, the data sources (in memory, view, menu and database tables) and building. The
 * workspace and the projects are mocks, the model is a minimal concrete subclass.
 */
class AbstractServoyModelTest
{
	private TestServoyModel model;
	private IWorkspace workspace;
	private IWorkspaceRoot root;
	private MockedStatic<ResourcesPlugin> resources;
	private IApplicationServerSingleton server;
	private IServoyModel installed;
	private final List<IProject> workspaceProjects = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		installed = ModelTestAccess.installMockServoyModel();
		server = ModelTestAccess.installMockApplicationServer();
		workspace = mock(IWorkspace.class);
		root = mock(IWorkspaceRoot.class);
		when(workspace.getRoot()).thenReturn(root);
		resources = Mockito.mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		model = new TestServoyModel();
		model.flattened = mock(FlattenedSolution.class);
		model.packageManager = mock(BaseNGPackageManager.class);
	}

	@AfterEach
	void tearDown()
	{
		Messages.customMessageLoader = null;
		resources.close();
		ModelTestAccess.reset();
	}

	private void workspaceHas(IProject... projects)
	{
		workspaceProjects.clear();
		workspaceProjects.addAll(List.of(projects));
		when(root.getProjects()).thenReturn(projects);
	}

	private IProject project(String name, boolean open, String... natures) throws CoreException
	{
		IProject project = mock(IProject.class);
		when(project.getName()).thenReturn(name);
		when(project.isOpen()).thenReturn(Boolean.valueOf(open));
		for (String nature : natures)
		{
			when(project.hasNature(nature)).thenReturn(Boolean.TRUE);
		}
		when(root.getProject(name)).thenReturn(project);
		return project;
	}

	private ServoyProject servoyProject(String name, String modules) throws Exception
	{
		IProject project = project(name, true, ServoyProject.NATURE_ID);
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(project.getNature(ServoyProject.NATURE_ID)).thenReturn(servoyProject);
		Solution solution = mock(Solution.class);
		when(solution.getName()).thenReturn(name);
		when(solution.getModulesNames()).thenReturn(modules);
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		when(metaData.getSolutionType()).thenReturn(SolutionMetaData.SOLUTION);
		when(metaData.getName()).thenReturn(name);
		when(solution.getSolutionMetaData()).thenReturn(metaData);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(servoyProject.getDeveloperProjects()).thenReturn(new ArrayList<ServoyDeveloperProject>());
		return servoyProject;
	}

	private ServoyProject importHook(String name, int type) throws Exception
	{
		ServoyProject hook = servoyProject(name, null);
		when(hook.getSolution().getSolutionMetaData().getSolutionType()).thenReturn(type);
		return hook;
	}

	/** the servers of the server manager are internal servers and servers at the same time */
	private static IServerInternal databaseServer()
	{
		return mock(IServerInternal.class, Mockito.withSettings().extraInterfaces(IServer.class));
	}

	private void flattenedModules(Solution... modules)
	{
		when(model.flattened.getModules()).thenReturn(modules);
	}

	@Test
	@DisplayName("the model puts its message manager in place and keeps the counters it hands out")
	void construction()
	{
		assertNotNull(model.getMessagesManager());
		assertSame(model.getMessagesManager(), Messages.customMessageLoader);
		assertNotNull(model.getResourceChangesHandlerCounter());
		assertSame(model.getResourceChangesHandlerCounter(), model.getResourceChangesHandlerCounter());
	}

	@Test
	@DisplayName("the servoy projects are the open workspace projects with the servoy or developer nature, found once until refreshed")
	void servoyProjectsAreCached() throws Exception
	{
		ServoyProject first = servoyProject("first", null);
		IProject closed = project("closed", false, ServoyProject.NATURE_ID);
		IProject plain = project("plain", true);
		ServoyProject developer = mock(ServoyProject.class);
		IProject developerProject = project("dev", true, ServoyDeveloperProject.NATURE_ID);
		when(developerProject.getNature(ServoyDeveloperProject.NATURE_ID)).thenReturn(developer);
		workspaceHas(first.getProject(), closed, plain, developerProject);

		assertEquals(2, model.getServoyProjects().length);
		assertSame(first, model.getServoyProject("first"));
		assertSame(developer, model.getServoyProject("dev"));
		assertNull(model.getServoyProject("closed"));
		assertNull(model.getServoyProject("plain"));

		workspaceHas();
		assertSame(first, model.getServoyProject("first")); // cached
		assertSame(model, model.refreshServoyProjects());
		assertNull(model.getServoyProject("first"));
		assertEquals(0, model.getServoyProjects().length);
	}

	@Test
	@DisplayName("a project that cannot be read is skipped")
	void servoyProjectsSkipUnreadable() throws Exception
	{
		IProject broken = project("broken", true);
		when(broken.hasNature(ServoyProject.NATURE_ID)).thenThrow(new CoreException(Status.error("no nature")));
		workspaceHas(broken);

		assertEquals(0, model.getServoyProjects().length);
	}

	@Test
	@DisplayName("when the active project was replaced in the workspace the model uses the new instance")
	void activeProjectReferenceIsUpdated() throws Exception
	{
		ServoyProject current = servoyProject("main", null);
		ServoyProject replaced = servoyProject("main", null);
		IProject currentProject = current.getProject();
		when(replaced.getProject()).thenReturn(currentProject);
		when(currentProject.getNature(ServoyProject.NATURE_ID)).thenReturn(replaced);
		model.setActive(current);
		workspaceHas(current.getProject());

		model.getServoyProjects();

		assertSame(replaced, model.getActiveProject());
		assertEquals(1, model.updateRequests);
	}

	@Test
	@Timeout(value = 30, unit = TimeUnit.SECONDS)
	@DisplayName("two threads that find the project cache empty at the same time get the same servoy project instance, read once from the project")
	void concurrentCacheRebuildGivesOneInstance() throws Exception
	{
		IProject main = project("main", true, ServoyProject.NATURE_ID);
		AtomicInteger natureCalls = new AtomicInteger();
		CountDownLatch firstInGetNature = new CountDownLatch(1);
		CountDownLatch releaseFirst = new CountDownLatch(1);
		// like IProject.getNature after a project was recreated: every call that races creates its own nature instance
		when(main.getNature(ServoyProject.NATURE_ID)).thenAnswer(invocation -> {
			ServoyProject instance = mock(ServoyProject.class);
			if (natureCalls.incrementAndGet() == 1)
			{
				firstInGetNature.countDown();
				assertTrue(releaseFirst.await(20, TimeUnit.SECONDS), "the first reader was not released");
			}
			return instance;
		});
		workspaceHas(main);

		FutureTask<ServoyProject> first = new FutureTask<>(() -> readProjectInOwnThread("main"));
		FutureTask<ServoyProject> second = new FutureTask<>(() -> readProjectInOwnThread("main"));
		Thread firstThread = new Thread(first, "cache-reader-1");
		Thread secondThread = new Thread(second, "cache-reader-2");
		firstThread.start();
		assertTrue(firstInGetNature.await(20, TimeUnit.SECONDS), "the first reader did not reach getNature");
		secondThread.start();

		// release the first reader once the second one is either waiting for the rebuild (fixed) or rebuilding itself (race)
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (natureCalls.get() < 2 && secondThread.getState() != Thread.State.BLOCKED && secondThread.getState() != Thread.State.WAITING &&
			secondThread.getState() != Thread.State.TERMINATED)
		{
			assertTrue(System.nanoTime() < deadline, "the second reader neither waited nor read the project");
			Thread.onSpinWait();
		}
		releaseFirst.countDown();

		ServoyProject fromFirst = first.get(20, TimeUnit.SECONDS);
		ServoyProject fromSecond = second.get(20, TimeUnit.SECONDS);

		assertNotNull(fromFirst);
		assertSame(fromFirst, fromSecond);
		assertSame(fromFirst, model.getServoyProject("main"));
		assertEquals(1, natureCalls.get());
	}

	/** static mocks are per thread: a reader thread needs its own ResourcesPlugin mock that answers the test workspace */
	private ServoyProject readProjectInOwnThread(String name)
	{
		try (MockedStatic<ResourcesPlugin> threadResources = Mockito.mockStatic(ResourcesPlugin.class))
		{
			threadResources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
			return model.getServoyProject(name);
		}
	}

	@Test
	@DisplayName("the resources projects are the open workspace projects with the resources nature")
	void resourceProjects() throws Exception
	{
		IProject withNature = project("resources", true, ServoyResourcesProject.NATURE_ID);
		ServoyResourcesProject nature = mock(ServoyResourcesProject.class);
		when(withNature.getNature(ServoyResourcesProject.NATURE_ID)).thenReturn(nature);
		IProject withoutNatureInstance = project("resources2", true, ServoyResourcesProject.NATURE_ID);
		IProject closed = project("closed", false, ServoyResourcesProject.NATURE_ID);
		IProject other = project("other", true);
		workspaceHas(withNature, withoutNatureInstance, closed, other);

		ServoyResourcesProject[] found = model.getResourceProjects();

		assertEquals(2, found.length);
		assertSame(nature, found[0]);
		assertSame(withoutNatureInstance, found[1].getProject());
	}

	@Test
	@DisplayName("developer projects are found by name, and listed when they are open")
	void developerProjects() throws Exception
	{
		IProject dev = project("dev", true, ServoyDeveloperProject.NATURE_ID);
		ServoyDeveloperProject nature = mock(ServoyDeveloperProject.class);
		when(dev.getNature(ServoyDeveloperProject.NATURE_ID)).thenReturn(nature);
		IProject closed = project("devclosed", false, ServoyDeveloperProject.NATURE_ID);
		IProject other = project("other", true);
		workspaceHas(dev, closed, other);

		assertSame(nature, model.getDeveloperProject("dev"));
		assertNull(model.getDeveloperProject("devclosed"));
		assertNull(model.getDeveloperProject("other"));
		assertEquals(List.of("dev"), model.getDeveloperProjectNames());
	}

	@Test
	@DisplayName("an unreadable developer project is not found")
	void developerProjectUnreadable() throws Exception
	{
		IProject broken = project("broken", true);
		when(broken.hasNature(ServoyDeveloperProject.NATURE_ID)).thenThrow(new CoreException(Status.error("no nature")));
		workspaceHas(broken);

		assertNull(model.getDeveloperProject("broken"));
		assertEquals(List.of(), model.getDeveloperProjectNames());
	}

	@Test
	@DisplayName("the active project and resources project are those that were set")
	void activeProjects()
	{
		ServoyProject active = mock(ServoyProject.class);
		ServoyResourcesProject activeResources = mock(ServoyResourcesProject.class);
		model.setActive(active);
		model.setActiveResources(activeResources);

		assertSame(active, model.getActiveProject());
		assertSame(activeResources, model.getActiveResourcesProject());
	}

	@Test
	@DisplayName("the modules of the active project are those of its flattened solution that are servoy projects, then the active project itself")
	void modulesOfActiveProject() throws Exception
	{
		ServoyProject main = servoyProject("main", "m1");
		ServoyProject m1 = servoyProject("m1", null);
		workspaceHas(main.getProject(), m1.getProject());
		model.setActive(main);
		Solution unknown = mock(Solution.class);
		when(unknown.getName()).thenReturn("ghost");
		flattenedModules(m1.getSolution(), unknown, null);

		assertArrayEquals(new ServoyProject[] { m1, main }, model.getModulesOfActiveProject());
		assertEquals(2, model.getModulesOfActiveProject(true).length);
		assertTrue(model.isProjectActive(m1));
		assertFalse(model.isProjectActive(servoyProject("outside", null)));
	}

	@Test
	@DisplayName("without an active project there are no modules")
	void noModulesWithoutActiveProject()
	{
		flattenedModules();

		assertEquals(0, model.getModulesOfActiveProject().length);
	}

	@Test
	@DisplayName("a developer project of the active project counts as active")
	void developerProjectIsActive() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		ServoyProject developer = servoyProject("developer", null);
		ServoyDeveloperProject developerNature = mock(ServoyDeveloperProject.class);
		when(main.getDeveloperProjects()).thenReturn(List.of(developerNature));
		model.setActive(main);
		flattenedModules();

		assertTrue(model.isProjectActive(developerNature));
		assertFalse(model.isProjectActive(developer));
	}

	@Test
	@DisplayName("the import hook modules are found through the module names of the active solution, each once")
	void importHooks() throws Exception
	{
		ServoyProject main = servoyProject("main", "pre,plain,post");
		ServoyProject pre = importHook("pre", SolutionMetaData.PRE_IMPORT_HOOK);
		ServoyProject plain = servoyProject("plain", "pre");
		ServoyProject post = importHook("post", SolutionMetaData.POST_IMPORT_HOOK);
		workspaceHas(main.getProject(), pre.getProject(), plain.getProject(), post.getProject());
		model.setActive(main);

		ServoyProject[] hooks = model.getImportHookModulesOfActiveProject();

		assertArrayEquals(new ServoyProject[] { pre, post }, hooks);
	}

	@Test
	@DisplayName("a project without a loaded solution has no import hooks")
	void importHooksWithoutSolution() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		when(main.getSolution()).thenReturn(null);
		model.setActive(main);

		assertEquals(0, model.getImportHookModulesOfActiveProject().length);
		assertEquals(0, new TestServoyModel().getImportHookModulesOfActiveProject().length);
	}

	@Test
	@DisplayName("the flattened solution is created once and loaded with the solution of the active project")
	void flattenedSolution() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		model.setActive(main);

		assertSame(model.flattened, model.getFlattenedSolution());
		assertSame(model.flattened, model.getFlattenedSolution());

		verify(model.flattened, times(1)).setSolution(eq(main.getSolution().getSolutionMetaData()), eq(true), eq(true), any(IActiveSolutionHandler.class));
	}

	@Test
	@DisplayName("a flattened solution without an active project is not loaded, and a failing load is only logged")
	void flattenedSolutionWithoutLoad() throws Exception
	{
		assertSame(model.flattened, model.getFlattenedSolution());
		verify(model.flattened, never()).setSolution(any(SolutionMetaData.class), org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.anyBoolean(), any());

		TestServoyModel failing = new TestServoyModel();
		failing.flattened = mock(FlattenedSolution.class);
		ServoyProject main = servoyProject("main", null);
		failing.setActive(main);
		doThrow(new RepositoryException("cannot load")).when(failing.flattened).setSolution(any(SolutionMetaData.class), org.mockito.ArgumentMatchers.anyBoolean(),
			org.mockito.ArgumentMatchers.anyBoolean(), any());

		assertSame(failing.flattened, failing.getFlattenedSolution());
	}

	@Test
	@DisplayName("whether the flattened solution is loaded is asked to the flattened solution")
	void flattenedSolutionLoaded()
	{
		assertFalse(model.isFlattenedSolutionLoaded());

		model.getFlattenedSolution();
		assertFalse(model.isFlattenedSolutionLoaded());

		when(model.flattened.isMainSolutionLoaded()).thenReturn(Boolean.TRUE);
		assertTrue(model.isFlattenedSolutionLoaded());
	}

	@Test
	@DisplayName("an update of an unchanged active solution reloads it, a forced one or a changed one closes and loads it again")
	void updateFlattenedSolution() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		model.setActive(main);
		model.getFlattenedSolution();
		Solution mainSolution = main.getSolution();
		when(model.flattened.getSolution()).thenReturn(mainSolution);

		model.update(false);
		verify(model.flattened).reload();
		verify(model.flattened, never()).close(any());

		model.update(true);
		verify(model.flattened).close(null);
		verify(model.flattened, times(2)).setSolution(eq(main.getSolution().getSolutionMetaData()), any(Boolean.class), eq(true), any(IActiveSolutionHandler.class));

		Solution otherSolution = mock(Solution.class);
		when(model.flattened.getSolution()).thenReturn(otherSolution);
		model.update(false);
		verify(model.flattened, times(2)).close(null);
	}

	@Test
	@DisplayName("updating before the flattened solution exists does nothing")
	void updateWithoutFlattenedSolution()
	{
		model.update(true);

		verify(model.flattened, never()).close(any());
	}

	@Test
	@DisplayName("the active solution handler is created once and reads from the developer repository")
	void activeSolutionHandler()
	{
		IRepository repository = mock(IRepository.class, Mockito.withSettings().extraInterfaces(com.servoy.j2db.persistence.IDeveloperRepository.class));
		when(server.getDeveloperRepository()).thenReturn((com.servoy.j2db.persistence.IDeveloperRepository)repository);

		IActiveSolutionHandler handler = model.getActiveSolutionHandler();

		assertSame(handler, model.getActiveSolutionHandler());
		assertSame(repository, ((com.servoy.j2db.AbstractActiveSolutionHandler)handler).getRepository());
	}

	@Test
	@DisplayName("a solution is active when it is the main solution, a module, a module named by a module, or a developer project of the active solution")
	void solutionActive() throws Exception
	{
		assertFalse(model.isSolutionActive("main"));

		ServoyProject main = servoyProject("main", "hook1");
		ServoyDeveloperProject developer = mock(ServoyDeveloperProject.class);
		IProject developerProject = project("devproject", true);
		when(developer.getProject()).thenReturn(developerProject);
		when(main.getDeveloperProjects()).thenReturn(List.of(developer));
		model.setActive(main);
		when(model.flattened.getName()).thenReturn("main");
		Solution mainSolution = main.getSolution();
		when(model.flattened.getSolution()).thenReturn(mainSolution);
		Solution module = mock(Solution.class);
		when(module.getName()).thenReturn("m1");
		when(module.getModulesNames()).thenReturn("submodule");
		flattenedModules(module);

		assertTrue(model.isSolutionActive("main"));
		assertTrue(model.isSolutionActive("m1"));
		assertTrue(model.isSolutionActive("hook1"));
		assertTrue(model.isSolutionActive("submodule"));
		assertTrue(model.isSolutionActive("devproject"));
		assertFalse(model.isSolutionActive("other"));
	}

	@Test
	@DisplayName("a flattened solution without modules makes only the main solution active")
	void solutionActiveWithoutModules() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		model.setActive(main);
		when(model.flattened.getName()).thenReturn("main");
		when(model.flattened.getModules()).thenReturn(null);

		assertTrue(model.isSolutionActive("main"));
		assertFalse(model.isSolutionActive("m1"));
	}

	@Test
	@DisplayName("a solution should be a module when one of the modules of the active solution lists it, even when it is not loaded")
	void shouldBeModule() throws Exception
	{
		assertFalse(model.shouldBeModuleOfActiveSolution("m1"));

		ServoyProject main = servoyProject("main", "m1,m2");
		ServoyProject noSolution = servoyProject("loading", "m3");
		when(noSolution.getSolution()).thenReturn(null);
		workspaceHas(main.getProject(), noSolution.getProject());
		model.setActive(main);
		flattenedModules();

		assertTrue(model.shouldBeModuleOfActiveSolution("m1"));
		assertTrue(model.shouldBeModuleOfActiveSolution("m2"));
		assertFalse(model.shouldBeModuleOfActiveSolution("m3"));
	}

	@Test
	@DisplayName("a build removes the builder markers and builds the active modules and the resources project")
	void buildActiveProjects() throws Exception
	{
		ServoyProject main = servoyProject("main", "m1");
		ServoyProject m1 = servoyProject("m1", null);
		workspaceHas(main.getProject(), m1.getProject());
		model.setActive(main);
		Solution moduleSolution = m1.getSolution();
		flattenedModules(moduleSolution);
		ServoyResourcesProject activeResources = mock(ServoyResourcesProject.class);
		IProject resourcesProject = project("resources", true);
		when(activeResources.getProject()).thenReturn(resourcesProject);
		model.setActiveResources(activeResources);

		try (MockedStatic<ServoyBuilder> builder = Mockito.mockStatic(ServoyBuilder.class))
		{
			model.buildActiveProjects(mock(IProgressMonitor.class));

			builder.verify(ServoyBuilder::deleteAllBuilderMarkers);
		}

		verify(m1.getProject()).build(eq(IncrementalProjectBuilder.FULL_BUILD), any(IProgressMonitor.class));
		verify(main.getProject()).build(eq(IncrementalProjectBuilder.FULL_BUILD), any(IProgressMonitor.class));
		verify(resourcesProject).build(eq(IncrementalProjectBuilder.FULL_BUILD), any(IProgressMonitor.class));
	}

	@Test
	@DisplayName("a build of only the servoy builder does not touch the resources project and names the builder")
	void buildOnlyServoyBuilder() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		workspaceHas(main.getProject());
		model.setActive(main);
		flattenedModules();

		try (MockedStatic<ServoyBuilder> builder = Mockito.mockStatic(ServoyBuilder.class))
		{
			model.buildActiveProjects(mock(IProgressMonitor.class), true);
		}

		verify(main.getProject()).build(eq(IncrementalProjectBuilder.FULL_BUILD), eq(ServoyBuilder.BUILDER_ID), eq(null), any(IProgressMonitor.class));
	}

	@Test
	@DisplayName("a build that fails is only logged")
	void buildFails() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		workspaceHas(main.getProject());
		model.setActive(main);
		flattenedModules();
		IProject mainProject = main.getProject();
		doThrow(new CoreException(Status.error("build failed"))).when(mainProject).build(anyInt(), any(IProgressMonitor.class));

		try (MockedStatic<ServoyBuilder> builder = Mockito.mockStatic(ServoyBuilder.class))
		{
			model.buildActiveProjects(mock(IProgressMonitor.class));
		}

		verify(main.getProject()).build(anyInt(), any(IProgressMonitor.class));
	}

	@Test
	@DisplayName("the data model manager and package manager are those that were set up, and a disposed model drops its package manager")
	void managers()
	{
		DataModelManager manager = mock(DataModelManager.class);
		model.setDataModelManager(manager);
		assertSame(manager, model.getDataModelManager());

		assertNull(model.getNGPackageManager());
		model.initPackages();
		assertSame(model.packageManager, model.getNGPackageManager());

		model.dispose();

		verify(model.packageManager).dispose();
		assertNull(model.getNGPackageManager());
		model.dispose();
		verify(model.packageManager, times(1)).dispose();
	}

	@Test
	@DisplayName("an in memory table is found in the active project, else in its modules")
	void inMemoryTables() throws Exception
	{
		ServoyProject main = servoyProject("main", "m1");
		ServoyProject m1 = servoyProject("m1", null);
		workspaceHas(main.getProject(), m1.getProject());
		MemServer mainServer = mock(MemServer.class);
		MemServer moduleServer = mock(MemServer.class);
		when(main.getMemServer()).thenReturn(mainServer);
		when(m1.getMemServer()).thenReturn(moduleServer);
		MemTable inMain = mock(MemTable.class);
		MemTable inModule = mock(MemTable.class);
		when(mainServer.getTable("inmain")).thenReturn(inMain);
		when(moduleServer.getTable("inmodule")).thenReturn(inModule);
		when(inMain.getParent()).thenReturn(mainServer);
		when(inModule.getParent()).thenReturn(moduleServer);
		model.setActive(main);
		flattenedModules(m1.getSolution());
		IDataSourceManager dataSources = model.getDataSourceManager();

		assertSame(inMain, dataSources.getDataSource("mem:inmain"));
		assertSame(inModule, dataSources.getDataSource("mem:inmodule"));
		assertNull(dataSources.getDataSource("mem:unknown"));
		assertSame(mainServer, model.getMemServer("inmain"));
		assertSame(moduleServer, model.getMemServer("inmodule"));
		assertNull(model.getMemServer("unknown"));
	}

	@Test
	@DisplayName("a failing in memory lookup gives no table")
	void inMemoryTableLookupFails() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		MemServer mainServer = mock(MemServer.class);
		when(main.getMemServer()).thenReturn(mainServer);
		when(mainServer.getTable("broken")).thenThrow(new RepositoryException("broken"));
		model.setActive(main);
		flattenedModules();

		assertNull(model.getDataSourceManager().getDataSource("mem:broken"));
	}

	@Test
	@DisplayName("a view table is found in the active project, else in its modules")
	void viewTables() throws Exception
	{
		ServoyProject main = servoyProject("main", "m1");
		ServoyProject m1 = servoyProject("m1", null);
		workspaceHas(main.getProject(), m1.getProject());
		ViewFoundsetsServer mainViews = mock(ViewFoundsetsServer.class);
		ViewFoundsetsServer moduleViews = mock(ViewFoundsetsServer.class);
		when(main.getViewFoundsetsServer()).thenReturn(mainViews);
		when(m1.getViewFoundsetsServer()).thenReturn(moduleViews);
		ViewFoundsetTable inMain = mock(ViewFoundsetTable.class);
		ViewFoundsetTable inModule = mock(ViewFoundsetTable.class);
		when(mainViews.getTable("mainview")).thenReturn(inMain);
		when(moduleViews.getTable("moduleview")).thenReturn(inModule);
		model.setActive(main);
		flattenedModules(m1.getSolution());
		IDataSourceManager dataSources = model.getDataSourceManager();

		assertSame(inMain, dataSources.getDataSource("view:mainview"));
		assertSame(inModule, dataSources.getDataSource("view:moduleview"));
		assertNull(dataSources.getDataSource("view:unknown"));
	}

	@Test
	@DisplayName("the server of a view data source is the view foundsets server of the project that has the view table, else none")
	void viewServer() throws Exception
	{
		ServoyProject main = servoyProject("main", "m1");
		ServoyProject m1 = servoyProject("m1", null);
		workspaceHas(main.getProject(), m1.getProject());
		ViewFoundsetsServer mainViews = mock(ViewFoundsetsServer.class);
		ViewFoundsetsServer moduleViews = mock(ViewFoundsetsServer.class);
		when(main.getViewFoundsetsServer()).thenReturn(mainViews);
		when(m1.getViewFoundsetsServer()).thenReturn(moduleViews);
		ViewFoundsetTable inMain = mock(ViewFoundsetTable.class);
		ViewFoundsetTable inModule = mock(ViewFoundsetTable.class);
		when(mainViews.getTable("mainview")).thenReturn(inMain);
		when(moduleViews.getTable("moduleview")).thenReturn(inModule);
		when(inMain.getParent()).thenReturn(mainViews);
		when(inModule.getParent()).thenReturn(moduleViews);
		model.setActive(main);
		flattenedModules(m1.getSolution());
		IDataSourceManager dataSources = model.getDataSourceManager();

		assertSame(mainViews, dataSources.getServer("view:mainview"));
		assertSame(moduleViews, dataSources.getServer("view:moduleview"));
		assertNull(dataSources.getServer("view:unknown"));
	}

	@Test
	@DisplayName("a failing view lookup gives no table")
	void viewTableLookupFails() throws Exception
	{
		ServoyProject main = servoyProject("main", null);
		ViewFoundsetsServer views = mock(ViewFoundsetsServer.class);
		when(main.getViewFoundsetsServer()).thenReturn(views);
		when(views.getTable("broken")).thenThrow(new RepositoryException("broken"));
		model.setActive(main);
		flattenedModules();

		assertNull(model.getDataSourceManager().getDataSource("view:broken"));
	}

	@Test
	@DisplayName("a menu data source gives a menu table with the menu name")
	void menuTables()
	{
		ITable table = model.getDataSourceManager().getDataSource("menu:mymenu");

		assertTrue(table instanceof MenuTable);
		assertEquals("mymenu", table.getName());
	}

	@Test
	@DisplayName("a database table is found through the server of its data source")
	void databaseTables() throws Exception
	{
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		when(server.getServerManager()).thenReturn(serverManager);
		IServerInternal dbServer = databaseServer();
		ITable orders = mock(ITable.class);
		doReturn(dbServer).when(serverManager).getServer("srv");
		when(((IServer)dbServer).getTable("orders")).thenReturn(orders);
		IDataSourceManager dataSources = model.getDataSourceManager();

		assertSame(orders, dataSources.getDataSource("db:/srv/orders"));
		assertNull(dataSources.getDataSource("db:/unknown/orders"));
		assertNull(dataSources.getDataSource("nothing"));
		assertNull(dataSources.getDataSource(null));
		assertSame(dbServer, dataSources.getServer("db:/srv/orders"));
		assertNull(dataSources.getServer("db:/unknown/orders"));
		assertNull(dataSources.getServer("nothing"));
	}

	@Test
	@DisplayName("a failing database lookup gives no table and no server")
	void databaseLookupFails() throws Exception
	{
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		when(server.getServerManager()).thenReturn(serverManager);
		IServerInternal dbServer = databaseServer();
		doReturn(dbServer).when(serverManager).getServer("srv");
		when(((IServer)dbServer).getTable("broken")).thenThrow(new RepositoryException("broken"));
		when(serverManager.getServer("failing")).thenThrow(new RuntimeException("no server"));
		IDataSourceManager dataSources = model.getDataSourceManager();

		assertNull(dataSources.getDataSource("db:/srv/broken"));
		assertNull(dataSources.getServer("db:/failing/orders"));
	}

	@Test
	@DisplayName("the server of an in memory data source is the in memory server of the model that is installed")
	void inMemoryServer() throws Exception
	{
		IServerInternal memServer = mock(IServerInternal.class);
		when(installed.getMemServer("inmem")).thenReturn(memServer);
		IDataSourceManager dataSources = model.getDataSourceManager();

		assertSame(memServer, dataSources.getServer("mem:inmem"));

		when(installed.getMemServer("broken")).thenThrow(new RuntimeException("broken"));
		assertNull(dataSources.getServer("mem:broken"));
	}

	@Test
	@DisplayName("a save error is only logged")
	void saveError()
	{
		model.reportSaveError(new Exception("could not save"));
	}
}
