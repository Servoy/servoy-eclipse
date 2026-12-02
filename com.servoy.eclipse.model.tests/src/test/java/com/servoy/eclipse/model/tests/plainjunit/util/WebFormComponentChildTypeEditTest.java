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

package com.servoy.eclipse.model.tests.plainjunit.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.util.UtilTestAccess;
import com.servoy.eclipse.model.util.WebFormComponentChildType;
import com.servoy.j2db.persistence.IBasicWebObject;
import com.servoy.j2db.persistence.IContentSpecConstants;
import com.servoy.j2db.persistence.StaticContentSpecLoader;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link WebFormComponentChildType} edits: a child of a form component keeps its values in the json of the property of its form component container
 * (the parent), so setting, clearing and reading a property is a change of that json. The parent is a mocked web component whose json is a real
 * json object, the child is not resolved against a form component (it has no property description).
 */
class WebFormComponentChildTypeEditTest
{
	private static final String[] PATH = { "7C783D6E-8E26-40B9-8BDA-E2DC4F2ECDF8", "containedForm", "n1" };

	private WebComponent parent;
	private JSONObject json;
	private JSONObject formComponent;
	private WebFormComponentChildType child;

	@BeforeEach
	void setUp()
	{
		formComponent = new JSONObject();
		formComponent.put("svy_form", "form-uuid");
		json = new JSONObject();
		json.put("containedForm", formComponent);
		parent = mock(WebComponent.class);
		Map<String, Object> properties = new HashMap<>();
		properties.put(StaticContentSpecLoader.PROPERTY_JSON.getPropertyName(), json);
		when(parent.getPropertiesMap()).thenReturn(properties);
		when(parent.getProperty("containedForm")).thenReturn(formComponent);
		when(parent.getName()).thenReturn("fcContainer");
		child = UtilTestAccess.unresolvedFormComponentChild(parent, PATH, null);
	}

	@Test
	@DisplayName("a property that is set is stored in the json of the child inside the form component value of the parent, and the parent is flagged as changed")
	void setProperty()
	{
		child.setProperty("text", "hello");

		assertEquals("hello", formComponent.getJSONObject("n1").getString("text"));
		verify(parent).flagChanged();
		assertTrue(child.hasProperty("text"));
		assertEquals("hello", child.getProperty("text"));
	}

	@Test
	@DisplayName("an object value that is set is merged into the object that was there")
	void setObjectPropertyMerges()
	{
		child.setProperty("styling", new JSONObject().put("color", "red"));
		child.setProperty("styling", new JSONObject().put("size", 3));

		JSONObject styling = formComponent.getJSONObject("n1").getJSONObject("styling");
		assertEquals("red", styling.getString("color"));
		assertEquals(3, styling.getInt("size"));
	}

	@Test
	@DisplayName("when the form component value of the parent is not a json object the edit is refused and nothing is flagged")
	void editWithoutFormComponentValue()
	{
		when(parent.getProperty("containedForm")).thenReturn("not json");

		child.setProperty("text", "hello");
		child.removeProperty();

		verify(parent, never()).flagChanged();
		assertFalse(formComponent.has("n1"));
	}

	@Test
	@DisplayName("removing the only property of the child empties its json")
	void removeProperty()
	{
		child.setProperty("text", "hello");

		child.removeProperty();

		assertEquals(0, formComponent.getJSONObject("n1").length());
		assertFalse(child.hasProperty("text"));
	}

	@Test
	@DisplayName("removing several properties empties the json of the child")
	void removeSeveralProperties()
	{
		child.setProperty("text", "hello");
		child.setProperty("tab", 2);

		child.removeProperty();

		assertEquals(0, formComponent.getJSONObject("n1").length());
		assertFalse(child.hasProperty("text"));
		assertFalse(child.hasProperty("tab"));
	}

	@Test
	@DisplayName("the properties map and the json are those of the child")
	void propertiesMapAndJson()
	{
		child.setProperty("text", "hello");

		assertEquals(Map.of("text", "hello"), child.getPropertiesMap());
		assertEquals("hello", child.getJson().getString("text"));
		assertEquals("hello", child.getFlattenedJson().getString("text"));
		assertSame(formComponent.getJSONObject("n1"), child.getJson());
	}

	@Test
	@DisplayName("a property that is not in the json is looked up as a default, and a null json value is none")
	void getPropertyDefaults()
	{
		assertNull(child.getProperty("unknownProperty"));
		child.setProperty("nothing", JSONObject.NULL);
		assertNull(child.getProperty("nothing"));
		assertNull(child.getPropertyDefaultValueClone("text"));
	}

	@Test
	@DisplayName("the child has no name and type, shows itself by the container and path, and is equal to a child of the same container and path")
	void identity()
	{
		WebFormComponentChildType same = UtilTestAccess.unresolvedFormComponentChild(parent, new String[] { "other-uuid", "containedForm", "n1" }, null);
		WebFormComponentChildType otherChild = UtilTestAccess.unresolvedFormComponentChild(parent, new String[] { "7C783D6E", "containedForm", "n2" }, null);
		child.setName("ignored");
		child.setTypeName("ignored");

		assertNull(child.getName());
		assertNull(child.getTypeName());
		assertNull(child.getElement());
		assertNull(child.getPropertyDescription());
		assertEquals("fcContainer.containedForm.n1", child.toString());
		assertEquals("containedForm.n1", child.getFcPropAndCompPathAsString());
		assertEquals(PATH.length, child.getFcPropAndCompPath().length);
		assertTrue(child.equals(child));
		assertTrue(child.equals(same));
		assertFalse(child.equals(otherChild));
		assertFalse(child.equals("n1"));
		assertFalse(child.equals(null));
	}

	@Test
	@DisplayName("the child is overridden on another parent, the json cannot be set, and it has no child persists")
	void parentOverrideAndChildren()
	{
		IBasicWebObject newParent = mock(IBasicWebObject.class);

		assertSame(parent, child.getParentToOverride());
		assertNotNull(child.newOverwrittenParent(newParent));
		assertTrue(child.newOverwrittenParent(newParent) instanceof WebFormComponentChildType);
		child.setJson(new JSONObject().put("ignored", true));
		assertFalse(child.getJson().has("ignored"));
		assertTrue(child.getAllObjectsAsList().isEmpty());
	}

	@Test
	@DisplayName("a custom property of the child is found when the json has it, as an object or an array")
	void customProperty()
	{
		child.setProperty("custom", new JSONObject().put("inner", 1));
		child.setProperty("list", new org.json.JSONArray().put(new JSONObject().put("x", 1)));

		assertTrue(child.hasCustomProperty("custom", "inner", -1));
		assertFalse(child.hasCustomProperty("custom", "missing", -1));
		assertTrue(child.hasCustomProperty("list", "x", 0));
		assertFalse(child.hasCustomProperty("list", "y", 0));
	}

	@Test
	@DisplayName("the attributes of the child are those of its custom properties")
	void attributes()
	{
		child.setProperty(StaticContentSpecLoader.PROPERTY_CUSTOMPROPERTIES.getPropertyName(),
			new JSONObject().put(IContentSpecConstants.PROPERTY_ATTRIBUTES, new JSONObject().put("data-x", "1")));

		assertTrue(child.getAttributes() != null);
		assertTrue(child.getMergedAttributes() != null);
	}
}
