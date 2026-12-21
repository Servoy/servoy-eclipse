package com.servoy.eclipse.exporter.setuppipeline;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Collectors;

import org.eclipse.jface.action.IAction;
import org.eclipse.jface.dialogs.DialogSettings;
import org.eclipse.jface.dialogs.IDialogSettings;
import org.eclipse.jface.resource.ImageRegistry;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.resource.ResourceLocator;
import org.eclipse.jface.wizard.IWizardPage;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.eclipse.model.war.exporter.ExportException;
import com.servoy.eclipse.model.war.exporter.ServerConfiguration;
import com.servoy.eclipse.ui.views.solutionexplorer.actions.OpenWizardAction;
import com.servoy.eclipse.warexporter.export.ExportWarModel;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.plugins.IPluginManagerInternal;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.SecuritySupport;

class SetupPipelineWizardTest
{
	@TempDir
	Path tmp;

	private IDialogSettings settings;
	private SetupPipelineWizard wizard;
	private ExportWarModel model;

	@BeforeEach
	void setUp()
	{
		settings = new DialogSettings("WarExportWizard");
		wizard = newWizard(settings);
		model = mock(ExportWarModel.class);
		wizard.exportModel = model;
		wizard.jenkinsPage = mock(SetupPipelineJenkinsCustomPage.class);
		wizard.detailsPage = mock(SetupPipelineDetailsPage.class);
		wizard.solutionsPage = mock(SetupPipelineSolutionsPage.class);
	}

	static SetupPipelineWizard newWizard(IDialogSettings dialogSettings)
	{
		try (MockedStatic<JFaceResources> jface = mockStatic(JFaceResources.class);
			MockedStatic<ExportWarModel> models = mockStatic(ExportWarModel.class))
		{
			jface.when(JFaceResources::getImageRegistry).thenReturn(mock(ImageRegistry.class));
			models.when(ExportWarModel::getDialogSettings).thenReturn(dialogSettings);
			return new SetupPipelineWizard();
		}
	}

	@Test
	void constructorUsesTheWarExportDialogSettings()
	{
		assertAll(
			() -> assertSame(settings, wizard.getDialogSettings()),
			() -> assertEquals("Servoy Cloud Pipeline Setup Wizard", wizard.getWindowTitle()));
	}

	@Test
	void initCreatesTheModelFromTheDialogSettings()
	{
		try (MockedStatic<ExportWarModel> models = mockStatic(ExportWarModel.class);
			MockedConstruction<ExportWarModel> constructed = mockConstruction(ExportWarModel.class,
				(m, context) -> assertSame(settings, context.arguments().get(0))))
		{
			models.when(ExportWarModel::getDialogSettings).thenReturn(settings);
			wizard.init(null, null);
			assertEquals(1, constructed.constructed().size());
			assertSame(constructed.constructed().get(0), wizard.exportModel);
		}
	}

	@Test
	void pipelineNeverExistsYet()
	{
		assertFalse(wizard.pipelineExists("ns", "job"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "password", "server.db.PassWord", "keystore.passphrase", "PASSPHRASE.x" })
	void secretKeysAreEncrypted(String key)
	{
		assertTrue(wizard.shouldEncrypt(key));
	}

	@ParameterizedTest
	@ValueSource(strings = { "user", "servoy.user.home", "pass" })
	void otherKeysAreNotEncrypted(String key)
	{
		assertFalse(wizard.shouldEncrypt(key));
	}

	@Test
	void addPagesAddsOneConfigurationPagePerServerAndTheRepository()
	{
		IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);
		IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
		when(server.getServerManager()).thenReturn(serverManager);
		when(server.getPluginManager()).thenReturn(mock(IPluginManagerInternal.class));
		when(serverManager.getServerNames(true, true, true, false)).thenReturn(new String[] { "repository_server", "srv1" });
		when(model.getServerConfiguration(anyString())).thenAnswer(inv -> new ServerConfiguration(inv.getArgument(0)));
		try (MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class))
		{
			registry.when(ApplicationServerRegistry::get).thenReturn(server);
			wizard.addPages();
		}
		List<String> names = Arrays.stream(wizard.getPages()).map(IWizardPage::getName).collect(Collectors.toList());
		assertEquals(List.of("Setup Pipeline Info", "Pipeline Details", "Solutions Setup", "pluginpage", "driverpage", "Jenkins-Custom Setup",
			"licensepage", "serverspage", "serverconf:repository_server", "serverconf:srv1"), names);
	}

	@Nested
	class ExportAction
	{
		private IAction exportActionFor(ServoyProject project)
		{
			IServoyModel servoyModel = mock(IServoyModel.class);
			when(servoyModel.getActiveProject()).thenReturn(project);
			try (MockedStatic<ServoyModelFinder> finder = mockStatic(ServoyModelFinder.class);
				MockedStatic<ResourceLocator> locator = mockStatic(ResourceLocator.class))
			{
				finder.when(ServoyModelFinder::getServoyModel).thenReturn(servoyModel);
				locator.when(() -> ResourceLocator.imageDescriptorFromBundle(anyString(), anyString())).thenReturn(Optional.empty());
				return wizard.getExportAction();
			}
		}

		private ServoyProject projectOfType(int solutionType)
		{
			ServoyProject project = mock(ServoyProject.class);
			SolutionMetaData metaData = mock(SolutionMetaData.class);
			when(metaData.getSolutionType()).thenReturn(solutionType);
			when(project.getSolutionMetaData()).thenReturn(metaData);
			return project;
		}

		@ParameterizedTest
		@ValueSource(ints = { SolutionMetaData.SOLUTION, SolutionMetaData.NG_CLIENT_ONLY })
		void solutionsGiveTheSetupPipelineAction(int solutionType)
		{
			IAction action = exportActionFor(projectOfType(solutionType));
			assertInstanceOf(OpenWizardAction.class, action);
			assertEquals("Setup Pipeline", action.getText());
		}

		@ParameterizedTest
		@ValueSource(ints = { SolutionMetaData.MODULE, SolutionMetaData.SMART_CLIENT_ONLY, SolutionMetaData.SERVICE })
		void otherSolutionTypesGiveNoAction(int solutionType)
		{
			assertNull(exportActionFor(projectOfType(solutionType)));
		}

		@Test
		void noActiveProjectGivesNoAction()
		{
			assertNull(exportActionFor(null));
		}
	}

	@Nested
	class CanFinish
	{
		@Test
		void existingPropertiesFileCanFinish() throws IOException
		{
			Path props = Files.writeString(tmp.resolve("servoy.properties"), "a=b");
			when(wizard.jenkinsPage.getServoyPropsPath()).thenReturn(" " + props + " ");
			assertTrue(wizard.canFinish());
			verify(wizard.detailsPage, never()).isPageComplete();
		}

		@Test
		void missingPropertiesFileCannotFinish()
		{
			when(wizard.jenkinsPage.getServoyPropsPath()).thenReturn(tmp.resolve("missing.properties").toString());
			when(wizard.detailsPage.isPageComplete()).thenReturn(true);
			when(wizard.jenkinsPage.isPageComplete()).thenReturn(true);
			when(wizard.solutionsPage.isPageComplete()).thenReturn(true);
			assertFalse(wizard.canFinish());
		}

		@Test
		void withoutPropertiesFileAllCompletePagesCanFinish()
		{
			when(wizard.jenkinsPage.getServoyPropsPath()).thenReturn("  ");
			when(wizard.detailsPage.isPageComplete()).thenReturn(true);
			when(wizard.jenkinsPage.isPageComplete()).thenReturn(true);
			when(wizard.solutionsPage.isPageComplete()).thenReturn(true);
			assertTrue(wizard.canFinish());
		}

		@ParameterizedTest
		@ValueSource(ints = { 0, 1, 2 })
		void withoutPropertiesFileOneIncompletePageCannotFinish(int incomplete)
		{
			when(wizard.jenkinsPage.getServoyPropsPath()).thenReturn("");
			when(wizard.detailsPage.isPageComplete()).thenReturn(incomplete != 0);
			when(wizard.jenkinsPage.isPageComplete()).thenReturn(incomplete != 1);
			when(wizard.solutionsPage.isPageComplete()).thenReturn(incomplete != 2);
			assertFalse(wizard.canFinish());
		}
	}

	@Nested
	class CopyFiles
	{
		private Path appServer;
		private Path customJars;

		@BeforeEach
		void setUpAppServer() throws IOException
		{
			appServer = Files.createDirectories(tmp.resolve("as"));
			customJars = tmp.resolve("custom-jars");
			when(model.getServoyApplicationServerDir()).thenReturn(appServer.toString());
		}

		@Test
		void onlyDefaultPluginsCreateNothing()
		{
			when(model.getPlugins()).thenReturn(List.of("mail.jar", "jakarta-poi"));
			wizard.copyPlugins(customJars);
			assertFalse(Files.exists(customJars.resolve("plugins")));
		}

		@Test
		void nonDefaultFileAndFolderPluginsAreCopied() throws IOException
		{
			Path plugins = Files.createDirectories(appServer.resolve("plugins"));
			Files.writeString(plugins.resolve("custom.jar"), "jar");
			Files.writeString(Files.createDirectories(plugins.resolve("folderPlugin").resolve("lib")).resolve("dep.jar"), "dep");
			Files.writeString(plugins.resolve("mail.jar"), "default");
			when(model.getPlugins()).thenReturn(List.of("custom.jar", "folderPlugin", "mail.jar"));

			wizard.copyPlugins(customJars);

			Path target = customJars.resolve("plugins");
			assertAll(
				() -> assertEquals("jar", Files.readString(target.resolve("custom.jar"))),
				() -> assertEquals("dep", Files.readString(target.resolve("folderPlugin").resolve("lib").resolve("dep.jar"))),
				() -> assertFalse(Files.exists(target.resolve("mail.jar"))));
		}

		@Test
		void onlyDefaultDriversCreateNothing()
		{
			when(model.getDrivers()).thenReturn(List.of("postgresql.jar", "h2.jar"));
			wizard.copyDrivers(customJars);
			assertFalse(Files.exists(customJars.resolve("drivers")));
		}

		@Test
		void nonDefaultExistingDriversAreCopied() throws IOException
		{
			Path drivers = Files.createDirectories(appServer.resolve("drivers"));
			Files.writeString(drivers.resolve("oracle.jar"), "ora");
			when(model.getDrivers()).thenReturn(List.of("oracle.jar", "missing.jar", "postgresql.jar"));

			wizard.copyDrivers(customJars);

			try (var listed = Files.list(customJars.resolve("drivers")))
			{
				assertEquals(List.of("oracle.jar"), listed.map(p -> p.getFileName().toString()).collect(Collectors.toList()));
			}
			assertEquals("ora", Files.readString(customJars.resolve("drivers").resolve("oracle.jar")));
		}

		@Test
		void beansTreeIsCopied() throws IOException
		{
			Path beans = Files.createDirectories(appServer.resolve("beans"));
			Files.writeString(beans.resolve("bean.jar"), "bean");
			Files.createDirectories(beans.resolve("sub"));
			Files.writeString(beans.resolve("sub").resolve("inner.jar"), "inner");

			wizard.copyBeans(customJars);

			assertAll(
				() -> assertEquals("bean", Files.readString(customJars.resolve("beans").resolve("bean.jar"))),
				() -> assertEquals("inner", Files.readString(customJars.resolve("beans").resolve("sub").resolve("inner.jar"))));
		}

		@Test
		void missingBeansFolderCreatesNothing()
		{
			wizard.copyBeans(customJars);
			assertFalse(Files.exists(customJars.resolve("beans")));
		}

		@Test
		void onlyTheGivenConfigFilesAreCopied() throws IOException
		{
			Path log4j = Files.writeString(tmp.resolve("my-log4j.xml"), "log4j");
			Path context = Files.writeString(tmp.resolve("my-context.xml"), "context");
			Path target = Files.createDirectories(tmp.resolve("jenkins-custom"));

			wizard.copyConfigFiles(target, log4j.toString(), "", context.toString());

			assertAll(
				() -> assertEquals("log4j", Files.readString(target.resolve("log4j.xml"))),
				() -> assertEquals("context", Files.readString(target.resolve("context.xml"))),
				() -> assertFalse(Files.exists(target.resolve("web.xml"))));
		}

		@Test
		void nullConfigFilesCopyNothing() throws IOException
		{
			Path target = Files.createDirectories(tmp.resolve("jenkins-custom"));
			Path web = Files.writeString(tmp.resolve("my-web.xml"), "web");
			wizard.copyConfigFiles(target, null, web.toString(), null);
			try (var listed = Files.list(target))
			{
				assertEquals(List.of("web.xml"), listed.map(p -> p.getFileName().toString()).collect(Collectors.toList()));
			}
		}

		@Test
		void onlyExistingFaviconsAreCopied() throws IOException
		{
			Path source = Files.createDirectories(tmp.resolve("favicons"));
			Files.writeString(source.resolve("favicon.ico"), "ico");
			Files.writeString(source.resolve("favicon192x192.png"), "png");
			Files.writeString(source.resolve("other.png"), "other");
			Path target = Files.createDirectories(tmp.resolve("ROOT"));

			wizard.copyFaviconFiles(source, target);

			try (var listed = Files.list(target))
			{
				assertEquals(List.of("favicon.ico", "favicon192x192.png"),
					listed.map(p -> p.getFileName().toString()).sorted().collect(Collectors.toList()));
			}
		}
	}

	@Nested
	class CreateJenkinsCustomDir
	{
		private Path jenkinsCustom;

		@BeforeEach
		void setUpPages() throws IOException
		{
			when(wizard.solutionsPage.getActiveSolutionParentDir()).thenReturn(tmp);
			when(wizard.jenkinsPage.getFaviconsDir()).thenReturn(Files.createDirectories(tmp.resolve("favicons")).toString());
			when(model.getServoyApplicationServerDir()).thenReturn(tmp.resolve("as").toString());
			when(model.getPlugins()).thenReturn(List.of());
			when(model.getDrivers()).thenReturn(List.of());
			jenkinsCustom = tmp.resolve("jenkins-custom");
		}

		@Test
		void withoutPropertiesFileTheTemplateIsGenerated() throws Exception
		{
			wizard.createJenkinsCustomDir();
			assertAll(
				() -> assertTrue(Files.isDirectory(jenkinsCustom.resolve("custom-jars"))),
				() -> assertTrue(Files.isDirectory(jenkinsCustom.resolve("server").resolve("webapps").resolve("ROOT"))));
			verify(model).generatePropertiesFileContent(new File(jenkinsCustom.toFile().getAbsolutePath(), "servoy.properties.template"));
		}

		@Test
		void failingGenerationBecomesAnExportException() throws Exception
		{
			doThrow(new IOException("disk full")).when(model).generatePropertiesFileContent(any(File.class));
			ExportException e = assertThrows(ExportException.class, () -> wizard.createJenkinsCustomDir());
			assertEquals("Couldn't generate the properties file", e.getMessage());
		}

		@Test
		void withPropertiesFileItIsRewrittenAsTemplate() throws Exception
		{
			Path props = Files.writeString(tmp.resolve("servoy.properties"), "a=b\n");
			when(wizard.jenkinsPage.getServoyPropsPath()).thenReturn(props.toString());

			wizard.createJenkinsCustomDir();

			verify(model, never()).generatePropertiesFileContent(any(File.class));
			assertEquals("b", load(jenkinsCustom.resolve("servoy.properties.template")).getProperty("a"));
		}
	}

	@Nested
	class ChangeAndWritePropertiesFile
	{
		private final IApplicationServerSingleton server = mock(IApplicationServerSingleton.class);

		private Properties rewrite(String source) throws Exception
		{
			Path sourceFile = Files.writeString(tmp.resolve("source.properties"), source);
			Path target = Files.createDirectories(tmp.resolve("jenkins-custom"));
			try (MockedStatic<SecuritySupport> security = mockStatic(SecuritySupport.class);
				MockedStatic<ApplicationServerRegistry> registry = mockStatic(ApplicationServerRegistry.class))
			{
				security.when(() -> SecuritySupport.encrypt(anyString())).thenAnswer(inv -> "E(" + inv.getArgument(0) + ")");
				registry.when(ApplicationServerRegistry::get).thenReturn(server);
				wizard.changeAndWritePropertiesFile(target, sourceFile.toFile());
			}
			return load(target.resolve("servoy.properties.template"));
		}

		@Test
		void secretsAreEncryptedOnce() throws Exception
		{
			Properties result = rewrite("db.password=secret\nkey.passphrase=phrase\nother.password=encrypted:done\nuser=bob\n");
			assertAll(
				() -> assertEquals("encrypted:E(secret)", result.getProperty("db.password")),
				() -> assertEquals("encrypted:E(phrase)", result.getProperty("key.passphrase")),
				() -> assertEquals("encrypted:done", result.getProperty("other.password")),
				() -> assertEquals("bob", result.getProperty("user")));
		}

		@Test
		void userHomeIsWrittenWhenSet() throws Exception
		{
			when(model.getUserHome()).thenReturn("/srv/home");
			assertEquals("/srv/home", rewrite("a=b\n").getProperty("servoy.user.home"));
		}

		@Test
		void blankUserHomeIsNotWritten() throws Exception
		{
			when(model.getUserHome()).thenReturn("  ");
			assertNull(rewrite("a=b\n").getProperty("servoy.user.home"));
		}

		@Test
		void socketFactoryPropertiesAreWrittenWhenAllowed() throws Exception
		{
			when(model.allowOverwriteSocketFactoryProperties()).thenReturn(true);
			Properties result = rewrite("SocketFactory.useTwoWaySocket=true\n");
			assertAll(
				() -> assertEquals("com.servoy.j2db.server.rmi.tunnel.ServerTunnelRMISocketFactoryFactory",
					result.getProperty("SocketFactory.rmiServerFactory")),
				() -> assertEquals("http&socket", result.getProperty("SocketFactory.tunnelConnectionMode")),
				() -> assertFalse(result.containsKey("SocketFactory.useTwoWaySocket")));
		}

		@Test
		void socketFactoryPropertiesAreKeptWhenNotAllowed() throws Exception
		{
			Properties result = rewrite("SocketFactory.useTwoWaySocket=true\n");
			assertAll(
				() -> assertEquals("true", result.getProperty("SocketFactory.useTwoWaySocket")),
				() -> assertNull(result.getProperty("SocketFactory.rmiServerFactory")));
		}

		@Test
		void withoutUpgradedLicensesTheLicensesAreLeftAlone() throws Exception
		{
			when(model.getUpgradedLicenses()).thenReturn(null);
			when(model.getLicenses()).thenReturn(List.of(new License("Comp", "CODE-1234", "5")));
			Properties result = rewrite("a=b\n");
			assertNull(result.getProperty("licenseManager.numberOfLicenses"));
		}

		@Test
		void licensesAreMerged() throws Exception
		{
			Map<String, String> upgraded = new HashMap<>();
			upgraded.put("FILE-0001", "FILE-0002");
			when(model.getUpgradedLicenses()).thenReturn(upgraded);
			License valid = new License("New", "NEW-0001", "3");
			License duplicate = new License("Dup", "FILE-0001", "1");
			License invalid = new License("Bad", "BAD-0001", "2");
			when(model.getLicenses()).thenReturn(new ArrayList<>(List.of(valid, duplicate, invalid)));
			when(server.checkClientLicense("New", "NEW-0001", "3")).thenReturn(true);
			when(server.checkClientLicense("Dup", "FILE-0001", "1")).thenReturn(true);
			when(server.checkClientLicense("Bad", "BAD-0001", "2")).thenReturn(false);

			Properties result = rewrite("licenseManager.numberOfLicenses=1\nlicense.0.company_name=File\nlicense.0.code=FILE-0001\nlicense.0.licenses=10\n");

			assertAll(
				() -> assertEquals("2", result.getProperty("licenseManager.numberOfLicenses")),
				() -> assertEquals("File", result.getProperty("license.0.company_name")),
				() -> assertEquals("encrypted:E(FILE-0002)", result.getProperty("license.0.code")),
				() -> assertEquals("10", result.getProperty("license.0.licenses")),
				() -> assertEquals("New", result.getProperty("license.1.company_name")),
				() -> assertEquals("encrypted:E(NEW-0001)", result.getProperty("license.1.code")),
				() -> assertEquals("3", result.getProperty("license.1.licenses")),
				() -> assertNull(result.getProperty("license.2.code")));
		}

		@Test
		void unreadableSourceFails() throws IOException
		{
			Path target = Files.createDirectories(tmp.resolve("jenkins-custom"));
			ExportException e = assertThrows(ExportException.class,
				() -> wizard.changeAndWritePropertiesFile(target, tmp.resolve("missing.properties").toFile()));
			assertEquals("Failed to overwrite properties file", e.getMessage());
		}
	}

	@Nested
	class PipelineJson
	{
		private JSONObject build(boolean includeNonActive)
		{
			return PipelineJsonBuilder.build("ns", "app", "job", "https://app", "user", "pw", "https://git/repo.git", "github.com", "main", "2027.3",
				"mainSol", includeNonActive, List.of("modA", "modB"), List.of("p1.jar"), List.of("d1.jar"));
		}

		@Test
		void everyTopLevelFieldIsSet()
		{
			JSONObject json = build(false);
			assertAll(
				() -> assertEquals("ns", json.getString("namespace")),
				() -> assertEquals("app", json.getString("applicationName")),
				() -> assertEquals("job", json.getString("jobName")),
				() -> assertEquals("https://app", json.getString("appUrl")),
				() -> assertEquals("user", json.getString("gitUsername")),
				() -> assertEquals("pw", json.getString("gitPassword")),
				() -> assertEquals("https://git/repo.git", json.getString("gitUrl")),
				() -> assertEquals("main", json.getString("currentBranch")),
				() -> assertEquals("github.com", json.getString("repositoryHost")));
		}

		@Test
		void exporterSettingsWithoutNonActiveSolutions()
		{
			JSONObject settingsJson = build(false).getJSONObject("exporterSettings");
			assertAll(
				() -> assertEquals("mainSol", settingsJson.getString("active_solution")),
				() -> assertEquals("2027.3", settingsJson.getString("servoy_version")),
				() -> assertEquals(List.of("p1.jar"), toList(settingsJson.getJSONArray("includedPlugins"))),
				() -> assertEquals(List.of("d1.jar"), toList(settingsJson.getJSONArray("includedDrivers"))),
				() -> assertFalse(settingsJson.has("non_activeSolutions")));
		}

		@Test
		void exporterSettingsWithNonActiveSolutions()
		{
			assertEquals(List.of("modA", "modB"), toList(build(true).getJSONObject("exporterSettings").getJSONArray("non_activeSolutions")));
		}

		private List<Object> toList(JSONArray array)
		{
			List<Object> list = new ArrayList<>();
			for (int i = 0; i < array.length(); i++)
			{
				list.add(array.get(i));
			}
			return list;
		}
	}

	static Properties load(Path file) throws IOException
	{
		Properties properties = new Properties();
		try (InputStream in = new FileInputStream(file.toFile()))
		{
			properties.load(in);
		}
		return properties;
	}
}
