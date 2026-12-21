package com.servoy.eclipse.exporter.apps.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceDescription;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtension;
import org.eclipse.core.runtime.IExtensionPoint;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.eclipse.equinox.app.IApplicationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;

import com.servoy.eclipse.exporter.apps.Activator;
import com.servoy.eclipse.model.IPluginBaseClassLoaderProvider;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.EclipseMessages;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.j2db.Messages;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.server.starter.IServerStarter;

class AbstractWorkspaceExporterTest
{
	static class TestExporter extends AbstractWorkspaceExporter<IArgumentChest>
	{
		IWorkspace workspace;
		IApplicationServerSingleton appServer;
		ExportServoyModel model;
		IArgumentChest config;
		final List<String> events = new ArrayList<>();
		boolean failExport;

		@Override
		protected IArgumentChest createArgumentChest(IApplicationContext context)
		{
			return config;
		}

		@Override
		protected IWorkspace getWorkspace()
		{
			return workspace;
		}

		@Override
		protected IApplicationServerSingleton getApplicationServer()
		{
			return appServer;
		}

		@Override
		protected ExportServoyModel getExportServoyModel()
		{
			return model;
		}

		@Override
		protected void exportActiveSolution(IArgumentChest configuration)
		{
			events.add("export");
		}

		@Override
		protected void afterSolutionActivated(IArgumentChest configuration, String solutionName)
		{
			events.add("activated:" + solutionName);
		}
	}

	private final ByteArrayOutputStream out = new ByteArrayOutputStream();
	private final ByteArrayOutputStream err = new ByteArrayOutputStream();
	private PrintStream originalOut;
	private PrintStream originalErr;
	private Object originalLoader;

	private TestExporter exporter;
	private IWorkspace workspace;
	private IWorkspaceRoot root;
	private ExportServoyModel model;
	private IArgumentChest config;
	private ServoyProject activeProject;
	private IProject moduleProject;
	private IProject resourcesIProject;

	@TempDir
	Path wsDir;

	@BeforeEach
	void setUp() throws Exception
	{
		originalOut = System.out;
		originalErr = System.err;
		System.setOut(new PrintStream(out, true));
		System.setErr(new PrintStream(err, true));
		originalLoader = Messages.customMessageLoader;

		workspace = mock(IWorkspace.class);
		root = mock(IWorkspaceRoot.class);
		IPath rootLocation = mock(IPath.class);
		when(rootLocation.toFile()).thenReturn(wsDir.toFile());
		when(root.getLocation()).thenReturn(rootLocation);
		when(root.getWorkspace()).thenReturn(workspace);
		when(root.getProjects()).thenReturn(new IProject[0]);
		when(workspace.getRoot()).thenReturn(root);

		model = mock(ExportServoyModel.class);
		activeProject = mock(ServoyProject.class);
		moduleProject = mock(IProject.class);
		when(moduleProject.findMarkers(any(), anyBoolean(), anyInt())).thenReturn(new IMarker[0]);
		when(activeProject.getProject()).thenReturn(moduleProject);
		ServoyResourcesProject resourcesProject = mock(ServoyResourcesProject.class);
		resourcesIProject = mock(IProject.class);
		when(resourcesIProject.findMarkers(any(), anyBoolean(), anyInt())).thenReturn(new IMarker[0]);
		when(resourcesProject.getProject()).thenReturn(resourcesIProject);
		when(model.getActiveProject()).thenReturn(activeProject);
		when(model.getActiveResourcesProject()).thenReturn(resourcesProject);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { activeProject });

		config = mock(IArgumentChest.class);
		when(config.getSolutionNames()).thenReturn(new String[] { "sol" });
		when(config.getSolutionNamesAsString()).thenReturn("sol");
		when(config.getHelpMessage()).thenReturn("HELP-TEXT");

		exporter = new TestExporter();
		exporter.workspace = workspace;
		exporter.model = model;
		exporter.config = config;
		exporter.appServer = mock(IApplicationServerSingleton.class);
		exporter.exitCode = AbstractWorkspaceExporter.EXIT_OK;
	}

	@AfterEach
	void tearDown()
	{
		System.setOut(originalOut);
		System.setErr(originalErr);
		Messages.customMessageLoader = (com.servoy.j2db.ICustomMessageLoader)originalLoader;
	}

	private IMarker marker(int severity)
	{
		IMarker m = mock(IMarker.class);
		when(m.getAttribute(IMarker.SEVERITY, IMarker.SEVERITY_INFO)).thenReturn(severity);
		when(m.getAttribute(IMarker.MESSAGE, "Unknown marker message.")).thenReturn("problem text");
		when(m.getAttribute(IMarker.LOCATION, null)).thenReturn("line 3");
		IResource resource = mock(IResource.class);
		IPath path = mock(IPath.class);
		when(path.toOSString()).thenReturn("/res/path");
		when(resource.getLocation()).thenReturn(path);
		when(m.getResource()).thenReturn(resource);
		return m;
	}

	@Test
	void exportRunsAfterActivationAndBuild()
	{
		exporter.checkAndExportSolutions(config);

		assertEquals(List.of("activated:sol", "export"), exporter.events);
		verify(model).initialize("sol");
		verify(model).buildActiveProjects(isNull(), eq(true));
		assertEquals(AbstractWorkspaceExporter.EXIT_OK, exporter.exitCode);
	}

	@Test
	void skipBuildDoesNotBuildButStillExports()
	{
		when(config.skipBuild()).thenReturn(true);
		exporter.verbose = true;

		exporter.checkAndExportSolutions(config);

		verify(model, never()).buildActiveProjects(any(), anyBoolean());
		assertEquals(List.of("activated:sol", "export"), exporter.events);
		assertTrue(out.toString().contains("Servoy build is skipped"));
	}

	@Test
	void multipleSolutionsAreExportedInOrder()
	{
		when(config.getSolutionNames()).thenReturn(new String[] { "a", "b" });

		exporter.checkAndExportSolutions(config);

		assertEquals(List.of("activated:a", "export", "activated:b", "export"), exporter.events);
	}

	@Test
	void solutionThatCannotBeActivatedFailsExport()
	{
		when(model.getActiveProject()).thenReturn(null);

		exporter.checkAndExportSolutions(config);

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.exitCode);
		assertTrue(exporter.events.isEmpty());
		assertTrue(err.toString().contains("It cannot be activated."));
	}

	@Test
	void failedFirstSolutionStopsLaterOnes()
	{
		when(config.getSolutionNames()).thenReturn(new String[] { "a", "b" });
		when(model.getActiveProject()).thenReturn(null);

		exporter.checkAndExportSolutions(config);

		verify(model).initialize("a");
		verify(model, never()).initialize("b");
	}

	@Test
	void stopRequestedDuringInitializeSkipsExport()
	{
		doAnswer(inv -> {
			exporter.mustStop = true;
			return null;
		}).when(model).initialize("sol");

		exporter.checkAndExportSolutions(config);

		assertTrue(exporter.events.isEmpty());
	}

	@Test
	void errorMarkersBlockExport() throws CoreException
	{
		markers(moduleProject, marker(IMarker.SEVERITY_ERROR));

		exporter.checkAndExportSolutions(config);

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.exitCode);
		assertEquals(List.of("activated:sol"), exporter.events);
		assertTrue(out.toString().contains("Found error markers in solution sol"));
		assertTrue(out.toString().contains("-problem text (/res/path : line 3)"));
		assertTrue(err.toString().contains("It has error markers."));
	}

	@Test
	void errorMarkersInResourcesProjectBlockExport() throws CoreException
	{
		markers(resourcesIProject, marker(IMarker.SEVERITY_ERROR));

		exporter.checkAndExportSolutions(config);

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.exitCode);
		assertFalse(exporter.events.contains("export"));
	}

	@Test
	void errorMarkersAreIgnoredWhenRequested() throws CoreException
	{
		when(config.shouldIgnoreBuildErrors()).thenReturn(true);
		markers(moduleProject, marker(IMarker.SEVERITY_ERROR));

		exporter.checkAndExportSolutions(config);

		assertEquals(AbstractWorkspaceExporter.EXIT_OK, exporter.exitCode);
		assertEquals(List.of("activated:sol", "export"), exporter.events);
		assertTrue(out.toString().contains("Ignoring error markers. ('-ie' was used)"));
		assertTrue(out.toString().contains("(use -verbose for more information)"));
	}

	@Test
	void warningMarkersDoNotBlockExportAndAreListedWhenVerbose() throws CoreException
	{
		markers(moduleProject, marker(IMarker.SEVERITY_WARNING));
		exporter.verbose = true;

		exporter.checkAndExportSolutions(config);

		assertEquals(List.of("activated:sol", "export"), exporter.events);
		assertTrue(out.toString().contains("Found warning markers in projects for solution sol"));
		assertTrue(out.toString().contains("-problem text"));
	}

	@Test
	void markerLookupFailureIsReported() throws CoreException
	{
		when(moduleProject.findMarkers(any(), anyBoolean(), anyInt())).thenThrow(new CoreException(Status.error("boom")));

		exporter.checkAndExportSolutions(config);

		assertTrue(err.toString().contains("Marker check encountered a problem."));
		assertTrue(exporter.events.contains("export"));
	}

	@Test
	void newProjectInWorkspaceRootIsCreatedOpenedAndRemovedAfterwards() throws Exception
	{
		Path projDir = Files.createDirectory(wsDir.resolve("proj"));
		Files.writeString(projDir.resolve(".project"), "x");
		IProjectDescription pd = mock(IProjectDescription.class);
		when(pd.getName()).thenReturn("proj");
		when(workspace.loadProjectDescription(any(IPath.class))).thenReturn(pd);
		IProject p = mock(IProject.class);
		when(p.getName()).thenReturn("proj");
		when(root.getProject("proj")).thenReturn(p);

		exporter.checkAndExportSolutions(config);

		verify(p).create(eq(pd), any());
		verify(p).open(null);
		verify(p).delete(false, true, null);
		assertEquals(List.of("activated:sol", "export"), exporter.events);
	}

	@Test
	void existingClosedProjectIsOpenedAndClosedAgain() throws Exception
	{
		Path projDir = Files.createDirectory(wsDir.resolve("proj"));
		Files.writeString(projDir.resolve(".project"), "x");
		IProjectDescription pd = mock(IProjectDescription.class);
		when(pd.getName()).thenReturn("proj");
		when(workspace.loadProjectDescription(any(IPath.class))).thenReturn(pd);
		IProject p = mock(IProject.class);
		when(p.exists()).thenReturn(true);
		IPath location = mock(IPath.class);
		when(location.toFile()).thenReturn(projDir.toFile());
		when(p.getLocation()).thenReturn(location);
		when(root.getProject("proj")).thenReturn(p);

		exporter.checkAndExportSolutions(config);

		verify(p).open(null);
		verify(p).close(null);
		verify(p, never()).delete(anyBoolean(), anyBoolean(), any());
	}

	@Test
	void existingClosedProjectFromOtherLocationIsReported() throws Exception
	{
		Path projDir = Files.createDirectory(wsDir.resolve("proj"));
		Files.writeString(projDir.resolve(".project"), "x");
		IProjectDescription pd = mock(IProjectDescription.class);
		when(pd.getName()).thenReturn("proj");
		when(workspace.loadProjectDescription(any(IPath.class))).thenReturn(pd);
		IProject p = mock(IProject.class);
		when(p.exists()).thenReturn(true);
		IPath location = mock(IPath.class);
		when(location.toFile()).thenReturn(new File("elsewhere"));
		when(p.getLocation()).thenReturn(location);
		when(root.getProject("proj")).thenReturn(p);

		exporter.checkAndExportSolutions(config);

		assertTrue(err.toString().contains("Cannot use project in alternate location"));
	}

	@Test
	void aggregateWorkspaceLinksProjectsFoundInSubfolders() throws Exception
	{
		when(config.shouldAggregateWorkspace()).thenReturn(true);
		Path sub = Files.createDirectory(wsDir.resolve("sub"));
		Path projDir = Files.createDirectory(sub.resolve("linked"));
		Files.writeString(projDir.resolve(".project"), "x");
		IProjectDescription pd = mock(IProjectDescription.class);
		when(pd.getName()).thenReturn("linked");
		when(workspace.loadProjectDescription(any(IPath.class))).thenReturn(pd);
		IProjectDescription linkDescription = mock(IProjectDescription.class);
		when(workspace.newProjectDescription("linked")).thenReturn(linkDescription);
		IProject p = mock(IProject.class);
		when(p.getName()).thenReturn("linked");
		when(root.getProject("linked")).thenReturn(p);

		exporter.checkAndExportSolutions(config);

		verify(linkDescription).setLocationURI(projDir.toFile().toURI());
		verify(p).create(linkDescription, null);
		verify(p).delete(false, true, null);
	}

	@Test
	void projectOpenFailureIsReported() throws Exception
	{
		Path projDir = Files.createDirectory(wsDir.resolve("proj"));
		Files.writeString(projDir.resolve(".project"), "x");
		IProjectDescription pd = mock(IProjectDescription.class);
		when(pd.getName()).thenReturn("proj");
		when(workspace.loadProjectDescription(any(IPath.class))).thenReturn(pd);
		IProject p = mock(IProject.class);
		when(p.getName()).thenReturn("proj");
		doThrow(new CoreException(Status.error("no"))).when(p).open(null);
		when(root.getProject("proj")).thenReturn(p);

		exporter.checkAndExportSolutions(config);

		assertTrue(err.toString().contains("Cannot import and open project 'proj'"));
	}

	@Test
	void cleanupFailuresAreReported() throws Exception
	{
		Path projDir = Files.createDirectory(wsDir.resolve("proj"));
		Files.writeString(projDir.resolve(".project"), "x");
		IProjectDescription pd = mock(IProjectDescription.class);
		when(pd.getName()).thenReturn("proj");
		when(workspace.loadProjectDescription(any(IPath.class))).thenReturn(pd);
		IProject p = mock(IProject.class);
		when(p.getName()).thenReturn("proj");
		doThrow(new CoreException(Status.error("no"))).when(p).delete(false, true, null);
		when(root.getProject("proj")).thenReturn(p);

		exporter.checkAndExportSolutions(config);

		assertTrue(err.toString().contains("Cannot remove project (not content) 'proj' from workspace"));
	}

	@Test
	void refreshFailureIsReported() throws Exception
	{
		IProject open = mock(IProject.class);
		when(open.isOpen()).thenReturn(true);
		when(open.exists()).thenReturn(true);
		doThrow(new CoreException(Status.error("no"))).when(open).refreshLocal(IResource.DEPTH_INFINITE, null);
		when(root.getProjects()).thenReturn(new IProject[] { open });

		exporter.checkAndExportSolutions(config);

		assertTrue(err.toString().contains("Refresh project roots encountered a problem."));
	}

	@Test
	void stopWithoutRunningExportReturnsAfterFinish()
	{
		try (MockedStatic<Activator> activator = mockStatic(Activator.class); MockedStatic<ModelUtils> utils = mockStatic(ModelUtils.class))
		{
			activator.when(Activator::getDefault).thenReturn(mock(Activator.class));
			when(config.isInvalid()).thenReturn(true);
			exporter.start(null);
			exporter.stop();
			assertEquals(AbstractWorkspaceExporter.EXIT_STOPPED, exporter.exitCode);
			assertTrue(out.toString().contains("Stopping export..."));
		}
	}

	@Test
	void startWithInvalidArgumentsPrintsHelpAndReturnsInvalidArgsCode()
	{
		try (MockedStatic<Activator> activator = mockStatic(Activator.class); MockedStatic<ModelUtils> utils = mockStatic(ModelUtils.class))
		{
			Activator a = mock(Activator.class);
			activator.when(Activator::getDefault).thenReturn(a);
			when(config.isInvalid()).thenReturn(true);

			Object result = exporter.start(null);

			assertEquals(AbstractWorkspaceExporter.EXIT_INVALID_ARGS, result);
			assertTrue(err.toString().contains("HELP-TEXT"));
			verify(a).addBundleStopListener(exporter);
			utils.verify(() -> ModelUtils.setUIDisabled(true));
		}
	}

	@Test
	void startWithHelpRequestPrintsHelpAndFinishesOk()
	{
		try (MockedStatic<Activator> activator = mockStatic(Activator.class); MockedStatic<ModelUtils> utils = mockStatic(ModelUtils.class))
		{
			activator.when(Activator::getDefault).thenReturn(mock(Activator.class));
			when(config.mustShowHelp()).thenReturn(true);

			Object result = exporter.start(null);

			assertEquals(AbstractWorkspaceExporter.EXIT_OK, result);
			assertTrue(out.toString().contains("HELP-TEXT"));
			assertTrue(out.toString().contains("Export DONE."));
		}
	}

	private void markers(IProject project, IMarker... found) throws CoreException
	{
		when(project.findMarkers(any(), anyBoolean(), anyInt())).thenReturn(found);
	}

	private void stubActivator(MockedStatic<Activator> activator, IServerStarter starter)
	{
		Activator a = activatorWithServerStarter(starter);
		activator.when(Activator::getDefault).thenReturn(a);
	}

	private Activator activatorWithServerStarter(IServerStarter starter)
	{
		Activator a = mock(Activator.class);
		Bundle bundle = mock(Bundle.class);
		BundleContext bc = mock(BundleContext.class);
		@SuppressWarnings("unchecked")
		ServiceReference<IServerStarter> ref = mock(ServiceReference.class);
		when(a.getBundle()).thenReturn(bundle);
		when(bundle.getBundleContext()).thenReturn(bc);
		if (starter != null)
		{
			when(bc.getServiceReference(IServerStarter.class)).thenReturn(ref);
			when(bc.getService(ref)).thenReturn(starter);
		}
		return a;
	}

	@Test
	void startFailsWhenServerStarterIsMissing()
	{
		try (MockedStatic<Activator> activator = mockStatic(Activator.class); MockedStatic<ModelUtils> utils = mockStatic(ModelUtils.class))
		{
			stubActivator(activator, null);

			Object result = exporter.start(null);

			assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, result);
			assertTrue(err.toString().contains("missing app. server starter extension"));
			verify(exporter.appServer).doNativeShutdown();
		}
	}

	@Test
	void startFailsWhenIncorrectAppServerDirAndNoStarter()
	{
		try (MockedStatic<Activator> activator = mockStatic(Activator.class); MockedStatic<ModelUtils> utils = mockStatic(ModelUtils.class))
		{
			stubActivator(activator, null);
			when(config.getAppServerDir()).thenReturn(wsDir.resolve("missing").toString());

			exporter.start(null);

			assertTrue(err.toString().contains("Incorrect value for application server location."));
			assertTrue(err.toString().contains("does not exist."));
		}
	}

	@Test
	void startFailsWhenNoClassLoaderProviderExtension()
	{
		IServerStarter starter = mock(IServerStarter.class);
		IExtensionRegistry registry = mock(IExtensionRegistry.class);
		IExtensionPoint point = mock(IExtensionPoint.class);
		when(registry.getExtensionPoint(IPluginBaseClassLoaderProvider.EXTENSION_ID)).thenReturn(point);
		when(point.getExtensions()).thenReturn(new IExtension[0]);
		try (MockedStatic<Activator> activator = mockStatic(Activator.class);
			MockedStatic<ModelUtils> utils = mockStatic(ModelUtils.class);
			MockedStatic<Platform> platform = mockStatic(Platform.class);
			MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			stubActivator(activator, starter);
			platform.when(Platform::getExtensionRegistry).thenReturn(registry);

			Object result = exporter.start(null);

			assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, result);
			assertTrue(err.toString().contains("Cannot initialize app. server."));
			finder.verify(() -> ServoyModelFinder.initializeServoyModelProvider("exporter"));
		}
	}

	private Object startFullSuccessFlow(boolean autoBuilding, CoreException setDescriptionFailure) throws Exception
	{
		IServerStarter starter = mock(IServerStarter.class);
		IExtensionRegistry registry = mock(IExtensionRegistry.class);
		IExtensionPoint point = mock(IExtensionPoint.class);
		IExtension extension = mock(IExtension.class);
		IConfigurationElement element = mock(IConfigurationElement.class);
		IPluginBaseClassLoaderProvider provider = mock(IPluginBaseClassLoaderProvider.class);
		ClassLoader loader = getClass().getClassLoader();
		when(provider.getClassLoader()).thenReturn(loader);
		when(element.createExecutableExtension("class")).thenReturn(provider);
		when(extension.getConfigurationElements()).thenReturn(new IConfigurationElement[] { element });
		when(point.getExtensions()).thenReturn(new IExtension[] { extension });
		when(registry.getExtensionPoint(IPluginBaseClassLoaderProvider.EXTENSION_ID)).thenReturn(point);
		when(workspace.isAutoBuilding()).thenReturn(autoBuilding);
		IWorkspaceDescription description = mock(IWorkspaceDescription.class);
		when(workspace.getDescription()).thenReturn(description);
		if (setDescriptionFailure != null) doThrow(setDescriptionFailure).when(workspace).setDescription(description);
		when(config.isVerbose()).thenReturn(true);
		when(config.shouldExportUsingDbiFileInfoOnly()).thenReturn(false);
		IServoyModel finderModel = mock(IServoyModel.class);
		try (MockedStatic<Activator> activator = mockStatic(Activator.class);
			MockedStatic<ModelUtils> utils = mockStatic(ModelUtils.class);
			MockedStatic<Platform> platform = mockStatic(Platform.class);
			MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class);
			MockedConstruction<EclipseMessages> messages = mockConstruction(EclipseMessages.class))
		{
			stubActivator(activator, starter);
			platform.when(Platform::getExtensionRegistry).thenReturn(registry);
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(finderModel);

			Object result = exporter.start(null);

			verify(starter).setBaseClassloader(loader);
			verify(starter).init();
			verify(starter).start(true);
			if (autoBuilding) verify(description).setAutoBuilding(false);
			verify(exporter.appServer).doNativeShutdown();
			verify(workspace).save(true, null);
			return result;
		}
	}

	@Test
	void startRunsFullExportFlow() throws Exception
	{
		Object result = startFullSuccessFlow(false, null);

		assertEquals(AbstractWorkspaceExporter.EXIT_OK, result);
		assertEquals(List.of("activated:sol", "export"), exporter.events);
		assertTrue(out.toString().contains("Export DONE."));
	}

	@Test
	void startDisablesAutoBuildBeforeExport() throws Exception
	{
		Object result = startFullSuccessFlow(true, null);

		assertEquals(AbstractWorkspaceExporter.EXIT_OK, result);
		assertTrue(out.toString().contains("Temporarily disabling auto-build."));
		assertEquals(List.of("activated:sol", "export"), exporter.events);
	}

	@Test
	void startDoesNotExportWhenAutoBuildCannotBeDisabled() throws Exception
	{
		Object result = startFullSuccessFlow(true, new CoreException(Status.error("no")));

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, result);
		assertTrue(exporter.events.isEmpty());
		assertTrue(err.toString().contains("unable to turn off auto-build"));
	}

	@Test
	void startStillShutsDownWhenWorkspaceSaveFails() throws Exception
	{
		doThrow(new CoreException(new Status(IStatus.ERROR, "x", "no"))).when(workspace).save(true, null);

		Object result = startFullSuccessFlow(false, null);

		assertEquals(AbstractWorkspaceExporter.EXIT_OK, result);
	}

	@Test
	void outputMarkerWithoutLocationOmitsLocation()
	{
		IMarker m = marker(IMarker.SEVERITY_ERROR);
		when(m.getAttribute(IMarker.LOCATION, null)).thenReturn(null);

		exporter.outputMarker(m, false);

		assertTrue(out.toString().contains("-problem text (/res/path)"));
	}

	@Test
	void outputMarkerExtraIsSilentWhenNotVerbose()
	{
		exporter.outputMarker(marker(IMarker.SEVERITY_ERROR), true);

		assertEquals("", out.toString());
	}
}
