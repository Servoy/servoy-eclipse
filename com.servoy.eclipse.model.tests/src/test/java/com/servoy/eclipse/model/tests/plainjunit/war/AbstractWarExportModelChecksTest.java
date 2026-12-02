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

package com.servoy.eclipse.model.tests.plainjunit.war;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License;
import com.servoy.eclipse.model.war.exporter.ServerConfiguration;
import com.servoy.eclipse.model.war.exporter.TestWarExportModel;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.Pair;

/**
 * {@link com.servoy.eclipse.model.war.exporter.AbstractWarExportModel}: the checks of the web.xml, log4j and servoy properties files, the generated
 * servoy.properties for a server with its servers and licenses, the automatic upgrade of the licenses in a properties file, the modules to export
 * and the scan of the forms and scopes for the components and services that a solution uses. The files are real, the application server, the
 * workspace and the spec providers are mocks.
 */
class AbstractWarExportModelChecksTest
{
	@TempDir
	Path temp;

	private TestWarExportModel model;
	private IServoyModel servoyModel;
	private IApplicationServerSingleton server;
	private SpecProviderState componentsState;
	private SpecProviderState servicesState;
	private final List<MockedStatic<?>> statics = new ArrayList<>();

	@BeforeEach
	void setUp()
	{
		servoyModel = ModelTestAccess.installMockServoyModel();
		server = ModelTestAccess.installMockApplicationServer();
		componentsState = mock(SpecProviderState.class);
		servicesState = mock(SpecProviderState.class);
		MockedStatic<WebComponentSpecProvider> components = Mockito.mockStatic(WebComponentSpecProvider.class);
		components.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(componentsState);
		statics.add(components);
		MockedStatic<WebServiceSpecProvider> services = Mockito.mockStatic(WebServiceSpecProvider.class);
		services.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(servicesState);
		statics.add(services);
		model = new TestWarExportModel();
		model.realFileChecks = true;
	}

	@AfterEach
	void tearDown()
	{
		for (MockedStatic<?> s : statics)
		{
			s.close();
		}
		ModelTestAccess.reset();
	}

	private File write(String name, String content) throws IOException
	{
		File file = temp.resolve(name).toFile();
		Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
		return file;
	}

	@Test
	@DisplayName("a web.xml that does not exist, is a folder or is empty is reported")
	void webXmlProblems() throws Exception
	{
		model.webXMLFileName = temp.resolve("missing.xml").toString();
		assertEquals("Specified web.xml file doesn't exist.", model.checkWebXML());

		model.webXMLFileName = temp.toString();
		assertEquals("Specified web.xml file is a folder.", model.checkWebXML());

		model.webXMLFileName = write("empty.xml", "  \n").getAbsolutePath();
		assertEquals("Specified web.xml file has no content", model.checkWebXML());
	}

	@Test
	@DisplayName("a web.xml without the servoy version comment is not a servoy web.xml")
	void webXmlWithoutVersion() throws Exception
	{
		model.webXMLFileName = write("plain.xml", "<web-app/>").getAbsolutePath();

		assertTrue(model.checkWebXML().startsWith("Specified web.xml file is not a valid servoy web.xml file"), model.checkWebXML());
	}

	@Test
	@DisplayName("a web.xml with another version than the shipped one asks to regenerate it")
	void webXmlOldVersion() throws Exception
	{
		model.webXMLFileName = write("old.xml", "<!-- servoy web.xml version:1 --><web-app/>").getAbsolutePath();

		String message = model.checkWebXML();

		assertTrue(message.contains("has a different version (1)") && message.contains("please regenerate the web.xml first"), message);
	}

	@Test
	@DisplayName("a web.xml with the shipped version is accepted, and no file at all is accepted")
	void webXmlCurrentVersion() throws Exception
	{
		model.webXMLFileName = write("current.xml", "<!--  servoy web.xml version:7 --><web-app/>").getAbsolutePath();
		assertNull(model.checkWebXML());

		model.webXMLFileName = null;
		assertNull(model.checkWebXML());
	}

	@Test
	@DisplayName("the log4j configuration file is checked for existence, being a file and having content")
	void log4jChecks() throws Exception
	{
		model.log4jConfigurationFile = temp.resolve("none.xml").toString();
		assertEquals("Specified log4j configuration file doesn't exist.", model.checkLog4jConfigurationFile());

		model.log4jConfigurationFile = temp.toString();
		assertEquals("Specified log4j configuration file is a folder.", model.checkLog4jConfigurationFile());

		model.log4jConfigurationFile = write("empty4j.xml", "").getAbsolutePath();
		assertEquals("Specified log4j configuration file has no content", model.checkLog4jConfigurationFile());

		model.log4jConfigurationFile = write("log4j.xml", "<Configuration/>").getAbsolutePath();
		assertNull(model.checkLog4jConfigurationFile());

		model.log4jConfigurationFile = null;
		assertNull(model.checkLog4jConfigurationFile());
	}

	@Test
	@DisplayName("the servoy properties file must exist and be a file")
	void servoyPropertiesFileExists() throws Exception
	{
		model.servoyPropertiesFileName = temp.resolve("nothing.properties").toString();
		assertEquals("Specified servoy properties file doesn't exist.", model.checkServoyPropertiesFileExists());

		model.servoyPropertiesFileName = temp.toString();
		assertEquals("Specified servoy properties file is a folder.", model.checkServoyPropertiesFileExists());

		model.servoyPropertiesFileName = write("servoy.properties", "a=b").getAbsolutePath();
		assertNull(model.checkServoyPropertiesFileExists());
	}

	@Test
	@DisplayName("the generated servoy.properties has the rmi settings, the user home, the licenses and one block per selected server")
	void generatePropertiesFile() throws Exception
	{
		model.startRMI = true;
		model.startRMIPort = "1234";
		model.setUserHome("/home/servoy");
		model.addLicense(new License("ACME", "abcd-1234", "5"));
		ServerConfiguration full = new ServerConfiguration("main");
		full.setServerUrl("jdbc:postgresql://localhost/main");
		full.setUserName("dbuser");
		full.setPassword("dbpass");
		full.setDriver("org.postgresql.Driver");
		full.setCatalog("cat");
		full.setSchema("  ");
		full.setMaxActive(20);
		full.setMaxIdle(5);
		full.setMaxPreparedStatementsIdle(7);
		full.setConnectionValidationType(2);
		full.setValidationQuery("select 1");
		full.setDataModelCloneFrom("template");
		full.setSkipSysTables(true);
		full.setPrefixTables(true);
		full.setQueryProcedures(true);
		full.setClientOnlyConnections(true);
		ServerConfiguration bare = new ServerConfiguration("second");
		bare.setCatalog(null);
		bare.setSchema(null);
		bare.setUserName("other");
		bare.setServerUrl("jdbc:other");
		bare.setDriver("org.Other");
		model.serverConfigurations.put("main", full);
		model.serverConfigurations.put("second", bare);
		model.selectedServerNames.add("main");
		model.selectedServerNames.add("second");
		// generatePropertiesFileContent never closes its output stream, which keeps the file locked on Windows, so it is not written in the temp dir
		File target = new File("target/generated-war-servoy.properties").getAbsoluteFile();

		model.generatePropertiesFileContent(target);

		Properties p = new Properties();
		p.load(new StringReader(Files.readString(target.toPath())));
		assertEquals("true", p.getProperty("servoy.server.start.rmi"));
		assertEquals("1234", p.getProperty("servoy.rmiStartPort"));
		assertEquals("/home/servoy", p.getProperty("servoy.user.home"));
		assertEquals("1", p.getProperty("licenseManager.numberOfLicenses"));
		assertEquals("ACME", p.getProperty("license.0.company_name"));
		assertEquals("2", p.getProperty("ServerManager.numberOfServers"));
		assertEquals("main", p.getProperty("server.0.serverName"));
		assertEquals("dbuser", p.getProperty("server.0.userName"));
		assertTrue(p.getProperty("server.0.password").startsWith("encrypted:") || !"dbpass".equals(p.getProperty("server.0.password")));
		assertEquals("cat", p.getProperty("server.0.catalog"));
		assertEquals("<empty>", p.getProperty("server.0.schema"));
		assertEquals("20", p.getProperty("server.0.maxConnectionsActive"));
		assertEquals("7", p.getProperty("server.0.maxPreparedStatementsIdle"));
		assertEquals("select 1", p.getProperty("server.0.validationQuery"));
		assertEquals("template", p.getProperty("server.0.dataModelCloneFrom"));
		assertEquals("true", p.getProperty("server.0.skipSysTables"));
		assertEquals("true", p.getProperty("server.0.clientOnlyConnections"));
		assertEquals("<none>", p.getProperty("server.1.catalog"));
		assertEquals("<none>", p.getProperty("server.1.schema"));
		assertNull(p.getProperty("server.1.validationQuery"));
		assertNull(p.getProperty("server.1.dataModelCloneFrom"));
	}

	private File licenseFile(String code) throws IOException
	{
		File file = write("licenses.properties", "licenseManager.numberOfLicenses=1\nlicense.0.product=0\nlicense.0.company_name=ACME\nlicense.0.licenses=5\nlicense.0.code=" +
			code + "\n");
		model.servoyPropertiesFileName = file.getAbsolutePath();
		return file;
	}

	@Test
	@DisplayName("valid licenses in the properties file are left alone")
	void validLicenses() throws Exception
	{
		File file = licenseFile("abcd");
		when(server.checkClientLicense("ACME", "abcd", "5")).thenReturn(Boolean.TRUE);

		assertNull(model.checkAndAutoUpgradeLicenses());
		assertTrue(Files.readString(file.toPath()).contains("license.0.code=abcd"));
	}

	@Test
	@DisplayName("an old license is upgraded and the new code is saved in the properties file")
	void upgradedLicense() throws Exception
	{
		File file = licenseFile("old");
		when(server.checkClientLicense("ACME", "old", "5")).thenReturn(Boolean.FALSE);
		when(server.upgradeLicense("ACME", "old", "5")).thenReturn(new Pair<Boolean, String>(Boolean.TRUE, "new"));

		assertNull(model.checkAndAutoUpgradeLicenses());

		Properties p = new Properties();
		p.load(new StringReader(Files.readString(file.toPath())));
		assertEquals("new", p.getProperty("license.0.code"));
		assertTrue(model.getUpgradedLicenses().isEmpty());
	}

	@Test
	@DisplayName("a license that cannot be upgraded is reported with the reason")
	void failedUpgrade() throws Exception
	{
		File file = licenseFile("old");
		when(server.checkClientLicense("ACME", "old", "5")).thenReturn(Boolean.FALSE);
		when(server.upgradeLicense("ACME", "old", "5")).thenReturn(new Pair<Boolean, String>(Boolean.FALSE, "expired"));

		assertArrayEquals(new Object[] { Boolean.FALSE, "old", "expired" }, model.checkAndAutoUpgradeLicenses());
		assertTrue(Files.readString(file.toPath()).contains("license.0.code=old"));
	}

	@Test
	@DisplayName("a properties file that cannot be read gives no upgrade result")
	void unreadableLicenseFile()
	{
		model.servoyPropertiesFileName = temp.resolve("none.properties").toString();

		assertNull(model.checkAndAutoUpgradeLicenses());
	}

	@Test
	@DisplayName("the modules to export are the names of the modules of the active solution")
	void modulesToExport()
	{
		ServoyProject first = module("one");
		ServoyProject second = module("two");
		when(servoyModel.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { first, second });

		assertArrayEquals(new String[] { "one", "two" }, new TestWarExportModel().abstractModulesToExport());
	}

	private ServoyProject module(String name)
	{
		Solution solution = mock(Solution.class);
		when(solution.getName()).thenReturn(name);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getSolution()).thenReturn(solution);
		return project;
	}

	@Test
	@DisplayName("the defaults of the model: no password protection, modules exported, no web packages, no import settings, db server properties overwritten")
	void defaults()
	{
		assertArrayEquals(new Object[] { Boolean.FALSE, null, Boolean.TRUE, Boolean.FALSE, Boolean.FALSE, null, null }, model.abstractDefaults());
		assertTrue(model.isOverwriteDeployedDBServerProperties());
		assertFalse(model.isOverwriteDeployedServoyProperties());
		assertFalse(model.isSkipDatabaseViewsUpdate());
	}

	private void scanSetup(String formScript) throws Exception
	{
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(servoyModel.getFlattenedSolution()).thenReturn(flattened);
		Form form = mock(Form.class);
		when(form.getName()).thenReturn("orders");
		when(form.getNavigatorID()).thenReturn(Form.NAVIGATOR_DEFAULT);
		when(form.getAllObjects()).thenReturn(Collections.emptyIterator());
		when(flattened.getForms(false)).thenReturn(List.of(form).iterator());
		when(flattened.getAllScopes()).thenReturn(List.<Pair<String, IRootObject>> of());
		PackageSpecification<WebObjectSpecification> servoyServices = mock(PackageSpecification.class);
		Map<String, WebObjectSpecification> specs = new LinkedHashMap<>();
		specs.put("servoyservices-a", mock(WebObjectSpecification.class));
		when(servoyServices.getSpecifications()).thenReturn(specs);
		Map<String, PackageSpecification<WebObjectSpecification>> byPackage = new LinkedHashMap<>();
		byPackage.put("servoyservices", servoyServices);
		when(servicesState.getWebObjectSpecifications()).thenReturn(byPackage);

		MockedStatic<SolutionSerializer> serializer = Mockito.mockStatic(SolutionSerializer.class);
		serializer.when(() -> SolutionSerializer.getRelativePath(any(), Mockito.anyBoolean())).thenReturn("orders/");
		statics.add(serializer);
		IFile script = mock(IFile.class);
		when(script.exists()).thenReturn(formScript != null);
		if (formScript != null) when(script.getContents()).thenReturn(new ByteArrayInputStream(formScript.getBytes(StandardCharsets.UTF_8)));
		IWorkspaceRoot root = mock(IWorkspaceRoot.class);
		when(root.getFile(any(org.eclipse.core.runtime.IPath.class))).thenReturn(script);
		IWorkspace workspace = mock(IWorkspace.class);
		when(workspace.getRoot()).thenReturn(root);
		MockedStatic<ResourcesPlugin> resources = Mockito.mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(workspace);
		statics.add(resources);
	}

	@Test
	@DisplayName("scanning a solution always needs the core components and the servoy services, and the navigator for a form with the default navigator")
	void scanCoreComponents() throws Exception
	{
		scanSetup(null);
		TestWarExportModel scanned = new TestWarExportModel();

		scanned.searchComponentsAndServices();

		assertTrue(scanned.abstractComponentsNeededUnderTheHood().containsAll(
			List.of("servoycore-navigator", "servoycore-slider", "servoycore-defaultLoadingIndicator", "servoycore-errorbean", "servoycore-formcomponent",
				"servoycore-formcontainer", "servoycore-listformcomponent")),
			scanned.abstractComponentsNeededUnderTheHood().toString());
		assertEquals(java.util.Set.of("servoyservices-a"), scanned.abstractServicesNeededUnderTheHood());
	}
}
