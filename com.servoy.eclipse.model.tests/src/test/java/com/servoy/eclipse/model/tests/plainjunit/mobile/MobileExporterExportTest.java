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

package com.servoy.eclipse.model.tests.plainjunit.mobile;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

import org.eclipse.core.runtime.ILog;
import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.osgi.framework.Bundle;
import org.sablo.specification.ClientSideTypeCache;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.WebServiceSpecProvider;
import org.sablo.websocket.utils.JSONUtils.EmbeddableJSONWriter;

import com.servoy.eclipse.model.Activator;
import com.servoy.eclipse.model.ING2WarExportModel;
import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.test.TestTarget;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;
import com.servoy.j2db.server.ngclient.utils.NGUtils;

/**
 * {@link MobileExporter#doExport}: the mobile war (or zip) that is built from the packaged mobile client war, the exported solution data, the medias,
 * the spec, the client side types and the server scripts of the components and services. The TiNG export that normally builds the angular files
 * is replaced by a stub that writes the index file the exporter needs; the spec providers are mocks.
 */
class MobileExporterExportTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	@TempDir
	Path dir;

	private RepositoryFixture fixture;
	private Solution solution;
	private IServoyModel model;
	private MockedStatic<Activator> activator;
	private MockedStatic<WebComponentSpecProvider> components;
	private MockedStatic<WebServiceSpecProvider> services;
	private MockedStatic<NGUtils> ngUtils;
	private final List<String> exportModelCalls = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		((SolutionMetaData)solution.getRootObjectMetaData()).setSolutionType(SolutionMetaData.MOBILE);
		model = ModelTestAccess.installMockServoyModel();
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getServoyProject("sol")).thenReturn(servoyProject);

		// the stub of the TiNG export writes the angular index file that the exporter merges into the html of the mobile client
		Activator plugin = mock(Activator.class);
		Bundle bundle = mock(Bundle.class);
		when(bundle.getSymbolicName()).thenReturn("com.servoy.eclipse.model");
		when(plugin.getBundle()).thenReturn(bundle);
		when(plugin.getLog()).thenReturn(mock(ILog.class));
		doAnswer(invocation -> {
			ING2WarExportModel exportModel = invocation.getArgument(0);
			File webInf = new File(exportModel.getExportLocation(), "WEB-INF");
			webInf.mkdirs();
			Files.writeString(new File(webInf, "angular-index.html").toPath(), "<html><head><base href=\"/\"></head><body></body></html>");
			Files.writeString(new File(exportModel.getExportLocation(), "main.js").toPath(), "console.log('angular');");
			exportModelCalls.add(exportModel.getSolutionName());
			exportModelCalls.add(String.valueOf(exportModel.getModel().exportNG2Mode()));
			exportModelCalls.add(String.valueOf(exportModel.getProgressMonitor()));
			return null;
		}).when(plugin).exportNG2ToWar(any());
		activator = Mockito.mockStatic(Activator.class);
		activator.when(Activator::getDefault).thenReturn(plugin);

		Path componentSpec = dir.resolve("component.spec");
		Files.writeString(componentSpec, "{\"model\":{\"text\":\"string\"},\"api\":{}}");
		Path componentScript = dir.resolve("component_server.js");
		Files.writeString(componentScript, "$scope.api.doIt = function() {};");
		Path serviceScript = dir.resolve("service_server.js");
		Files.writeString(serviceScript, "$scope.api.serve = function() {};");
		WebObjectSpecification component = mock(WebObjectSpecification.class);
		when(component.getName()).thenReturn("pkg-comp");
		when(component.getSpecURL()).thenReturn(componentSpec.toUri().toURL());
		when(component.getServerScript(false)).thenReturn(componentScript.toUri().toURL());
		WebObjectSpecification plain = mock(WebObjectSpecification.class);
		when(plain.getName()).thenReturn("pkg-plain");
		when(plain.getSpecURL()).thenReturn(componentSpec.toUri().toURL());
		WebObjectSpecification service = mock(WebObjectSpecification.class);
		when(service.getName()).thenReturn("pkg-service");
		when(service.getSpecURL()).thenReturn(componentSpec.toUri().toURL());
		when(service.getServerScript(false)).thenReturn(serviceScript.toUri().toURL());

		SpecProviderState componentState = mock(SpecProviderState.class);
		when(componentState.getAllWebObjectSpecifications()).thenReturn(new WebObjectSpecification[] { component, plain });
		EmbeddableJSONWriter clientSide = mock(EmbeddableJSONWriter.class);
		when(clientSide.toJSONString()).thenReturn("{\"p\":1}");
		ClientSideTypeCache typeCache = mock(ClientSideTypeCache.class);
		when(typeCache.getClientSideSpecFor(component)).thenReturn(clientSide);
		WebComponentSpecProvider componentProvider = mock(WebComponentSpecProvider.class);
		when(componentProvider.getClientSideTypeCache()).thenReturn(typeCache);
		components = Mockito.mockStatic(WebComponentSpecProvider.class);
		components.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(componentState);
		components.when(WebComponentSpecProvider::getInstance).thenReturn(componentProvider);

		SpecProviderState serviceState = mock(SpecProviderState.class);
		EmbeddableJSONWriter serviceClientSide = mock(EmbeddableJSONWriter.class);
		when(serviceClientSide.toJSONString()).thenReturn("{\"s\":2}");
		WebServiceSpecProvider serviceProvider = mock(WebServiceSpecProvider.class);
		when(serviceProvider.getClientSideSpecs()).thenReturn(serviceClientSide);
		services = Mockito.mockStatic(WebServiceSpecProvider.class);
		services.when(WebServiceSpecProvider::getSpecProviderState).thenReturn(serviceState);
		services.when(WebServiceSpecProvider::getInstance).thenReturn(serviceProvider);
		ngUtils = Mockito.mockStatic(NGUtils.class);
		ngUtils.when(() -> NGUtils.getAllWebServiceSpecificationsThatCanBeAddedToJavaPluginsList(serviceState))
			.thenReturn(new WebObjectSpecification[] { service });
	}

	@AfterEach
	void tearDown()
	{
		ngUtils.close();
		services.close();
		components.close();
		activator.close();
		fixture.close();
	}

	private MobileExporter exporter() throws Exception
	{
		when(model.getFlattenedSolution()).thenReturn(new TestFlattenedSolution(solution));
		MobileExporter exporter = new MobileExporter(null);
		exporter.setSolutionName("sol");
		exporter.setOutputFolder(dir.resolve("out").toFile());
		return exporter;
	}

	private void media(String name, String mimeType, String content) throws Exception
	{
		Media media = solution.createNewMedia(VALIDATOR, name);
		media.setMimeType(mimeType);
		media.setPermMediaData(content.getBytes(StandardCharsets.UTF_8));
	}

	private static String entry(ZipFile zip, String name) throws IOException
	{
		var entry = zip.getEntry(name);
		if (entry == null) return null;
		try (var stream = zip.getInputStream(entry))
		{
			return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	@Test
	@DisplayName("the exported war has the mobile client with the data of the solution, the medias, the specs, the client side types and the server scripts")
	void exportWar() throws Exception
	{
		media("a.js", "text/javascript", "var a = 1;");
		media("b.css", "text/css", "body {}");
		media("c.js", "text/javascript", "var c = 3;");
		media("jquery.mobile.theme.css", "text/css", ".theme {}");
		MobileExporter exporter = exporter();
		IProgressMonitor monitor = mock(IProgressMonitor.class);

		File exported = exporter.doExport(false, monitor);

		try (ZipFile zip = new ZipFile(exported))
		{
			String html = entry(zip, "index.html");
			assertAll(() -> assertEquals("sol.war", exported.getName()), () -> assertNotNull(html),
				() -> assertTrue(html.contains("mediaJS = [\"a.js\",\"c.js\"];"), "the js medias are listed in the html"),
				() -> assertTrue(html.contains("mediaCSS = [\"b.css\"]"), "the css medias are listed in the html"),
				() -> assertTrue(html.indexOf("<base href") < 0, "the base tag of the angular index is removed"),
				() -> assertEquals("var a = 1;", entry(zip, "media/a.js")), () -> assertEquals("body {}", entry(zip, "media/b.css")),
				() -> assertEquals(".theme {}", entry(zip, "mobileclient/jquery.mobile.theme.css")),
				() -> assertTrue(entry(zip, "mobileclient/spec_json.js").startsWith("var _specdata_ = {"), "components spec"),
				() -> assertTrue(entry(zip, "mobileclient/spec_json.js").contains("pkg-comp")),
				() -> assertTrue(entry(zip, "mobileclient/plugins_spec_json.js").contains("pkg-service")),
				() -> assertEquals("var _clientsidetypes_ = {\"pkg-comp\":{\"p\":1}};\nvar _serviceclientsidetypes_ = {\"s\":2};",
					entry(zip, "mobileclient/clientsidetypes_json.js")),
				() -> assertTrue(entry(zip, "mobileclient/serverscripts.js").contains("\"services\":{\"pkg-service\":{\"script\":function($scope){$scope.api.serve")),
				() -> assertTrue(entry(zip, "mobileclient/serverscripts.js").contains("\"components\":{\"pkg-comp\":{\"script\":function($scope){$scope.api.doIt")),
				() -> assertTrue(entry(zip, "mobileclient/solution_json.js").startsWith("var _solutiondata_ = ")),
				() -> assertNotNull(entry(zip, "mobileclient/solution.js")), () -> assertNotNull(entry(zip, "mobileclient/form_json.js")),
				() -> assertEquals("console.log('angular');", entry(zip, "main.js")),
				() -> assertNotNull(entry(zip, "WEB-INF/angular-index.html")),
				() -> assertEquals(List.of("sol", "build_mobile_debug", "" + monitor), exportModelCalls));
		}
	}

	@Test
	@DisplayName("a zip export for a phone has no WEB-INF entries of the war, a cordova script in the html and the config file")
	void exportZip() throws Exception
	{
		MobileExporter exporter = exporter();
		File config = dir.resolve("config.xml").toFile();
		Files.writeString(config.toPath(), "<widget/>");
		exporter.setConfigFile(config);

		File exported = exporter.doExport(true, null);

		try (ZipFile zip = new ZipFile(exported))
		{
			assertAll(() -> assertEquals("sol.zip", exported.getName()), () -> assertEquals("<widget/>", entry(zip, "config.xml")),
				() -> assertTrue(entry(zip, "index.html").contains("<script src=\"cordova.js\"></script>")),
				() -> assertNull(entry(zip, "WEB-INF/web.xml")));
		}
	}

	@Test
	@DisplayName("exporting from the development workspace also writes the generated files next to the java sources and an index file")
	void exportDevelopmentWorkspace() throws Exception
	{
		// exportDevelopmentWorkspace never closes the stream it reads servoy_mobile.html with, so this folder cannot be a @TempDir (JUnit could not delete it)
		File project = new File("target/mobile-development-export-" + System.nanoTime());
		File output = new File(project, "war");
		new File(project, "src/com/servoy/mobile/public").mkdirs();
		new File(output, "mobileclient").mkdirs();
		Files.writeString(new File(output, "servoy_mobile.html").toPath(), "<html><head></head><body><!--SOLUTION_NAME--><!--SOLUTION_MEDIA_JS_PLACEHOLDER--></body></html>");
		media("a.js", "text/javascript", "var a = 1;");
		MobileExporter exporter = exporter();
		exporter.setOutputFolder(output);

		exporter.doExport(false, null);

		assertAll(() -> assertTrue(new File(project, "src/com/servoy/mobile/public/solution.js").exists()),
			() -> assertTrue(new File(output, "mobileclient/solution_json.js").exists()),
			() -> assertTrue(new File(output, "mobileclient/serverscripts.js").exists()), () -> assertTrue(new File(output, "media/a.js").exists()),
			() -> assertTrue(Files.readString(new File(output, "index.html").toPath()).contains("sol")));
	}

	@Test
	@DisplayName("a test war has the generated test suite code, the line mapping and the context name of the war in the web.xml")
	void exportTestWar() throws Exception
	{
		MobileExporter exporter = exporter();
		exporter.useTestWar(mock(TestTarget.class), false);

		File exported = exporter.doExport(false, null);

		try (ZipFile zip = new ZipFile(exported))
		{
			assertAll(() -> assertEquals("sol_TEST.war", exported.getName()),
				() -> assertTrue(entry(zip, "mobiletestclient/testSuite_generatedCode.js").contains("__rootTestSuiteClassName")),
				() -> assertTrue(entry(zip, "mobiletestclient/testSuite_generatedCodeLocation.js").contains("testSuite_generatedCode.js")),
				() -> assertNotNull(entry(zip, "mobiletestclient/lineMapping.properties")),
				() -> assertTrue(!entry(zip, "WEB-INF/web.xml").contains("___DEPLOYED_CONTEXT_NAME___")));
		}
	}
}
