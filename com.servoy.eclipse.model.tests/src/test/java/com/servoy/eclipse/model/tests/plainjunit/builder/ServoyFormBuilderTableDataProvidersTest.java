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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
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
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.builder.ServoyFormBuilder;
import com.servoy.eclipse.model.extensions.IDataSourceManager;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Column;
import com.servoy.j2db.persistence.ColumnInfo;
import com.servoy.j2db.persistence.ColumnWrapper;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.ValueList;

/**
 * {@link ServoyFormBuilder#checkDataProviders} on a form that has a table: the dataprovider is looked up in the table through the flattened
 * solution and checked for the right element type, the column length, being editable when it is an aggregate, or being excluded, and the
 * valuelist of the element is matched with the type of the dataprovider. The table, its columns and the flattened solution are mocks; the form
 * and the elements are real persists.
 */
class ServoyFormBuilderTableDataProvidersTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final String DATASOURCE = "db:/srv/orders";

	private RepositoryFixture fixture;
	private Solution solution;
	private ServoyProject servoyProject;
	private Form form;
	private ITable table;
	private FlattenedSolution flattened;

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
		table = mock(ITable.class);
		IDataSourceManager dataSources = mock(IDataSourceManager.class);
		when(dataSources.getDataSource(DATASOURCE)).thenReturn(table);
		when(model.getDataSourceManager()).thenReturn(dataSources);
		form = solution.createNewForm(VALIDATOR, null, "f1", DATASOURCE, true, new Dimension(300, 200));
		flattened = mock(FlattenedSolution.class);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		when(flattened.getFlattenedForm(any())).thenReturn(form);
		when(flattened.getTable(DATASOURCE)).thenReturn(table);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private Field field(String name, String dataProviderID) throws Exception
	{
		Field field = form.createNewField(new Point(10, 10));
		field.setName(name);
		field.setDataProviderID(dataProviderID);
		return field;
	}

	private Column column(int type, int length)
	{
		Column column = mock(Column.class);
		doReturn(type).when(column).getDataProviderType();
		doReturn(type).when(column).getType();
		doReturn(length).when(column).getLength();
		doReturn(new ColumnInfo(true)).when(column).getColumnInfo();
		return column;
	}

	private ColumnWrapper wrapper(Column column, Relation... relations)
	{
		ColumnWrapper wrapper = mock(ColumnWrapper.class);
		doReturn(column).when(wrapper).getColumn();
		doReturn(relations.length == 0 ? null : relations).when(wrapper).getRelations();
		doReturn(column.getDataProviderType()).when(wrapper).getDataProviderType();
		return wrapper;
	}

	private List<String> check(Field field, com.servoy.j2db.persistence.IDataProvider dataProvider) throws Exception
	{
		when(flattened.getDataProviderForTable(table, field.getDataProviderID())).thenReturn(dataProvider);
		ServoyFormBuilder.checkDataProviders(fixture.workspace().file("/sol/forms/f1.frm"), servoyProject, field, form, null, flattened);
		return fixture.workspace().messages();
	}

	@Test
	@DisplayName("a dataprovider that is not in the table and not a variable is reported on the element")
	void missingColumn() throws Exception
	{
		Field field = field("fld", "nocolumn");

		assertEquals(List.of(MarkerMessages.FormDataproviderOnElementNotFound.fill("fld", "f1", "nocolumn").getText()), check(field, null));
	}

	@Test
	@DisplayName("a column of the table is found")
	void existingColumn() throws Exception
	{
		Field field = field("fld", "name");

		assertEquals(List.of(), check(field, column(IColumnTypes.TEXT, 50)));
	}

	@Test
	@DisplayName("an excluded column is reported as not found")
	void excludedColumn() throws Exception
	{
		Field field = field("fld", "secret");
		Column column = column(IColumnTypes.TEXT, 50);
		ColumnInfo info = mock(ColumnInfo.class);
		when(info.isExcluded()).thenReturn(Boolean.TRUE);
		doReturn(info).when(column).getColumnInfo();

		assertEquals(List.of(MarkerMessages.FormDataproviderOnElementNotFound.fill("fld", "f1", "secret").getText()), check(field, column));
	}

	@Test
	@DisplayName("an editable html area on a short column is reported")
	void shortColumnForHtml() throws Exception
	{
		Field field = field("fld", "notes");
		field.setDisplayType(Field.HTML_AREA);
		field.setEditable(true);
		Column column = column(IColumnTypes.TEXT, 100);
		ColumnWrapper wrapper = wrapper(column);
		doReturn(wrapper).when(column).getColumnWrapper();

		List<String> messages = check(field, column);

		assertTrue(messages.contains(MarkerMessages.FormColumnLengthTooSmall.fill("fld", "f1").getText()), messages.toString());
	}

	@Test
	@DisplayName("an html area on a long column is not reported")
	void longColumnForHtml() throws Exception
	{
		Field field = field("fld", "notes");
		field.setDisplayType(Field.HTML_AREA);
		field.setEditable(true);
		Column column = column(IColumnTypes.TEXT, ServoyBuilder.MIN_FIELD_LENGTH + 1);
		doReturn(wrapper(column)).when(column).getColumnWrapper();

		assertEquals(List.of(), check(field, column));
	}

	@Test
	@DisplayName("a text field on a media column without converter is reported as an incompatible element type")
	void mediaColumnOnTextField() throws Exception
	{
		Field field = field("fld", "blob");
		field.setDisplayType(Field.TEXT_FIELD);
		Column column = column(IColumnTypes.MEDIA, 0);

		List<String> messages = check(field, column);

		assertTrue(messages.contains(MarkerMessages.FormIncompatibleElementType.fill("fld", "f1").getText()), messages.toString());
	}

	@Test
	@DisplayName("an image field on a media column is not reported")
	void mediaColumnOnImageField() throws Exception
	{
		Field field = field("fld", "blob");
		field.setDisplayType(Field.IMAGE_MEDIA);
		Column column = column(IColumnTypes.MEDIA, 0);

		assertEquals(List.of(), check(field, column));
	}

	@Test
	@DisplayName("an editable field on an aggregate is reported")
	void editableAggregate() throws Exception
	{
		Field field = field("fld", "total");
		field.setEditable(true);
		com.servoy.j2db.persistence.AggregateVariable aggregate = mock(com.servoy.j2db.persistence.AggregateVariable.class);

		List<String> messages = check(field, aggregate);

		assertTrue(messages.contains(MarkerMessages.FormDataproviderOnElementAggregateNotEditable.fill("fld", "f1", "total").getText()), messages.toString());
	}

	@Test
	@DisplayName("a dataprovider through a relation that does not start at the form table is reported")
	void notBasedOnFormTable() throws Exception
	{
		Field field = field("fld", "rel.name");
		Relation relation = mock(Relation.class);
		when(relation.isGlobal()).thenReturn(Boolean.FALSE);
		when(relation.getPrimaryDataSource()).thenReturn("db:/srv/other");
		Column column = column(IColumnTypes.TEXT, 50);
		ColumnWrapper wrapper = wrapper(column, relation);

		List<String> messages = check(field, wrapper);

		assertTrue(messages.contains(MarkerMessages.FormDataproviderOnElementNotBasedOnFormTable.fill("fld", "f1", "rel.name").getText()), messages.toString());
	}

	@Test
	@DisplayName("a valuelist whose real value type does not match the type of the dataprovider is reported")
	void valuelistTypeMismatch() throws Exception
	{
		ValueList valueList = mock(ValueList.class);
		when(valueList.getRealValueType()).thenReturn(IColumnTypes.INTEGER);
		when(valueList.getName()).thenReturn("vl1");
		when(valueList.getUUID()).thenReturn(com.servoy.j2db.util.UUID.randomUUID());
		when(valueList.getRootObject()).thenReturn(solution);
		Field field = field("fld", "name");
		field.setValuelistID("vl1");
		when(flattened.getValueList("vl1")).thenReturn(valueList);
		Column column = column(IColumnTypes.TEXT, 50);

		List<String> messages = check(field, column);

		assertTrue(messages.contains(MarkerMessages.ValuelistDataproviderTypeMismatch.fill("vl1", Column.getDisplayTypeString(IColumnTypes.INTEGER),
			Column.getDisplayTypeString(IColumnTypes.TEXT), "fld", "f1").getText()), messages.toString());
	}

	@Test
	@DisplayName("a valuelist with the same type as the dataprovider is not reported")
	void valuelistTypeMatch() throws Exception
	{
		ValueList valueList = mock(ValueList.class);
		when(valueList.getRealValueType()).thenReturn(IColumnTypes.TEXT);
		when(valueList.getUUID()).thenReturn(com.servoy.j2db.util.UUID.randomUUID());
		Field field = field("fld", "name");
		field.setValuelistID("vl1");
		when(flattened.getValueList("vl1")).thenReturn(valueList);

		assertEquals(List.of(), check(field, column(IColumnTypes.TEXT, 50)));
	}
}