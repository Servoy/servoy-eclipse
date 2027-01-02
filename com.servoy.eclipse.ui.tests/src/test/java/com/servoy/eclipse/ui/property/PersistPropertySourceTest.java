/*
 This file belongs to the Servoy development and deployment environment, Copyright (C) 1997-2027 Servoy BV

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

package com.servoy.eclipse.ui.property;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.eclipse.ui.views.properties.IPropertyDescriptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.ui.tests.utils.UiTestFixture;
import com.servoy.eclipse.ui.tests.utils.UiTestSolution;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ValueList;

/**
 * {@link PersistPropertySource}, the property sheet of a persist, on real persists of a real solution ({@link UiTestSolution}): which
 * properties it offers, how it shows their values, and setting and resetting them.
 */
class PersistPropertySourceTest
{
	private UiTestFixture ui;
	private UiTestSolution sol;
	private Relation relation;

	@BeforeEach
	void setUp() throws Exception
	{
		ui = new UiTestFixture();
		sol = new UiTestSolution(ui, "shop");
		relation = sol.solution().createNewRelation(sol.nameValidator(), "orders_to_lines", "db:/shop/orders", "db:/shop/lines", 0);
	}

	@AfterEach
	void tearDown()
	{
		sol.close();
		ui.close();
	}

	private static PersistPropertySource source(Object persist)
	{
		return new PersistPropertySource(PersistContext.create((com.servoy.j2db.persistence.IPersist)persist), false);
	}

	private static List<Object> ids(PersistPropertySource source)
	{
		return Arrays.stream(source.getPropertyDescriptors()).map(IPropertyDescriptor::getId).toList();
	}

	private static String label(PersistPropertySource source, String id)
	{
		IPropertyDescriptor descriptor = source.getPropertyDescriptor(id);
		return descriptor.getLabelProvider().getText(source.getPropertyValue(id)).trim();
	}

	@Test
	void aRelationOffersItsProperties()
	{
		assertEquals(List.of("allowCreationRelatedRecords", "allowParentDeleteWhenHavingRelatedRecords", "comment", "deleteRelatedRecords",
			"deprecated", "encapsulation", "foreignDataSource", "initialSort", "joinType", "name", "primaryDataSource"), ids(source(relation)));
	}

	@Test
	void aValueListOffersItsProperties() throws Exception
	{
		ValueList valueList = sol.solution().createNewValueList(sol.nameValidator(), "countries");

		assertEquals(List.of("comment", "deprecated", "encapsulation", "name"), ids(source(valueList)));
	}

	@Test
	void allPropertiesAreInThePropertiesCategory()
	{
		for (IPropertyDescriptor descriptor : source(relation).getPropertyDescriptors())
		{
			assertEquals("Properties", descriptor.getCategory(), String.valueOf(descriptor.getId()));
		}
	}

	@Test
	void valuesAreShownWithTheirLabels()
	{
		PersistPropertySource source = source(relation);

		assertEquals("orders_to_lines", label(source, "name"));
		assertEquals("shop.orders", label(source, "primaryDataSource"));
		assertEquals("shop.lines", label(source, "foreignDataSource"));
		assertEquals("inner join", label(source, "joinType"));
		assertEquals("Public", label(source, "encapsulation"));
		assertEquals("false", label(source, "deleteRelatedRecords"));
		assertEquals("true", label(source, "allowParentDeleteWhenHavingRelatedRecords"));
	}

	@Test
	void onlyPropertiesWithAValueAreSet()
	{
		PersistPropertySource source = source(relation);

		assertTrue(source.isPropertySet("name"));
		assertTrue(source.isPropertySet("primaryDataSource"));
		assertFalse(source.isPropertySet("joinType"));
		assertFalse(source.isPropertySet("comment"));
		// 0 is the public (default) encapsulation
		assertEquals(Integer.valueOf(0), source.getPropertyValue("encapsulation"));
	}

	@Test
	void settingAValueChangesThePersist()
	{
		PersistPropertySource source = source(relation);

		source.setPropertyValue("joinType", Integer.valueOf(1));
		source.setPropertyValue("comment", "the order lines");
		source.setPropertyValue("deleteRelatedRecords", Boolean.TRUE);

		assertEquals(1, relation.getJoinType());
		assertEquals("left outer join", label(source, "joinType"));
		assertTrue(source.isPropertySet("joinType"));
		assertEquals("the order lines", relation.getComment());
		assertTrue(relation.getDeleteRelatedRecords());
		assertTrue(relation.isChanged());
	}

	@Test
	void resettingAValueRestoresTheDefault()
	{
		PersistPropertySource source = source(relation);
		source.setPropertyValue("joinType", Integer.valueOf(1));

		source.resetPropertyValue("joinType");

		assertEquals(0, relation.getJoinType());
		assertFalse(source.isPropertySet("joinType"));
	}

	@Test
	void theSourceDescribesItsPersist()
	{
		PersistPropertySource source = source(relation);

		assertSame(relation, source.getPersist());
		assertEquals("Relation - orders_to_lines", source.toString());
		assertNotNull(source.getPersistContext());
	}

	@Test
	void theDescriptorsAreCreatedOnce()
	{
		PersistPropertySource source = source(relation);

		assertSame(source.getPropertyDescriptor("name"), source.getPropertyDescriptor("name"));
	}
}
