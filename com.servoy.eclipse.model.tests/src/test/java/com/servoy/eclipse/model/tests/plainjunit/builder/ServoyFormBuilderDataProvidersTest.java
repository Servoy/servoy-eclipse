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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyFormBuilder;
import com.servoy.eclipse.model.extensions.IDataSourceManager;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link ServoyFormBuilder#checkDataProviders}: the dataprovider of a field or label is looked up as a form variable or global variable, and
 * reported when it cannot be found, is deprecated, has the wrong type for its element or has an invalid format. Real persists and a real
 * flattened solution, the data source manager is a mock without tables.
 */
class ServoyFormBuilderDataProvidersTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private ServoyProject servoyProject;
	private IProject project;
	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		project = fixture.workspace().project("sol");
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getActiveProject()).thenReturn(servoyProject);
		when(model.getDataSourceManager()).thenReturn(mock(IDataSourceManager.class));
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(300, 200));
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> check(com.servoy.j2db.persistence.IPersist element) throws Exception
	{
		FlattenedSolution flattened = new TestFlattenedSolution(solution);
		when(ModelTestAccess.currentModel().getFlattenedSolution()).thenReturn(flattened);
		ServoyFormBuilder.checkDataProviders(fixture.workspace().file("/sol/forms/f1.frm"), servoyProject, element, form, null, flattened);
		return fixture.workspace().messages();
	}

	private Field field(String name, String dataProviderID)
	{
		Field field;
		try
		{
			field = form.createNewField(new Point(10, 10));
		}
		catch (Exception e)
		{
			throw new IllegalStateException(e);
		}
		field.setName(name);
		field.setDataProviderID(dataProviderID);
		return field;
	}

	@Test
	@DisplayName("a field whose dataprovider is a form variable gets no marker")
	void formVariable() throws Exception
	{
		form.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);

		assertEquals(List.of(), check(field("fld", "counter")));
	}

	@Test
	@DisplayName("a field without a dataprovider gets no marker")
	void noDataProvider() throws Exception
	{
		assertEquals(List.of(), check(field("fld", null)));
	}

	@Test
	@DisplayName("a global variable dataprovider that does not exist is reported on the element")
	void missingGlobal() throws Exception
	{
		assertEquals(List.of(MarkerMessages.FormDataproviderOnElementNotFound.fill("fld", "f1", "globals.nothing").getText()), check(field("fld", "globals.nothing")));
	}

	@Test
	@DisplayName("a missing dataprovider of a form without datasource is not reported, as there is no table to look in")
	void missingPlainOnFormWithoutDatasource() throws Exception
	{
		assertEquals(List.of(), check(field("fld", "nothing")));
	}

	@Test
	@DisplayName("a global variable dataprovider is found")
	void globalVariable() throws Exception
	{
		solution.createNewScriptVariable(VALIDATOR, "globals", "gv", IColumnTypes.TEXT);

		assertEquals(List.of(), check(field("fld", "globals.gv")));
	}

	@Test
	@DisplayName("a field on a deprecated form variable is reported")
	void deprecatedVariable() throws Exception
	{
		ScriptVariable variable = form.createNewScriptVariable(VALIDATOR, "old", IColumnTypes.TEXT);
		variable.setComment("@deprecated use newVar");

		List<String> messages = check(field("fld", "old"));

		assertEquals(List.of(MarkerMessages.ElementUsingDeprecatedVariable.fill("old", "form f1", "dataProvider").getText()), messages);
	}

	@Test
	@DisplayName("a number format that is not valid for an integer dataprovider is reported on the element")
	void invalidFormat() throws Exception
	{
		form.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);
		Field field = field("fld", "counter");
		field.setDisplayType(Field.TEXT_FIELD);
		field.setFormat("#.#.#");

		List<String> messages = check(field);

		assertEquals(List.of(MarkerMessages.FormFormatOnElementInvalid.fill("fld", "f1", "#.#.#").getText()), messages);
	}

	@Test
	@DisplayName("a valid number format is not reported")
	void validFormat() throws Exception
	{
		form.createNewScriptVariable(VALIDATOR, "counter", IColumnTypes.INTEGER);
		Field field = field("fld", "counter");
		field.setDisplayType(Field.TEXT_FIELD);
		field.setFormat("#,##0.00");

		assertEquals(List.of(), check(field));
	}

	@Test
	@DisplayName("a date format that is not valid for a date dataprovider is reported")
	void invalidDateFormat() throws Exception
	{
		form.createNewScriptVariable(VALIDATOR, "when", IColumnTypes.DATETIME);
		Field field = field("fld", "when");
		field.setDisplayType(Field.TEXT_FIELD);
		field.setFormat("qqqq");

		List<String> messages = check(field);

		assertEquals(List.of(MarkerMessages.FormFormatOnElementInvalid.fill("fld", "f1", "qqqq").getText()), messages);
	}

	@Test
	@DisplayName("a label with a dataprovider is looked up like a field")
	void labelDataProvider() throws Exception
	{
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(10, 10));
		label.setName("lbl");
		label.setDataProviderID("globals.nothing");

		assertEquals(List.of(MarkerMessages.FormDataproviderOnElementNotFound.fill("lbl", "f1", "globals.nothing").getText()), check(label));
	}

	@Test
	@DisplayName("when the context is not a form no marker is created (the problem is only logged)")
	void noParentForm() throws Exception
	{
		Field field = field("fld", "counter");

		FlattenedSolution flattened = new TestFlattenedSolution(solution);
		when(ModelTestAccess.currentModel().getFlattenedSolution()).thenReturn(flattened);
		ServoyFormBuilder.checkDataProviders(fixture.workspace().file("/sol/forms/f1.frm"), servoyProject, field, solution, null, flattened);

		assertTrue(fixture.workspace().messages().isEmpty());
	}
}