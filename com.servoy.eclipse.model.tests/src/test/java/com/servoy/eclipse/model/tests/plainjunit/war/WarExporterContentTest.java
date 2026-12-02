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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.Package.IPackageReader;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebServiceSpecProvider;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.export.SolutionExporter;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.ngpackages.BaseNGPackageManager;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.model.util.TableDefinitionUtils;
import com.servoy.eclipse.model.war.exporter.ExportException;
import com.servoy.eclipse.model.war.exporter.TestWarExportModel;
import com.servoy.eclipse.model.war.exporter.WarExporter;
import com.servoy.eclipse.ngclient.startup.resourceprovider.ComponentResourcesExporter;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.IDeveloperRepository;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.server.ngclient.less.LessCompiler;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.xmlxport.ColumnInfoDef;
import com.servoy.j2db.util.xmlxport.IXMLExportUserChannel;
import com.servoy.j2db.util.xmlxport.TableDef;

/**
 * {@link WarExporter#doExport}, the parts that depend on the solution and on the web packages: the copy of the components, services and layouts of
 * the exported packages, the list of exported web objects, the runtime solution and the import properties, the compiled less media, and the security
 * and column info files of the servers. The files and jars are real, the Eclipse and Servoy singletons are mocks.
 */
class WarExporterContentTest
{
	@TempDir
	Path temp;

	private File appServer;
	private File libsDir;
	private TestWarExportModel model;
	private IServoyModel servoyModel;
	private DataModelManager dataModelManager;
	private BaseNGPackageManager packageManager;
	private FlattenedSolution flattened;
	private SpecProviderState componentsState;
	private SpecProviderState servicesState;
	private IApplicationServerSingleton appServerSingleton;
	private final List<MockedStatic<?>> statics = new ArrayList<>();
	private MockedStatic<SolutionSerializer> serializer;
	private MockedStatic<SolutionExporter> solutionExporter;
	private MockedStatic<TableDefinitionUtils> tableDefinitions;
	private MockedStatic<LessCompiler> less;

	@BeforeEach
	void setUp() throws Exception
	{
		servoyModel = ModelTestAccess.installMockServoyModel();
		flattened = mock(FlattenedSolution.class);
		when(flattened.getName()).thenReturn("mysol");
		Solution active = mock(Solution.class);
		when(flattened.getSolution()).thenReturn(active);
		when(flattened.getMedias(false)).thenReturn(new ArrayList<Media>().iterator());
		when(servoyModel.getFlattenedSolution()).thenReturn(flattened);
		when(servoyModel.getModulesOfActiveProject()).thenReturn(new ServoyProject[0]);
		dataModelManager = mock(DataModelManager.class);
		when(servoyModel.getDataModelManager()).thenReturn(dataModelManager);
		packageManager = mock(BaseNGPackageManager.class);
		when(servoyModel.getNGPackageManager()).thenReturn(packageManager);
		appServerSingleton = ModelTestAccess.installMockApplicationServer();
		when(appServerSingleton.getDeveloperRepository()).thenReturn(mock(IDeveloperRepository.class));

		componentsState = mock(SpecProviderState.class);
		servicesState = mock(SpecProviderState.class);
		MockedStatic<WebComponentSpecProvider> components = Mockito.mockStatic(WebComponentSpecProvider.class);
		components.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(componentsState);
		statics.add(components);
		MockedStatic<WebServiceSpecProvider> services = Mockito.mockStatic(WebServiceSpecProvider.class);
		services.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(servicesState);
		statics.add(services);
		MockedStatic<ComponentResourcesExporter> exporter = Mockito.mockStatic(ComponentResourcesExporter.class);
		exporter.when(() -> ComponentResourcesExporter.getDefaultComponentDirectoryNames(any())).thenReturn("/default/;");
		exporter.when(() -> ComponentResourcesExporter.getDefaultServicesDirectoryNames(any())).thenReturn("/defaultservices/;");
		statics.add(exporter);
		tableDefinitions = Mockito.mockStatic(TableDefinitionUtils.class);
		statics.add(tableDefinitions);
		serializer = Mockito.mockStatic(SolutionSerializer.class);
		statics.add(serializer);
		solutionExporter = Mockito.mockStatic(SolutionExporter.class);
		statics.add(solutionExporter);
		less = Mockito.mockStatic(LessCompiler.class);
		statics.add(less);
		MockedStatic<ResourcesPlugin> resources = Mockito.mockStatic(ResourcesPlugin.class);
		resources.when(ResourcesPlugin::getWorkspace).thenReturn(mock(IWorkspace.class));
		statics.add(resources);

		appServer = temp.resolve("appserver").toFile();
		writeFile(new File(appServer, "server/webapps/ROOT/index.html"), "<html></html>");
		libsDir = temp.resolve("warlibs").toFile();

		model = new TestWarExportModel();
		model.exportActiveSolution = false;
		model.warFileName = temp.resolve("out/test.war").toString();
		model.servoyApplicationServerDir = appServer.getAbsolutePath();
		model.webXMLFileName = null;
		model.log4jConfigurationFile = null;
		model.servoyPropertiesFileName = null;
		model.exportNG2Mode = "false";
		model.allExportedComponents = null;
		model.allExportedServicesWithoutSabloServices = null;
		model.pluginLocations.add(libsDir.getAbsolutePath());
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

	private void provideWarLibs() throws IOException
	{
		WarExporter probe = new WarExporter(model, mock(IXMLExportUserChannel.class));
		String missing;
		int guard = 0;
		while ((missing = probe.searchExportedPlugins()) != null && guard++ < 300)
		{
			String name = missing.replace("*", "_1.0.0");
			if (!name.endsWith(".jar")) name = name.substring(0, name.length() - 3) + ".jar";
			File jar = new File(libsDir, name);
			jar.getParentFile().mkdirs();
			try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(jar)))
			{
				out.putNextEntry(new ZipEntry("META-INF/MANIFEST.MF"));
				out.write("Manifest-Version: 1.0\n".getBytes(StandardCharsets.UTF_8));
				out.closeEntry();
			}
		}
		assertEquals(null, missing);
	}

	private File export() throws Exception
	{
		File war = new WarExporter(model, mock(IXMLExportUserChannel.class)).doExport(mock(IProgressMonitor.class));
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

	private static Properties properties(File war, String entry) throws IOException
	{
		Properties properties = new Properties();
		properties.load(new StringReader(text(war, entry)));
		return properties;
	}

	private static IPackageReader reader(String type, String name, File resource) throws IOException
	{
		IPackageReader reader = mock(IPackageReader.class);
		when(reader.getPackageType()).thenReturn(type);
		when(reader.getPackageName()).thenReturn(name);
		when(reader.getResource()).thenReturn(resource);
		when(reader.getManifest()).thenReturn(new Manifest());
		return reader;
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Map<String, PackageSpecification> specs(String... names)
	{
		PackageSpecification spec = mock(PackageSpecification.class);
		Map<String, Object> specifications = new LinkedHashMap<>();
		for (String name : names)
		{
			specifications.put(name, new Object());
		}
		when(spec.getSpecifications()).thenReturn(specifications);
		Map<String, PackageSpecification> map = new LinkedHashMap<>();
		map.put("sablo", spec);
		return map;
	}

	@Test
	@DisplayName("the spec files and the server script of an exported component directory are copied, other files and the entry point are not")
	void componentDirectory() throws Exception
	{
		File dir = temp.resolve("comp").toFile();
		writeFile(new File(dir, "comp.spec"), "{\"name\":\"comp-x\",\"serverscript\":\"comp/server.js\"}");
		writeFile(new File(dir, "server.js"), "var x = 1;");
		writeFile(new File(dir, "readme.txt"), "not exported");
		writeFile(new File(dir, "META-INF/MANIFEST.MF"), "Manifest-Version: 1.0");
		writeFile(new File(dir, "dist/hidden.spec"), "{\"name\":\"hidden\"}");
		writeFile(new File(dir, "node_modules/lib.json"), "{}");
		IPackageReader reader = reader(IPackageReader.WEB_COMPONENT, "comp", dir);
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
		manifest.getMainAttributes().putValue("Entry-Point", "dist/index.js");
		when(reader.getManifest()).thenReturn(manifest);
		when(packageManager.getAllPackageReaders()).thenReturn(List.of(reader));
		model.exportedPackagesExceptSablo = new TreeSet<>(Set.of("comp"));

		File war = export();

		Set<String> names = entries(war);
		assertTrue(names.contains("comp/comp.spec"), names.toString());
		assertTrue(names.contains("comp/META-INF/MANIFEST.MF"), names.toString());
		assertTrue(names.contains("comp/server.js"), names.toString());
		assertTrue(!names.contains("comp/readme.txt"), names.toString());
		assertTrue(!names.contains("comp/dist/hidden.spec"), names.toString());
		assertTrue(!names.contains("comp/node_modules/lib.json"), names.toString());
		assertEquals("/default/;/comp/;", properties(war, "WEB-INF/components.properties").getProperty("locations"));
		assertEquals("/defaultservices/;", properties(war, "WEB-INF/services.properties").getProperty("locations"));
	}

	@Test
	@DisplayName("a package that is not exported is not copied and not listed")
	void notExportedPackage() throws Exception
	{
		File dir = temp.resolve("other").toFile();
		writeFile(new File(dir, "other.spec"), "{\"name\":\"other\"}");
		IPackageReader reader = reader(IPackageReader.WEB_COMPONENT, "other", dir);
		when(packageManager.getAllPackageReaders()).thenReturn(List.of(reader));
		model.exportedPackagesExceptSablo = new TreeSet<>();

		File war = export();

		assertTrue(!entries(war).contains("other/other.spec"), entries(war).toString());
		assertEquals("/default/;", properties(war, "WEB-INF/components.properties").getProperty("locations"));
	}

	@Test
	@DisplayName("a service package is listed under the services and a layout package under the components")
	void serviceAndLayoutPackages() throws Exception
	{
		File service = temp.resolve("svc").toFile();
		writeFile(new File(service, "svc.spec"), "{\"name\":\"svc\"}");
		File layout = temp.resolve("layoutpkg").toFile();
		writeFile(new File(layout, "layout.json"), "{}");
		IPackageReader serviceReader = reader(IPackageReader.WEB_SERVICE, "svc", service);
		IPackageReader layoutReader = reader(IPackageReader.WEB_LAYOUT, "layoutpkg", layout);
		when(packageManager.getAllPackageReaders()).thenReturn(List.of(serviceReader, layoutReader));
		@SuppressWarnings({ "unchecked", "rawtypes" })
		Map layouts = Map.of("layoutpkg", mock(PackageSpecification.class));
		when(componentsState.getLayoutSpecifications()).thenReturn(layouts);
		model.exportedPackagesExceptSablo = new TreeSet<>(Set.of("svc", "layoutpkg"));

		File war = export();

		Set<String> names = entries(war);
		assertTrue(names.contains("svc/svc.spec"), names.toString());
		assertTrue(names.contains("layoutpkg/layout.json"), names.toString());
		assertEquals("/default/;/layoutpkg/;", properties(war, "WEB-INF/components.properties").getProperty("locations"));
		assertEquals("/defaultservices/;/svc/;", properties(war, "WEB-INF/services.properties").getProperty("locations"));
	}

	@Test
	@DisplayName("a layout package without a layout spec is neither copied nor listed")
	void layoutWithoutSpec() throws Exception
	{
		File layout = temp.resolve("layoutpkg").toFile();
		writeFile(new File(layout, "layout.json"), "{}");
		IPackageReader reader = reader(IPackageReader.WEB_LAYOUT, "layoutpkg", layout);
		when(packageManager.getAllPackageReaders()).thenReturn(List.of(reader));
		model.exportedPackagesExceptSablo = new TreeSet<>(Set.of("layoutpkg"));

		File war = export();

		assertTrue(!entries(war).contains("layoutpkg/layout.json"), entries(war).toString());
		assertEquals("/default/;", properties(war, "WEB-INF/components.properties").getProperty("locations"));
	}

	@Test
	@DisplayName("a package that is a jar has its spec, manifest and server script extracted")
	void componentJar() throws Exception
	{
		File jar = temp.resolve("jarpkg.zip").toFile();
		try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(jar)))
		{
			String[][] files = { { "jarpkg.spec", "{\"name\":\"jarpkg\",\"serverscript\":\"jarpkg/server.js\"}" }, { "server.js", "var y = 2;" },
				{ "META-INF/MANIFEST.MF", "Manifest-Version: 1.0" }, { "image.png", "binary" }, { "dist/skipped.spec", "{}" } };
			for (String[] file : files)
			{
				out.putNextEntry(new ZipEntry(file[0]));
				out.write(file[1].getBytes(StandardCharsets.UTF_8));
				out.closeEntry();
			}
		}
		IPackageReader reader = reader(IPackageReader.WEB_COMPONENT, "jarpkg", jar);
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
		manifest.getMainAttributes().putValue("Entry-Point", "dist/index.js");
		when(reader.getManifest()).thenReturn(manifest);
		when(packageManager.getAllPackageReaders()).thenReturn(List.of(reader));
		model.exportedPackagesExceptSablo = new TreeSet<>(Set.of("jarpkg"));

		Set<String> names = entries(export());

		assertTrue(names.contains("jarpkg/jarpkg.spec"), names.toString());
		assertTrue(names.contains("jarpkg/server.js"), names.toString());
		assertTrue(names.contains("jarpkg/META-INF/MANIFEST.MF"), names.toString());
		assertTrue(!names.contains("jarpkg/image.png"), names.toString());
		assertTrue(!names.contains("jarpkg/dist/skipped.spec"), names.toString());
	}

	@Test
	@DisplayName("a package without a resource is skipped")
	void packageWithoutResource() throws Exception
	{
		IPackageReader reader = reader(IPackageReader.WEB_COMPONENT, "comp", null);
		when(packageManager.getAllPackageReaders()).thenReturn(List.of(reader));
		model.exportedPackagesExceptSablo = new TreeSet<>(Set.of("comp"));

		assertEquals("/default/;", properties(export(), "WEB-INF/components.properties").getProperty("locations"));
	}

	@Test
	@DisplayName("when only some components and services are exported they are listed with the servoy services")
	void exportedWebObjects() throws Exception
	{
		when(packageManager.getAllPackageReaders()).thenReturn(List.of());
		when(componentsState.getAllWebObjectSpecifications()).thenReturn(new org.sablo.specification.WebObjectSpecification[3]);
		when(servicesState.getAllWebObjectSpecifications()).thenReturn(new org.sablo.specification.WebObjectSpecification[9]);
		@SuppressWarnings({ "unchecked", "rawtypes" })
		Map sablo = specs("s1", "s2", "s3");
		@SuppressWarnings({ "unchecked", "rawtypes" })
		Map servoy = specs("a", "b");
		Map<String, PackageSpecification<org.sablo.specification.WebObjectSpecification>> byPackage = new LinkedHashMap<>();
		byPackage.put("sablo", cast(sablo.get("sablo")));
		byPackage.put("servoyservices", cast(servoy.get("sablo")));
		when(servicesState.getWebObjectSpecifications()).thenReturn(byPackage);
		model.allExportedComponents = new TreeSet<>(Set.of("comp1"));
		model.allExportedServicesWithoutSabloServices = new TreeSet<>(Set.of("mySvc"));

		File war = export();

		assertEquals("comp1,a,b,mySvc", properties(war, "WEB-INF/exported_web_objects.properties").getProperty("usedWebObjects"));
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static PackageSpecification<org.sablo.specification.WebObjectSpecification> cast(Object spec)
	{
		return (PackageSpecification)spec;
	}

	@Test
	@DisplayName("when every component and service is exported no list of web objects is written")
	void allWebObjectsExported() throws Exception
	{
		when(packageManager.getAllPackageReaders()).thenReturn(List.of());
		when(componentsState.getAllWebObjectSpecifications()).thenReturn(new org.sablo.specification.WebObjectSpecification[1]);
		when(servicesState.getAllWebObjectSpecifications()).thenReturn(new org.sablo.specification.WebObjectSpecification[4]);
		@SuppressWarnings({ "unchecked", "rawtypes" })
		Map sablo = specs("s1", "s2", "s3");
		Map<String, PackageSpecification<org.sablo.specification.WebObjectSpecification>> byPackage = new LinkedHashMap<>();
		byPackage.put("sablo", cast(sablo.get("sablo")));
		when(servicesState.getWebObjectSpecifications()).thenReturn(byPackage);
		model.allExportedComponents = new TreeSet<>(Set.of("comp1"));
		model.allExportedServicesWithoutSabloServices = new TreeSet<>(Set.of("mySvc"));

		assertTrue(!entries(export()).contains("WEB-INF/exported_web_objects.properties"));
	}

	@Test
	@DisplayName("exporting the active solution writes the runtime solution, the import properties and the main solution name")
	void activeSolution() throws Exception
	{
		when(packageManager.getAllPackageReaders()).thenReturn(List.of());
		model.exportActiveSolution = true;
		model.overwriteGroups = true;
		model.importUserPolicy = 2;
		model.allowDataModelChanges = "ask";
		model.updateSequences = true;

		File war = export();

		Properties imports = properties(war, "WEB-INF/import.properties");
		assertEquals("true", imports.getProperty("overwriteGroups"));
		assertEquals("2", imports.getProperty("importUserPolicy"));
		assertEquals("ask", imports.getProperty("allowDataModelChange"));
		assertEquals("true", imports.getProperty("updateSequences"));
		assertEquals("mysol", properties(war, "WEB-INF/deploy.properties").getProperty("mainsolution"));
		serializer.verify(() -> SolutionSerializer.writeRuntimeSolution(any(), argThat(file -> file.getPath().endsWith("solution.runtime")), any(), any(), any()));
		solutionExporter.verify(() -> SolutionExporter.exportSolutionToFile(any(), argThat(file -> file.getPath().endsWith("solution.servoy")), eq(model),
			any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean()));
	}

	@Test
	@DisplayName("less media of the solution are compiled to css in the war")
	void lessMedia() throws Exception
	{
		when(packageManager.getAllPackageReaders()).thenReturn(List.of());
		model.exportActiveSolution = true;
		Media style = mock(Media.class);
		when(style.getName()).thenReturn("style.less");
		Media image = mock(Media.class);
		when(image.getName()).thenReturn("logo.png");
		when(flattened.getMedias(false)).thenReturn(List.of(image, style).iterator());
		less.when(() -> LessCompiler.compileSolutionLessFile(style, flattened)).thenReturn("body { color: red; }");

		Set<String> names = entries(export());

		String css = names.stream().filter(n -> n.endsWith("/style.css")).findFirst().orElse(null);
		assertNotNull(css, names.toString());
		assertTrue(text(new File(model.warFileName), css).contains("body { color: red; }"));
		assertTrue(names.stream().noneMatch(n -> n.endsWith("logo.css")), names.toString());
	}

	@Test
	@DisplayName("pre and post import hook modules get their own runtime solution")
	void importHooks() throws Exception
	{
		when(packageManager.getAllPackageReaders()).thenReturn(List.of());
		model.exportActiveSolution = true;
		ServoyProject pre = hookProject("pre", SolutionMetaData.PRE_IMPORT_HOOK);
		ServoyProject post = hookProject("post", SolutionMetaData.POST_IMPORT_HOOK);
		ServoyProject plain = hookProject("plain", SolutionMetaData.SOLUTION);
		when(servoyModel.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { pre, post, plain });

		export();

		serializer.verify(() -> SolutionSerializer.writeRuntimeSolution(any(), argThat(file -> file.getPath().replace('\\', '/').endsWith("preImport/pre.runtime")), any(),
			any(), any()));
		serializer.verify(() -> SolutionSerializer.writeRuntimeSolution(any(), argThat(file -> file.getPath().replace('\\', '/').endsWith("postImport/post.runtime")),
			any(), any(), any()));
		serializer.verify(() -> SolutionSerializer.writeRuntimeSolution(any(), argThat(file -> file.getPath().endsWith("plain.runtime")), any(), any(), any()),
			Mockito.never());
	}

	private ServoyProject hookProject(String name, int type)
	{
		Solution solution = mock(Solution.class);
		when(solution.getName()).thenReturn(name);
		when(solution.getSolutionType()).thenReturn(type);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getSolution()).thenReturn(solution);
		return project;
	}

	@Test
	@DisplayName("a non active solution that is not in the workspace fails the export")
	void missingNonActiveSolution()
	{
		model.exportActiveSolution = true;
		model.exportNonActiveSolutions = true;
		model.nonActiveSolutions.add("ghost");

		ExportException e = assertThrows(ExportException.class, this::export);

		assertTrue(e.getMessage().contains("Can't export non-active soluton with the name: ghost"), e.getMessage());
	}

	@Test
	@DisplayName("a non active solution is written together with the modules of the active one")
	void nonActiveSolution() throws Exception
	{
		when(packageManager.getAllPackageReaders()).thenReturn(List.of());
		model.exportActiveSolution = true;
		model.exportNonActiveSolutions = true;
		model.nonActiveSolutions.add("other");
		ServoyProject other = hookProject("other", SolutionMetaData.SOLUTION);
		when(servoyModel.getServoyProject("other")).thenReturn(other);
		when(flattened.getModules()).thenReturn(new Solution[] { mock(Solution.class) });

		export();

		serializer.verify(() -> SolutionSerializer.writeRuntimeSolution(any(), argThat(file -> file.getPath().endsWith("solution.runtime")), any(), any(),
			argThat(modules -> modules.length == 2 && modules[1] == other.getSolution())));
	}

	@Test
	@DisplayName("a failure while exporting the solution is reported as an export exception")
	void solutionExportFails()
	{
		model.exportActiveSolution = true;
		solutionExporter.when(() -> SolutionExporter.exportSolutionToFile(any(), any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean()))
			.thenThrow(new com.servoy.j2db.persistence.RepositoryException("no repository"));

		ExportException e = assertThrows(ExportException.class, this::export);

		assertEquals("no repository", e.getMessage());
	}

	private IFile file(String name, String content, boolean exists) throws Exception
	{
		IFile file = mock(IFile.class);
		when(file.getName()).thenReturn(name);
		when(file.exists()).thenReturn(exists);
		when(file.getContents(true)).thenReturn(new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
		return file;
	}

	@Test
	@DisplayName("the security and column info files of the needed servers and tables are copied, a table with a servoy sequence is left out")
	void securityAndColumnInfoFiles() throws Exception
	{
		when(packageManager.getAllPackageReaders()).thenReturn(List.of());
		model.exportActiveSolution = true;
		tableDefinitions.when(() -> TableDefinitionUtils.getNeededServerTables(any(), anyBoolean(), anyBoolean()))
			.thenReturn(Map.of("srv", List.of("t1", "t2")));
		IFile securityFile = file("security", "<security/>", true);
		when(dataModelManager.getSecurityFile()).thenReturn(securityFile);
		IFile tableSecurity = file("t1.sec", "<t1sec/>", true);
		tableDefinitions.when(() -> TableDefinitionUtils.getServerTableinfo(eq("srv"), eq(DataModelManager.SECURITY_FILE_EXTENSION), any(), anyBoolean()))
			.thenReturn(List.of(tableSecurity));
		IFile serverFile = file("srv.dbi", "", false);
		when(dataModelManager.getServerDBIFile("srv")).thenReturn(serverFile);
		IFile plainColumns = file("t1.col", "<t1col/>", true);
		IFile sequenceColumns = file("t2.col", "<t2col/>", true);
		tableDefinitions.when(() -> TableDefinitionUtils.getServerTableinfo(eq("srv"), eq(DataModelManager.COLUMN_INFO_FILE_EXTENSION), any(), anyBoolean()))
			.thenReturn(List.of(plainColumns, sequenceColumns));
		tableDefinitions.when(() -> TableDefinitionUtils.loadTableDef(plainColumns)).thenReturn(new TableDef());
		TableDef sequenceTable = new TableDef();
		ColumnInfoDef pk = new ColumnInfoDef();
		pk.autoEnterType = ColumnInfo.SEQUENCE_AUTO_ENTER;
		pk.autoEnterSubType = ColumnInfo.SERVOY_SEQUENCE;
		sequenceTable.columnInfoDefSet.add(pk);
		tableDefinitions.when(() -> TableDefinitionUtils.loadTableDef(sequenceColumns)).thenReturn(sequenceTable);

		File war = export();

		Set<String> names = entries(war);
		assertEquals("<security/>", text(war, "WEB-INF/security/" + DataModelManager.SECURITY_FILENAME));
		assertEquals("<t1sec/>", text(war, "WEB-INF/security/srv/t1.sec"));
		assertEquals("<t1col/>", text(war, "WEB-INF/db/srv/t1.col"));
		assertTrue(names.contains("WEB-INF/db/srv.dbi"), names.toString());
		assertTrue(!names.contains("WEB-INF/db/srv/t2.col"), names.toString());
	}
}
