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

package com.servoy.eclipse.model.tests.plainjunit.builder;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.PropertyDescription;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebLayoutSpecification;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.StaticContentSpecLoader;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.util.ServoyJSONObject;

/**
 * {@link ServoyBuilder#checkSpecs(com.servoy.j2db.persistence.IPersist, IProject, SpecProviderState)}: web components and layout containers
 * whose specification is missing, deprecated, or that have properties that are not in the spec. The spec provider state and the specs are mocks,
 * the persists are real ones from the {@link RepositoryFixture}.
 */
class ServoyBuilderSpecsTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Form form;
	private IProject project;
	private SpecProviderState specs;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		Solution solution = fixture.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		project = fixture.workspace().project("sol");
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(model.getActiveProject()).thenReturn(servoyProject);
		specs = mock(SpecProviderState.class);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> messages()
	{
		return fixture.workspace().messages();
	}

	@Test
	@DisplayName("a web component whose specification cannot be found is reported with the package name")
	void missingWebComponentSpec() throws Exception
	{
		WebComponent component = form.createNewWebComponent("btn", "mypackage-button");

		ServoyBuilder.checkSpecs(component, project, specs);

		assertAll(() -> assertEquals(List.of("Web Component specification \"button\" from package \"mypackage\" is missing."), messages()),
			() -> assertEquals("mypackage", fixture.workspace().markers().get(0).attributes().get("packageName")));
	}

	@Test
	@DisplayName("a deprecated web component specification is reported with its replacement")
	void deprecatedWebComponent() throws Exception
	{
		WebComponent component = form.createNewWebComponent("btn", "mypackage-button");
		WebObjectSpecification spec = mock(WebObjectSpecification.class);
		when(spec.isDeprecated()).thenReturn(Boolean.TRUE);
		when(spec.hasTag("alwaysGenerateTemplate")).thenReturn(Boolean.FALSE);
		when(spec.getDeprecatedMessage()).thenReturn("use the new one");
		when(spec.getReplacement()).thenReturn("mypackage-newbutton");
		when(specs.getWebObjectSpecification("mypackage-button")).thenReturn(spec);

		ServoyBuilder.checkSpecs(component, project, specs);

		assertAll(() -> assertEquals(List.of("The type \"mypackage-button\" of the web component with name 'btn' is deprecated. use the new one"), messages()),
			() -> assertEquals("mypackage-newbutton", fixture.workspace().markers().get(0).attributes().get("replacement")),
			() -> assertEquals(component.getUUID().toString(), fixture.workspace().markers().get(0).attributes().get("uuid")),
			() -> assertEquals("sol", fixture.workspace().markers().get(0).attributes().get("solutionName")));
	}

	@Test
	@DisplayName("a deprecated specification that is always generated as template is not reported")
	void alwaysGenerateTemplate() throws Exception
	{
		WebComponent component = form.createNewWebComponent("btn", "mypackage-button");
		WebObjectSpecification spec = mock(WebObjectSpecification.class);
		when(spec.isDeprecated()).thenReturn(Boolean.TRUE);
		when(spec.hasTag("alwaysGenerateTemplate")).thenReturn(Boolean.TRUE);
		when(specs.getWebObjectSpecification("mypackage-button")).thenReturn(spec);

		ServoyBuilder.checkSpecs(component, project, specs);

		assertEquals(List.of(), messages());
	}

	@Test
	@DisplayName("a property in the component json that is not in the spec is reported, also inside a custom type")
	void missingProperty() throws Exception
	{
		WebComponent component = form.createNewWebComponent("btn", "mypackage-button");
		JSONObject json = new ServoyJSONObject(false, false);
		json.put("text", "hello");
		json.put("unknownProperty", "x");
		component.setJson(json);
		WebObjectSpecification spec = mock(WebObjectSpecification.class);
		when(spec.isDeprecated()).thenReturn(Boolean.FALSE);
		PropertyDescription text = mock(PropertyDescription.class);
		when(spec.getProperty("text")).thenReturn(text);
		when(specs.getWebObjectSpecification("mypackage-button")).thenReturn(spec);

		ServoyBuilder.checkSpecs(component, project, specs);

		assertAll(() -> assertEquals(List.of("The component \"btn\" in form f1 contains property unknownProperty which is missing from spec."), messages()),
			() -> assertEquals("unknownProperty", fixture.workspace().markers().get(0).attributes().get("PropertyName")));
	}

	@Test
	@DisplayName("the standard element properties of a component json are never reported as missing")
	void standardPropertiesIgnored() throws Exception
	{
		WebComponent component = form.createNewWebComponent("btn", "mypackage-button");
		JSONObject json = new ServoyJSONObject(false, false);
		json.put(StaticContentSpecLoader.PROPERTY_SIZE.getPropertyName(), "{}");
		json.put(StaticContentSpecLoader.PROPERTY_LOCATION.getPropertyName(), "{}");
		json.put(StaticContentSpecLoader.PROPERTY_VISIBLE.getPropertyName(), true);
		json.put(StaticContentSpecLoader.PROPERTY_NAME.getPropertyName(), "btn");
		component.setJson(json);
		WebObjectSpecification spec = mock(WebObjectSpecification.class);
		when(spec.isDeprecated()).thenReturn(Boolean.FALSE);
		when(specs.getWebObjectSpecification("mypackage-button")).thenReturn(spec);

		ServoyBuilder.checkSpecs(component, project, specs);

		assertEquals(List.of(), messages());
	}

	@Test
	@DisplayName("a layout container whose package or layout specification is missing is reported")
	void missingLayoutSpec() throws Exception
	{
		LayoutContainer container = form.createNewLayoutContainer();
		container.setPackageName("layouts");
		container.setSpecName("row");
		when(specs.getLayoutSpecifications()).thenReturn(Map.of());

		ServoyBuilder.checkSpecs(container, project, specs);

		assertAll(() -> assertEquals(List.of("Layout specification \"row\" from package \"layouts\" is missing."), messages()),
			() -> assertEquals("layouts", fixture.workspace().markers().get(0).attributes().get("packageName")));
	}

	@Test
	@DisplayName("a deprecated layout specification is reported with its replacement")
	@SuppressWarnings("unchecked")
	void deprecatedLayoutSpec() throws Exception
	{
		LayoutContainer container = form.createNewLayoutContainer();
		container.setPackageName("layouts");
		container.setSpecName("row");
		WebLayoutSpecification layout = mock(WebLayoutSpecification.class);
		when(layout.isDeprecated()).thenReturn(Boolean.TRUE);
		when(layout.getDeprecatedMessage()).thenReturn("use grid");
		when(layout.getReplacement()).thenReturn("layouts-grid");
		PackageSpecification<WebLayoutSpecification> pkg = mock(PackageSpecification.class);
		when(pkg.getSpecification("row")).thenReturn(layout);
		when(specs.getLayoutSpecifications()).thenReturn(Map.of("layouts", pkg));

		ServoyBuilder.checkSpecs(container, project, specs);

		assertAll(() -> assertEquals(List.of("The type \"row\" of the layout is deprecated. use grid"), messages()),
			() -> assertEquals("layouts-grid", fixture.workspace().markers().get(0).attributes().get("replacement")));
	}
}
