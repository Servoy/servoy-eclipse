package com.servoy.eclipse.warexporter.ui.wizard;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.jface.dialogs.DialogSettings;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.dialogs.IMessageProvider;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.jface.resource.ImageRegistry;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.wizard.IWizardContainer;
import org.eclipse.jface.wizard.IWizardPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.util.BuilderUtils;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.util.TableDefinitionUtils;
import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.eclipse.model.war.exporter.ServerConfiguration;
import com.servoy.eclipse.ui.wizards.exportsolution.pages.ExportConfirmationPage;
import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.plugins.IPluginManagerInternal;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Pair;

class ExportWarWizardTest
{
	static class TestWizard extends ExportWarWizard
	{
		String clipboard;

		@Override
		void copyToClipboard(String text)
		{
			clipboard = text;
		}
	}

	private IDeveloperServoyModel servoyModel;
	private IDialogSettings settings;
	private TestWizard wizard;
	private ExportWarModel model;
	private IWizardContainer container;

	@BeforeEach
	void setUp()
	{
		servoyModel = mock(IDeveloperServoyModel.class);
		ServoyModelManager.setModelForTests(servoyModel);
		settings = new DialogSettings("WarExportWizard");
		wizard = newWizard(settings);
		model = mock(ExportWarModel.class);
		when(model.isReady()).thenReturn(true);
		wizard.exportModel = model;
		container = mock(IWizardContainer.class);
		wizard.setContainer(container);
		wizard.fileSelectionPage = mock(FileSelectionPage.class);
		wizard.databaseImportProperties = mock(DatabaseImportPropertiesPage.class);
		wizard.nonActiveSolutionPage = mock(ListSelectionPage.class);
		wizard.userHomeSelectionPage = mock(DeployConfigurationPage.class);
		wizard.pluginSelectionPage = mock(DirectorySelectionPage.class);
		wizard.driverSelectionPage = mock(DirectorySelectionPage.class);
		wizard.componentsSelectionPage = mock(ComponentsSelectionPage.class);
		wizard.servicesSelectionPage = mock(ServicesSelectionPage.class);
		wizard.serversSelectionPage = mock(ServersSelectionPage.class);
		wizard.servoyPropertiesSelectionPage = mock(ServoyPropertiesSelectionPage.class);
		wizard.licenseConfigurationPage = mock(LicensePage.class);
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	static TestWizard newWizard(IDialogSettings dialogSettings)
	{
		try (MockedStatic<JFaceResources> jface = mockStatic(JFaceResources.class);
			MockedStatic<ExportWarModel> models = mockStatic(ExportWarModel.class))
		{
			jface.when(JFaceResources::getImageRegistry).thenReturn(mock(ImageRegistry.class));
			models.when(ExportWarModel::getDialogSettings).thenReturn(dialogSettings);
			return new TestWizard();
		}
	}

	@Test
	void constructorUsesTheWarExportDialogSettings()
	{
		assertAll(
			() -> assertSame(settings, wizard.getDialogSettings()),
			() -> assertEquals("War Export", wizard.getWindowTitle()),
			() -> assertTrue(wizard.needsProgressMonitor()));
	}

	@Nested
	class AppendToBuilder
	{
		private final StringBuilder sb = new StringBuilder();

		@Test
		void stringIsAppendedOnlyWhenNotNull()
		{
			wizard.appendToBuilder(sb, " -as ", (String)null);
			wizard.appendToBuilder(sb, " -o ", "dir");
			assertEquals(" -o dir", sb.toString());
		}

		@Test
		void flagIsAppendedOnlyWhenTrue()
		{
			wizard.appendToBuilder(sb, " -md", false);
			wizard.appendToBuilder(sb, " -sd", true);
			assertEquals(" -sd", sb.toString());
		}

		@ParameterizedTest
		@ValueSource(strings = { " -b", " -pi", " -l", " -d" })
		void emptyCollectionOfANoneArgumentGivesNone(String argument)
		{
			wizard.appendToBuilder(sb, argument, List.of(), 3);
			assertEquals(argument + " <none>", sb.toString());
		}

		@Test
		void emptyCollectionOfAnotherArgumentGivesNothing()
		{
			wizard.appendToBuilder(sb, " -nas", List.of(), -1);
			assertEquals("", sb.toString());
		}

		@Test
		void collectionWithAllItemsGivesNothing()
		{
			wizard.appendToBuilder(sb, " -pi", List.of("a.jar", "b.jar"), 2);
			assertEquals("", sb.toString());
		}

		@Test
		void collectionWithSomeItemsGivesTheList()
		{
			wizard.appendToBuilder(sb, " -pi", List.of("a.jar", "b.jar"), 3);
			assertEquals(" -pi a.jar b.jar", sb.toString());
		}
	}

	@Nested
	class CopyWarToCommandLine
	{
		@BeforeEach
		void setUpSolution()
		{
			FlattenedSolution flattenedSolution = mock(FlattenedSolution.class);
			Solution solution = mock(Solution.class);
			doReturn(solution).when(flattenedSolution).getSolution();
			doReturn("mySol").when(solution).getName();
			when(servoyModel.getFlattenedSolution()).thenReturn(flattenedSolution);
			when(model.getWarFileName()).thenReturn("out/dir/mySol");
			when(model.getServoyPropertiesFileName()).thenReturn("my.properties");
			when(model.getServoyApplicationServerDir()).thenReturn("/as");
		}

		private String run()
		{
			IWorkspace workspace = mock(IWorkspace.class);
			IWorkspaceRoot root = mock(IWorkspaceRoot.class);
			when(workspace.getRoot()).thenReturn(root);
			when(root.getLocation()).thenReturn(IPath.fromPortableString("/ws/root"));
			try (MockedStatic<ResourcesPlugin> resources = mockStatic(ResourcesPlugin.class))
			{
				resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
				assertNull(wizard.copyWarToCommandLine(), "a properties file is set, so there is no extra info for the user");
			}
			assertNotNull(wizard.clipboard, "the command line goes to the clipboard");
			return wizard.clipboard;
		}

		private String prefix(String extension)
		{
			return ".\\war_export." + extension + " -data \"/ws/root\" \"-s mySol";
		}

		@ParameterizedTest
		@CsvSource({ "Windows 11,bat", "Linux,sh", "Mac OS X,sh" })
		void defaultsGiveTheMinimalCommandLine(String osName, String extension)
		{
			String originalOsName = System.getProperty("os.name");
			String commandLine;
			try
			{
				System.setProperty("os.name", osName);
				commandLine = run();
			}
			finally
			{
				System.setProperty("os.name", originalOsName);
			}
			assertEquals(prefix(extension) + " -o " + new File("out/dir").getPath() +
				" -pfw my.properties -as /as -d <none> -pi <none> -crefs -srefs -importUserPolicy 0 -doNotOverwriteDBServerProperties\"", commandLine);
		}

		@Test
		void storesThePageInputBeforeBuilding()
		{
			run();
			assertAll(
				() -> verify(wizard.nonActiveSolutionPage).storeInput(),
				() -> verify(wizard.driverSelectionPage).storeInput(),
				() -> verify(wizard.pluginSelectionPage).storeInput(),
				() -> verify(wizard.serversSelectionPage).storeInput(),
				() -> verify(wizard.componentsSelectionPage).initialize(any()),
				() -> verify(wizard.componentsSelectionPage).storeInput(),
				() -> verify(wizard.servicesSelectionPage).storeInput());
		}

		@Test
		void everyOptionIsWrittenInOrder()
		{
			String originalOsName = System.getProperty("os.name");
			when(model.getWarFileName()).thenReturn("other");
			when(model.getDefaultAdminUser()).thenReturn("admin");
			when(model.getDefaultAdminPassword()).thenReturn("pw");
			when(model.isExportUsingDbiFileInfoOnly()).thenReturn(true);
			when(model.isExportActiveSolution()).thenReturn(true);
			when(model.getDrivers()).thenReturn(List.of("drv1.jar"));
			when(wizard.driverSelectionPage.getCheckboxesNumber()).thenReturn(3);
			when(model.getPlugins()).thenReturn(List.of("p1.jar"));
			when(wizard.pluginSelectionPage.getCheckboxesNumber()).thenReturn(5);
			when(model.isExportNonActiveSolutions()).thenReturn(true);
			when(model.getNonActiveSolutions()).thenReturn(List.of("solA", "solB"));
			when(model.getPluginLocations()).thenReturn(List.of("/custom/", "/extra/"));
			when(model.getComponentsNeededUnderTheHood()).thenReturn(Set.of("a"));
			when(model.getComponentsUsedExplicitlyBySolution()).thenReturn(Set.of("b"));
			when(model.getAllExportedComponents()).thenReturn(Set.of("a", "b", "c"));
			when(wizard.componentsSelectionPage.checkThatAllPickableArePresentIn(Set.of("a", "b", "c"))).thenReturn(true);
			when(model.getServicesUsedExplicitlyBySolution()).thenReturn(Set.of("s1"));
			when(model.getAllExportedServicesWithoutSabloServices()).thenReturn(Set.of("s1", "s2", "s3"));
			when(model.getServicesToExportWithoutUnderTheHoodOnes()).thenReturn(new TreeSet<>(Set.of("s1", "s2")));
			when(model.isExportMetaData()).thenReturn(true);
			when(model.isCheckMetadataTables()).thenReturn(true);
			when(model.isExportSampleData()).thenReturn(true);
			when(model.getNumberOfSampleDataExported()).thenReturn(500);
			when(model.isExportI18NData()).thenReturn(true);
			when(model.isExportUsers()).thenReturn(true);
			when(model.isExportAllTablesFromReferencedServers()).thenReturn(true);
			when(model.isOverwriteGroups()).thenReturn(true);
			when(model.isAllowSQLKeywords()).thenReturn(true);
			when(model.getAllowDataModelChanges()).thenReturn("srv1");
			when(model.isSkipDatabaseViewsUpdate()).thenReturn(true);
			when(model.isOverrideSequenceTypes()).thenReturn(true);
			when(model.isOverrideDefaultValues()).thenReturn(true);
			when(model.isInsertNewI18NKeysOnly()).thenReturn(true);
			when(model.getImportUserPolicy()).thenReturn(1);
			when(model.isAddUsersToAdminGroup()).thenReturn(true);
			when(model.isUpdateSequences()).thenReturn(true);
			when(model.isAutomaticallyUpgradeRepository()).thenReturn(true);
			when(model.isCreateTomcatContextXML()).thenReturn(true);
			when(model.isAntiResourceLocking()).thenReturn(true);
			when(model.isClearReferencesStatic()).thenReturn(true);
			when(model.isClearReferencesStopThreads()).thenReturn(true);
			when(model.isClearReferencesStopTimerThreads()).thenReturn(true);
			when(model.isUseAsRealAdminUser()).thenReturn(true);
			when(model.getLicenses()).thenReturn(List.of(new License("Comp", "CODE-1", "5")));
			when(model.getUserHome()).thenReturn("/home/someoneelse");
			when(model.isOverwriteDeployedDBServerProperties()).thenReturn(true);
			when(model.isOverwriteDeployedServoyProperties()).thenReturn(true);
			when(model.getLog4jConfigurationFile()).thenReturn("log4j.xml");
			when(model.getWebXMLFileName()).thenReturn("web.xml");
			when(model.isPrecompressBrotli()).thenReturn(true);
			when(model.isPrecompressGzip()).thenReturn(true);
			when(model.isInjectTomcatPrecompressed()).thenReturn(true);
			when(model.exportNG2Mode()).thenReturn("false");

			String commandLine;
			try
			{
				System.setProperty("os.name", "Linux");
				commandLine = run();
			}
			finally
			{
				System.setProperty("os.name", originalOsName);
			}

			assertEquals(prefix("sh") + " -o . -warFileName other.war -pfw my.properties -as /as -defaultAdminUser admin -defaultAdminPassword pw -dbi" +
				" -d drv1.jar -pi p1.jar -nas solA solB -pluginLocations /custom/ /extra/ -crefs all -srefs s2" +
				" -md -checkmd -sd -sdcount 500 -i18n -users -tables -overwriteGroups -allowSQLKeywords -allowDataModelChanges srv1" +
				" -skipDatabaseViewsUpdate -overrideSequenceTypes -overrideDefaultValues -insertNewI18NKeysOnly" +
				" -addUsersToAdminGroup -updateSequence -upgradeRepository" +
				" -antiResourceLocking -clearReferencesStatic -clearReferencesStopThreads -clearReferencesStopTimerThreads -useAsRealAdminUser" +
				" -license.1.company_name Comp -license.1.code CODE-1 -license.1.licenses 5 -userHomeDirectory /home/someoneelse" +
				" -overwriteAllProperties -log4jConfigurationFile log4j.xml -webXmlFileName web.xml" +
				" -precompressBrotli -precompressGzip -injectTomcatPrecompressed -ng2 false\"", commandLine);
		}

		@Test
		void userPickedComponentsAreListedWithoutTheSolutionOnes()
		{
			when(model.getComponentsUsedExplicitlyBySolution()).thenReturn(Set.of("b"));
			when(model.getAllExportedComponents()).thenReturn(Set.of("b", "c", "d"));
			when(model.getComponentsToExportWithoutUnderTheHoodOnes()).thenReturn(new TreeSet<>(Set.of("b", "c")));
			assertTrue(run().contains(" -crefs c -srefs "));
		}

		@Test
		void allPickableServicesGiveSrefsAll()
		{
			when(model.getAllExportedServicesWithoutSabloServices()).thenReturn(Set.of("s1"));
			when(wizard.servicesSelectionPage.checkThatAllPickableArePresentIn(Set.of("s1"))).thenReturn(true);
			assertTrue(run().contains(" -crefs -srefs all "));
		}

		@Test
		void contextFileNameReplacesTheContextFlags()
		{
			when(model.getTomcatContextXMLFileName()).thenReturn("ctx.xml");
			when(model.isCreateTomcatContextXML()).thenReturn(true);
			when(model.isAntiResourceLocking()).thenReturn(true);
			String commandLine = run();
			assertAll(
				() -> assertTrue(commandLine.contains(" -contextFileName ctx.xml"), commandLine),
				() -> assertFalse(commandLine.contains(" -antiResourceLocking"), commandLine));
		}

		@Test
		void userHomeOfTheDeveloperIsNotWritten()
		{
			when(model.getUserHome()).thenReturn(System.getProperty("user.home"));
			assertFalse(run().contains(" -userHomeDirectory"));
		}

		@ParameterizedTest
		@NullAndEmptySource
		@ValueSource(strings = "true")
		void defaultNg2ModeIsNotWritten(String ng2Mode)
		{
			when(model.exportNG2Mode()).thenReturn(ng2Mode);
			assertFalse(run().contains(" -ng2"));
		}

		@Test
		void sampleDataCountIsOnlyWrittenWithSampleData()
		{
			when(model.getNumberOfSampleDataExported()).thenReturn(500);
			assertFalse(run().contains(" -sdcount"));
		}

		@Test
		void defaultPluginLocationIsNotWritten()
		{
			when(model.getPluginLocations()).thenReturn(List.of("plugins/", "/extra/"));
			assertFalse(run().contains(" -pluginLocations"));
		}
	}

	@Nested
	class PerformFinish
	{
		private final IWizardPage otherPage = mock(IWizardPage.class);

		@BeforeEach
		void setUpFinish()
		{
			when(container.getCurrentPage()).thenReturn(otherPage);
			settings.put("export.no_validators_or_converters.question", true);
		}

		@Test
		void finishOnTheLastFilePageDoesNothing()
		{
			when(container.getCurrentPage()).thenReturn(wizard.fileSelectionPage);
			when(wizard.fileSelectionPage.getNextPage()).thenReturn(null);
			assertFalse(wizard.performFinish());
			verify(wizard.nonActiveSolutionPage, never()).storeInput();
		}

		@Test
		void invalidLicenseInThePropertiesFileShowsThePropertiesPage() throws Exception
		{
			when(model.getServoyPropertiesFileName()).thenReturn("my.properties");
			when(model.checkAndAutoUpgradeLicenses()).thenReturn(new Object[] { Boolean.FALSE, "CODE-1", " Expired." });
			assertFalse(wizard.performFinish());
			verify(container).showPage(wizard.servoyPropertiesSelectionPage);
			verify(wizard.servoyPropertiesSelectionPage).setErrorMessage("License code 'CODE-1' defined in the selected properties file is invalid. Expired.");
			verify(container, never()).run(anyBoolean(), anyBoolean(), any());
		}

		@Test
		void invalidLicenseWithoutReasonHasNoSuffix()
		{
			when(model.getServoyPropertiesFileName()).thenReturn("my.properties");
			when(model.checkAndAutoUpgradeLicenses()).thenReturn(new Object[] { Boolean.FALSE, "CODE-1", null });
			assertFalse(wizard.performFinish());
			verify(wizard.servoyPropertiesSelectionPage).setErrorMessage("License code 'CODE-1' defined in the selected properties file is invalid.");
		}

		@Test
		void invalidLicenseWithoutPropertiesFileShowsTheLicensePage() throws Exception
		{
			License license = new License("Comp", "CODE-1", "5");
			when(model.getLicenses()).thenReturn(List.of(license));
			IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
			try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class))
			{
				registry.when(ApplicationServerRegistry::get).thenReturn(server);
				assertFalse(wizard.performFinish());
			}
			verify(container).showPage(wizard.licenseConfigurationPage);
			verify(wizard.licenseConfigurationPage).setErrorMessage("License CODE-1 is not valid and cannot be auto upgraded.");
			verify(container, never()).run(anyBoolean(), anyBoolean(), any());
		}

		@Test
		void validInputStartsTheExport() throws Exception
		{
			wizard.exportNonActiveSolutionsDialog = false;
			when(model.isExportNonActiveSolutions()).thenReturn(true);
			when(model.getPlugins()).thenReturn(new ArrayList<>());
			when(model.getServoyPropertiesFileName()).thenReturn("my.properties");
			assertTrue(wizard.performFinish());
			assertAll(
				() -> verify(wizard.nonActiveSolutionPage).storeInput(),
				() -> verify(wizard.driverSelectionPage).storeInput(),
				() -> verify(wizard.pluginSelectionPage).storeInput(),
				() -> verify(wizard.serversSelectionPage).storeInput(),
				() -> verify(wizard.componentsSelectionPage).storeInput(),
				() -> verify(wizard.servicesSelectionPage).storeInput(),
				() -> verify(model).waitForSearchJobToFinish(),
				() -> verify(model).saveSettings(settings),
				() -> verify(container).run(eq(true), eq(true), any(IRunnableWithProgress.class)));
		}

		@Test
		void jasperReportsPullsInItsRequiredPlugins()
		{
			List<String> plugins = new ArrayList<>(List.of("servoy_jasperreports.jar", "images.jar"));
			when(model.getPlugins()).thenReturn(plugins);
			when(model.getServoyPropertiesFileName()).thenReturn("my.properties");
			assertTrue(wizard.performFinish());
			assertEquals(List.of("servoy_jasperreports.jar", "images.jar", "pdf_output.jar", "jakarta-poi.jar"), plugins);
		}

		@Test
		void convertersAndValidatorsPresentMarksTheQuestionAsAsked()
		{
			settings.put("export.no_validators_or_converters.question", false);
			List<String> plugins = new ArrayList<>(List.of("converters.jar", "default_validators.jar"));
			when(model.getPlugins()).thenReturn(plugins);
			when(model.getServoyPropertiesFileName()).thenReturn("my.properties");
			assertTrue(wizard.performFinish());
			assertAll(
				() -> assertTrue(settings.getBoolean("export.no_validators_or_converters.question")),
				() -> assertEquals(List.of("converters.jar", "default_validators.jar"), plugins));
		}

		@Test
		void failingContainerRunReturnsFalse() throws Exception
		{
			when(model.getPlugins()).thenReturn(new ArrayList<>());
			when(model.getServoyPropertiesFileName()).thenReturn("my.properties");
			doThrow(new InvocationTargetException(new RuntimeException("boom"))).when(container).run(anyBoolean(), anyBoolean(), any());
			assertFalse(wizard.performFinish());
		}
	}

	@Nested
	class CheckAndAutoUpgradeLicenses
	{
		private final IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
		private final License license = new License("Comp", "CODE-1", "5");

		@BeforeEach
		void setUpLicense()
		{
			when(model.getLicenses()).thenReturn(List.of(license));
		}

		private String check()
		{
			try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class))
			{
				registry.when(ApplicationServerRegistry::get).thenReturn(server);
				return wizard.checkAndAutoUpgradeLicenses();
			}
		}

		@Test
		void validLicenseGivesNull()
		{
			when(server.checkClientLicense("Comp", "CODE-1", "5")).thenReturn(true);
			assertNull(check());
			verify(server, never()).upgradeLicense(anyString(), anyString(), anyString());
		}

		@Test
		void notUpgradableLicenseGivesItsCode()
		{
			when(server.upgradeLicense("Comp", "CODE-1", "5")).thenReturn(null);
			assertEquals("CODE-1", check());
		}

		@Test
		void upgradedLicenseReplacesTheCode()
		{
			when(server.upgradeLicense("Comp", "CODE-1", "5")).thenReturn(new Pair<>(Boolean.TRUE, "CODE-2"));
			assertNull(check());
			verify(model).replaceLicenseCode(license, "CODE-2");
		}

		@Test
		void upgradeToTheSameCodeReplacesNothing()
		{
			when(server.upgradeLicense("Comp", "CODE-1", "5")).thenReturn(new Pair<>(Boolean.TRUE, "CODE-1"));
			assertNull(check());
			verify(model, never()).replaceLicenseCode(any(), anyString());
		}
	}

	@Nested
	class NextPage
	{
		@BeforeEach
		void addPages()
		{
			wizard.addPage(wizard.fileSelectionPage);
			wizard.addPage(wizard.databaseImportProperties);
			wizard.addPage(wizard.nonActiveSolutionPage);
			wizard.addPage(wizard.userHomeSelectionPage);
			wizard.addPage(wizard.componentsSelectionPage);
			wizard.addPage(wizard.servicesSelectionPage);
		}

		@Test
		void filePageWithoutActiveAndNonActiveSolutionsSkipsToTheDeployPage()
		{
			assertSame(wizard.userHomeSelectionPage, wizard.getNextPage(wizard.fileSelectionPage));
		}

		@Test
		void filePageWithOnlyNonActiveSolutionsGoesToTheNonActiveSolutionsPage()
		{
			when(model.isExportNonActiveSolutions()).thenReturn(true);
			assertSame(wizard.nonActiveSolutionPage, wizard.getNextPage(wizard.fileSelectionPage));
		}

		@Test
		void filePageWithActiveSolutionGoesToTheDatabasePage()
		{
			when(model.isExportActiveSolution()).thenReturn(true);
			assertSame(wizard.databaseImportProperties, wizard.getNextPage(wizard.fileSelectionPage));
		}

		@Test
		void databasePageWithoutNonActiveSolutionsSkipsThatPage()
		{
			assertSame(wizard.userHomeSelectionPage, wizard.getNextPage(wizard.databaseImportProperties));
		}

		@Test
		void databasePageWithNonActiveSolutionsGoesToThatPage()
		{
			when(model.isExportNonActiveSolutions()).thenReturn(true);
			assertSame(wizard.nonActiveSolutionPage, wizard.getNextPage(wizard.databaseImportProperties));
		}

		@Test
		void reachingTheComponentsPageInitializesTheWebObjectPagesOnce()
		{
			when(model.getComponentsUsedExplicitlyBySolution()).thenReturn(Set.of("comp"));
			when(model.getServicesUsedExplicitlyBySolution()).thenReturn(Set.of("svc"));
			assertSame(wizard.componentsSelectionPage, wizard.getNextPage(wizard.userHomeSelectionPage));
			wizard.getNextPage(wizard.userHomeSelectionPage);
			verify(wizard.componentsSelectionPage, times(1)).initialize(Set.of("comp"));
			verify(wizard.servicesSelectionPage, times(1)).initialize(Set.of("svc"));
		}

		@Test
		void leavingTheComponentsPageAfterTheQuestionEnablesFinish()
		{
			wizard.disableFinishButton = true;
			wizard.exportNonActiveSolutionsDialog = false;
			assertSame(wizard.servicesSelectionPage, wizard.getNextPage(wizard.componentsSelectionPage));
			assertFalse(wizard.disableFinishButton);
		}

		@Test
		void leavingTheComponentsPageBeforeTheQuestionKeepsFinishDisabled()
		{
			wizard.disableFinishButton = true;
			wizard.exportNonActiveSolutionsDialog = true;
			wizard.getNextPage(wizard.componentsSelectionPage);
			assertTrue(wizard.disableFinishButton);
		}
	}

	@Nested
	class ComponentAndServicePages
	{
		@Test
		void notReadyModelWaitsForTheSearch() throws Exception
		{
			when(model.isReady()).thenReturn(false);
			wizard.ensureComponentAndServicePagesAreInitialized();
			verify(container).run(eq(true), eq(true), any(IRunnableWithProgress.class));
			verify(model).waitForSearchJobToFinish();
			verify(wizard.componentsSelectionPage, never()).initialize(any());
		}

		@Test
		void failingSearchRunIsLogged() throws Exception
		{
			when(model.isReady()).thenReturn(false);
			doThrow(new InterruptedException()).when(container).run(anyBoolean(), anyBoolean(), any());
			wizard.ensureComponentAndServicePagesAreInitialized();
			verify(model, never()).waitForSearchJobToFinish();
		}

		@Test
		void searchErrorWarnsOnBothPages()
		{
			when(model.hasSearchError()).thenReturn(true);
			wizard.setupComponentAndServicePages();
			verify(wizard.componentsSelectionPage).setMessage("There was a problem finding used components, please select them manually.",
				IMessageProvider.WARNING);
			verify(wizard.servicesSelectionPage).setMessage("There was a problem finding used services, please select them manually.",
				IMessageProvider.WARNING);
		}

		@Test
		void withoutSearchErrorNoWarningIsShown()
		{
			wizard.setupComponentAndServicePages();
			verify(wizard.componentsSelectionPage, never()).setMessage(anyString(), org.mockito.ArgumentMatchers.anyInt());
			verify(wizard.componentsSelectionPage).initialize(any());
			verify(wizard.servicesSelectionPage).initialize(any());
		}
	}

	@Nested
	class FinishAndDefaults
	{
		@Test
		void disabledFinishButtonCannotFinish()
		{
			wizard.disableFinishButton = true;
			assertFalse(wizard.canFinish());
		}

		@Test
		void enabledFinishButtonFollowsThePages()
		{
			IWizardPage incomplete = mock(IWizardPage.class);
			wizard.addPage(incomplete);
			assertFalse(wizard.canFinish());
			when(incomplete.isPageComplete()).thenReturn(true);
			assertTrue(wizard.canFinish());
		}

		@Test
		void restoreDefaultsRestoresTheCurrentPage()
		{
			when(container.getCurrentPage()).thenReturn(wizard.pluginSelectionPage);
			wizard.restoreDefaults();
			verify(wizard.pluginSelectionPage).restoreDefaults();
		}

		@Test
		void restoreDefaultsIgnoresOtherPages()
		{
			IWizardPage page = mock(IWizardPage.class);
			when(container.getCurrentPage()).thenReturn(page);
			wizard.restoreDefaults();
			verify(container, times(1)).getCurrentPage();
		}
	}

	@Nested
	class Init
	{
		private final ServoyProject project = mock(ServoyProject.class);

		@BeforeEach
		void freshWizard()
		{
			wizard = newWizard(settings);
			SolutionMetaData metaData = mock(SolutionMetaData.class);
			when(metaData.getSolutionType()).thenReturn(SolutionMetaData.SOLUTION);
			when(project.getSolutionMetaData()).thenReturn(metaData);
		}

		@Test
		void noActiveProjectGivesAnErrorPage()
		{
			wizard.init(null, null);
			assertAll(
				() -> assertEquals("No active Servoy solution project found", wizard.errorPage.getName()),
				() -> assertEquals("No active Servoy solution project found", wizard.errorPage.getTitle()),
				() -> assertEquals("Please activate a Servoy solution project before trying to export", wizard.errorPage.getErrorMessage()),
				() -> assertFalse(wizard.errorPage.isPageComplete()),
				() -> assertNull(wizard.exportModel));
		}

		@Test
		void noResourcesProjectGivesAnErrorPage()
		{
			when(servoyModel.getActiveProject()).thenReturn(project);
			try (MockedConstruction<ExportWarModel> models = mockConstruction(ExportWarModel.class))
			{
				wizard.init(null, null);
				assertSame(models.constructed().get(0), wizard.exportModel);
			}
			assertAll(
				() -> assertEquals("No active Resource project found", wizard.errorPage.getTitle()),
				() -> assertEquals("Please activate a Resource project before trying to export", wizard.errorPage.getErrorMessage()),
				() -> assertTrue(wizard.exportNonActiveSolutionsDialog),
				() -> assertFalse(wizard.disableFinishButton));
		}

		private void initWithMarkers(int markers, boolean ignorableDbDown)
		{
			when(servoyModel.getActiveProject()).thenReturn(project);
			when(servoyModel.getActiveResourcesProject()).thenReturn(mock(ServoyResourcesProject.class));
			try (MockedConstruction<ExportWarModel> models = mockConstruction(ExportWarModel.class);
				MockedStatic<BuilderUtils> builder = mockStatic(BuilderUtils.class);
				MockedStatic<TableDefinitionUtils> tables = mockStatic(TableDefinitionUtils.class))
			{
				builder.when(() -> BuilderUtils.getMarkers(project)).thenReturn(markers);
				tables.when(() -> TableDefinitionUtils.hasDbDownErrorMarkersThatCouldBeIgnoredOnExport(any())).thenReturn(ignorableDbDown);
				wizard.init(null, null);
			}
		}

		@Test
		void solutionWithErrorsGivesAnErrorPage()
		{
			initWithMarkers(BuilderUtils.HAS_ERROR_MARKERS, false);
			assertAll(
				() -> assertEquals("Solution with errors", wizard.errorPage.getTitle()),
				() -> assertEquals("Cannot export solution with errors, please fix them first", wizard.errorPage.getErrorMessage()),
				() -> assertNull(wizard.exportConfirmationPage));
		}

		@Test
		void onlyIgnorableDatabaseErrorsAskForConfirmation()
		{
			initWithMarkers(BuilderUtils.HAS_ERROR_MARKERS, true);
			assertAll(
				() -> assertInstanceOf(ExportConfirmationPage.class, wizard.exportConfirmationPage),
				() -> assertNull(wizard.errorPage));
		}

		@Test
		void solutionWithoutErrorsHasNoErrorPage()
		{
			initWithMarkers(BuilderUtils.HAS_WARNING_MARKERS, false);
			assertAll(
				() -> assertNull(wizard.errorPage),
				() -> assertNull(wizard.exportConfirmationPage),
				() -> assertNotNull(wizard.exportModel));
		}
	}

	@Nested
	class AddPages
	{
		@Test
		void errorPageIsTheOnlyPage()
		{
			wizard.init(null, null);
			wizard.addPages();
			assertEquals(List.of(wizard.errorPage), Arrays.asList(wizard.getPages()));
		}

		@Test
		void allPagesAreAddedInOrder()
		{
			IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
			IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
			IPluginManagerInternal pluginManager = mock(IPluginManagerInternal.class);
			when(server.getServerManager()).thenReturn(serverManager);
			when(server.getPluginManager()).thenReturn(pluginManager);
			when(serverManager.getServerNames(true, true, true, false)).thenReturn(new String[] { "srv1" });
			when(model.getServerConfiguration(anyString())).thenAnswer(inv -> new ServerConfiguration(inv.getArgument(0)));

			ServoyResourcesProject resources = resourcesProject("res");
			ServoyResourcesProject otherResources = resourcesProject("otherRes");
			when(servoyModel.getActiveResourcesProject()).thenReturn(resources);
			ServoyProject active = servoyProject("active", resources);
			ServoyProject zeta = servoyProject("zeta", resources);
			ServoyProject alpha = servoyProject("alpha", resources);
			ServoyProject foreign = servoyProject("foreign", otherResources);
			ServoyProject noResources = servoyProject("noResources", null);
			when(servoyModel.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { active });
			when(servoyModel.getServoyProjects()).thenReturn(new ServoyProject[] { active, zeta, foreign, alpha, noResources });

			wizard.exportConfirmationPage = new ExportConfirmationPage();
			try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class);
				MockedStatic<WebComponentSpecProvider> components = mockStatic(WebComponentSpecProvider.class);
				MockedStatic<WebServiceSpecProvider> services = mockStatic(WebServiceSpecProvider.class))
			{
				registry.when(ApplicationServerRegistry::get).thenReturn(server);
				components.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(mock(SpecProviderState.class));
				services.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(mock(SpecProviderState.class));
				wizard.addPages();
			}

			List<String> names = Arrays.stream(wizard.getPages()).map(IWizardPage::getName).collect(Collectors.toList());
			assertAll(
				() -> assertEquals(List.of("export confirmation page", "warfileselection", "Database Import Properties", "noneactivesolutions",
					"userhomepage", "pluginpage", "driverpage", "componentspage", "servicespage", "defaultAdminPage", "servoypropertyselection",
					"licensepage", "serverspage", "serverconf:srv1", "serverconf:repository_server"), names),
				() -> assertEquals(List.of("alpha", "zeta"), wizard.nonActiveSolutionPage.input));
		}

		private ServoyResourcesProject resourcesProject(String name)
		{
			ServoyResourcesProject resources = mock(ServoyResourcesProject.class);
			IProject project = mock(IProject.class);
			when(project.getName()).thenReturn(name);
			when(resources.getProject()).thenReturn(project);
			return resources;
		}

		private ServoyProject servoyProject(String name, ServoyResourcesProject resources)
		{
			ServoyProject servoyProject = mock(ServoyProject.class);
			IProject project = mock(IProject.class);
			when(project.getName()).thenReturn(name);
			when(servoyProject.getProject()).thenReturn(project);
			when(servoyProject.getResourcesProject()).thenReturn(resources);
			return servoyProject;
		}
	}
}
