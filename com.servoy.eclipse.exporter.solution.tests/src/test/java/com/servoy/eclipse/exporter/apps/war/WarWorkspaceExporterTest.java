package com.servoy.eclipse.exporter.apps.war;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.equinox.app.IApplicationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.exporter.apps.common.AbstractWorkspaceExporter;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.export.IExportSolutionModel;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel;
import com.servoy.eclipse.model.war.exporter.ExportException;
import com.servoy.eclipse.model.war.exporter.WarExporter;
import com.servoy.eclipse.ngclient.ui.Activator;
import com.servoy.eclipse.ngclient.ui.WebPackagesListener;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.plugins.IPluginManagerInternal;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.ILogLevel;
import com.servoy.j2db.util.Pair;

class WarWorkspaceExporterTest
{
	static class Exposed extends WarWorkspaceExporter
	{
		Integer code()
		{
			return exitCode;
		}

		void resetCode()
		{
			exitCode = EXIT_OK;
		}

		void beVerbose()
		{
			verbose = true;
		}
	}

	private final ByteArrayOutputStream out = new ByteArrayOutputStream();
	private final ByteArrayOutputStream err = new ByteArrayOutputStream();
	private PrintStream originalOut;
	private PrintStream originalErr;
	private Exposed exporter;
	private IServoyModel servoyModel;
	private IApplicationServerSingleton appServer;
	private IPluginManagerInternal pluginManager;
	private IServerManagerInternal serverManager;
	private SpecProviderState componentsState;
	private SpecProviderState servicesState;
	private MockedStatic<ServoyModelFinder> finder;
	private MockedStatic<ApplicationServerRegistry> registry;
	private MockedStatic<WebComponentSpecProvider> componentProvider;
	private MockedStatic<WebServiceSpecProvider> serviceProvider;

	@TempDir
	Path dir;

	@BeforeEach
	void setUp()
	{
		originalOut = System.out;
		originalErr = System.err;
		System.setOut(new PrintStream(out, true));
		System.setErr(new PrintStream(err, true));
		exporter = new Exposed();
		exporter.resetCode();

		servoyModel = mock(IServoyModel.class);
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		doReturn(Collections.emptyIterator()).when(flattened).getForms(false);
		doReturn(Collections.emptyList()).when(flattened).getAllScopes();
		when(servoyModel.getFlattenedSolution()).thenReturn(flattened);
		ServoyProject active = mock(ServoyProject.class);
		IProject iproject = mock(IProject.class);
		when(iproject.getName()).thenReturn("activeProj");
		when(active.getProject()).thenReturn(iproject);
		when(servoyModel.getActiveProject()).thenReturn(active);

		appServer = mock(IApplicationServerSingleton.class);
		pluginManager = mock(IPluginManagerInternal.class);
		serverManager = mock(IServerManagerInternal.class);
		when(appServer.getPluginManager()).thenReturn(pluginManager);
		when(appServer.getServerManager()).thenReturn(serverManager);
		when(pluginManager.getPluginsDir()).thenReturn(dir.resolve("defaultPlugins").toFile());
		when(serverManager.getDriversDir()).thenReturn(dir.resolve("defaultDrivers").toFile());

		componentsState = mock(SpecProviderState.class);
		servicesState = mock(SpecProviderState.class);
		PackageSpecification< ? > servoyServices = mock(PackageSpecification.class);
		Map<String, WebObjectSpecification> serviceSpecs = new HashMap<>();
		serviceSpecs.put("servoyservices-a", null);
		doReturn(serviceSpecs).when(servoyServices).getSpecifications();
		Map<String, PackageSpecification< ? >> byPackage = new HashMap<>();
		byPackage.put("servoyservices", servoyServices);
		doReturn(byPackage).when(servicesState).getWebObjectSpecifications();

		finder = mockStatic(ServoyModelFinder.class);
		finder.when(ServoyModelFinder::getServoyModel).thenReturn(servoyModel);
		registry = mockStatic(ApplicationServerRegistry.class);
		registry.when(ApplicationServerRegistry::get).thenReturn(appServer);
		componentProvider = mockStatic(WebComponentSpecProvider.class);
		componentProvider.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(componentsState);
		serviceProvider = mockStatic(WebServiceSpecProvider.class);
		serviceProvider.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(servicesState);
	}

	@AfterEach
	void tearDown()
	{
		finder.close();
		registry.close();
		componentProvider.close();
		serviceProvider.close();
		System.setOut(originalOut);
		System.setErr(originalErr);
	}

	private WarArgumentChest chest(String... extra)
	{
		List<String> args = new ArrayList<>(Arrays.asList("-s", "sol", "-o", dir.resolve("out").toString(), "-defaultAdminUser", "admin",
			"-defaultAdminPassword", "pw", "-as", dir.resolve("appserver").toString()));
		args.addAll(Arrays.asList(extra));
		return new WarArgumentChest(args.toArray(new String[0]));
	}

	private AbstractWarExportModel model(String... extra)
	{
		List<AbstractWarExportModel> captured = new ArrayList<>();
		try (MockedConstruction<WarExporter> construction = mockConstruction(WarExporter.class,
			(m, ctx) -> captured.add((AbstractWarExportModel)ctx.arguments().get(0))))
		{
			Path props = dir.resolve("servoy.properties");
			try
			{
				if (!Files.exists(props)) Files.writeString(props, "x=y\n");
			}
			catch (java.io.IOException e)
			{
				throw new IllegalStateException(e);
			}
			List<String> args = new ArrayList<>(Arrays.asList("-pfw", props.toString()));
			args.addAll(Arrays.asList(extra));
			exporter.exportActiveSolution(chest(args.toArray(new String[0])));
		}
		return captured.get(0);
	}

	private static WebObjectSpecification spec(String name, String pkg)
	{
		WebObjectSpecification s = mock(WebObjectSpecification.class);
		when(s.getName()).thenReturn(name);
		when(s.getPackageName()).thenReturn(pkg);
		return s;
	}

	@Test
	void createArgumentChestReadsApplicationArguments()
	{
		IApplicationContext context = mock(IApplicationContext.class);
		Map<String, Object> arguments = new HashMap<>();
		arguments.put(IApplicationContext.APPLICATION_ARGS,
			new String[] { "-s", "mysol", "-o", "dir", "-defaultAdminUser", "a", "-defaultAdminPassword", "b" });
		when(context.getArguments()).thenReturn(arguments);

		assertEquals("mysol", exporter.createArgumentChest(context).getSolutionNamesAsString());
	}

	@Test
	void exportRunsWarExporterWithTheCommandLineModel() throws Exception
	{
		try (MockedConstruction<WarExporter> construction = mockConstruction(WarExporter.class))
		{
			Path props = dir.resolve("servoy.properties");
			Files.writeString(props, "x=y\n");

			exporter.exportActiveSolution(chest("-pfw", props.toString()));

			assertEquals(1, construction.constructed().size());
			verify(construction.constructed().get(0)).doExport(any());
			assertEquals(AbstractWorkspaceExporter.EXIT_OK, exporter.code());
			assertTrue(out.toString().contains("converter.jar or default_validators.jar not exported"));
		}
	}

	@Test
	void missingPropertiesFileFailsExport()
	{
		try (MockedConstruction<WarExporter> construction = mockConstruction(WarExporter.class))
		{
			exporter.exportActiveSolution(chest("-pfw", dir.resolve("none.properties").toString()));

			assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
			assertTrue(err.toString().contains("Specified servoy properties file doesn't exist."));
			assertTrue(construction.constructed().isEmpty());
		}
	}

	@Test
	void nonActiveSolutionsWarningIsPrinted() throws Exception
	{
		model("-nas", "a b");

		assertTrue(out.toString().contains("The arguments contains a non active solution/s"));
	}

	@Test
	void invalidLicenseFailsExport() throws Exception
	{
		when(appServer.checkClientLicense("Acme", "C1", "5")).thenReturn(false);
		when(appServer.upgradeLicense("Acme", "C1", "5")).thenReturn(null);

		try (MockedConstruction<WarExporter> construction = mockConstruction(WarExporter.class))
		{
			Path props = dir.resolve("servoy.properties");
			Files.writeString(props, "x=y\n");
			exporter.exportActiveSolution(chest("-pfw", props.toString(), "-license.company_name", "Acme", "-license.code", "C1", "-license.licenses", "5"));
		}

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
		assertTrue(err.toString().contains("License 'Acme' with code C1 is not valid."));
	}

	@Test
	void licenseUpgradeErrorIsReported() throws Exception
	{
		when(appServer.checkClientLicense("Acme", "C1", "5")).thenReturn(false);
		when(appServer.upgradeLicense("Acme", "C1", "5")).thenReturn(new Pair<>(Boolean.FALSE, "bad code"));

		try (MockedConstruction<WarExporter> construction = mockConstruction(WarExporter.class))
		{
			Path props = dir.resolve("servoy.properties");
			Files.writeString(props, "x=y\n");
			exporter.exportActiveSolution(chest("-pfw", props.toString(), "-license.company_name", "Acme", "-license.code", "C1", "-license.licenses", "5"));
		}

		assertTrue(err.toString().contains("error: bad code"));
	}

	@Test
	void upgradedLicenseCodeIsReplacedAndReported() throws Exception
	{
		when(appServer.checkClientLicense("Acme", "C1", "5")).thenReturn(false);
		when(appServer.upgradeLicense("Acme", "C1", "5")).thenReturn(new Pair<>(Boolean.TRUE, "C2"));

		AbstractWarExportModel m = model("-license.company_name", "Acme", "-license.code", "C1", "-license.licenses", "5");

		assertEquals(AbstractWorkspaceExporter.EXIT_OK, exporter.code());
		assertTrue(out.toString().contains("was auto upgraded to C2"));
		assertAll(() -> assertTrue(m.containsLicense("C2")), () -> assertFalse(m.containsLicense("C1")),
			() -> assertEquals("C2", m.getLicenses().iterator().next().getCode()));
	}

	@Test
	void propertiesFileLicenseUpgradeFailureFailsExport() throws Exception
	{
		Path props = dir.resolve("servoy.properties");
		Files.writeString(props,
			"licenseManager.numberOfLicenses=1\nlicense.0.product=0\nlicense.0.company_name=Acme\nlicense.0.licenses=5\nlicense.0.code=C1\n");
		when(appServer.checkClientLicense("Acme", "C1", "5")).thenReturn(false);
		when(appServer.upgradeLicense("Acme", "C1", "5")).thenReturn(new Pair<>(Boolean.FALSE, " problem"));

		try (MockedConstruction<WarExporter> construction = mockConstruction(WarExporter.class))
		{
			exporter.exportActiveSolution(chest("-pfw", props.toString()));
		}

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
		assertTrue(err.toString().contains("License code 'C1' defined in the selected properties file is invalid. problem"));
	}

	@Test
	void exportExceptionFromWarExporterMapsToFailure() throws Exception
	{
		try (MockedConstruction<WarExporter> construction = mockConstruction(WarExporter.class,
			(m, ctx) -> doThrow(new ExportException("disk full")).when(m).doExport(any())))
		{
			Path props = dir.resolve("servoy.properties");
			Files.writeString(props, "x=y\n");
			exporter.exportActiveSolution(chest("-pfw", props.toString()));
		}

		assertEquals(AbstractWorkspaceExporter.EXIT_EXPORT_FAILED, exporter.code());
		assertTrue(err.toString().contains("Exception while exporting solution: disk full."));
	}

	@Test
	void modelMirrorsArguments() throws Exception
	{
		AbstractWarExportModel m = model("-active", "false", "-nas", "a b", "-webXmlFileName", "web.xml", "-log4jConfigurationFile", "l4j.xml", "-md",
			"-checkmd",
			"-sd", "-sdcount", "9", "-i18n", "-users", "-tables", "-overwriteGroups", "-allowSQLKeywords", "-overrideSequenceTypes", "-insertNewI18NKeysOnly",
			"-overrideDefaultValues", "-importUserPolicy", "2", "-addUsersToAdminGroup", "-allowDataModelChanges", "s1 s2", "-updateSequences",
			"-upgradeRepository", "-contextFileName", "ctx.xml", "-createTomcatContextXML", "-precompressBrotli", "-precompressGzip",
			"-injectTomcatPrecompressed", "-clearReferencesStatic", "-clearReferencesStopThreads", "-clearReferencesStopTimerThreads", "-antiResourceLocking",
			"-useAsRealAdminUser", "-userHomeDirectory", "/home/u", "-overwriteAllProperties", "-skipDatabaseViewsUpdate", "-ng2", "dev", "-pluginLocations",
			"/p1 /p2");

		assertFalse(m.isExportActiveSolution());
		assertTrue(m.isExportNonActiveSolutions());
		assertEquals("web.xml", m.getWebXMLFileName());
		assertEquals("l4j.xml", m.getLog4jConfigurationFile());
		assertTrue(m.isExportMetaData());
		assertTrue(m.isCheckMetadataTables());
		assertTrue(m.isExportSampleData());
		assertEquals(9, m.getNumberOfSampleDataExported());
		assertTrue(m.isExportI18NData());
		assertTrue(m.isExportUsers());
		assertTrue(m.isExportAllTablesFromReferencedServers());
		assertTrue(m.isOverwriteGroups());
		assertTrue(m.isAllowSQLKeywords());
		assertTrue(m.isOverrideSequenceTypes());
		assertTrue(m.isInsertNewI18NKeysOnly());
		assertTrue(m.isOverrideDefaultValues());
		assertEquals(2, m.getImportUserPolicy());
		assertTrue(m.isAddUsersToAdminGroup());
		assertEquals("s1,s2", m.getAllowDataModelChanges());
		assertTrue(m.isUpdateSequences());
		assertTrue(m.isAutomaticallyUpgradeRepository());
		assertEquals("ctx.xml", m.getTomcatContextXMLFileName());
		assertTrue(m.isCreateTomcatContextXML());
		assertTrue(m.isPrecompressBrotli());
		assertTrue(m.isPrecompressGzip());
		assertTrue(m.isInjectTomcatPrecompressed());
		assertTrue(m.isClearReferencesStatic());
		assertTrue(m.isClearReferencesStopThreads());
		assertTrue(m.isClearReferencesStopTimerThreads());
		assertTrue(m.isAntiResourceLocking());
		assertEquals("admin", m.getDefaultAdminUser());
		assertEquals("pw", m.getDefaultAdminPassword());
		assertTrue(m.isUseAsRealAdminUser());
		assertEquals("/home/u", m.getUserHome());
		assertTrue(m.isOverwriteDeployedServoyProperties());
		assertTrue(m.isOverwriteDeployedDBServerProperties());
		assertTrue(m.isSkipDatabaseViewsUpdate());
		assertEquals("dev", m.exportNG2Mode());
		assertEquals(Arrays.asList("/p1", "/p2"), m.getPluginLocations());
		assertFalse(m.isExportUsingDbiFileInfoOnly());
		assertNull(m.getFileName());
		assertNull(m.getStartRMIPort());
		assertNull(m.getServerConfiguration("x"));
		assertNull(m.getSelectedServerNames());
		assertFalse(m.allowOverwriteSocketFactoryProperties());
	}

	@Test
	void modelDefaultsAllowDataModelChangesUnlessStopRequested() throws Exception
	{
		assertEquals("true", model().getAllowDataModelChanges());
	}

	@Test
	void modelAllowDataModelChangesFalseWhenStopRequested() throws Exception
	{
		assertEquals("false", model("-stopOnDataModelChanges").getAllowDataModelChanges());
	}

	@Test
	void propertiesFileNameResolution() throws Exception
	{
		Path warProps = dir.resolve("war.properties");
		Files.writeString(warProps, "servoy.server.start.rmi=true\n");
		AbstractWarExportModel withWar = model("-pfw", warProps.toString());
		assertEquals(warProps.toString(), withWar.getServoyPropertiesFileName());
		assertTrue(withWar.getStartRMI());
		assertEquals(dir.resolve("appserver").toString(), withWar.getServoyApplicationServerDir());
	}

	@Test
	void propertiesFileNameFallsBackToSettingsThenAppServer() throws Exception
	{
		List<AbstractWarExportModel> captured = new ArrayList<>();
		try (MockedConstruction<WarExporter> construction = mockConstruction(WarExporter.class,
			(m, ctx) -> captured.add((AbstractWarExportModel)ctx.arguments().get(0))))
		{
			Path appServer = Files.createDirectory(dir.resolve("appserver"));
			Files.writeString(appServer.resolve("servoy.properties"), "x=y\n");
			exporter.exportActiveSolution(chest());
			assertEquals(appServer.toString() + File.separator + "servoy.properties", captured.get(0).getServoyPropertiesFileName());
			assertFalse(captured.get(0).getStartRMI());

			Path settings = dir.resolve("settings.properties");
			Files.writeString(settings, "x=y\n");
			exporter.exportActiveSolution(chest("-p", settings.toString()));
			assertEquals(settings.toString(), captured.get(1).getServoyPropertiesFileName());
		}
	}

	@Test
	void warFileNameUsesArgumentOrProjectName() throws Exception
	{
		String outDir = dir.resolve("out").toString();
		assertEquals(outDir + File.separator + "custom.war", model("-warFileName", "custom").getWarFileName());
		assertEquals(outDir + File.separator + "custom.war", model("-warFileName", "custom.war").getWarFileName());
		assertEquals(outDir + File.separator + "activeProj.war", model().getWarFileName());
	}

	@Test
	void pluginsAndDriversAreFilteredByFolderContents() throws Exception
	{
		Path plugins = Files.createDirectory(dir.resolve("plugins"));
		Files.createFile(plugins.resolve("converters.jar"));
		Files.createFile(plugins.resolve("default_validators.jar"));
		Files.createFile(plugins.resolve("other.zip"));
		Files.createFile(plugins.resolve("readme.txt"));
		Files.createDirectory(plugins.resolve("folderPlugin"));
		when(pluginManager.getPluginsDir()).thenReturn(plugins.toFile());
		Path drivers = Files.createDirectory(dir.resolve("drivers"));
		Files.createFile(drivers.resolve("a.jar"));
		Files.createFile(drivers.resolve("b.jar"));
		when(serverManager.getDriversDir()).thenReturn(drivers.toFile());

		List<String> all = model().getPlugins();
		assertEquals(4, all.size());
		assertTrue(all.containsAll(Arrays.asList("converters.jar", "default_validators.jar", "other.zip", "folderPlugin")));
		assertFalse(all.contains("readme.txt"));

		assertEquals(Arrays.asList("other.zip"), model("-pi", "OTHER.zip").getPlugins());
		assertTrue(model("-pi", "<none>").getPlugins().isEmpty());
		List<String> withoutOther = model("-excludePlugins", "other.zip folderPlugin").getPlugins();
		assertEquals(2, withoutOther.size());
		assertFalse(withoutOther.contains("other.zip"));

		assertEquals(Arrays.asList("b.jar"), model("-d", "b.jar").getDrivers());
		assertEquals(Arrays.asList("a.jar"), model("-excludeDrivers", "b.jar").getDrivers());
		assertEquals(2, model().getDrivers().size());
	}

	@Test
	void emptyOrMissingFolderGivesNoFiles() throws Exception
	{
		when(pluginManager.getPluginsDir()).thenReturn(dir.resolve("missing").toFile());
		assertTrue(model().getPlugins().isEmpty());
	}

	@Test
	void missingConvertersTriggersWarningOnlyWhenNotExported() throws Exception
	{
		Path plugins = Files.createDirectory(dir.resolve("plugins"));
		Files.createFile(plugins.resolve("converters.jar"));
		Files.createFile(plugins.resolve("default_validators.jar"));
		when(pluginManager.getPluginsDir()).thenReturn(plugins.toFile());

		model();

		assertFalse(out.toString().contains("converter.jar or default_validators.jar not exported"));
	}

	@Test
	void nonActiveSolutionsAreSplitBySpace() throws Exception
	{
		AbstractWarExportModel m = model("-nas", "x y");
		assertTrue(m.isExportNonActiveSolutions());
		assertFalse(model().isExportNonActiveSolutions());
	}

	@Test
	void licensesAreExposed() throws Exception
	{
		when(appServer.checkClientLicense("Acme", "C1", "5")).thenReturn(true);
		AbstractWarExportModel m = model("-license.company_name", "Acme", "-license.code", "C1", "-license.licenses", "5");
		assertEquals(1, m.getLicenses().size());
	}

	@Test
	void defaultExportedComponentsAndServicesAreUsedPlusUnderTheHood() throws Exception
	{
		AbstractWarExportModel m = model();
		Set<String> components = m.getAllExportedComponents();
		assertTrue(components.contains("servoycore-formcontainer"));
		Set<String> services = m.getAllExportedServicesWithoutSabloServices();
		assertTrue(services.contains("servoyservices-a"));
	}

	@Test
	void componentsAllExportsEverythingKnown() throws Exception
	{
		doReturn(new WebObjectSpecification[] { spec("c1", "pkgA"), spec("c2", "pkgB") }).when(componentsState).getAllWebObjectSpecifications();

		assertEquals(Set.of("c1", "c2"), model("-crefs", "all").getAllExportedComponents());
	}

	@Test
	void componentsListKeepsKnownOnesAndUnderTheHood() throws Exception
	{
		doReturn(spec("c1", "pkgA")).when(componentsState).getWebObjectSpecification("c1");

		Set<String> result = model("-crefs", "c1").getAllExportedComponents();

		assertTrue(result.contains("c1"));
		assertTrue(result.contains("servoycore-formcontainer"));
	}

	@Test
	void componentsInExcludedPackagesAreDropped() throws Exception
	{
		doReturn(new WebObjectSpecification[] { spec("c1", "pkgA"), spec("c2", "pkgB"), spec("servoycore-formcontainer", "pkgA") }).when(componentsState)
			.getAllWebObjectSpecifications();

		Set<String> result = model("-excludeComponentPkgs", "pkgA").getAllExportedComponents();

		assertEquals(Set.of("c2", "servoycore-formcontainer"), result);
	}

	@Test
	void servicesAllSkipsSabloPackage() throws Exception
	{
		doReturn(new WebObjectSpecification[] { spec("s1", "pkgA"), spec("s2", "sablo") }).when(servicesState).getAllWebObjectSpecifications();

		assertEquals(Set.of("s1"), model("-srefs", "all").getAllExportedServicesWithoutSabloServices());
	}

	@Test
	void servicesListKeepsKnownOnesAndUnderTheHood() throws Exception
	{
		doReturn(spec("s1", "pkgA")).when(servicesState).getWebObjectSpecification("s1");

		Set<String> result = model("-srefs", "s1").getAllExportedServicesWithoutSabloServices();

		assertTrue(result.contains("s1"));
		assertTrue(result.contains("servoyservices-a"));
	}

	@Test
	void servicesInExcludedPackagesAreDropped() throws Exception
	{
		doReturn(new WebObjectSpecification[] { spec("s1", "pkgA"), spec("s2", "pkgB"), spec("s3", "sablo") }).when(servicesState)
			.getAllWebObjectSpecifications();

		assertEquals(Set.of("s2"), model("-excludeServicePkgs", "pkgA").getAllExportedServicesWithoutSabloServices());
	}

	@Test
	void exportedPackagesCombineComponentsServicesAndAreCached() throws Exception
	{
		doReturn(new WebObjectSpecification[] { spec("c1", "pkgA") }).when(componentsState).getAllWebObjectSpecifications();
		doReturn(spec("c1", "pkgA")).when(componentsState).getWebObjectSpecification("c1");
		doReturn(new WebObjectSpecification[] { spec("s1", "pkgB") }).when(servicesState).getAllWebObjectSpecifications();
		doReturn(spec("s1", "pkgB")).when(servicesState).getWebObjectSpecification("s1");

		AbstractWarExportModel m = model("-crefs", "all", "-srefs", "all");

		Set<String> packages = m.getExportedPackagesExceptSablo();
		assertEquals(Set.of("pkgA", "pkgB"), packages);
		assertTrue(packages == m.getExportedPackagesExceptSablo());
	}

	@Test
	void ng2ExportPreparesNodeBeforeExporting() throws Exception
	{
		try (MockedStatic<Activator> activator = mockStatic(Activator.class);
			MockedStatic<WebPackagesListener> listener = mockStatic(WebPackagesListener.class))
		{
			Activator a = mock(Activator.class);
			activator.when(Activator::getInstance).thenReturn(a);
			Exposed failing = new Exposed();
			failing.resetCode();
			try
			{
				failing.checkAndExportSolutions(chest());
			}
			catch (RuntimeException expectedBecauseNoWorkspace)
			{
			}

			listener.verify(() -> WebPackagesListener.setIgnore(true));
			verify(a).extractNode();
		}
	}

	@Test
	void ng2FalseDoesNotPrepareNode() throws Exception
	{
		try (MockedStatic<Activator> activator = mockStatic(Activator.class);
			MockedStatic<WebPackagesListener> listener = mockStatic(WebPackagesListener.class))
		{
			Activator a = mock(Activator.class);
			activator.when(Activator::getInstance).thenReturn(a);
			Exposed failing = new Exposed();
			failing.resetCode();
			try
			{
				failing.checkAndExportSolutions(chest("-ng2", "false"));
			}
			catch (RuntimeException expectedBecauseNoWorkspace)
			{
			}

			verify(a, never()).extractNode();
		}
	}

	@Test
	void progressMonitorForwardsTaskNamesWhenVerbose()
	{
		exporter.beVerbose();
		WarWorkspaceExporter.CommandLineExportProgressMonitor monitor = exporter.new CommandLineExportProgressMonitor();

		monitor.beginTask("begin", 3);
		monitor.setTaskName("task");
		monitor.subTask("sub");
		monitor.worked(1);
		monitor.internalWorked(1);
		monitor.setCanceled(true);
		monitor.done();

		assertFalse(monitor.isCanceled());
		assertEquals("begin" + System.lineSeparator() + "task" + System.lineSeparator() + "sub" + System.lineSeparator(), out.toString());
	}

	@Test
	void userChannelRoutesMessagesByPriority()
	{
		exporter.beVerbose();
		WarWorkspaceExporter.CommandLineExportUserChannel channel = exporter.new CommandLineExportUserChannel(mock(IExportSolutionModel.class),
			new NullProgressMonitor());

		channel.info("debug-msg", ILogLevel.DEBUG);
		channel.info("warn-msg", ILogLevel.WARNING);
		channel.info("error-msg", ILogLevel.ERROR);
		channel.displayWarningMessage("T", "M", false);

		assertTrue(out.toString().contains("debug-msg"));
		assertTrue(out.toString().contains("warn-msg"));
		assertFalse(out.toString().contains("error-msg"));
		assertTrue(err.toString().contains("error-msg"));
		assertTrue(out.toString().contains("T M"));
	}
}
