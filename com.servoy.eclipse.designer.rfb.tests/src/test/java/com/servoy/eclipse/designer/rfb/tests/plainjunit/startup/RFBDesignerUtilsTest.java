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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.sablo.specification.PropertyDescription;
import org.sablo.specification.PropertyDescriptionBuilder;
import org.sablo.specification.WebObjectSpecification;
import org.sablo.specification.property.CustomJSONArrayType;
import org.sablo.specification.property.CustomJSONObjectType;
import org.sablo.specification.property.types.StringPropertyType;

import com.servoy.eclipse.designer.rfb.startup.RFBDesignerUtils;
import com.servoy.j2db.server.ngclient.FormElement;
import com.servoy.j2db.server.ngclient.property.ComponentPropertyType;

/**
 * {@link RFBDesignerUtils#isDroppable}: which properties of a component accept a dropped element in the form designer. A component (a
 * WebObjectSpecification or a component typed property) is droppable unless only config objects are asked for; a custom object type is
 * droppable only when the root property config says "droppable": true; a custom array is judged by its element type.
 */
class RFBDesignerUtilsTest
{
	private static final JSONObject DROPPABLE = new JSONObject().put(FormElement.DROPPABLE, true);

	private static PropertyDescription property(org.sablo.specification.property.IPropertyType< ? > type)
	{
		return new PropertyDescriptionBuilder().withName("p").withType(type).build();
	}

	private static PropertyDescription customObject()
	{
		return property(new CustomJSONObjectType<>("pkg.item", new PropertyDescriptionBuilder().withName("pkg.item").build()));
	}

	private static PropertyDescription arrayOf(PropertyDescription element)
	{
		return property(new CustomJSONArrayType<>(element));
	}

	@Test
	@DisplayName("a component property and a component spec are droppable, but not when only config objects are asked for")
	void components()
	{
		PropertyDescription component = property(ComponentPropertyType.INSTANCE);
		WebObjectSpecification spec = mock(WebObjectSpecification.class);

		assertAll(() -> assertTrue(RFBDesignerUtils.isDroppable(component, null)),
			() -> assertTrue(RFBDesignerUtils.isDroppableElement(spec, null, false)),
			() -> assertFalse(RFBDesignerUtils.isDroppable(component, null, true)),
			() -> assertFalse(RFBDesignerUtils.isDroppableElement(spec, null, true)));
	}

	@Test
	@DisplayName("a custom object is droppable only when the root config says droppable true, also when only config objects are asked for")
	void customObjects()
	{
		PropertyDescription custom = customObject();

		assertAll(() -> assertTrue(RFBDesignerUtils.isDroppable(custom, DROPPABLE)),
			() -> assertTrue(RFBDesignerUtils.isDroppable(custom, DROPPABLE, true)),
			() -> assertFalse(RFBDesignerUtils.isDroppable(custom, null)),
			() -> assertFalse(RFBDesignerUtils.isDroppable(custom, new JSONObject().put(FormElement.DROPPABLE, false))),
			() -> assertFalse(RFBDesignerUtils.isDroppable(custom, "droppable")));
	}

	@Test
	@DisplayName("a custom array is judged by its element type: components and droppable custom objects yes, plain values no")
	void arrays()
	{
		assertAll(() -> assertTrue(RFBDesignerUtils.isDroppable(arrayOf(property(ComponentPropertyType.INSTANCE)), null)),
			() -> assertTrue(RFBDesignerUtils.isDroppable(arrayOf(customObject()), DROPPABLE)),
			() -> assertFalse(RFBDesignerUtils.isDroppable(arrayOf(customObject()), null)),
			() -> assertFalse(RFBDesignerUtils.isDroppable(arrayOf(property(StringPropertyType.INSTANCE)), DROPPABLE)));
	}

	@Test
	@DisplayName("a plain value property is never droppable")
	void plainValue()
	{
		assertFalse(RFBDesignerUtils.isDroppable(property(StringPropertyType.INSTANCE), DROPPABLE));
	}
}
