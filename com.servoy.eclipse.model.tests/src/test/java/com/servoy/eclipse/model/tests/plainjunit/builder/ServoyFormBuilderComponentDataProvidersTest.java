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
import java.awt.Point;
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
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.property.IPropertyType;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyFormBuilder;
import com.servoy.eclipse.model.extensions.IDataSourceManager;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.VariantsHandler;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ScriptCalculation;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.ValueList;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.server.ngclient.property.FoundsetPropertyType;
import com.servoy.j2db.server.ngclient.property.types.DataproviderPropertyType;
import com.servoy.j2db.server.ngclient.property.types.VariantPropertyType;
import com.servoy.j2db.util.ServoyJSONObject;

/**
 * {@link ServoyFormBuilder#checkDataProviders} and {@link ServoyFormBuilder#checkVariants} on web components and on elements with a format
 * or a deprecated dataprovider: the properties of the spec that hold a dataprovider, a foundset or a variant are looked up and reported when they
 * cannot be found. The spec of the component is a mock behind a mocked {@link WebComponentSpecProvider}; the form, the component and the
 * variables are real persists.
 */
class ServoyFormBuilderComponentDataProvidersTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private ServoyProject servoyProject;
	private Form form;
	private WebComponent component;
	private WebObjectSpecification spec;
	private Map<String, PropertyDescription> properties;
	private MockedStatic<WebComponentSpecProvider> provider;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		IProject project = fixture.workspace().project("sol");
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getActiveProject()).thenReturn(servoyProject);
		when(model.getDataSourceManager()).thenReturn(mock(IDataSourceManager.class));
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(300, 200));
		component = form.createNewWebComponent("cmp", "pkg-comp");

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

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private void property(String name, IPropertyType< ? > type)
	{
		PropertyDescription pd = mock(PropertyDescription.class);
		when(pd.getName()).thenReturn(name);
		when((IPropertyType)pd.getType()).thenReturn(type);
		when(spec.getProperty(name)).thenReturn(pd);
		properties.put(name, pd);
	}

	private List<String> check(FlattenedSolution flattened, com.servoy.j2db.persistence.IPersist element) throws Exception
	{
		when(ModelTestAccess.currentModel().getFlattenedSolution()).thenReturn(flattened);
		ServoyFormBuilder.checkDataProviders(fixture.workspace().file("/sol/forms/f1.frm"), servoyProject, element, form, null, flattened);
		return fixture.workspace().messages();
	}

	@Test
	@DisplayName("a dataprovider property of a web component that is not found is reported on the component")
	void missingComponentDataprovider() throws Exception
	{
		property("dp", DataproviderPropertyType.INSTANCE);
		component.setProperty("dp", "globals.nothing");

		assertEquals(List.of(MarkerMessages.FormDataproviderOnElementNotFound.fill("cmp", "f1", "globals.nothing").getText()),
			check(new TestFlattenedSolution(solution), component));
	}

	@Test
	@DisplayName("a dataprovider property that is a form variable is found")
	void formVariableComponentDataprovider() throws Exception
	{
		form.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);
		property("dp", DataproviderPropertyType.INSTANCE);
		component.setProperty("dp", "counter");

		assertEquals(List.of(), check(new TestFlattenedSolution(solution), component));
	}

	@Test
	@DisplayName("a foundset property with a relation or named foundset that cannot be found is reported")
	void invalidFoundset() throws Exception
	{
		property("fs", FoundsetPropertyType.INSTANCE);
		component.setProperty("fs", new ServoyJSONObject("{foundsetSelector:'norelation'}", false));

		assertEquals(List.of(MarkerMessages.ComponentInvalidFoundset.fill("norelation", "cmp").getText()), check(new TestFlattenedSolution(solution), component));
	}

	@Test
	@DisplayName("a foundset property on a table that cannot be found is reported")
	void foundsetTableNotFound() throws Exception
	{
		property("fs", FoundsetPropertyType.INSTANCE);
		component.setProperty("fs", new ServoyJSONObject("{foundsetSelector:'db:/srv/missing'}", false));

		assertEquals(List.of(MarkerMessages.ComponentInvalidFoundset.fill("db:/srv/missing", "cmp").getText()), check(new TestFlattenedSolution(solution), component));
	}

	@Test
	@DisplayName("a form variable with the name of a column of the foundset table of a component is reported")
	void variableHidesFoundsetColumn() throws Exception
	{
		form.createNewScriptVariable(VALIDATOR, "name", IColumnTypes.TEXT);
		property("fs", FoundsetPropertyType.INSTANCE);
		component.setProperty("fs", new ServoyJSONObject("{foundsetSelector:'db:/srv/orders'}", false));
		ITable table = mock(ITable.class);
		when(table.getName()).thenReturn("orders");
		when(table.getColumn("name")).thenReturn(mock(com.servoy.j2db.persistence.Column.class));
		TestFlattenedSolution flattened = Mockito.spy(new TestFlattenedSolution(solution));
		doReturn(table).when(flattened).getTable("db:/srv/orders");

		List<String> messages = check(flattened, component);

		assertTrue(messages.contains(MarkerMessages.FormVariableTableColFromComponent.fill("f1", "name", "orders", "cmp", "fs").getText()), messages.toString());
	}

	@Test
	@DisplayName("a variant property with a variant that does not exist is reported, one that exists is not")
	void variants() throws Exception
	{
		property("variant", VariantPropertyType.INSTANCE);
		component.setProperty("variant", "unknownVariant");
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		VariantsHandler handler = mock(VariantsHandler.class);
		when(flattened.getVariantsHandler()).thenReturn(handler);
		when(flattened.getName()).thenReturn("sol");

		ServoyFormBuilder.checkVariants(fixture.workspace().file("/sol/forms/f1.frm"), servoyProject, component, form, null, flattened);
		assertAll(() -> assertEquals(List.of(MarkerMessages.VariantIdUnresolved.fill("cmp", "f1").getText()), fixture.workspace().messages()),
			() -> assertEquals("sol", fixture.workspace().markers().get(0).attributes().get("SolutionName")));

		when(handler.variantExists("unknownVariant")).thenReturn(Boolean.TRUE);
		ServoyFormBuilder.checkVariants(fixture.workspace().file("/sol/forms/f1.frm"), servoyProject, component, form, null, flattened);
		assertEquals(1, fixture.workspace().messages().size());
	}

	@Test
	@DisplayName("a format on a text field with a valuelist that has real and display values is reported as incompatible")
	void formatWithRealAndDisplayValues() throws Exception
	{
		form.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setValueListType(com.servoy.base.persistence.constants.IValueListConstants.CUSTOM_VALUES);
		valueList.setCustomValues("a|1\nb|2");
		Field field = form.createNewField(new Point(10, 10));
		field.setName("fld");
		field.setDisplayType(Field.TEXT_FIELD);
		field.setDataProviderID("counter");
		field.setFormat("#.##");
		field.setValuelistID(valueList.getUUID().toString());

		List<String> messages = check(new TestFlattenedSolution(solution), field);

		assertTrue(messages.contains(MarkerMessages.FormFormatOnElementIncompatible.fill("fld", "f1").getText()), messages.toString());
	}

	@Test
	@DisplayName("an element on a deprecated calculation is reported")
	void deprecatedCalculation() throws Exception
	{
		ScriptCalculation calculation = mock(ScriptCalculation.class);
		when(calculation.isDeprecated()).thenReturn(Boolean.TRUE);
		when(calculation.getName()).thenReturn("oldCalc");
		Field field = form.createNewField(new Point(10, 10));
		field.setName("fld");
		field.setDataProviderID("oldCalc");
		form.setDataSource("db:/srv/orders");
		TestFlattenedSolution flattened = Mockito.spy(new TestFlattenedSolution(solution));
		doReturn(calculation).when(flattened).getDataProviderForTable(Mockito.any(), Mockito.eq("oldCalc"));

		List<String> messages = check(flattened, field);

		assertTrue(messages.contains(MarkerMessages.ElementUsingDeprecatedCalculation.fill("oldCalc", "form f1", "dataProvider").getText()), messages.toString());
	}
}
