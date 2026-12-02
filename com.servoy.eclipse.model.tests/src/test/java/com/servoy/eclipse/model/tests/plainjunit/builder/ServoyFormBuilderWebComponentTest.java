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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.PropertyDescription;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebObjectHandlerFunctionDefinition;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.IFunctionParameters;
import org.sablo.specification.property.types.FunctionPropertyType;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyFormBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.server.ngclient.property.types.FormPropertyType;
import com.servoy.j2db.server.ngclient.property.types.MediaPropertyType;
import com.servoy.j2db.server.ngclient.property.types.RelationPropertyType;
import com.servoy.j2db.server.ngclient.property.types.ValueListPropertyType;
import com.servoy.j2db.util.ServoyJSONObject;

/**
 * {@link ServoyFormBuilder#addWebComponentMissingReferences}: the references of a web component to media, valuelists, relations, forms and
 * methods (event handlers and function properties) are looked up in the solution and reported when they do not exist. The spec of the component is
 * a mock behind a mocked {@link WebComponentSpecProvider}; the component and the solution are real.
 */
class ServoyFormBuilderWebComponentTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private FlattenedSolution flattened;
	private Form form;
	private WebComponent component;
	private WebObjectSpecification spec;
	private MockedStatic<WebComponentSpecProvider> provider;
	private Map<String, PropertyDescription> properties;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		IProject project = fixture.workspace().project("sol");
		ServoyProject servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(model.getActiveProject()).thenReturn(servoyProject);
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(300, 200));
		component = form.createNewWebComponent("cmp", "pkg-comp");
		flattened = new TestFlattenedSolution(solution);
		when(model.getFlattenedSolution()).thenReturn(flattened);

		properties = new LinkedHashMap<>();
		spec = mock(WebObjectSpecification.class);
		when(spec.getProperties()).thenReturn(properties);
		SpecProviderState state = mock(SpecProviderState.class);
		when(state.getWebObjectSpecification("pkg-comp")).thenReturn(spec);
		provider = Mockito.mockStatic(WebComponentSpecProvider.class);
		provider.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(state);
		provider.when(WebComponentSpecProvider::isLoaded).thenReturn(Boolean.TRUE);
	}

	@AfterEach
	void tearDown()
	{
		provider.close();
		fixture.close();
	}

	private void property(String name, org.sablo.specification.property.IPropertyType<?> type)
	{
		PropertyDescription pd = mock(PropertyDescription.class);
		when(pd.getName()).thenReturn(name);
		when((org.sablo.specification.property.IPropertyType)pd.getType()).thenReturn(type);
		when(spec.getProperty(name)).thenReturn(pd);
		properties.put(name, pd);
	}

	/** The property description a handler has when the component json is read: a function property. */
	private PropertyDescription handlerProperty(String name)
	{
		PropertyDescription pd = mock(PropertyDescription.class);
		when(pd.getName()).thenReturn(name);
		when((org.sablo.specification.property.IPropertyType)pd.getType()).thenReturn(FunctionPropertyType.INSTANCE);
		return pd;
	}

	private List<String> run() throws Exception
	{
		ServoyFormBuilder.addWebComponentMissingReferences(fixture.workspace().file("/sol/forms/f1.frm"), flattened, component, form, null);
		return fixture.workspace().messages();
	}

	private static String missing(String property)
	{
		return MarkerMessages.PropertyOnElementInFormTargetNotFound.fill(property, "cmp", "f1").getText();
	}

	@Test
	@DisplayName("a media, valuelist, relation and form that do not exist are each reported with the property name")
	void missingReferences() throws Exception
	{
		property("image", MediaPropertyType.INSTANCE);
		property("values", ValueListPropertyType.INSTANCE);
		property("rel", RelationPropertyType.INSTANCE);
		property("other", FormPropertyType.INSTANCE);
		component.setProperty("image", "nomedia.png");
		component.setProperty("values", "novl");
		component.setProperty("rel", "norel");
		component.setProperty("other", "noform");

		assertEquals(List.of(missing("image"), missing("values"), missing("rel"), missing("other")), run());
	}

	@Test
	@DisplayName("references that exist are not reported")
	void existingReferences() throws Exception
	{
		solution.createNewValueList(VALIDATOR, "vl1");
		solution.createNewRelation(VALIDATOR, "rel1", "db:/srv/a", "db:/srv/b", com.servoy.base.query.IQueryConstants.INNER_JOIN);
		solution.createNewForm(VALIDATOR, null, "f2", null, true, new Dimension(100, 100));
		flattened = new TestFlattenedSolution(solution);
		property("values", ValueListPropertyType.INSTANCE);
		property("rel", RelationPropertyType.INSTANCE);
		property("other", FormPropertyType.INSTANCE);
		component.setProperty("values", "vl1");
		component.setProperty("rel", "rel1");
		component.setProperty("other", "f2");

		assertEquals(List.of(), run());
	}

	@Test
	@DisplayName("a function property that points to a method that does not exist is reported")
	void missingFunction() throws Exception
	{
		property("onSomething", FunctionPropertyType.INSTANCE);
		component.setProperty("onSomething", "globals.nothing");

		assertEquals(List.of(missing("onSomething")), run());
	}

	@Test
	@DisplayName("a function property with a method that exists is not reported")
	void existingFunction() throws Exception
	{
		ScriptMethod method = form.createNewScriptMethod(VALIDATOR, "handler");
		flattened = new TestFlattenedSolution(solution);
		property("onSomething", FunctionPropertyType.INSTANCE);
		component.setProperty("onSomething", method.getUUID().toString());

		assertEquals(List.of(), run());
	}

	@Test
	@DisplayName("empty and missing property values are skipped")
	void emptyValues() throws Exception
	{
		property("image", MediaPropertyType.INSTANCE);
		property("values", ValueListPropertyType.INSTANCE);
		component.setProperty("image", "");

		assertEquals(List.of(), run());
	}

	@Test
	@DisplayName("a component without a spec is not checked")
	void noSpec() throws Exception
	{
		component.setTypeName("pkg-unknown");
		property("image", MediaPropertyType.INSTANCE);
		component.setProperty("image", "nomedia.png");

		assertEquals(List.of(), run());
	}

	@Test
	@DisplayName("a handler with a method that does not exist is reported with the event name")
	void missingHandlerMethod() throws Exception
	{
		WebObjectHandlerFunctionDefinition handler = mock(WebObjectHandlerFunctionDefinition.class);
		when(handler.getName()).thenReturn("onAction");
		IFunctionParameters parameters = mock(IFunctionParameters.class);
		when(handler.getParameters()).thenReturn(parameters);
		Map<String, WebObjectHandlerFunctionDefinition> handlers = new LinkedHashMap<>();
		handlers.put("onAction", handler);
		when(spec.getHandlers()).thenReturn(handlers);
		when(spec.getHandler("onAction")).thenReturn(handler);
		PropertyDescription handlerPd = handlerProperty("onAction");
		when(handler.getAsPropertyDescription()).thenReturn(handlerPd);
		component.setProperty("onAction", com.servoy.j2db.util.UUID.randomUUID().toString());

		List<String> messages = run();

		assertAll(() -> assertEquals(List.of(MarkerMessages.PropertyOnElementInFormTargetNotFound.fill("onAction", "cmp", form).getText()), messages),
			() -> assertEquals("onAction", fixture.workspace().markers().get(0).attributes().get("EventName")));
	}

	@Test
	@DisplayName("a deprecated handler that is in use is reported with the deprecation message")
	void deprecatedHandler() throws Exception
	{
		ScriptMethod method = form.createNewScriptMethod(VALIDATOR, "handler");
		flattened = new TestFlattenedSolution(solution);
		WebObjectHandlerFunctionDefinition handler = mock(WebObjectHandlerFunctionDefinition.class);
		when(handler.getName()).thenReturn("onAction");
		when(handler.isDeprecated()).thenReturn(Boolean.TRUE);
		when(handler.getDeprecatedMessage()).thenReturn("use onClick");
		when(handler.getParameters()).thenReturn(mock(IFunctionParameters.class));
		when(spec.getHandlers()).thenReturn(Map.of("onAction", handler));
		when(spec.getHandler("onAction")).thenReturn(handler);
		PropertyDescription handlerPd = handlerProperty("onAction");
		when(handler.getAsPropertyDescription()).thenReturn(handlerPd);
		component.setProperty("onAction", method.getUUID().toString());

		List<String> messages = run();

		assertTrue(messages.contains(MarkerMessages.DeprecatedHandler.fill("onAction", "web component with name 'cmp'", "use onClick").getText()), messages.toString());
	}
}