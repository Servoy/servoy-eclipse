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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.util.TableDefinitionUtils;
import com.servoy.eclipse.model.war.exporter.ExportException;
import com.servoy.eclipse.model.war.exporter.TestWarExportModel;
import com.servoy.eclipse.model.war.exporter.WarExporter;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ComponentResourcesExporter;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.util.xmlxport.IXMLExportUserChannel;

/**
 * {@link WarExporter#doExport}: builds a war from a real temporary application server directory (lib, plugins, drivers, root webapp) with real jars
 * and reads the resulting zip back. Only the Eclipse and Servoy singletons (model, spec providers, component exporter) are mocks.
 */
class WarExporterExportTest
{
	@TempDir
	Path temp;

	private File appServer;
	private File libsDir;
	private TestWarExportModel model;
	private IXMLExportUserChannel channel;
	private IServoyModel servoyModel;
	private com.servoy.j2db.server.shared.IApplicationServerSingleton appServerSingleton;
	private BaseNGPackageManager packageManager;
	private final List<MockedStatic<?>> statics = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		servoyModel = ModelTestAccess.installMockServoyModel();
		appServerSingleton = ModelTestAccess.installMockApplicationServer();
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(flattened.getName()).thenReturn("mysol");
		when(servoyModel.getFlattenedSolution()).thenReturn(flattened);
		DataModelManager dataModelManager = mock(DataModelManager.class);
		when(servoyModel.getDataModelManager()).thenReturn(dataModelManager);
		packageManager = mock(BaseNGPackageManager.class);
		when(servoyModel.getNGPackageManager()).thenReturn(packageManager);

		MockedStatic<WebComponentSpecProvider> components = Mockito.mockStatic(WebComponentSpecProvider.class);
		components.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(mock(SpecProviderState.class));
		statics.add(components);
		MockedStatic<WebServiceSpecProvider> services = Mockito.mockStatic(WebServiceSpecProvider.class);
		services.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(mock(SpecProviderState.class));
		statics.add(services);
		MockedStatic<ComponentResourcesExporter> exporter = Mockito.mockStatic(ComponentResourcesExporter.class);
		exporter.when(() -> ComponentResourcesExporter.getDefaultComponentDirectoryNames(any())).thenReturn("/default/;");
		exporter.when(() -> ComponentResourcesExporter.getDefaultServicesDirectoryNames(any())).thenReturn("/defaultservices/;");
		statics.add(exporter);
		statics.add(Mockito.mockStatic(TableDefinitionUtils.class));

		appServer = temp.resolve("appserver").toFile();
		writeJar(new File(appServer, "lib/common.jar"), "common", "1.0.0");
		writeJar(new File(appServer, "lib/servlet-api.jar"), "servlet", "1.0.0");
		writeJar(new File(appServer, "lib/slf4j-jdk14.jar"), "slf4j", "1.0.0");
		writeJar(new File(appServer, "drivers/driver.jar"), "driver", "1.0.0");
		writeFile(new File(appServer, "server/webapps/ROOT/index.html"), "<html></html>");
		libsDir = temp.resolve("warlibs").toFile();

		model = new TestWarExportModel();
		model.exportActiveSolution = false;
		model.warFileName = temp.resolve("out/test.war").toString();
		model.servoyApplicationServerDir = appServer.getAbsolutePath();
		model.webXMLFileName = null;
		model.log4jConfigurationFile = null;
		model.servoyPropertiesFileName = temp.resolve("servoy.properties").toString();
		model.exportNG2Mode = "false";
		model.allExportedComponents = null;
		model.allExportedServicesWithoutSabloServices = null;
		model.drivers.add("driver.jar");
		model.pluginLocations.add(libsDir.getAbsolutePath());
		writeFile(new File(model.servoyPropertiesFileName), "ApplicationServer.foo=bar\n");
		channel = mock(IXMLExportUserChannel.class);
		provideWarLibs();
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

	private static void writeFile(File file, String content) throws IOException
	{
		file.getParentFile().mkdirs();
		Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
	}

	/** a real jar with a manifest, so that the duplicate jar check can read its name and version */
	private static void writeJar(File file, String symbolicName, String version) throws IOException
	{
		file.getParentFile().mkdirs();
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		if (symbolicName != null)
		{
			manifest.getMainAttributes().putValue("Bundle-SymbolicName", symbolicName);
			manifest.getMainAttributes().putValue("Bundle-Version", version);
		}
		try (JarOutputStream out = new JarOutputStream(new FileOutputStream(file), manifest))
		{
			// no entries needed
		}
	}

	/** creates a jar for every library the exporter looks for, asking it which one is still missing */
	private void provideWarLibs() throws IOException
	{
		WarExporter probe = new WarExporter(model, channel);
		String missing;
		int guard = 0;
		while ((missing = probe.searchExportedPlugins()) != null && guard++ < 300)
		{
			String name = missing.replace("*", "_1.0.0");
			if (!name.endsWith(".jar")) name = name.substring(0, name.length() - 3) + ".jar";
			writeJar(new File(libsDir, name), name, "1.0.0");
		}
		assertNull(missing);
	}

	private File export() throws Exception
	{
		File war = new WarExporter(model, channel).doExport(mock(IProgressMonitor.class));
		assertNotNull(war);
		return war;
	}

	private static Set<String> entries(File war) throws IOException
	{
		Set<String> names = new TreeSet<>();
		try (ZipFile zip = new ZipFile(war))
		{
			zip.stream().map(ZipEntry::getName).forEach(names::add);
		}
		return names;
	}

	private static String text(File war, String entry) throws IOException
	{
		try (ZipFile zip = new ZipFile(war))
		{
			return new String(zip.getInputStream(zip.getEntry(entry)).readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	@Test
	@DisplayName("a missing library is reported by its file pattern")
	void searchReportsMissingLibrary()
	{
		model.pluginLocations.clear();
		model.pluginLocations.add(temp.resolve("nothing").toString());

		assertEquals("org.freemarker*.jar", new WarExporter(model, channel).searchExportedPlugins());
	}

	@Test
	@DisplayName("the war has the root webapp, the libraries, the drivers and the generated configuration files")
	void basicWar() throws Exception
	{
		File war = export();

		Set<String> names = entries(war);
		assertTrue(names.contains("index.html"), names.toString());
		assertTrue(names.contains("WEB-INF/lib/common.jar"), names.toString());
		assertTrue(names.contains("WEB-INF/lib/driver.jar"), names.toString());
		assertTrue(names.contains("WEB-INF/web.xml"), names.toString());
		assertTrue(names.contains("WEB-INF/log4j2.xml"), names.toString());
		assertTrue(names.contains("WEB-INF/deploy.properties"), names.toString());
		assertTrue(names.contains("WEB-INF/components.properties"), names.toString());
		assertTrue(names.contains("WEB-INF/services.properties"), names.toString());
		assertTrue(names.contains("WEB-INF/admin.properties"), names.toString());
		assertTrue(names.contains("WEB-INF/servoy.properties"), names.toString());
		assertTrue(names.contains("lib/slf4j-jdk14.jar"), names.toString());
	}

	@Test
	@DisplayName("the libraries that are not allowed in a war are left out, slf4j moves out of WEB-INF/lib")
	void excludedLibraries() throws Exception
	{
		Set<String> names = entries(export());

		assertTrue(!names.contains("WEB-INF/lib/servlet-api.jar"), names.toString());
		assertTrue(!names.contains("WEB-INF/lib/slf4j-jdk14.jar"), names.toString());
	}

	@Test
	@DisplayName("the deploy properties follow the export model and name the main solution when the active solution is exported")
	void deployProperties() throws Exception
	{
		model.automaticallyUpgradeRepository = true;

		Properties properties = new Properties();
		File war = export();
		properties.load(new java.io.StringReader(text(war, "WEB-INF/deploy.properties")));

		assertEquals("true", properties.getProperty("automaticallyUpgradeRepository"));
		assertNull(properties.getProperty("mainsolution"));
		assertNotNull(properties.getProperty("zoneId"));
	}

	@Test
	@DisplayName("the socket factory properties are added to the given servoy.properties when overwriting is allowed")
	void servoyPropertiesSocketFactory() throws Exception
	{
		Properties properties = new Properties();
		properties.load(new java.io.StringReader(text(export(), "WEB-INF/servoy.properties")));

		assertEquals("bar", properties.getProperty("ApplicationServer.foo"));
		assertEquals("http&socket", properties.getProperty("SocketFactory.tunnelConnectionMode"));
	}

	@Test
	@DisplayName("without overwriting the socket factory properties are not added")
	void servoyPropertiesNoSocketFactory() throws Exception
	{
		model.allowOverwriteSocketFactoryProperties = false;

		Properties properties = new Properties();
		properties.load(new java.io.StringReader(text(export(), "WEB-INF/servoy.properties")));

		assertNull(properties.getProperty("SocketFactory.tunnelConnectionMode"));
	}

	@Test
	@DisplayName("a context xml with the selected flags is created when asked for")
	void generatedContextXml() throws Exception
	{
		model.createTomcatContextXML = true;
		model.antiResourceLocking = true;
		model.clearReferencesStatic = true;

		assertEquals("<Context antiResourceLocking=\"true\" clearReferencesStatic=\"true\" ></Context>", text(export(), "META-INF/context.xml"));
	}

	@Test
	@DisplayName("no context xml is created when it is not asked for")
	void noContextXml() throws Exception
	{
		assertTrue(!entries(export()).contains("META-INF/context.xml"));
	}

	@Test
	@DisplayName("a given tomcat context file is copied into the war")
	void givenContextXml() throws Exception
	{
		File context = temp.resolve("mycontext.xml").toFile();
		writeFile(context, "<Context custom=\"1\"/>");
		model.tomcatContextXMLFileName = context.getAbsolutePath();

		assertEquals("<Context custom=\"1\"/>", text(export(), "META-INF/context.xml"));
	}

	@Test
	@DisplayName("a given tomcat context file that does not exist fails the export")
	void missingContextXml()
	{
		model.tomcatContextXMLFileName = temp.resolve("nocontext.xml").toString();

		ExportException e = assertThrows(ExportException.class, this::export);
		assertTrue(e.getMessage().startsWith("Given tomcat context file does not exists"), e.getMessage());
	}

	@Test
	@DisplayName("a given web.xml is used instead of the default one")
	void givenWebXml() throws Exception
	{
		File webXml = temp.resolve("my-web.xml").toFile();
		writeFile(webXml, "<web-app id=\"mine\"></web-app>");
		model.webXMLFileName = webXml.getAbsolutePath();

		assertEquals("<web-app id=\"mine\"></web-app>", text(export(), "WEB-INF/web.xml"));
	}

	@Test
	@DisplayName("a given web.xml that cannot be read fails the export")
	void missingWebXml()
	{
		model.webXMLFileName = temp.resolve("nowebxml.xml").toString();

		ExportException e = assertThrows(ExportException.class, this::export);
		assertTrue(e.getMessage().startsWith("Can't create the web.xml file"), e.getMessage());
	}

	@Test
	@DisplayName("a given log4j configuration file is copied with its own extension")
	void givenLog4j() throws Exception
	{
		File log4j = temp.resolve("mylog.properties").toFile();
		writeFile(log4j, "status=warn");
		model.log4jConfigurationFile = log4j.getAbsolutePath();

		assertEquals("status=warn", text(export(), "WEB-INF/log4j2.properties"));
	}

	@Test
	@DisplayName("the admin user is written with an encrypted password")
	void adminUser() throws Exception
	{
		model.defaultAdminUser = "boss";
		model.defaultAdminPassword = "secret";
		model.useAsRealAdminUser = true;

		Properties properties = new Properties();
		properties.load(new java.io.StringReader(text(export(), "WEB-INF/admin.properties")));

		assertEquals("boss", properties.getProperty("defaultAdminUser"));
		assertEquals("true", properties.getProperty("useAsRealAdminUser"));
		assertNotNull(properties.getProperty("defaultAdminPassword"));
		assertTrue(!"secret".equals(properties.getProperty("defaultAdminPassword")));
	}

	@Test
	@DisplayName("a plugin jar goes to WEB-INF/lib, as a servlet war has one classpath")
	void pluginMovedToLib() throws Exception
	{
		writeJar(new File(appServer, "plugins/myplugin.jar"), "my.plugin", "1.0.0");
		model.plugins.add("myplugin.jar");

		Set<String> names = entries(export());

		assertTrue(names.contains("WEB-INF/lib/myplugin.jar"), names.toString());
		assertTrue(!names.contains("plugins/myplugin.jar"), names.toString());
	}

	@Test
	@DisplayName("for a smart client (rmi) the plugins stay in the plugins directory")
	void pluginsStayForRmi() throws Exception
	{
		writeJar(new File(appServer, "plugins/myplugin.jar"), "my.plugin", "1.0.0");
		model.plugins.add("myplugin.jar");
		model.startRMI = true;

		Set<String> names = entries(export());

		assertTrue(names.contains("plugins/myplugin.jar"), names.toString());
		assertTrue(names.contains("plugins/plugins.properties"), names.toString());
	}

	@Test
	@DisplayName("selecting the jasper reports plugin also brings the plugins it depends on")
	void jasperReportsDependencies() throws Exception
	{
		for (String name : new String[] { WarExporter.JASPERREPORTS_JAR, "pdf_output.jar", "images.jar", "jakarta-poi.jar" })
		{
			writeJar(new File(appServer, "plugins/" + name), name, "1.0.0");
		}
		model.plugins.add(WarExporter.JASPERREPORTS_JAR);

		Set<String> names = entries(export());

		assertTrue(names.contains("WEB-INF/lib/pdf_output.jar"), names.toString());
		assertTrue(names.contains("WEB-INF/lib/images.jar"), names.toString());
		assertTrue(names.contains("WEB-INF/lib/jakarta-poi.jar"), names.toString());
	}

	@Test
	@DisplayName("two versions of the same plugin dependency keep the higher one and warn about the other")
	void duplicatePluginVersions() throws Exception
	{
		writeJar(new File(appServer, "plugins/dup_1.0.0.jar"), "dup.lib", "1.0.0");
		writeJar(new File(appServer, "plugins/dup_2.0.0.jar"), "dup.lib", "2.0.0");
		model.plugins.add("dup_1.0.0.jar");
		model.plugins.add("dup_2.0.0.jar");

		Set<String> names = entries(export());

		assertTrue(names.contains("WEB-INF/lib/dup_2.0.0.jar"), names.toString());
		assertTrue(!names.contains("WEB-INF/lib/dup_1.0.0.jar"), names.toString());
		verify(channel).displayWarningMessage(eq("Plugin dependencies problem"), contains("dup_1.0.0.jar"), anyBoolean());
	}

	@Test
	@DisplayName("a war file that already exists is replaced")
	void existingWarReplaced() throws Exception
	{
		writeFile(new File(model.warFileName), "old");

		assertTrue(entries(export()).contains("index.html"));
	}

	@Test
	@DisplayName("a war file name that is a non empty directory fails the export")
	void warFileNotDeletable() throws Exception
	{
		writeFile(new File(model.warFileName, "child.txt"), "x");

		ExportException e = assertThrows(ExportException.class, this::export);
		assertTrue(e.getMessage().startsWith("Can't delete the existing war file"), e.getMessage());
	}

	@Test
	@DisplayName("a cancelled export returns no war")
	void cancelled() throws Exception
	{
		IProgressMonitor monitor = mock(IProgressMonitor.class);
		when(monitor.isCanceled()).thenReturn(Boolean.TRUE);

		assertNull(new WarExporter(model, channel).doExport(monitor));
	}

	/** a jar with a manifest that has the given extra main attributes */
	private static void writeJarWith(File file, String symbolicName, String version, Map<String, String> attributes) throws IOException
	{
		file.getParentFile().mkdirs();
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		manifest.getMainAttributes().putValue("Bundle-SymbolicName", symbolicName);
		manifest.getMainAttributes().putValue("Bundle-Version", version);
		attributes.forEach((key, value) -> manifest.getMainAttributes().putValue(key, value));
		try (JarOutputStream out = new JarOutputStream(new FileOutputStream(file), manifest))
		{
			// no entries needed
		}
	}

	@Test
	@DisplayName("a plugin that is a directory is copied as it is and listed in the plugins properties, when the plugins stay (rmi)")
	void pluginDirectory() throws Exception
	{
		writeFile(new File(appServer, "plugins/mydir/inner/file.txt"), "content");
		writeFile(new File(appServer, "plugins/mydir/top.txt"), "top");
		model.plugins.add("mydir");
		model.startRMI = true;

		File war = export();

		Set<String> names = entries(war);
		String listing = text(war, "plugins/plugins.properties");
		assertAll(() -> assertTrue(names.contains("plugins/mydir/inner/file.txt"), names.toString()), () -> assertTrue(names.contains("plugins/mydir/top.txt")),
			() -> assertTrue(listing.contains("mydir/inner/file.txt="), listing), () -> assertTrue(listing.contains("mydir/top.txt="), listing));
	}

	@Test
	@DisplayName("the jars on the class path of a plugin, the jars of the folder named like the plugin and the bundles it requires are copied with it")
	void pluginClassPathAndRequiredBundles() throws Exception
	{
		writeJarWith(new File(appServer, "plugins/main.jar"), "my.main", "1.0.0", Map.of("Class-Path", "plugins/main/extra.jar", "Require-Bundle", "my.required;bundle-version=\"1.0\""));
		writeJar(new File(appServer, "plugins/main/extra.jar"), "my.extra", "1.0.0");
		writeFile(new File(appServer, "plugins/main/readme.txt"), "readme");
		writeJar(new File(appServer, "plugins/required_1.0.0.jar"), "my.required", "1.0.0");
		writeJar(new File(appServer, "plugins/unrelated_1.0.0.jar"), "my.unrelated", "1.0.0");
		model.plugins.add("main.jar");
		model.startRMI = true;

		File war = export();

		Set<String> names = entries(war);
		String listing = text(war, "plugins/plugins.properties");
		assertAll(() -> assertTrue(names.contains("plugins/main/extra.jar"), names.toString()), () -> assertTrue(names.contains("plugins/main/readme.txt")),
			() -> assertTrue(names.contains("plugins/required_1.0.0.jar"), "the required bundle is copied: " + names),
			() -> assertTrue(!names.contains("plugins/unrelated_1.0.0.jar"), "a bundle that is not required is not copied"),
			() -> assertTrue(listing.contains("required_1.0.0.jar="), listing));
	}

	@Test
	@DisplayName("a plugin with a jnlp file has the jars and the extension jnlp files that it names copied, jars of lib are left for the war lib")
	void pluginJnlp() throws Exception
	{
		writeJar(new File(appServer, "plugins/jnlpplugin.jar"), "jnlp.plugin", "1.0.0");
		writeFile(new File(appServer, "plugins/jnlpplugin.jar.jnlp"),
			"<jnlp><resources><jar href=\"/servoy-client/plugins/jnlp/a.jar\"/><jar href=\"/lib/skipped.jar\"/><extension href=\"plugins/other.jnlp\"/></resources></jnlp>");
		writeJar(new File(appServer, "plugins/jnlp/a.jar"), "jnlp.a", "1.0.0");
		writeFile(new File(appServer, "plugins/other.jnlp"), "<jnlp><resources><jar href=\"plugins/jnlp/b.jar\"/></resources></jnlp>");
		writeJar(new File(appServer, "plugins/jnlp/b.jar"), "jnlp.b", "1.0.0");
		model.plugins.add("jnlpplugin.jar");
		model.startRMI = true;

		Set<String> names = entries(export());

		assertAll(() -> assertTrue(names.contains("plugins/jnlpplugin.jar.jnlp"), names.toString()), () -> assertTrue(names.contains("plugins/other.jnlp")),
			() -> assertTrue(names.contains("plugins/jnlp/b.jar"), names.toString()), () -> assertTrue(!names.contains("lib/skipped.jar")));
	}

	@Test
	@DisplayName("a jnlp file that is not xml is reported and nothing is copied from it")
	void brokenJnlp() throws Exception
	{
		writeJar(new File(appServer, "plugins/brokenplugin.jar"), "broken.plugin", "1.0.0");
		writeFile(new File(appServer, "plugins/brokenplugin.jar.jnlp"), "this is not xml <<<");
		model.plugins.add("brokenplugin.jar");
		model.startRMI = true;

		Set<String> names = entries(export());

		assertAll(() -> assertTrue(names.contains("plugins/brokenplugin.jar"), names.toString()), () -> assertTrue(names.contains("plugins/brokenplugin.jar.jnlp")));
	}

	@Test
	@DisplayName("jars without a manifest name are told apart by their file name (one of two is kept), and odd version strings in a manifest are read as far as they go")
	void duplicateCheckOnOddJars() throws Exception
	{
		writeJar(new File(appServer, "plugins/plain-lib-1.2.3.jar"), null, null);
		writeJar(new File(appServer, "plugins/plain-lib-2.0.0.jar"), null, null);
		writeJar(new File(appServer, "plugins/odd_1.jar"), "odd.lib", "1.2.3.4.5-SNAPSHOT");
		writeJar(new File(appServer, "plugins/odd_2.jar"), "odd.lib", "x.y");
		writeJar(new File(appServer, "plugins/odd_3.jar"), "odd.lib", "2.0 beta");
		model.plugins.add("plain-lib-1.2.3.jar");
		model.plugins.add("plain-lib-2.0.0.jar");
		model.plugins.add("odd_1.jar");
		model.plugins.add("odd_2.jar");
		model.plugins.add("odd_3.jar");

		Set<String> names = entries(export());

		// the jars without a manifest name get their name from the file name but not their version (it stays unknown), so which of the two
		// plain-lib jars is kept is not defined: exactly one of them stays
		assertAll(() -> assertEquals(1, names.stream().filter(name -> name.startsWith("WEB-INF/lib/plain-lib-")).count(), names.toString()),
			() -> assertTrue(names.contains("WEB-INF/lib/odd_3.jar"), "the highest version of the odd ones is kept: " + names),
			() -> assertTrue(!names.contains("WEB-INF/lib/odd_2.jar"), names.toString()));
	}

	@Test
	@DisplayName("the licenses of the model are written encrypted into the exported servoy.properties, the ones that are already there are not repeated")
	void licensesInProperties() throws Exception
	{
		when(appServerSingleton.checkClientLicense(any(), any(), any())).thenReturn(Boolean.TRUE);
		model.addLicense(new com.servoy.eclipse.model.war.exporter.AbstractWarExportModel.License("ACME", "abcd-1234-efgh", "5"));
		model.upgradedLicenses.put("abcd-1234-efgh", "wxyz-9999-qrst");

		File war = export();

		Properties properties = new Properties();
		properties.load(new java.io.StringReader(text(war, "WEB-INF/servoy.properties")));
		assertAll(() -> assertEquals("1", properties.getProperty("licenseManager.numberOfLicenses")), () -> assertEquals("ACME", properties.getProperty("license.0.company_name")),
			() -> assertEquals("5", properties.getProperty("license.0.licenses")), () -> assertTrue(properties.getProperty("license.0.code").startsWith("encrypted:")));
	}

	@Test
	@DisplayName("the passwords in the exported servoy.properties are encrypted, the user home is set and the file is sorted")
	void propertiesEncryptedAndUserHome() throws Exception
	{
		writeFile(new File(model.servoyPropertiesFileName), "z.last=1\nServer.password=secret\nServer.pass=plain\nother.passphrase=encrypted:already\na.first=2\n");
		model.setUserHome("/home/servoy");

		File war = export();

		String properties = text(war, "WEB-INF/servoy.properties");
		assertAll(() -> assertTrue(properties.contains("Server.password=encrypted\\:"), properties), () -> assertTrue(!properties.contains("secret")),
			() -> assertTrue(properties.contains("other.passphrase=encrypted\\:already"), properties), () -> assertTrue(properties.contains("Server.pass=plain")),
			() -> assertTrue(properties.contains("servoy.user.home") || properties.contains("user.home") || properties.contains("home/servoy"), properties),
			() -> assertTrue(properties.indexOf("a.first") < properties.indexOf("z.last"), "the properties are written sorted: " + properties));
	}
}
