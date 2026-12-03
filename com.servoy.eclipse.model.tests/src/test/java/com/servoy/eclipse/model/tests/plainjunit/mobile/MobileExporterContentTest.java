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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.mobile.exporter.MobileExporter;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.SolutionMetaData;

/**
 * {@link MobileExporter}: the exported solution data (forms, relations, solution settings), the scripting that is generated from the template for the
 * forms and scopes of a mobile solution, the order of the medias and the stripped spec json. The mobile solution is a real solution in a real
 * flattened solution; only the model and the project that stores the media order are mocks.
 */
class MobileExporterContentTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final String DATA_PREFIX = "var _solutiondata_ = ";

	private RepositoryFixture fixture;
	private Solution solution;
	private IServoyModel model;
	private ServoyProject servoyProject;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		((SolutionMetaData)solution.getRootObjectMetaData()).setSolutionType(SolutionMetaData.MOBILE);
		model = ModelTestAccess.installMockServoyModel();
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(servoyProject.getEditingSolution()).thenReturn(solution);
		when(model.getServoyProject("sol")).thenReturn(servoyProject);
		when(model.getActiveProject()).thenReturn(servoyProject);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private MobileExporter exporter() throws Exception
	{
		when(model.getFlattenedSolution()).thenReturn(new TestFlattenedSolution(solution));
		return new MobileExporter(null);
	}

	private JSONObject exportedData(MobileExporter exporter) throws Exception
	{
		String exported = exporter.doPersistExport();
		assertTrue(exported.startsWith(DATA_PREFIX), exported);
		return new JSONObject(exported.substring(DATA_PREFIX.length()));
	}

	@Test
	@DisplayName("the exported solution data has the forms with the first form first, the solution name, the timeout, the connect flag and the server")
	void persistExport() throws Exception
	{
		Form first = solution.createNewForm(VALIDATOR, null, "aForm", null, true, new Dimension(100, 100));
		Form second = solution.createNewForm(VALIDATOR, null, "bForm", null, true, new Dimension(100, 100));
		solution.setFirstFormID(second.getUUID().toString());
		solution.setMustAuthenticate(true);
		solution.createNewRelation(VALIDATOR, "rel1", "db:/srv/a", "db:/srv/b", com.servoy.base.query.IQueryConstants.INNER_JOIN);
		MobileExporter exporter = exporter();
		exporter.setServerURL("http://example:8080");
		exporter.setServiceSolutionName("service");
		exporter.setTimeout(45);
		exporter.setSkipConnect(true);

		JSONObject data = exportedData(exporter);

		JSONArray forms = data.getJSONArray("forms");
		assertAll(() -> assertEquals(2, forms.length()), () -> assertEquals("bForm", forms.getJSONObject(0).getString("name")),
			() -> assertEquals("aForm", forms.getJSONObject(1).getString("name")), () -> assertEquals("sol", data.getString("solutionName")),
			() -> assertEquals("http://example:8080", data.getString("serverURL")), () -> assertEquals("service", data.getString("serviceSolutionName")),
			() -> assertEquals(45, data.getInt("timeout")), () -> assertTrue(data.getBoolean("skipConnect")), () -> assertTrue(data.getBoolean("mustAuthenticate")),
			() -> assertEquals(1, data.getJSONArray("relations").length()), () -> assertEquals(0, data.getJSONArray("valuelists").length()),
			() -> assertEquals(first.getName(), forms.getJSONObject(1).getString("name")));
	}

	@Test
	@DisplayName("the login form, the style sheet and the open method of the solution are part of the exported data")
	void persistExportSolutionSettings() throws Exception
	{
		Form login = solution.createNewForm(VALIDATOR, null, "loginForm", null, true, new Dimension(100, 100));
		solution.setLoginFormID(login.getUUID().toString());
		Media css = solution.createNewMedia(VALIDATOR, "styles.less");
		solution.setStyleSheetID(css.getUUID().toString());
		ScriptMethod onOpen = solution.createNewGlobalScriptMethod(VALIDATOR, "globals", "onOpen");
		onOpen.setDeclaration("function onOpen() { }");
		solution.setOnOpenMethodID(onOpen.getUUID().toString());
		MobileExporter exporter = exporter();

		JSONObject data = exportedData(exporter);

		assertAll(() -> assertEquals("loginForm", data.getString("loginForm")), () -> assertTrue(data.getString("styleSheet").endsWith("styles.css")),
			() -> assertTrue(data.getString("onSolutionOpen").contains("onOpen"), data.getString("onSolutionOpen")));
	}

	@Test
	@DisplayName("an event handler of an element is exported as the call of the method with its arguments")
	void persistExportMethodCall() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		ScriptMethod handler = form.createNewScriptMethod(VALIDATOR, "onClick");
		handler.setDeclaration("function onClick() { }");
		Field field = form.createNewField(new Point(10, 10));
		field.setName("fld");
		field.setOnActionMethodID(handler.getUUID().toString());
		MobileExporter exporter = exporter();

		String exported = exporter.doPersistExport();

		assertTrue(exported.contains("onClick("), exported);
	}

	@Test
	@DisplayName("the scripting export fills the template with the forms, their variables and their functions, and the scopes with their functions")
	void scriptingExport() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		form.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);
		ScriptMethod method = form.createNewScriptMethod(VALIDATOR, "doIt");
		method.setDeclaration("function doIt(a) { return a + 1; }");
		ScriptMethod global = solution.createNewGlobalScriptMethod(VALIDATOR, "globals", "doGlobal");
		global.setDeclaration("function doGlobal() { return 'global'; }");
		MobileExporter exporter = exporter();

		String script = exporter.doScriptingExport();

		assertAll(() -> assertNotNull(script), () -> assertTrue(script.contains("Object.defineProperty(forms, \"f1\""), "the form is defined"),
			() -> assertTrue(script.contains("Object.defineProperty(scopes, \"globals\""), "the scope is defined"),
			() -> assertTrue(script.contains("return a + 1;"), "the form function is in the script"),
			() -> assertTrue(script.contains("return 'global';"), "the scope function is in the script"),
			() -> assertTrue(script.contains("counter : [\"null\", " + IColumnTypes.INTEGER + "]"), "the form variable has its default and type"),
			() -> assertTrue(!script.contains("${"), "all template placeholders are replaced"));
	}

	@Test
	@DisplayName("the scripting export of a solution that is not a mobile solution has no scopes")
	void scriptingExportNotMobile() throws Exception
	{
		((SolutionMetaData)solution.getRootObjectMetaData()).setSolutionType(SolutionMetaData.SOLUTION);
		solution.createNewGlobalScriptMethod(VALIDATOR, "globals", "doGlobal").setDeclaration("function doGlobal() { return 'global'; }");
		MobileExporter exporter = exporter();

		String script = exporter.doScriptingExport();

		assertTrue(!script.contains("return 'global';"), "only the scopes of mobile solutions are exported");
	}

	@Test
	@DisplayName("the media order is the stored order of the medias that exist, followed by the new ones, and is stored on the solution when it is set")
	void mediaOrder() throws Exception
	{
		solution.createNewMedia(VALIDATOR, "a.js");
		solution.createNewMedia(VALIDATOR, "b.js");
		solution.createNewMedia(VALIDATOR, "c.css");
		solution.putCustomProperty(new String[] { "mobileexport", "mediaorder" }, List.of("c.css", "gone.js", "a.js"));
		MobileExporter exporter = exporter();

		List<String> order = exporter.getMediaOrder();

		assertAll(() -> assertEquals(List.of("c.css", "a.js", "b.js"), order), () -> assertTrue(exporter.getMediaOrder() == order, "the order is kept"));

		exporter.setSolutionName("sol");
		exporter.setMediaOrder(List.of("b.js", "a.js"));

		assertAll(() -> assertEquals(List.of("b.js", "a.js"), exporter.getMediaOrder()),
			() -> assertEquals(List.of("b.js", "a.js"), solution.getCustomProperty(new String[] { "mobileexport", "mediaorder" })),
			() -> verify(servoyProject).saveEditingSolutionNodes(any(IPersist[].class), anyBoolean()));
	}

	@Test
	@DisplayName("exporting a solution name that is not a project of the workspace fails")
	void unknownSolution() throws Exception
	{
		MobileExporter exporter = exporter();
		exporter.setSolutionName("missing");

		assertThrows(RuntimeException.class, exporter::doScriptingExport);
	}

	@Test
	@DisplayName("the settings of the exporter are kept")
	void settings(@TempDir Path dir) throws Exception
	{
		MobileExporter exporter = new MobileExporter(null);
		File output = dir.toFile();
		File config = dir.resolve("config.xml").toFile();

		exporter.setOutputFolder(output);
		exporter.setConfigFile(config);
		exporter.setServerURL("http://x");
		exporter.setSolutionName("name");
		exporter.setServiceSolutionName("service");
		exporter.setTimeout(5);

		assertAll(() -> assertEquals(output, exporter.getOutputFolder()), () -> assertEquals("http://x", exporter.getServerURL()),
			() -> assertEquals("name", exporter.getSolutionName()), () -> assertEquals("service", exporter.getServiceSolutionName()),
			() -> assertEquals(5, exporter.getTimeout()), () -> assertEquals(MobileExporter.DEFAULT_SYNC_TIMEOUT, new MobileExporter(null).getTimeout()));
	}

	@Test
	@DisplayName("getSpecAsJSON strips the defaults, tags and values of the properties of custom types as well, and keeps the api")
	void specTypes(@TempDir Path dir) throws Exception
	{
		String content = "{\"model\":{\"a\":\"string\"},\"api\":{\"call\":{}},\"types\":{\"custom\":{\"model\":{\"x\":{\"type\":\"int\",\"default\":1,\"tags\":{},\"values\":[1]},\"y\":\"string\"}},\"empty\":\"plain\"}}";
		Path specFile = dir.resolve("spec.json");
		Files.writeString(specFile, content);
		WebObjectSpecification spec = mock(WebObjectSpecification.class);
		when(spec.getName()).thenReturn("comp");
		when(spec.getSpecURL()).thenReturn(specFile.toUri().toURL());

		JSONObject result = new MobileExporter(null).getSpecAsJSON(new WebObjectSpecification[] { spec });

		JSONObject component = result.getJSONObject("comp");
		JSONObject typeModel = component.getJSONObject("types").getJSONObject("custom").getJSONObject("model");
		assertAll(() -> assertEquals("string", component.getJSONObject("model").getJSONObject("a").getString("type")),
			() -> assertTrue(component.getJSONObject("api").has("call")), () -> assertEquals("int", typeModel.getJSONObject("x").getString("type")),
			() -> assertTrue(!typeModel.getJSONObject("x").has("default") && !typeModel.getJSONObject("x").has("tags") && !typeModel.getJSONObject("x").has("values")),
			() -> assertEquals("string", typeModel.getJSONObject("y").getString("type")));
	}
}
