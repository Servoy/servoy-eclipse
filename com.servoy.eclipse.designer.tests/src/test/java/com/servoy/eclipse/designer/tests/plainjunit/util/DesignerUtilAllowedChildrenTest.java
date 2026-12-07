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

package com.servoy.eclipse.designer.tests.plainjunit.util;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebLayoutSpecification;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.designer.util.DesignerUtil;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.Template;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link DesignerUtil}: which layout containers and components the form editor lets the user drop into a layout container of a responsive form.
 * A layout spec lists the children it allows or excludes; "*" allows everything; "component" stands for the components; the top containers are
 * the specs marked as such and not deprecated. A template can be dropped when its first element is allowed. The layout packages are mocks of the
 * spec provider; the template content is real JSON.
 */
class DesignerUtilAllowedChildrenTest
{
	private MockedStatic<WebComponentSpecProvider> specsStatic;
	private SpecProviderState specs;
	private final Map<String, PackageSpecification<WebLayoutSpecification>> packages = new LinkedHashMap<>();

	@BeforeEach
	void setUp()
	{
		specs = mock(SpecProviderState.class);
		doReturn(packages).when(specs).getLayoutSpecifications();
		specsStatic = Mockito.mockStatic(WebComponentSpecProvider.class, Mockito.CALLS_REAL_METHODS);
		specsStatic.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(specs);
	}

	@AfterEach
	void tearDown()
	{
		specsStatic.close();
	}

	private WebLayoutSpecification spec(String pack, String name, boolean top, boolean deprecated, List<String> allowed, List<String> excluded, String config)
	{
		WebLayoutSpecification spec = mock(WebLayoutSpecification.class);
		doReturn(name).when(spec).getName();
		doReturn(name).when(spec).getDisplayName();
		doReturn(pack).when(spec).getPackageName();
		doReturn(top).when(spec).isTopContainer();
		doReturn(deprecated).when(spec).isDeprecated();
		doReturn(allowed).when(spec).getAllowedChildren();
		doReturn(excluded).when(spec).getExcludedChildren();
		doReturn(config).when(spec).getConfig();
		return spec;
	}

	@SuppressWarnings("unchecked")
	private PackageSpecification<WebLayoutSpecification> pack(String name, WebLayoutSpecification... specifications)
	{
		PackageSpecification<WebLayoutSpecification> pack = mock(PackageSpecification.class);
		Map<String, WebLayoutSpecification> byName = new LinkedHashMap<>();
		for (WebLayoutSpecification spec : specifications)
		{
			String specName = spec.getName();
			byName.put(specName, spec);
			doReturn(spec).when(pack).getSpecification(specName);
		}
		doReturn(name).when(pack).getPackageName();
		doReturn(byName).when(pack).getSpecifications();
		packages.put(name, pack);
		return pack;
	}

	@Test
	@DisplayName("a star allows every layout of the package and the components")
	void star()
	{
		WebLayoutSpecification row = spec("p", "row", true, false, List.of("*"), null, null);
		WebLayoutSpecification column = spec("p", "column", false, false, List.of(), null, null);
		PackageSpecification<WebLayoutSpecification> pack = pack("p", row, column);

		assertEquals(Set.of("component", "p.column", "p.row"), DesignerUtil.findAllowedChildren(pack, row, true));
	}

	@Test
	@DisplayName("named children are matched by layout name or package and layout name, the layout name of the config wins, deprecated layouts are left out")
	void namedChildren()
	{
		WebLayoutSpecification row = spec("p", "row", true, false, List.of("col", "p.cell", "dead", "component"), null, null);
		WebLayoutSpecification column = spec("p", "column", false, false, List.of(), null, "{\"layoutName\":\"col\"}");
		WebLayoutSpecification cell = spec("p", "cell", false, false, List.of(), null, null);
		WebLayoutSpecification dead = spec("p", "dead", false, true, List.of(), null, null);
		PackageSpecification<WebLayoutSpecification> pack = pack("p", row, column, cell, dead);

		assertEquals(Set.of("component", "p.column", "p.cell"), DesignerUtil.findAllowedChildren(pack, row, true));
	}

	@Test
	@DisplayName("with excluded children everything else is allowed, and so are the components unless they are excluded")
	void excludedChildren()
	{
		WebLayoutSpecification row = spec("p", "row", true, false, List.of(), List.of("cell"), null);
		WebLayoutSpecification column = spec("p", "column", false, false, List.of(), null, null);
		WebLayoutSpecification cell = spec("p", "cell", false, false, List.of(), null, null);
		WebLayoutSpecification noComponents = spec("p", "box", false, false, List.of(), List.of("p.column", "component"), null);
		PackageSpecification<WebLayoutSpecification> pack = pack("p", row, column, cell, noComponents);

		assertAll(() -> assertEquals(Set.of("component", "p.column", "p.row", "p.box"), DesignerUtil.findAllowedChildren(pack, row, true)),
			() -> assertEquals(Set.of("p.row", "p.cell", "p.box"), DesignerUtil.findAllowedChildren(pack, noComponents, true)));
	}

	@Test
	@DisplayName("a layout with empty lists of allowed and excluded children allows nothing")
	void nothingSpecified()
	{
		WebLayoutSpecification closed = spec("p", "closed", false, false, List.of(), null, null);
		WebLayoutSpecification closedToo = spec("p", "closedToo", false, false, List.of(), List.of(), null);
		PackageSpecification<WebLayoutSpecification> pack = pack("p", closed, closedToo);

		assertAll(() -> assertEquals(Set.of(), DesignerUtil.findAllowedChildren(pack, closed, true)),
			() -> assertEquals(Set.of(), DesignerUtil.findAllowedChildren(pack, closedToo, true)));
	}

	@Test
	@DisplayName("a layout with neither allowed nor excluded children (null lists) allows the components")
	void nullLists()
	{
		WebLayoutSpecification open = spec("p", "open", false, false, null, null, null);
		PackageSpecification<WebLayoutSpecification> pack = pack("p", open);

		assertEquals(Set.of("component"), DesignerUtil.findAllowedChildren(pack, open, true));
	}

	@Test
	@DisplayName("children are found by package and layout name; without them the top containers are meant, in name order and not deprecated")
	void byNameAndTop()
	{
		WebLayoutSpecification row = spec("p", "row", true, false, List.of("*"), null, null);
		WebLayoutSpecification grid = spec("p", "grid", true, false, List.of("*"), null, null);
		WebLayoutSpecification old = spec("p", "old", true, true, List.of("*"), null, null);
		WebLayoutSpecification column = spec("p", "column", false, false, List.of(), null, null);
		pack("p", row, grid, old, column);

		assertAll(() -> assertEquals(Set.of("component", "p.row", "p.grid", "p.old", "p.column"), DesignerUtil.findAllowedChildren("p", "row", true)),
			() -> assertEquals(Set.of("p.row", "p.grid"), DesignerUtil.findAllowedChildren((String)null, (String)null, true)),
			() -> assertEquals(Set.of("p.row", "p.grid"), DesignerUtil.findTopContainers(true)));
	}

	@Test
	@DisplayName("a drop is allowed on the form for a top container only, and in a container of an absolute form always")
	void dropAllowed()
	{
		WebLayoutSpecification row = spec("p", "row", true, false, List.of("*"), null, null);
		WebLayoutSpecification column = spec("p", "column", false, false, List.of(), null, null);
		pack("p", row, column);
		Form absolute = mock(Form.class);
		doReturn(false).when(absolute).isResponsiveLayout();
		LayoutContainer container = mock(LayoutContainer.class);
		LayoutContainer rowContainer = mock(LayoutContainer.class);
		doReturn("p").when(rowContainer).getPackageName();
		doReturn("row").when(rowContainer).getSpecName();
		LayoutContainer columnContainer = mock(LayoutContainer.class);
		doReturn("p").when(columnContainer).getPackageName();
		doReturn("column").when(columnContainer).getSpecName();
		Form form = mock(Form.class);

		assertAll(() -> assertTrue(DesignerUtil.isDropAllowed(container, rowContainer, absolute)),
			() -> assertTrue(DesignerUtil.isDropAllowed(form, rowContainer, form)), () -> assertFalse(DesignerUtil.isDropAllowed(form, columnContainer, form)),
			() -> assertFalse(DesignerUtil.isDropAllowed(form, mock(WebComponent.class), form)));
	}

	@Test
	@DisplayName("a list of values is written as a JSON array under its key, an empty list is left out")
	void jsonArray()
	{
		JSONObject json = new JSONObject();

		DesignerUtil.setToJSONArray(json, "a", new java.util.TreeSet<>(Set.of("x", "y")));
		DesignerUtil.setToJSONArray(json, "b", Set.of());

		JSONArray a = json.getJSONArray("a");
		assertAll(() -> assertEquals(2, a.length()), () -> assertFalse(json.has("b")));
	}

	private Template template(String content)
	{
		Template template = mock(Template.class);
		doReturn(content).when(template).getContent();
		return template;
	}

	@Test
	@DisplayName("a responsive template can be dropped when its first element is allowed, by type name, by package and spec name or as a component")
	void templates()
	{
		WebObjectSpecification button = mock(WebObjectSpecification.class);
		doReturn(button).when(specs).getWebObjectSpecification("button");
		String byType = "{\"layout\":\"Responsive-Layout\",\"elements\":[{\"typeName\":\"p.row\"}]}";
		String byCustom = "{\"layout\":\"Responsive-Layout\",\"elements\":[{\"customProperties\":\"\\\"properties\\\":{\\\"specname\\\":\\\"row\\\",\\\"packagename\\\":\\\"p\\\"}\"}]}";
		String asComponent = "{\"layout\":\"Responsive-Layout\",\"elements\":[{\"typeName\":\"button\"}]}";
		String absolute = "{\"elements\":[{\"typeName\":\"p.row\"}]}";
		String empty = "{\"layout\":\"Responsive-Layout\",\"elements\":[]}";

		assertAll(() -> assertTrue(DesignerUtil.addTemplate(Set.of("p.row"), template(byType))),
			() -> assertFalse(DesignerUtil.addTemplate(Set.of("p.column"), template(byType))),
			() -> assertTrue(DesignerUtil.addTemplate(Set.of("p.row"), template(byCustom))),
			() -> assertTrue(DesignerUtil.addTemplate(Set.of("component"), template(asComponent))),
			() -> assertFalse(DesignerUtil.addTemplate(Set.of("p.row"), template(absolute))),
			() -> assertFalse(DesignerUtil.addTemplate(Set.of("p.row"), template(empty))),
			() -> assertFalse(DesignerUtil.addTemplate(Set.of("p.row"), template("not json"))));
	}
}
