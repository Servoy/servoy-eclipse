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
package com.servoy.eclipse.dnd;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.dnd.FormElementDragData.DataProviderDragData;
import com.servoy.eclipse.dnd.FormElementDragData.PersistDragData;
import com.servoy.j2db.persistence.ColumnWrapper;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IColumn;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ScriptVariable;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Template;

/**
 * What is dragged when a persist, a template, a variable or a data provider from the Solution Explorer is dropped on a form:
 * the drag data the adapter factory gives for it, on real persists.
 */
class DragDataAdapterFactoryTest
{
	private static final IValidateName NO_CHECK = (name, skip, context, sqlRelated) -> {
	};

	private final DragDataAdapterFactory factory = new DragDataAdapterFactory();
	private Solution solution;
	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = CoreTestSolution.newSolution("crm");
		form = solution.createNewForm(NO_CHECK, null, "orders", "db:/example_data/orders", false, new Dimension(300, 200));
	}

	@Test
	void onlyDragDataIsAdapted()
	{
		assertArrayEquals(new Class[] { IDragData.class }, factory.getAdapterList());
		assertNull(factory.getAdapter(form, String.class));
		assertNull(factory.getAdapter("not a persist", IDragData.class));
	}

	@Test
	void aFormVariableIsDraggedWithTheTableOfItsForm() throws Exception
	{
		ScriptVariable variable = form.createNewScriptVariable(NO_CHECK, "counter", IColumnTypes.INTEGER);

		DataProviderDragData data = (DataProviderDragData)factory.getAdapter(variable, IDragData.class);

		assertEquals("orders", data.columnTableName);
		assertEquals("example_data", data.serverName);
		assertEquals("counter", data.dataProviderId);
		assertEquals("orders", data.baseTableName);
		assertNull(data.relationName);
	}

	@Test
	void aGlobalVariableIsDraggedWithoutATable() throws Exception
	{
		ScriptVariable variable = solution.createNewScriptVariable(NO_CHECK, "globals", "total", IColumnTypes.INTEGER);

		DataProviderDragData data = (DataProviderDragData)factory.getAdapter(variable, IDragData.class);

		assertEquals("scopes.globals.total", data.dataProviderId);
		assertNull(data.columnTableName);
		assertNull(data.serverName);
		assertNull(data.baseTableName);
	}

	@Test
	void anElementIsDraggedWithTheDefaultSize() throws Exception
	{
		GraphicalComponent label = form.createNewGraphicalComponent(new java.awt.Point(0, 0));

		PersistDragData data = (PersistDragData)factory.getAdapter(label, IDragData.class);

		assertEquals("crm", data.solutionName);
		assertEquals(label.getUUID(), data.uuid);
		assertEquals(IRepository.GRAPHICALCOMPONENTS, data.type);
		assertEquals(80, data.width);
		assertEquals(20, data.height);
		assertEquals(-1, data.element);
	}

	@Test
	void theSolutionAndARelationAreNotDraggedAsAPersist() throws Exception
	{
		Relation relation = solution.createNewRelation(NO_CHECK, "orders_to_lines", null, null, 0);

		assertNull(factory.getAdapter(solution, IDragData.class));
		assertNull(factory.getAdapter(relation, IDragData.class));
	}

	@Test
	void anImageIsDraggedWithItsOwnSize() throws Exception
	{
		Media media = solution.createNewMedia(NO_CHECK, "logo.png");
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(120, 45, BufferedImage.TYPE_INT_ARGB), "png", png);
		media.setPermMediaData(png.toByteArray());
		Media empty = solution.createNewMedia(NO_CHECK, "empty.png");

		PersistDragData data = (PersistDragData)factory.getAdapter(media, IDragData.class);
		PersistDragData noImage = (PersistDragData)factory.getAdapter(empty, IDragData.class);

		assertEquals(120, data.width);
		assertEquals(45, data.height);
		assertEquals(IRepository.MEDIA, data.type);
		assertEquals(80, noImage.width);
		assertEquals(20, noImage.height);
	}

	private static final String TEMPLATE = "{\"elements\":[" + "{\"typeid\":7,\"location\":\"10,10\",\"size\":\"80,20\"}," +
		"{\"typeid\":4,\"location\":\"10,40\",\"size\":\"140,20\"}]}";

	@Test
	void aTemplateIsDraggedWithTheSizeOfItsElements() throws Exception
	{
		Template template = CoreTestSolution.newTemplate("pair", TEMPLATE);

		PersistDragData data = (PersistDragData)factory.getAdapter(template, IDragData.class);

		assertEquals("pair", data.solutionName);
		assertEquals(IRepository.TEMPLATES, data.type);
		assertEquals(140, data.width);
		assertEquals(50, data.height);
	}

	@Test
	void oneElementOfATemplateIsDraggedWithItsOwnSize() throws Exception
	{
		Template template = CoreTestSolution.newTemplate("pair", TEMPLATE);
		Template empty = CoreTestSolution.newTemplate("empty", "{\"elements\":[]}");

		PersistDragData data = (PersistDragData)factory.getAdapter(new com.servoy.eclipse.core.util.TemplateElementHolder(template, 1), IDragData.class);
		PersistDragData noElements = (PersistDragData)factory.getAdapter(new com.servoy.eclipse.core.util.TemplateElementHolder(empty), IDragData.class);

		assertEquals(140, data.width);
		assertEquals(20, data.height);
		assertEquals(1, data.element);
		assertEquals(template.getUUID(), data.uuid);
		assertEquals(80, noElements.width);
		assertEquals(20, noElements.height);
	}

	@Test
	void aColumnIsDraggedWithItsTable() throws Exception
	{
		ITable table = mock(ITable.class);
		when(table.getName()).thenReturn("orders");
		when(table.getServerName()).thenReturn("example_data");
		IColumn column = mock(IColumn.class);
		when(column.getTable()).thenReturn(table);
		when(column.getDataProviderID()).thenReturn("amount");
		IDataProvider dataProvider = mock(IDataProvider.class);
		when(dataProvider.getColumnWrapper()).thenReturn(new ColumnWrapper(column));

		DataProviderDragData data = (DataProviderDragData)factory.getAdapter(dataProvider, IDragData.class);

		assertEquals("orders", data.columnTableName);
		assertEquals("example_data", data.serverName);
		assertEquals("amount", data.dataProviderId);
		assertEquals("orders", data.baseTableName);
		assertNull(data.relationName);
	}

	@Test
	void aRelatedColumnIsDraggedOnThePrimaryTableOfTheFirstRelation() throws Exception
	{
		ITable lines = mock(ITable.class);
		when(lines.getName()).thenReturn("order_lines");
		when(lines.getServerName()).thenReturn("example_data");
		IColumn column = mock(IColumn.class);
		when(column.getTable()).thenReturn(lines);
		when(column.getDataProviderID()).thenReturn("quantity");
		Relation toLines = mock(Relation.class);
		when(toLines.getName()).thenReturn("orders_to_lines");
		when(toLines.getPrimaryTableName()).thenReturn("orders");
		Relation toProducts = mock(Relation.class);
		when(toProducts.getName()).thenReturn("lines_to_products");
		IDataProvider dataProvider = mock(IDataProvider.class);
		when(dataProvider.getColumnWrapper()).thenReturn(new ColumnWrapper(column, new Relation[] { toLines, toProducts }));

		Object data = factory.getAdapter(dataProvider, IDragData.class);

		assertInstanceOf(DataProviderDragData.class, data);
		DataProviderDragData dragData = (DataProviderDragData)data;
		assertEquals("order_lines", dragData.columnTableName);
		assertEquals("orders", dragData.baseTableName);
		assertEquals("orders_to_lines.lines_to_products", dragData.relationName);
	}
}
