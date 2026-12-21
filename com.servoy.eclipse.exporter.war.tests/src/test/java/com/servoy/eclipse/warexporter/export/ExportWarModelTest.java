package com.servoy.eclipse.warexporter.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

import org.eclipse.core.internal.resources.Workspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.resources.WorkspaceJob;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.dialogs.DialogSettings;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.osgi.framework.Bundle;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.eclipse.model.war.exporter.ServerConfiguration;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ResourceProvider;
import com.servoy.eclipse.warexporter.Activator;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Utils;
import com.servoy.j2db.util.xmlxport.IXMLImportUserChannel;

class ExportWarModelTest
{
	static IApplicationServerSingleton appServer;
	static WorkspaceJob scheduledJob;

	static class TestModel extends ExportWarModel
	{
		TestModel(IDialogSettings settings)
		{
			super(settings);
		}

		@Override
		protected void scheduleSearchJob(WorkspaceJob job)
		{
			scheduledJob = job;
		}

		@Override
		protected IApplicationServerSingleton getApplicationServer()
		{
			return appServer;
		}

		void useSpecStates(SpecProviderState components, SpecProviderState services)
		{
			componentsSpecProviderState = components;
			servicesSpecProviderState = services;
		}

		void addLayoutPackage(String name)
		{
			exportedLayoutPackages.add(name);
		}
	}

	private Supplier<Bundle> originalBundleSupplier;
	private MockedStatic<ResourcesPlugin> resourcesPlugin;
	private IServerManagerInternal serverManager;

	@BeforeEach
	void setUp()
	{
		originalBundleSupplier = ResourceProvider.nClientBundleSupplier;
		Bundle bundle = mock(Bundle.class);
		Enumeration<String> none = Collections.emptyEnumeration();
		when(bundle.getEntryPaths("/war/")).thenReturn(none);
		ResourceProvider.nClientBundleSupplier = () -> bundle;
		appServer = mock(IApplicationServerSingleton.class);
		serverManager = mock(IServerManagerInternal.class);
		when(appServer.getServerManager()).thenReturn(serverManager);
		scheduledJob = null;
		resourcesPlugin = mockStatic(ResourcesPlugin.class);
		resourcesPlugin.when(ResourcesPlugin::getWorkspace).thenReturn(mock(Workspace.class));
	}

	@AfterEach
	void tearDown()
	{
		resourcesPlugin.close();
		ResourceProvider.nClientBundleSupplier = originalBundleSupplier;
		appServer = null;
		scheduledJob = null;
	}

	private static TestModel newModel()
	{
		return new TestModel(new DialogSettings("test"));
	}

	@Test
	void defaultsWithEmptySettings()
	{
		TestModel model = newModel();
		assertEquals("1099", model.getStartRMIPort());
		assertFalse(model.getStartRMI());
		assertEquals(List.of("plugins/"), model.getPluginLocations());
		assertEquals("true", model.getAllowDataModelChanges());
		assertTrue(model.isAllowSQLKeywords());
		assertTrue(model.isOverwriteDeployedDBServerProperties());
		assertFalse(model.isOverwriteDeployedServoyProperties());
		assertFalse(model.allowOverwriteSocketFactoryProperties());
		assertEquals(0, model.getImportUserPolicy());
		assertFalse(model.isExportUsers());
		assertTrue(model.getPlugins().isEmpty());
		assertTrue(model.getSelectedServerNames().isEmpty());
		assertTrue(model.getPreferencesExcludedDefaultComponentPackages().isEmpty());
		assertNull(model.getDefaultAdminPassword());
		assertFalse(model.isReady());
		assertNotNull(scheduledJob);
	}

	@Test
	void loadsPersistedValues()
	{
		DialogSettings settings = new DialogSettings("test");
		settings.put("export.warfilename", "my.war");
		settings.put("export.userHome", "/home/x");
		settings.put("export.webxmlfilename", "web.xml");
		settings.put("export.log4jConfigurationFile", "log4j.xml");
		settings.put("export.servoyPropertiesFileName", "servoy.properties");
		settings.put("export.exportActiveSolution", true);
		settings.put("export.exportNoneActiveSolutions", true);
		settings.put("export.ng2", "sourcemap");
		settings.put("export.startRMIPort", "2000");
		settings.put("export.startRMI", true);
		settings.put("export.importUserPolicy", 2);
		settings.put("export.sampleRows", 42);
		settings.put("export.allowDataModelChanges", "false");
		settings.put("export.allowSQLKeywords", false);
		settings.put("export.overwriteDBServerProperties", false);
		settings.put("export.overwriteAllProperties", true);
		settings.put("export.plugins", "a;b;");
		settings.put("export.beans", "bean1;");
		settings.put("export.lafs", "laf1;laf2");
		settings.put("export.drivers", "drv.jar");
		settings.put("export.noneactivesolutions", "solX;solY");
		settings.put("plugin.locations", new String[] { "plugins/", "/other" });
		settings.put("export.components", new String[] { "c1", "c2" });
		settings.put("export.services", new String[] { "s1" });
		settings.put("ui.cmdgenerator.propertiesSavePath", "/tmp/p");
		settings.put("export.defaultAdminUser", "admin");

		TestModel model = new TestModel(settings);

		assertEquals("my.war", model.getWarFileName());
		assertEquals("/home/x", model.getUserHome());
		assertEquals("web.xml", model.getWebXMLFileName());
		assertEquals("log4j.xml", model.getLog4jConfigurationFile());
		assertEquals("servoy.properties", model.getServoyPropertiesFileName());
		assertTrue(model.isExportActiveSolution());
		assertTrue(model.isExportNonActiveSolutions());
		assertEquals("sourcemap", model.exportNG2Mode());
		assertEquals("2000", model.getStartRMIPort());
		assertTrue(model.getStartRMI());
		assertEquals(2, model.getImportUserPolicy());
		assertTrue(model.isExportUsers());
		assertEquals(42, model.getNumberOfSampleDataExported());
		assertEquals("false", model.getAllowDataModelChanges());
		assertFalse(model.isAllowSQLKeywords());
		assertFalse(model.isOverwriteDeployedDBServerProperties());
		assertTrue(model.isOverwriteDeployedServoyProperties());
		assertEquals(List.of("a", "b"), model.getPlugins());
		assertEquals(List.of("bean1"), model.getBeans());
		assertEquals(List.of("laf1", "laf2"), model.getLafs());
		assertEquals(List.of("drv.jar"), model.getDrivers());
		assertEquals(List.of("solX", "solY"), model.getNonActiveSolutions());
		assertEquals(List.of("plugins/", "/other"), model.getPluginLocations());
		assertEquals(new TreeSet<>(List.of("c1", "c2")), model.getComponentsToExportWithoutUnderTheHoodOnes());
		assertEquals(new TreeSet<>(List.of("s1")), model.getServicesToExportWithoutUnderTheHoodOnes());
		assertEquals("/tmp/p", model.getGenerateExportCommandLinePropertiesFileSavePath());
		assertEquals("admin", model.getDefaultAdminUser());
	}

	@Test
	void saveAndReloadRoundTripsFlagsAndLists()
	{
		TestModel model = newModel();
		model.setWarFileName("out.war");
		model.setUserHome("/uh");
		model.setWebXMLFileName("w.xml");
		model.setLog4jConfigurationFile("l4j.xml");
		model.setServoyPropertiesFileName("s.properties");
		model.setExportActiveSolution(true);
		model.setExportNonActiveSolutions(true);
		model.setExportNG2Mode("false");
		model.setStartRMIPort("3000");
		model.setStartRMI(true);
		model.setExportAllTablesFromReferencedServers(true);
		model.setExportMetaData(true);
		model.setCheckMetadataTables(true);
		model.setExportSampleData(true);
		model.setNumberOfSampleDataExported(7);
		model.setExportI18NData(true);
		model.setExportUsingDbiFileInfoOnly(true);
		model.setAllowDataModelChanges("false");
		model.setAllowSQLKeywords(false);
		model.setUpdateSequences(true);
		model.setOverrideSequenceTypes(true);
		model.setOverrideDefaultValues(true);
		model.setInsertNewI18NKeysOnly(true);
		model.setOverwriteGroups(true);
		model.setAddUsersToAdminGroup(true);
		model.setImportUserPolicy(IXMLImportUserChannel.IMPORT_USER_POLICY_DONT + 1);
		model.setAutomaticallyUpgradeRepository(true);
		model.setSkipDatabaseViewsUpdate(true);
		model.setCreateTomcatContextXML(true);
		model.setTomcatContextXMLFileName("ctx.xml");
		model.setPrecompressBrotli(true);
		model.setPrecompressGzip(true);
		model.setInjectTomcatPrecompressed(true);
		model.setAntiResourceLocking(true);
		model.setClearReferencesStatic(true);
		model.setClearReferencesStopThreads(true);
		model.setClearReferencesStopTimerThreads(true);
		model.setOverwriteDeployedDBServerProperties(false);
		model.setOverwriteDeployedServoyProperties(true);
		model.setGenerateExportCommandLinePropertiesFileSavePath("/save");
		model.setDefaultAdminUser("root");
		model.setDefaultAdminPassword("s3cret");
		model.setUseAsRealAdminUser(true);
		model.getPlugins().add("p1");
		model.getPlugins().add("p2");
		model.getBeans().add("b1");
		model.getLafs().add("l1");
		model.getNonActiveSolutions().add("n1");
		model.getDrivers().add("d1");
		model.addPluginLocations("/extra");
		model.setComponentsToExportWithoutUnderTheHoodOnes(new TreeSet<>(Set.of("cx", "cy")));
		model.setServicesToExportWithoutUnderTheHoodOnes(new TreeSet<>(Set.of("sx")));

		DialogSettings settings = new DialogSettings("test");
		model.saveSettings(settings);
		TestModel loaded = new TestModel(settings);

		assertAll(loaded, model);
		assertEquals("s3cret", loaded.getDefaultAdminPassword());
		assertFalse(settings.get("export.defaultAdminPassword").contains("s3cret"));
		assertTrue(settings.get("export.defaultAdminPassword").startsWith("encrypted:"));
	}

	private static void assertAll(TestModel loaded, TestModel model)
	{
		assertEquals(model.getWarFileName(), loaded.getWarFileName());
		assertEquals(model.getUserHome(), loaded.getUserHome());
		assertEquals(model.getWebXMLFileName(), loaded.getWebXMLFileName());
		assertEquals(model.getLog4jConfigurationFile(), loaded.getLog4jConfigurationFile());
		assertEquals(model.getServoyPropertiesFileName(), loaded.getServoyPropertiesFileName());
		assertTrue(loaded.isExportActiveSolution());
		assertTrue(loaded.isExportNonActiveSolutions());
		assertEquals("false", loaded.exportNG2Mode());
		assertEquals("3000", loaded.getStartRMIPort());
		assertTrue(loaded.getStartRMI());
		assertTrue(loaded.isExportAllTablesFromReferencedServers());
		assertTrue(loaded.isExportMetaData());
		assertTrue(loaded.isCheckMetadataTables());
		assertTrue(loaded.isExportSampleData());
		assertEquals(7, loaded.getNumberOfSampleDataExported());
		assertTrue(loaded.isExportI18NData());
		assertTrue(loaded.isExportUsingDbiFileInfoOnly());
		assertEquals("false", loaded.getAllowDataModelChanges());
		assertFalse(loaded.isAllowSQLKeywords());
		assertTrue(loaded.isUpdateSequences());
		assertTrue(loaded.isOverrideSequenceTypes());
		assertTrue(loaded.isOverrideDefaultValues());
		assertTrue(loaded.isInsertNewI18NKeysOnly());
		assertTrue(loaded.isOverwriteGroups());
		assertTrue(loaded.isAddUsersToAdminGroup());
		assertTrue(loaded.isExportUsers());
		assertTrue(loaded.isAutomaticallyUpgradeRepository());
		assertTrue(loaded.isSkipDatabaseViewsUpdate());
		assertTrue(loaded.isCreateTomcatContextXML());
		assertEquals("ctx.xml", loaded.getTomcatContextXMLFileName());
		assertTrue(loaded.isPrecompressBrotli());
		assertTrue(loaded.isPrecompressGzip());
		assertTrue(loaded.isInjectTomcatPrecompressed());
		assertTrue(loaded.isAntiResourceLocking());
		assertTrue(loaded.isClearReferencesStatic());
		assertTrue(loaded.isClearReferencesStopThreads());
		assertTrue(loaded.isClearReferencesStopTimerThreads());
		assertFalse(loaded.isOverwriteDeployedDBServerProperties());
		assertTrue(loaded.isOverwriteDeployedServoyProperties());
		assertEquals("/save", loaded.getGenerateExportCommandLinePropertiesFileSavePath());
		assertEquals("root", loaded.getDefaultAdminUser());
		assertTrue(loaded.isUseAsRealAdminUser());
		assertEquals(List.of("p1", "p2"), loaded.getPlugins());
		assertEquals(List.of("b1"), loaded.getBeans());
		assertEquals(List.of("n1"), loaded.getNonActiveSolutions());
		assertEquals(List.of("d1"), loaded.getDrivers());
		assertEquals(List.of("plugins/", "/extra"), loaded.getPluginLocations());
		assertEquals(new TreeSet<>(Set.of("cx", "cy")), loaded.getComponentsToExportWithoutUnderTheHoodOnes());
		assertEquals(new TreeSet<>(Set.of("sx")), loaded.getServicesToExportWithoutUnderTheHoodOnes());
	}

	@Test
	void saveWritesEmptyStringsForEmptyLists()
	{
		DialogSettings settings = new DialogSettings("test");
		newModel().saveSettings(settings);
		assertEquals("", settings.get("export.plugins"));
		assertEquals("", settings.get("export.beans"));
		assertEquals("", settings.get("export.drivers"));
		assertNull(settings.getArray("plugin.locations"));
		assertNull(settings.get("export.servers"));
		assertNull(settings.get("export.totalLicenses"));
		assertNull(settings.get("export.defaultAdminPassword"));
	}

	@Test
	void licensesRoundTripWithEncryptedCode()
	{
		TestModel model = newModel();
		model.addLicense(new License("ACME", "code-1", "5"));
		model.addLicense(new License("Other", "code-2", "10"));
		DialogSettings settings = new DialogSettings("test");
		model.saveSettings(settings);

		assertEquals(2, settings.getInt("export.totalLicenses"));
		assertTrue(settings.get("export.license.1.code").startsWith("encrypted:"));

		TestModel loaded = new TestModel(settings);
		assertEquals(2, loaded.getLicenses().size());
		assertTrue(loaded.containsLicense("code-1"));
		assertTrue(loaded.containsLicense("code-2"));
		assertTrue(loaded.getLicenses().contains(new License("ACME", "code-1", "5")));
		loaded.removeLicense("code-1");
		assertFalse(loaded.containsLicense("code-1"));
		loaded.clearLicenses();
		assertTrue(loaded.getLicenses().isEmpty());
	}

	@Test
	void serverConfigurationsRoundTrip()
	{
		TestModel model = newModel();
		ServerConfiguration sc = model.getServerConfiguration(IServer.REPOSITORY_SERVER);
		assertNotNull(sc);
		assertSame(sc, model.getServerConfiguration(IServer.REPOSITORY_SERVER));
		sc.setServerUrl("jdbc:x");
		sc.setUserName("u");
		sc.setPassword("pw");
		sc.setDriver("drv");
		sc.setCatalog("cat");
		sc.setSchema("sch");
		sc.setValidationQuery("select 1");
		sc.setDataModelCloneFrom("other");
		sc.setConnectionValidationType(2);
		sc.setMaxActive(11);
		sc.setMaxIdle(12);
		sc.setMaxPreparedStatementsIdle(13);
		sc.setSkipSysTables(true);
		sc.setPrefixTables(true);
		sc.setQueryProcedures(true);
		sc.setClientOnlyConnections(true);
		model.getSelectedServerNames().add(IServer.REPOSITORY_SERVER);

		DialogSettings settings = new DialogSettings("test");
		model.saveSettings(settings);
		assertEquals(IServer.REPOSITORY_SERVER + ";", settings.get("export.servers"));
		assertTrue(settings.get("export.servers." + IServer.REPOSITORY_SERVER + ".password").startsWith("encrypted:"));

		TestModel loaded = new TestModel(settings);
		ServerConfiguration lsc = loaded.getServerConfiguration(IServer.REPOSITORY_SERVER);
		assertTrue(loaded.getSelectedServerNames().contains(IServer.REPOSITORY_SERVER));
		assertEquals("jdbc:x", lsc.getServerUrl());
		assertEquals("u", lsc.getUserName());
		assertEquals("pw", lsc.getPassword());
		assertEquals("drv", lsc.getDriver());
		assertEquals("cat", lsc.getCatalog());
		assertEquals("sch", lsc.getSchema());
		assertEquals("select 1", lsc.getValidationQuery());
		assertEquals("other", lsc.getDataModelCloneFrom());
		assertEquals(2, lsc.getConnectionValidationType());
		assertEquals(11, lsc.getMaxActive());
		assertEquals(12, lsc.getMaxIdle());
		assertEquals(13, lsc.getMaxPreparedStatementsIdle());
		assertTrue(lsc.isSkipSysTables());
		assertTrue(lsc.isPrefixTables());
		assertTrue(lsc.isQueryProcedures());
		assertTrue(lsc.isClientOnlyConnections());
	}

	@Test
	void unknownServerHasNoConfiguration()
	{
		when(serverManager.getServer("nope")).thenReturn(null);
		assertNull(newModel().getServerConfiguration("nope"));
	}

	@Test
	void decryptPasswordHandlesNullEmptyAndLegacyBase64()
	{
		TestModel model = newModel();
		assertEquals("", model.decryptPassword(null, null));
		assertEquals("", model.decryptPassword(null, ""));
		assertEquals("secret", model.decryptPassword(null, Utils.encodeBASE64("secret".getBytes())));
		assertEquals("", model.decryptPassword(null, "encrypted:not-valid"));
	}

	@Test
	void settersWithLogic()
	{
		TestModel model = newModel();
		model.setServoyPropertiesFileName("   ");
		assertNull(model.getServoyPropertiesFileName());
		model.setServoyPropertiesFileName("a.properties");
		assertEquals("a.properties", model.getServoyPropertiesFileName());
		model.setWebXMLFileName("");
		assertNull(model.getWebXMLFileName());

		model.setCreateTomcatContextXML(true);
		model.setTomcatContextXMLFileName("c.xml");
		assertTrue(model.isCreateTomcatContextXML());
		model.setTomcatContextXMLFileName(null);
		assertFalse(model.isCreateTomcatContextXML());

		assertFalse(model.allowOverwriteSocketFactoryProperties());
		model.setOverwriteSocketFactoryProperties(true);
		assertTrue(model.allowOverwriteSocketFactoryProperties());

		model.setImportUserPolicy(IXMLImportUserChannel.IMPORT_USER_POLICY_DONT);
		assertFalse(model.isExportUsers());
		model.setImportUserPolicy(IXMLImportUserChannel.IMPORT_USER_POLICY_DONT + 1);
		assertTrue(model.isExportUsers());

		model.setFileName("f");
		assertEquals("f", model.getFileName());
		assertSame(model.getPreferencesExcludedDefaultComponentPackages(), model.getPreferencesExcludedDefaultServicePackages());
	}

	@Test
	void applicationServerDirDelegates()
	{
		when(appServer.getServoyApplicationServerDirectory()).thenReturn("/srv/app");
		assertEquals("/srv/app", newModel().getServoyApplicationServerDir());
	}

	@Test
	void componentsAndServicesDefaultToEmptySets()
	{
		TestModel model = newModel();
		assertTrue(model.getComponentsToExportWithoutUnderTheHoodOnes().isEmpty());
		assertTrue(model.getServicesToExportWithoutUnderTheHoodOnes().isEmpty());
		assertTrue(model.getAllExportedComponents().isEmpty());
		assertTrue(model.getAllExportedServicesWithoutSabloServices().isEmpty());
	}

	@SuppressWarnings("unchecked")
	private SpecProviderState servicesStateWithUnderTheHood(Set<String> underTheHood)
	{
		SpecProviderState state = mock(SpecProviderState.class);
		PackageSpecification<WebObjectSpecification> pkg = mock(PackageSpecification.class);
		Map<String, WebObjectSpecification> specs = new java.util.HashMap<>();
		for (String s : underTheHood)
			specs.put(s, mock(WebObjectSpecification.class));
		doReturn(specs).when(pkg).getSpecifications();
		doReturn(Map.of("servoyservices", pkg)).when(state).getWebObjectSpecifications();
		return state;
	}

	private void runSearchJobWithEmptySolution() throws Exception
	{
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			FlattenedSolution solution = mock(FlattenedSolution.class);
			doReturn(Collections.emptyIterator()).when(solution).getForms(anyBoolean());
			doReturn(Collections.emptyList()).when(solution).getAllScopes();
			com.servoy.eclipse.model.extensions.IServoyModel model = mock(com.servoy.eclipse.model.extensions.IServoyModel.class);
			when(model.getFlattenedSolution()).thenReturn(solution);
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
			scheduledJob.runInWorkspace(new NullProgressMonitor());
		}
	}

	@Test
	void searchJobSuccessFillsUnderTheHoodAndPrunesSavedOnes() throws Exception
	{
		DialogSettings settings = new DialogSettings("test");
		settings.put("export.components", new String[] { "servoycore-errorbean", "mycomp" });
		settings.put("export.services", new String[] { "svcHood", "mysvc" });
		TestModel model = new TestModel(settings);
		model.useSpecStates(mock(SpecProviderState.class), servicesStateWithUnderTheHood(Set.of("svcHood")));

		runSearchJobWithEmptySolution();

		assertTrue(model.isReady());
		assertFalse(model.hasSearchError());
		assertTrue(model.getComponentsNeededUnderTheHood().contains("servoycore-errorbean"));
		assertEquals(Set.of("svcHood"), model.getServicesNeededUnderTheHoodWithoutSabloServices());
		assertEquals(new TreeSet<>(Set.of("mycomp")), model.getComponentsToExportWithoutUnderTheHoodOnes());
		assertEquals(new TreeSet<>(Set.of("mysvc")), model.getServicesToExportWithoutUnderTheHoodOnes());
		assertTrue(model.getAllExportedComponents().containsAll(Set.of("servoycore-errorbean", "mycomp")));
		assertEquals(Set.of("svcHood", "mysvc"), model.getAllExportedServicesWithoutSabloServices());
	}

	@Test
	void searchJobFailureSetsSearchProblemAndReady() throws Exception
	{
		TestModel model = newModel();
		try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class))
		{
			finder.when(ServoyModelFinder::getServoyModel).thenReturn(null);
			scheduledJob.runInWorkspace(new NullProgressMonitor());
		}
		assertTrue(model.hasSearchError());
		assertTrue(model.isReady());
	}

	@Test
	void exportedPackagesCombineComponentServiceAndLayoutPackages()
	{
		TestModel model = newModel();
		SpecProviderState components = mock(SpecProviderState.class);
		SpecProviderState services = mock(SpecProviderState.class);
		WebObjectSpecification compSpec = mock(WebObjectSpecification.class);
		WebObjectSpecification svcSpec = mock(WebObjectSpecification.class);
		when(compSpec.getPackageName()).thenReturn("compPkg");
		when(svcSpec.getPackageName()).thenReturn("svcPkg");
		when(components.getWebObjectSpecification("comp1")).thenReturn(compSpec);
		when(services.getWebObjectSpecification("svc1")).thenReturn(svcSpec);
		model.useSpecStates(components, services);
		model.addLayoutPackage("layoutPkg");
		model.setComponentsToExportWithoutUnderTheHoodOnes(new TreeSet<>(Set.of("comp1", "unknownComp")));
		model.setServicesToExportWithoutUnderTheHoodOnes(new TreeSet<>(Set.of("svc1", "unknownSvc")));

		assertEquals(Set.of("compPkg", "svcPkg", "layoutPkg"), model.getExportedPackagesExceptSablo());
	}

	@Test
	void dialogSettingsSectionIsPerActiveSolution()
	{
		DialogSettings workbench = new DialogSettings("workbench");
		Activator activator = mock(Activator.class);
		when(activator.getDialogSettings()).thenReturn(workbench);
		ServoyModelManager manager = mock(ServoyModelManager.class);
		IDeveloperServoyModel servoyModel = mock(IDeveloperServoyModel.class);
		when(manager.getServoyModel()).thenReturn(servoyModel);
		ServoyProject project = mock(ServoyProject.class);
		Solution solution = mock(Solution.class);
		doReturn(solution).when(project).getSolution();
		when(solution.getName()).thenReturn("mySol");
		try (MockedStatic<Activator> act = mockStatic(Activator.class); MockedStatic<ServoyModelManager> mgr = mockStatic(ServoyModelManager.class))
		{
			act.when(Activator::getDefault).thenReturn(activator);
			mgr.when(ServoyModelManager::getServoyModelManager).thenReturn(manager);

			when(servoyModel.getActiveProject()).thenReturn(project);
			IDialogSettings withProject = ExportWarModel.getDialogSettings();
			assertEquals("WarExportWizard:mySol", withProject.getName());
			assertSame(withProject, workbench.getSection("WarExportWizard:mySol"));

			when(servoyModel.getActiveProject()).thenReturn(null);
			IDialogSettings noProject = ExportWarModel.getDialogSettings();
			assertEquals("WarExportWizard", noProject.getName());
		}
	}
}
