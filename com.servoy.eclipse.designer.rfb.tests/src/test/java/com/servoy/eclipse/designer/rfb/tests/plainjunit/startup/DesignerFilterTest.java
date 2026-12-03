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

package com.servoy.eclipse.designer.rfb.tests.plainjunit.startup;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.PropertyDescription;
import org.sablo.specification.PropertyDescriptionBuilder;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebLayoutSpecification;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.property.CustomJSONObjectType;

import com.servoy.eclipse.designer.rfb.startup.DesignerFilter;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.Menu;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.StringResource;
import com.servoy.j2db.server.ngclient.property.types.FormComponentPropertyType;
import com.servoy.j2db.server.ngclient.property.types.MenuPropertyType;
import com.servoy.j2db.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * {@link DesignerFilter}: the /designer/palette json of the form designer (which packages, layouts, templates, menus and components it lists, in
 * which order, and what each entry carries) and the formplaceholder.html stand in for a form that is used in a form component. The specs, the
 * active project and the form are mocks; the static lookups of the running developer are replaced through the filter's protected seams.
 */
class DesignerFilterTest
{
	private static final String ABSOLUTE = "Absolute-Layout";
	private static final String RESPONSIVE = "Responsive-Layout";

	private MockedStatic<ServoyModelFinder> finderStatic;
	private ServoyProject activeProject;
	private FlattenedSolution flattened;
	private Form form;
	private Solution solution;

	private final Map<String, PackageSpecification<WebObjectSpecification>> componentPackages = new LinkedHashMap<>();
	private final Map<String, PackageSpecification<WebLayoutSpecification>> layoutPackages = new LinkedHashMap<>();
	private final List<IRootObject> templates = new ArrayList<>();
	private boolean hideDefault;
	private String orderPreference = "{}";

	@BeforeEach
	void setUp()
	{
		solution = mock(Solution.class);
		form = mock(Form.class);
		doReturn(Boolean.FALSE).when(form).getUseCssPosition();
		doReturn(solution).when(form).getSolution();
		doReturn(Collections.emptyIterator()).when(solution).getAllComponentForms(true);
		flattened = mock(FlattenedSolution.class);
		doReturn(form).when(flattened).getForm("f1");
		doReturn(Collections.emptyIterator()).when(flattened).getMenus(org.mockito.ArgumentMatchers.anyBoolean());
		activeProject = mock(ServoyProject.class);
		doReturn(flattened).when(activeProject).getEditingFlattenedSolution();
		doReturn(new ArrayList<>()).when(activeProject).getDeveloperProjects();
		IServoyModel model = mock(IServoyModel.class);
		doReturn(activeProject).when(model).getActiveProject();
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private DesignerFilter filter()
	{
		SpecProviderState specs = mock(SpecProviderState.class);
		doReturn(componentPackages).when(specs).getWebObjectSpecifications();
		doReturn(layoutPackages).when(specs).getLayoutSpecifications();
		return new DesignerFilter()
		{
			@Override
			protected SpecProviderState getSpecProviderState()
			{
				return specs;
			}

			@Override
			protected boolean hideDefaultComponents(Form f)
			{
				return hideDefault;
			}

			@Override
			protected String getPaletteOrderPreference()
			{
				return orderPreference;
			}

			@Override
			protected List<IRootObject> getTemplates()
			{
				return templates;
			}

			@Override
			protected void extractApiDocs(WebObjectSpecification spec)
			{
				// the docs come from the component sources in a running developer
			}

			@Override
			protected JSONArray insertCommonsAndFavorites(JSONArray packages)
			{
				return packages;
			}
		};
	}

	/** what the filter writes for the given uri and parameters */
	private String request(String uri, Map<String, String> parameters, FilterChain chain) throws Exception
	{
		HttpServletRequest request = mock(HttpServletRequest.class);
		when(request.getRequestURI()).thenReturn(uri);
		parameters.forEach((key, value) -> when(request.getParameter(key)).thenReturn(value));
		HttpServletResponse response = mock(HttpServletResponse.class);
		StringWriter written = new StringWriter();
		when(response.getWriter()).thenReturn(new PrintWriter(written, true));
		filter().doFilter(request, response, chain);
		return written.toString();
	}

	private JSONArray palette(String layout) throws Exception
	{
		String json = request("/designer/palette", Map.of("layout", layout, "formName", "f1"), mock(FilterChain.class));
		return new JSONArray(json);
	}

	private static WebObjectSpecification component(String name, String packageName)
	{
		WebObjectSpecification spec = mock(WebObjectSpecification.class);
		when(spec.getName()).thenReturn(name);
		when(spec.getPackageName()).thenReturn(packageName);
		when(spec.getDisplayName()).thenReturn(name + " label");
		return spec;
	}

	private static <T extends WebObjectSpecification> PackageSpecification<T> pkg(String name, String displayName, Manifest manifest,
		List<T> specs)
	{
		@SuppressWarnings("unchecked")
		PackageSpecification<T> pkg = mock(PackageSpecification.class);
		when(pkg.getPackageName()).thenReturn(name);
		when(pkg.getPackageDisplayname()).thenReturn(displayName);
		when(pkg.getManifest()).thenReturn(manifest);
		Map<String, T> byName = new LinkedHashMap<>();
		specs.forEach(spec -> byName.put(spec.getName(), spec));
		when(pkg.getSpecifications()).thenReturn(byName);
		return pkg;
	}

	private void components(String name, String displayName, WebObjectSpecification... specs)
	{
		componentPackages.put(name, pkg(name, displayName, null, List.of(specs)));
	}

	private static JSONObject packageNamed(JSONArray palette, String name)
	{
		for (int i = 0; i < palette.length(); i++)
		{
			JSONObject entry = palette.getJSONObject(i);
			if (name.equals(entry.optString("packageName"))) return entry;
		}
		return null;
	}

	private static List<String> packageNames(JSONArray palette)
	{
		List<String> names = new ArrayList<>();
		for (int i = 0; i < palette.length(); i++)
		{
			if (palette.getJSONObject(i).has("packageName")) names.add(palette.getJSONObject(i).getString("packageName"));
		}
		return names;
	}

	private static List<String> componentNames(JSONObject pkg)
	{
		List<String> names = new ArrayList<>();
		JSONArray components = pkg.getJSONArray("components");
		for (int i = 0; i < components.length(); i++)
		{
			names.add(components.getJSONObject(i).getString("name"));
		}
		return names;
	}

	@Test
	@DisplayName("a component package is listed under its display name; deprecated, ignored and servoycore components are left out")
	void componentPackages() throws Exception
	{
		WebObjectSpecification deprecated = component("servoydefault-old", "servoydefault");
		when(Boolean.valueOf(deprecated.isDeprecated())).thenReturn(Boolean.TRUE);
		components("servoydefault", "Default", component("servoydefault-button", "servoydefault"), deprecated,
			component("servoydefault-htmlview", "servoydefault"));
		components("servoycore", "Core", component("servoycore-formcontainer", "servoycore"));

		JSONArray palette = palette(ABSOLUTE);

		JSONObject button = packageNamed(palette, "Default").getJSONArray("components").getJSONObject(0);
		assertAll(() -> assertEquals(List.of("Default"), packageNames(palette)),
			() -> assertEquals(List.of("servoydefault-button"), componentNames(packageNamed(palette, "Default"))),
			() -> assertEquals("component", button.getString("componentType")),
			() -> assertEquals("servoydefault", button.getString("packageName")),
			() -> assertEquals("servoydefault-button label", button.getString("displayName")),
			() -> assertEquals("data-servoydefault-button", button.getString("tagName")),
			() -> assertTrue(button.getJSONObject("model").getBoolean("visible")));
	}

	@Test
	@DisplayName("the servoydefault package is hidden when the form asks for it, a component with a category goes to that category")
	void hiddenDefaultAndCategories() throws Exception
	{
		WebObjectSpecification categorized = component("pkg-chart", "pkg");
		when(categorized.getCategoryName()).thenReturn("Charts");
		components("servoydefault", "Default", component("servoydefault-button", "servoydefault"));
		components("pkg", "Package", component("pkg-grid", "pkg"), categorized);
		hideDefault = true;

		JSONArray palette = palette(ABSOLUTE);

		assertAll(() -> assertEquals(List.of("Charts", "Package"), packageNames(palette)),
			() -> assertEquals(List.of("pkg-chart"), componentNames(packageNamed(palette, "Charts"))),
			() -> assertEquals(List.of("pkg-grid"), componentNames(packageNamed(palette, "Package"))));
	}

	@Test
	@DisplayName("a package whose manifest names the layout types it supports is only shown for those")
	void layoutTypeOfPackage() throws Exception
	{
		Manifest responsiveOnly = new Manifest();
		responsiveOnly.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		responsiveOnly.getMainAttributes().putValue(RESPONSIVE, "true");
		componentPackages.put("resp", pkg("resp", "Responsive only", responsiveOnly, List.of(component("resp-item", "resp"))));
		components("any", "Any", component("any-item", "any"));

		assertAll(() -> assertEquals(List.of("Any"), packageNames(palette(ABSOLUTE))),
			() -> assertEquals(List.of("Any", "Responsive only"), packageNames(palette(RESPONSIVE))));
	}

	@Test
	@DisplayName("the packages follow the order the user saved for the layout type, otherwise their names")
	void order() throws Exception
	{
		components("a", "Alpha", component("a-item", "a"));
		components("b", "Beta", component("b-item", "b"));
		components("c", "Gamma", component("c-item", "c"));

		List<String> byName = packageNames(palette(ABSOLUTE));
		orderPreference = new JSONObject().put(ABSOLUTE, new JSONArray().put("Gamma").put("Alpha")).toString();
		List<String> saved = packageNames(palette(ABSOLUTE));
		List<String> otherLayout = packageNames(palette(RESPONSIVE));

		assertAll(() -> assertEquals(List.of("Alpha", "Beta", "Gamma"), byName), () -> assertEquals(List.of("Gamma", "Alpha", "Beta"), saved),
			() -> assertEquals(List.of("Alpha", "Beta", "Gamma"), otherLayout));
	}

	private static StringResource template(String name, String layout)
	{
		StringResource template = mock(StringResource.class);
		doReturn(name).when(template).getName();
		doReturn(new JSONObject().put("layout", layout).toString()).when(template).getContent();
		return template;
	}

	@Test
	@DisplayName("templates of the form's layout are listed first; a css position form only gets the css position templates")
	void templates() throws Exception
	{
		components("a", "Alpha", component("a-item", "a"));
		templates.add(template("absTemplate", ABSOLUTE));
		templates.add(template("respTemplate", RESPONSIVE));
		templates.add(template("cssTemplate", "CssPosition-Layout"));

		JSONArray absolute = palette(ABSOLUTE);
		doReturn(Boolean.TRUE).when(form).getUseCssPosition();
		JSONArray cssPosition = palette(ABSOLUTE);

		JSONObject entry = packageNamed(absolute, "Templates").getJSONArray("components").getJSONObject(0);
		assertAll(() -> assertEquals(List.of("Templates", "Alpha"), packageNames(absolute)),
			() -> assertEquals(List.of("absTemplate"), componentNames(packageNamed(absolute, "Templates"))),
			() -> assertEquals("template", entry.getString("componentType")),
			() -> assertEquals(List.of("cssTemplate"), componentNames(packageNamed(cssPosition, "Templates"))));
	}

	@Test
	@DisplayName("the Servoy Menu category lists the menus of the solution, only when a component has a menu property")
	void menus() throws Exception
	{
		Menu menu = mock(Menu.class);
		doReturn("mainMenu").when(menu).getName();
		doReturn(List.of(menu).iterator()).when(flattened).getMenus(false);
		doReturn(List.of(menu).iterator()).when(flattened).getMenus(true);
		components("a", "Alpha", component("a-item", "a"));
		List<String> withoutMenuProperty = packageNames(palette(ABSOLUTE));

		WebObjectSpecification withMenu = component("a-navbar", "a");
		doReturn(List.of(mock(PropertyDescription.class))).when(withMenu).getProperties(eq(MenuPropertyType.INSTANCE));
		components("a", "Alpha", withMenu);
		doReturn(List.of(menu).iterator()).when(flattened).getMenus(false);
		JSONArray palette = palette(ABSOLUTE);

		JSONObject entry = packageNamed(palette, "Servoy Menu").getJSONArray("components").getJSONObject(0);
		assertAll(() -> assertEquals(List.of("Alpha"), withoutMenuProperty), () -> assertEquals(List.of("Servoy Menu", "Alpha"), packageNames(palette)),
			() -> assertEquals("servoymenu-mainMenu", entry.getString("name")), () -> assertEquals("jsmenu", entry.getString("componentType")),
			() -> assertEquals("mainMenu", entry.getString("displayName")));
	}

	private static WebLayoutSpecification layout(String name, String packageName, String config)
	{
		WebLayoutSpecification spec = mock(WebLayoutSpecification.class);
		when(spec.getName()).thenReturn(name);
		when(spec.getPackageName()).thenReturn(packageName);
		when(spec.getDisplayName()).thenReturn(name + " label");
		when(spec.getConfig()).thenReturn(config);
		when(spec.getDesignStyleClass()).thenReturn("ds");
		return spec;
	}

	@Test
	@DisplayName("a layout with a config gets a div with its classes and children, its own layout name and a default width")
	void layouts() throws Exception
	{
		String config = new JSONObject().put("class", "row").put("children",
			new JSONArray().put(new JSONObject().put("model", new JSONObject().put("class", "col-md-6")))).toString();
		WebLayoutSpecification row = layout("bootstrap-row", "bootstrap", config);
		WebLayoutSpecification named = layout("bootstrap-container", "bootstrap", new JSONObject().put("layoutName", "Container").toString());
		WebLayoutSpecification categorized = layout("bootstrap-card", "bootstrap", null);
		when(categorized.getCategoryName()).thenReturn("Cards");
		layoutPackages.put("bootstrap", pkg("bootstrap", "Bootstrap", null, List.of(row, named, categorized)));
		layoutPackages.put("servoycore", pkg("servoycore", "Servoy Core", null, List.of(layout("servoycore-responsivecontainer", "servoycore", null))));

		JSONArray responsive = palette(RESPONSIVE);
		JSONArray absolute = palette(ABSOLUTE);

		JSONObject bootstrap = packageNamed(responsive, "bootstrap");
		JSONObject rowJson = bootstrap.getJSONArray("components").getJSONObject(0);
		JSONObject container = packageNamed(absolute, "servoycore").getJSONArray("components").getJSONObject(0);
		assertAll(() -> assertEquals(List.of("bootstrap"), packageNames(responsive)), () -> assertEquals(List.of("servoycore"), packageNames(absolute)),
			() -> assertEquals("Bootstrap", bootstrap.getString("packageDisplayname")),
			() -> assertEquals(List.of("bootstrap-row", "bootstrap-container"), componentNames(bootstrap)),
			() -> assertEquals("<div class='row ds' svy-title='row' ><div class='col-md-6 ds' svy-title='col-md-6' ></div></div>",
				rowJson.getString("tagName")),
			() -> assertEquals("layout", rowJson.getString("componentType")), () -> assertEquals("bootstrap-row", rowJson.getString("layoutName")),
			() -> assertEquals("row", rowJson.getJSONObject("attributes").getString("svy-title")),
			() -> assertEquals("col-md-6", rowJson.getJSONArray("children").getJSONObject(0).getJSONObject("attributes").getString("svy-title")),
			() -> assertEquals(300, rowJson.getJSONObject("model").getJSONObject("size").getInt("width")),
			() -> assertEquals("Container", bootstrap.getJSONArray("components").getJSONObject(1).getString("layoutName")),
			() -> assertEquals("bootstrap-card", bootstrap.getJSONObject("categories").getJSONArray("Cards").getJSONObject(0).getString("name")),
			() -> assertEquals(200, container.getJSONObject("model").getJSONObject("size").getInt("height")));
	}

	@Test
	@DisplayName("the model of a component holds the default and initial values, the design size and enabled and editable true")
	void componentModel() throws Exception
	{
		WebObjectSpecification spec = component("pkg-field", "pkg");
		PropertyDescription text = new PropertyDescriptionBuilder().withName("text").withDefaultValue("Hello").build();
		PropertyDescription format = new PropertyDescriptionBuilder().withName("format").withInitialValue("#.##").build();
		PropertyDescription size = new PropertyDescriptionBuilder().withName("designsize")
			.withDefaultValue(new JSONObject().put("width", 140).put("height", 30)).build();
		when(spec.getAllPropertiesNames()).thenReturn(new java.util.LinkedHashSet<>(List.of("text", "format")));
		when(spec.getProperty("text")).thenReturn(text);
		when(spec.getProperty("format")).thenReturn(format);
		when(spec.getProperty("designsize")).thenReturn(size);
		when(spec.getProperty("enabled")).thenReturn(mock(PropertyDescription.class));
		when(spec.getProperty("editable")).thenReturn(mock(PropertyDescription.class));
		components("pkg", "Package", spec);

		JSONObject model = packageNamed(palette(ABSOLUTE), "Package").getJSONArray("components").getJSONObject(0).getJSONObject("model");

		assertAll(() -> assertEquals("Hello", model.getString("text")), () -> assertEquals("#.##", model.getString("format")),
			() -> assertEquals(140, model.getJSONObject("size").getInt("width")), () -> assertTrue(model.getBoolean("enabled")),
			() -> assertTrue(model.getBoolean("editable")));
	}

	@Test
	@DisplayName("droppable custom object properties are listed as types; two of the same type are marked multiple, deprecated ones are left out")
	void droppableTypes() throws Exception
	{
		CustomJSONObjectType< ? , ? > column = new CustomJSONObjectType<>("pkg.column", new PropertyDescriptionBuilder().withName("pkg.column").build());
		JSONObject droppable = new JSONObject().put("droppable", true);
		Map<String, PropertyDescription> properties = new LinkedHashMap<>();
		properties.put("columns", new PropertyDescriptionBuilder().withName("columns").withType(column).withConfig(droppable).build());
		properties.put("extraColumns", new PropertyDescriptionBuilder().withName("extraColumns").withType(column).withConfig(droppable).build());
		properties.put("oldColumns", new PropertyDescriptionBuilder().withName("oldColumns").withType(column)
			.withConfig(new JSONObject().put("droppable", true).put("deprecated", true)).build());
		WebObjectSpecification grid = component("pkg-grid", "pkg");
		when(grid.getProperties()).thenReturn(properties);
		components("pkg", "Package", grid);

		JSONArray types = packageNamed(palette(ABSOLUTE), "Package").getJSONArray("components").getJSONObject(0).getJSONArray("types");

		assertAll(() -> assertEquals(2, types.length()), () -> assertEquals("column", types.getJSONObject(0).getString("type")),
			() -> assertEquals("columns", types.getJSONObject(0).getString("propertyName")),
			() -> assertEquals("extraColumns", types.getJSONObject(1).getString("propertyName")),
			() -> assertTrue(types.getJSONObject(0).getBoolean("multiple")));
	}

	private static Form formComponent(String name, String dataSource)
	{
		Form formComponent = mock(Form.class);
		doReturn(name).when(formComponent).getName();
		doReturn(dataSource).when(formComponent).getDataSource();
		doReturn(UUID.randomUUID()).when(formComponent).getUUID();
		doReturn(Boolean.TRUE).when(formComponent).getUseCssPosition();
		return formComponent;
	}

	@Test
	@DisplayName("a component with a form component property lists the property and the form components of the same data source")
	void formComponents() throws Exception
	{
		doReturn("db:/srv/orders").when(form).getDataSource();
		Iterator<Form> forms = List.of(form, formComponent("sameSource", "db:/srv/orders"), formComponent("otherSource", "db:/srv/items"),
			formComponent("noSource", null)).iterator();
		doReturn(forms).when(solution).getAllComponentForms(true);
		WebObjectSpecification container = component("pkg-container", "pkg");
		PropertyDescription containedForm = new PropertyDescriptionBuilder().withName("containedForm").build();
		doReturn(List.of(containedForm)).when(container).getProperties(eq(FormComponentPropertyType.INSTANCE));
		components("pkg", "Package", container);

		JSONArray palette = palette(ABSOLUTE);

		JSONObject component = packageNamed(palette, "Package").getJSONArray("components").getJSONObject(0);
		JSONArray values = palette.getJSONObject(palette.length() - 1).getJSONArray("propertyValues");
		assertAll(() -> assertEquals("[\"containedForm\"]", component.getJSONArray("properties").toString()),
			() -> assertEquals(2, values.length()), () -> assertEquals("sameSource", values.getJSONObject(0).getString("displayName")),
			() -> assertEquals("noSource", values.getJSONObject(1).getString("displayName")),
			() -> assertTrue(values.getJSONObject(0).getBoolean("isAbsoluteCSSPositionMix")));
	}

	@Test
	@DisplayName("a form that is not in the active solution or its developer projects gives no palette")
	void unknownForm() throws Exception
	{
		components("a", "Alpha", component("a-item", "a"));

		String written = request("/designer/palette", Map.of("layout", ABSOLUTE, "formName", "missing"), mock(FilterChain.class));

		assertEquals("", written);
	}

	@Test
	@DisplayName("the form placeholder has the size of an absolute form, full width for a responsive one, and fills an absolute editing form")
	void formPlaceholder() throws Exception
	{
		Form absolute = mock(Form.class);
		doReturn(new Dimension(200, 100)).when(absolute).getSize();
		Form responsive = mock(Form.class);
		doReturn(Boolean.TRUE).when(responsive).isResponsiveLayout();
		Form editing = mock(Form.class);
		doReturn(absolute).when(flattened).getForm("abs");
		doReturn(responsive).when(flattened).getForm("resp");
		doReturn(editing).when(flattened).getForm("editing");
		String style = "<div style=\"height:%s;width:%s;background-color:#e6e6e6;\">%s</div>";

		assertAll(() -> assertEquals(String.format(style, "100px", "200px", "abs"), request("/designer/formplaceholder.html", Map.of("formName", "abs"), null)),
			() -> assertEquals(String.format(style, "200px", "100%", "resp"), request("/designer/formplaceholder.html", Map.of("formName", "resp"), null)),
			() -> assertEquals(String.format(style, "100%", "100%", "abs"),
				request("/designer/formplaceholder.html", Map.of("formName", "abs", "editingForm", "editing"), null)),
			() -> assertEquals(String.format(style, "200px", "350px", ""), request("/designer/formplaceholder.html", Map.of(), null)));
	}

	@Test
	@DisplayName("any other designer url goes on to the next filter")
	void otherUrls() throws Exception
	{
		FilterChain chain = mock(FilterChain.class);

		String written = request("/designer/index.html", Map.of(), chain);

		assertAll(() -> assertEquals("", written), () -> verify(chain).doFilter(any(), any()));
	}
}
