package com.servoy.eclipse.exporter.mobile.action;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.Command;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.Status;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.ILaunchConfigurationType;
import org.eclipse.debug.core.ILaunchConfigurationWorkingCopy;
import org.eclipse.debug.core.ILaunchManager;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.browser.IWebBrowser;
import org.eclipse.ui.commands.ICommandService;
import org.eclipse.ui.internal.browser.BrowserManager;
import org.eclipse.ui.internal.browser.IBrowserDescriptor;
import org.eclipse.ui.internal.browser.IBrowserExt;
import org.eclipse.ui.internal.browser.WebBrowserUIPlugin;
import org.eclipse.ui.internal.services.IWorkbenchLocationService;
import org.eclipse.ui.menus.CommandContributionItem;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.eclipse.ui.services.IServiceLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.exporter.mobile.Activator;
import com.servoy.eclipse.exporter.mobile.launch.IMobileLaunchConstants;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;

/**
 * The mobile client launch menu with the debug plugin's launch manager, the application server, the browser manager and the Servoy model
 * mocked. The menu items are built with a mocked service locator whose command service knows the start mobile client command, so no
 * workbench or display is needed.
 */
@SuppressWarnings("restriction")
class StartMobileClientContributionTest
{
	private static final String TYPE_ID = IMobileLaunchConstants.LAUNCH_CONFIGURATION_TYPE_ID;
	private static final String RUN_NAME = "Run mobile client - sol";
	private static final String DEBUG_NAME = "Run mobile client - sol and activate service solution (for debug)";

	private final List<AutoCloseable> statics = new ArrayList<>();
	private final ILaunchManager manager = mock(ILaunchManager.class);
	private final ILaunchConfigurationType type = mock(ILaunchConfigurationType.class);
	private final IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
	private final BrowserManager browserManager = mock(BrowserManager.class);
	private final List<IBrowserDescriptor> browsers = new ArrayList<>();
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final Set<String> existingNames = new HashSet<>();
	private final List<ILaunchConfigurationWorkingCopy> workingCopies = new ArrayList<>();
	private ILaunchConfiguration[] configurations = new ILaunchConfiguration[0];
	private MockedStatic<WebBrowserUIPlugin> browserPlugin;
	private MockedStatic<AbstractUIPlugin> uiPlugin;

	@BeforeEach
	void setUp() throws CoreException
	{
		MockedStatic<DebugPlugin> debug = open(mockStatic(DebugPlugin.class));
		DebugPlugin debugPlugin = mock(DebugPlugin.class);
		debug.when(DebugPlugin::getDefault).thenReturn(debugPlugin);
		doReturn(manager).when(debugPlugin).getLaunchManager();
		doReturn(type).when(manager).getLaunchConfigurationType(TYPE_ID);
		doAnswer(invocation -> configurations).when(manager).getLaunchConfigurations(type);
		doAnswer(invocation -> Boolean.valueOf(existingNames.contains(invocation.getArgument(0)))).when(manager).isExistingLaunchConfigurationName(
			anyString());
		doAnswer(invocation -> workingCopy(invocation.getArgument(1))).when(type).newInstance(nullable(org.eclipse.core.resources.IContainer.class),
			anyString());
		MockedStatic<ApplicationServerRegistry> registry = open(mockStatic(ApplicationServerRegistry.class));
		registry.when(ApplicationServerRegistry::get).thenReturn(appServer);
		doReturn(Integer.valueOf(8183)).when(appServer).getWebServerPort();
		MockedStatic<BrowserManager> browserManagers = open(mockStatic(BrowserManager.class));
		browserManagers.when(BrowserManager::getInstance).thenReturn(browserManager);
		doReturn(browsers).when(browserManager).getWebBrowsers();
		browserPlugin = open(mockStatic(WebBrowserUIPlugin.class));
		uiPlugin = open(mockStatic(AbstractUIPlugin.class));
		ServoyModelManager.setModelForTests(model);
	}

	@AfterEach
	void tearDown() throws Exception
	{
		ServoyModelManager.setModelForTests(null);
		for (int i = statics.size() - 1; i >= 0; i--)
		{
			statics.get(i).close();
		}
	}

	private <T extends AutoCloseable> T open(T mock)
	{
		statics.add(mock);
		return mock;
	}

	private ILaunchConfigurationWorkingCopy workingCopy(String name) throws CoreException
	{
		ILaunchConfigurationWorkingCopy copy = mock(ILaunchConfigurationWorkingCopy.class);
		doReturn(name).when(copy).getName();
		ILaunchConfiguration saved = config(name, "sol", null);
		doReturn(saved).when(copy).doSave();
		workingCopies.add(copy);
		return copy;
	}

	private static ILaunchConfiguration config(String name, String solution, String nodebug) throws CoreException
	{
		ILaunchConfiguration config = mock(ILaunchConfiguration.class);
		doReturn(name).when(config).getName();
		doReturn(solution == null ? "" : solution).when(config).getAttribute(IMobileLaunchConstants.SOLUTION_NAME, "");
		doReturn(nodebug == null ? "true" : nodebug).when(config).getAttribute(IMobileLaunchConstants.NODEBUG, "true");
		return config;
	}

	private static ServoyProject project(String solutionName, int solutionType)
	{
		ServoyProject project = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		doReturn(solutionName).when(solution).getName();
		doReturn(Integer.valueOf(solutionType)).when(solution).getSolutionType();
		doReturn(solution).when(project).getSolution();
		SolutionMetaData metaData = mock(SolutionMetaData.class);
		doReturn(solutionName).when(metaData).getName();
		doReturn(metaData).when(project).getSolutionMetaData();
		return project;
	}

	private void chromeIsConfigured()
	{
		IBrowserDescriptor chrome = mock(IBrowserDescriptor.class);
		doReturn("Chrome").when(chrome).getName();
		doReturn("/usr/bin/chrome").when(chrome).getLocation();
		browsers.add(chrome);
		IBrowserExt ext = mock(IBrowserExt.class);
		doReturn("org.eclipse.ui.browser.chrome").when(ext).getId();
		doReturn(mock(IWebBrowser.class)).when(ext).createBrowser("org.eclipse.ui.browser.chrome", "/usr/bin/chrome", null);
		browserPlugin.when(() -> WebBrowserUIPlugin.findBrowsers("/usr/bin/chrome")).thenReturn(ext);
	}

	@Nested
	class DefaultConfigName
	{
		@Test
		void nodebugNameRunsTheSolution()
		{
			assertEquals(RUN_NAME, StartMobileClientContribution.getDefaultConfigName("sol", TYPE_ID, true));
		}

		@Test
		void debugNameActivatesTheServiceSolution()
		{
			assertEquals(DEBUG_NAME, StartMobileClientContribution.getDefaultConfigName("sol", TYPE_ID, false));
		}

		@ParameterizedTest
		@CsvSource({ "'Run mobile client - sol', true, true", "'Run mobile client - sol_2', true, true", "'Run mobile client - sol_', true, true", "'Run mobile client - sol_x', true, false", "'Run mobile client - sol copy', true, false", "'Run mobile client - other', true, false", "'Run mobile client - sol and activate service solution (for debug)', false, true", "'Run mobile client - sol and activate service solution (for debug)_7', false, true", "'Run mobile client - sol', false, false" })
		void defaultNameIsTheExactNameOrTheNameWithANumberSuffix(String name, boolean nodebug, boolean expected) throws CoreException
		{
			ILaunchConfiguration config = config(name, "sol", nodebug ? "true" : "false");

			assertEquals(Boolean.valueOf(expected), Boolean.valueOf(StartMobileClientContribution.isDefaultConfigName(config, TYPE_ID, "sol")));
		}
	}

	@Nested
	class CreateDefaultLaunchConfig
	{
		@Test
		void setsEveryAttributeWithChromeWhenChromeIsConfigured() throws CoreException
		{
			chromeIsConfigured();

			ILaunchConfiguration saved = StartMobileClientContribution.createDefaultLaunchConfig(project("sol", SolutionMetaData.MOBILE), true, TYPE_ID);

			ILaunchConfigurationWorkingCopy copy = workingCopies.get(0);
			assertAll(() -> assertEquals(RUN_NAME, copy.getName()), () -> assertEquals(RUN_NAME, saved.getName()));
			verify(copy).setAttribute(IMobileLaunchConstants.SOLUTION_NAME, "sol");
			verify(copy).setAttribute(IMobileLaunchConstants.SERVER_URL, "http://localhost:8183");
			verify(copy).setAttribute(IMobileLaunchConstants.SERVICE_SOLUTION, "sol_service");
			verify(copy).setAttribute(IMobileLaunchConstants.APPLICATION_URL, "http://localhost:8183/sol/index.html");
			verify(copy).setAttribute(IMobileLaunchConstants.COMPANY_NAME, "");
			verify(copy).setAttribute(IMobileLaunchConstants.LICENSE_CODE, "");
			verify(copy).setAttribute(IMobileLaunchConstants.BROWSER_ID, "org.eclipse.ui.browser.chrome");
			verify(copy).setAttribute(IMobileLaunchConstants.NODEBUG, "true");
		}

		@Test
		void usesTheDefaultBrowserWithoutChromeAndMarksDebugConfigs() throws CoreException
		{
			StartMobileClientContribution.createDefaultLaunchConfig(project("sol", SolutionMetaData.MOBILE), false, TYPE_ID);

			ILaunchConfigurationWorkingCopy copy = workingCopies.get(0);
			assertEquals(DEBUG_NAME, copy.getName());
			verify(copy).setAttribute(IMobileLaunchConstants.BROWSER_ID, "default");
			verify(copy).setAttribute(IMobileLaunchConstants.NODEBUG, "false");
		}

		@Test
		void takenNameGetsANewUnusedNameBasedOnTheDefault() throws CoreException
		{
			existingNames.add(RUN_NAME);
			existingNames.add(RUN_NAME + " _1");

			StartMobileClientContribution.createDefaultLaunchConfig(project("sol", SolutionMetaData.MOBILE), true, TYPE_ID);

			assertEquals(RUN_NAME + " _2", workingCopies.get(0).getName());
		}
	}

	@Nested
	class LaunchConfigsForProject
	{
		@Test
		void noProjectHasNoConfigs()
		{
			assertEquals(0, StartMobileClientContribution.getLaunchConfigsForProject(null, true, TYPE_ID).length);
		}

		@Test
		void nonMobileSolutionHasNoConfigs()
		{
			assertEquals(0, StartMobileClientContribution.getLaunchConfigsForProject(project("sol", SolutionMetaData.NG_CLIENT_ONLY), true, TYPE_ID).length);
			verify(manager, never()).getLaunchConfigurationType(anyString());
		}

		@Test
		void existingDefaultConfigsOfTheSolutionAreReturnedNodebugFirst() throws CoreException
		{
			ILaunchConfiguration debug = config(DEBUG_NAME, "sol", "false");
			ILaunchConfiguration run = config(RUN_NAME, "sol", "true");
			ILaunchConfiguration otherSolution = config("Run mobile client - other", "other", "true");
			configurations = new ILaunchConfiguration[] { debug, otherSolution, run };

			ILaunchConfiguration[] result = StartMobileClientContribution.getLaunchConfigsForProject(project("sol", SolutionMetaData.MOBILE), true, TYPE_ID);

			assertArrayEquals(new ILaunchConfiguration[] { run, debug }, result);
			assertTrue(workingCopies.isEmpty(), "nothing created");
		}

		@Test
		void missingDefaultConfigsAreCreated() throws CoreException
		{
			ILaunchConfiguration run = config(RUN_NAME, "sol", "true");
			configurations = new ILaunchConfiguration[] { run };

			ILaunchConfiguration[] result = StartMobileClientContribution.getLaunchConfigsForProject(project("sol", SolutionMetaData.MOBILE), true, TYPE_ID);

			assertAll(() -> assertEquals(2, result.length), () -> assertSame(run, result[0]), () -> assertEquals(DEBUG_NAME, result[1].getName()),
				() -> assertEquals(1, workingCopies.size()));
		}

		@Test
		void customConfigsAreTheNonDefaultConfigsOfTheSolution() throws CoreException
		{
			ILaunchConfiguration run = config(RUN_NAME, "sol", "true");
			ILaunchConfiguration custom = config("My sol config", "sol", "true");
			ILaunchConfiguration otherSolution = config("Other config", "other", "true");
			configurations = new ILaunchConfiguration[] { run, custom, otherSolution };

			ILaunchConfiguration[] result = StartMobileClientContribution.getLaunchConfigsForProject(project("sol", SolutionMetaData.MOBILE), false, TYPE_ID);

			assertArrayEquals(new ILaunchConfiguration[] { custom }, result);
		}

		@Test
		void launchManagerFailureGivesNoConfigs() throws CoreException
		{
			doThrow(new CoreException(Status.error("no configs"))).when(manager).getLaunchConfigurations(type);

			assertEquals(0, StartMobileClientContribution.getLaunchConfigsForProject(project("sol", SolutionMetaData.MOBILE), true, TYPE_ID).length);
		}
	}

	@Nested
	class ByName
	{
		@BeforeEach
		void solutionWithConfigs() throws CoreException
		{
			ServoyProject project = project("sol", SolutionMetaData.MOBILE);
			doReturn(project).when(model).getServoyProject("sol");
			configurations = new ILaunchConfiguration[] { config(RUN_NAME, "sol", "true"), config(DEBUG_NAME, "sol", "false"), config("Custom", "sol",
				"true") };
		}

		@Test
		void allConfigurationsAreTheDefaultAndTheCustomOnes()
		{
			Collection<ILaunchConfiguration> all = StartMobileClientContribution.getAllLaunchConfigurations("sol");

			assertEquals(List.of(RUN_NAME, DEBUG_NAME, "Custom"), all.stream().map(ILaunchConfiguration::getName).toList());
		}

		@Test
		void configIsFoundByName()
		{
			assertEquals("Custom", StartMobileClientContribution.getLaunchConfigByName("sol", "Custom").getName());
		}

		@Test
		void unknownNameIsNotFound()
		{
			assertNull(StartMobileClientContribution.getLaunchConfigByName("sol", "Missing"));
		}
	}

	@Nested
	class MenuItems
	{
		private final ImageDescriptor mobileIcon = mock(ImageDescriptor.class);
		private final ImageDescriptor jsunitIcon = mock(ImageDescriptor.class);
		private final Command command = mock(Command.class);
		private final Map<Class< ? >, Object> services = new HashMap<>();
		private StartMobileClientContribution contribution;

		@BeforeEach
		void serviceLocator()
		{
			uiPlugin.when(() -> AbstractUIPlugin.imageDescriptorFromPlugin(Activator.PLUGIN_ID, "icons/launch_mobile.png")).thenReturn(mobileIcon);
			uiPlugin.when(() -> AbstractUIPlugin.imageDescriptorFromPlugin(Activator.PLUGIN_ID, "icons/jsunit.png")).thenReturn(jsunitIcon);
			doReturn(Boolean.TRUE).when(command).isDefined();
			ICommandService commandService = mock(ICommandService.class);
			doReturn(command).when(commandService).getCommand("com.servoy.eclipse.ui.StartMobileClient");
			services.put(ICommandService.class, commandService);
			IWorkbenchLocationService location = mock(IWorkbenchLocationService.class);
			doReturn(mock(IWorkbench.class)).when(location).getWorkbench();
			services.put(IWorkbenchLocationService.class, location);
			IServiceLocator locator = mock(IServiceLocator.class);
			doAnswer(invocation -> services.computeIfAbsent(invocation.getArgument(0), c -> mock((Class< ? >)c, RETURNS_DEEP_STUBS))).when(locator)
				.getService(any());
			contribution = new StartMobileClientContribution("id");
			contribution.initialize(locator);
		}

		private String label(IContributionItem item)
		{
			return assertInstanceOf(CommandContributionItem.class, item).getData().label;
		}

		private ImageDescriptor icon(IContributionItem item)
		{
			return assertInstanceOf(CommandContributionItem.class, item).getData().icon;
		}

		@Test
		void itemPerConfigFollowedByASeparator() throws CoreException
		{
			List<IContributionItem> items = new ArrayList<>();

			contribution.addContributions(items, new ILaunchConfiguration[] { config(RUN_NAME, "sol", "true"), config(DEBUG_NAME, "sol", "false") });

			assertAll(() -> assertEquals(3, items.size()), () -> assertEquals("Run mobile client", label(items.get(0))),
				() -> assertEquals("Debug mobile client", label(items.get(1))), () -> assertInstanceOf(Separator.class, items.get(2)),
				() -> assertSame(mobileIcon, icon(items.get(0))));
		}

		@Test
		void longLabelIsCutTo40Characters() throws CoreException
		{
			List<IContributionItem> items = new ArrayList<>();

			contribution.addContributions(items, new ILaunchConfiguration[] { config("A very long custom launch configuration name for sol", "sol", "true") });

			assertEquals("A very long custom launch configurati...", label(items.get(0)));
		}

		@Test
		void labelStaysRunWhenTheNodebugAttributeCannotBeRead() throws CoreException
		{
			ILaunchConfiguration config = config("Run mobile client - sol", "sol", "true");
			doThrow(new CoreException(Status.error("broken"))).when(config).getAttribute("nodebug", "true");
			List<IContributionItem> items = new ArrayList<>();

			contribution.addContributions(items, new ILaunchConfiguration[] { config });

			assertEquals("Run mobile client", label(items.get(0)));
		}

		@Test
		void noConfigsAddNothing()
		{
			List<IContributionItem> items = new ArrayList<>();

			contribution.addContributions(items, new ILaunchConfiguration[0]);

			assertTrue(items.isEmpty());
		}

		@Test
		void menuHasTheDefaultConfigsOfTheActiveSolutionAndOrganize() throws CoreException
		{
			ServoyProject project = project("sol", SolutionMetaData.MOBILE);
			doReturn(project).when(model).getActiveProject();
			configurations = new ILaunchConfiguration[] { config(RUN_NAME, "sol", "true"), config(DEBUG_NAME, "sol", "false") };

			IContributionItem[] items = contribution.getContributionItems();

			assertAll(() -> assertEquals(4, items.length), () -> assertEquals("Run mobile client", label(items[0])),
				() -> assertEquals("Debug mobile client", label(items[1])), () -> assertInstanceOf(Separator.class, items[2]),
				() -> assertEquals(StartMobileClientContribution.ORGANIZE, label(items[3])));
		}

		@Test
		void iconsByConfigName()
		{
			assertAll(() -> assertSame(mobileIcon, contribution.getIcon(config(RUN_NAME, "sol", "true"))),
				() -> assertSame(jsunitIcon, contribution.getIcon(config("Run JS Unit tests - sol", "sol", "true"))),
				() -> assertNull(contribution.getIcon(config("Custom", "sol", "true"))));
			uiPlugin.verify(() -> AbstractUIPlugin.imageDescriptorFromPlugin(eq(Activator.PLUGIN_ID), anyString()), org.mockito.Mockito.times(2));
		}
	}

}
