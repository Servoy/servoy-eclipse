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

package com.servoy.eclipse.designer.tests.plainjunit.property;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.ui.views.properties.IPropertyDescriptor;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.property.FormElementGroupPropertySource;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.IModelSavePropertySource;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.StaticContentSpecLoader;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link FormElementGroupPropertySource}: the properties view of a group of elements. The group shows its elements sorted by position, and the
 * enabled, location, name, size and visible properties of the whole group. A change of the location moves every element by the same distance, a
 * change of the size scales them (an element attached to the right or bottom edge stays attached), visible and enabled are set on every element,
 * and a new name becomes the group id of every element, after the name is checked. The elements and the group are real; the property source of
 * an element is a recorder.
 */
class FormElementGroupPropertySourceTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Form form;
	private WebComponent left;
	private WebComponent right;
	private FormElementGroup group;
	private final List<String> sets = new ArrayList<>();
	private IValidateName validator = VALIDATOR;

	@BeforeAll
	static void loadSpecs()
	{
		DesignerTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void unloadSpecs()
	{
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(400, 300));
		left = form.createNewWebComponent("left", DesignerTestSolution.BUTTON);
		left.setLocation(new Point(10, 10));
		left.setSize(new Dimension(50, 20));
		left.setGroupID("group_1");
		right = form.createNewWebComponent("right", DesignerTestSolution.BUTTON);
		right.setLocation(new Point(100, 50));
		right.setSize(new Dimension(50, 20));
		right.setGroupID("group_1");
		com.servoy.j2db.FlattenedSolution flattened = DesignerTestSolution.flattened(solution);
		group = new FormElementGroup("group_1", flattened, form);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		sets.clear();
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private FormElementGroupPropertySource source()
	{
		return new FormElementGroupPropertySource(group, form)
		{
			@Override
			protected IValidateName getNameValidator()
			{
				return validator;
			}

			@Override
			protected IModelSavePropertySource createElementPropertySource(IPersist element)
			{
				IModelSavePropertySource recorder = mock(IModelSavePropertySource.class);
				when(recorder.getSaveModel()).thenReturn(element);
				Mockito.doAnswer(invocation -> {
					sets.add(((WebComponent)element).getName() + " " + invocation.getArgument(0) + "=" + invocation.getArgument(1));
					return null;
				}).when(recorder).setPropertyValue(any(), any());
				return recorder;
			}
		};
	}

	private static String id(com.servoy.j2db.persistence.StaticContentSpecLoader.TypedProperty<?> property)
	{
		return property.getPropertyName();
	}

	@Test
	@DisplayName("the group is its own save model, has no editable value, and every property is set")
	void basics()
	{
		FormElementGroupPropertySource source = source();

		assertAll(() -> assertSame(group, source.getSaveModel()), () -> assertNull(source.getEditableValue()), () -> assertTrue(source.isPropertySet("anything")),
			() -> assertEquals("group_1", source.toString()));
	}

	@Test
	@DisplayName("the elements are sorted by position, so the left one is first")
	void sortedElements()
	{
		var elements = source().getSortedElements();

		assertAll(() -> assertEquals(2, elements.length), () -> assertEquals("left", elements[0].getName()), () -> assertEquals("right", elements[1].getName()));
	}

	@Test
	@DisplayName("the property descriptors are one per element, named after the element, and then enabled, location, name, size and visible")
	void descriptors()
	{
		// the checkbox descriptors of enabled and visible load their images from the ui plugin when their class loads
		com.servoy.eclipse.ui.Activator activator = mock(com.servoy.eclipse.ui.Activator.class);
		try (MockedStatic<com.servoy.eclipse.ui.Activator> activatorStatic = Mockito.mockStatic(com.servoy.eclipse.ui.Activator.class))
		{
			activatorStatic.when(com.servoy.eclipse.ui.Activator::getDefault).thenReturn(activator);
			IPropertyDescriptor[] descriptors = source().getPropertyDescriptors();

			List<String> displayNames = new ArrayList<>();
			for (IPropertyDescriptor descriptor : descriptors)
				displayNames.add(descriptor.getDisplayName());
			assertAll(() -> assertEquals(7, descriptors.length, displayNames.toString()), () -> assertTrue(displayNames.containsAll(List.of("left", "right"))),
				() -> assertTrue(displayNames.containsAll(List.of("enabled", "location", "name", "size", "visible"))));
		}
	}

	@Test
	@DisplayName("the values of the group are its size, location, visible and enabled; the elements by index as persist contexts; anything else is null")
	void values()
	{
		FormElementGroupPropertySource source = source();

		assertAll(() -> assertEquals(new Dimension(140, 60), source.getPropertyValue(id(StaticContentSpecLoader.PROPERTY_SIZE))),
			() -> assertEquals(new Point(10, 10), source.getPropertyValue(id(StaticContentSpecLoader.PROPERTY_LOCATION))),
			() -> assertEquals(Boolean.TRUE, source.getPropertyValue(id(StaticContentSpecLoader.PROPERTY_VISIBLE))),
			() -> assertEquals(Boolean.TRUE, source.getPropertyValue(id(StaticContentSpecLoader.PROPERTY_ENABLED))),
			() -> assertSame(left, ((PersistContext)source.getPropertyValue(Integer.valueOf(0))).getPersist()),
			() -> assertSame(right, ((PersistContext)source.getPropertyValue(Integer.valueOf(1))).getPersist()),
			() -> assertNull(source.getPropertyValue(Integer.valueOf(5))), () -> assertNull(source.getPropertyValue("unknown")),
			() -> assertEquals("group_1", source.getPropertyValue(id(StaticContentSpecLoader.PROPERTY_NAME))));
	}

	@Test
	@DisplayName("a new location moves every element by the same distance; the same location changes nothing")
	void setLocation()
	{
		FormElementGroupPropertySource source = source();

		source.setPropertyValue(id(StaticContentSpecLoader.PROPERTY_LOCATION), new Point(10, 10));
		assertTrue(sets.isEmpty());
		source.setPropertyValue(id(StaticContentSpecLoader.PROPERTY_LOCATION), new Point(30, 5));

		assertEquals(List.of("left location=" + new Point(30, 5), "right location=" + new Point(120, 45)), sets);
	}

	@Test
	@DisplayName("a new size scales every element and moves it relative to the group; an element at the right or bottom edge stays there")
	void setSize()
	{
		FormElementGroupPropertySource source = source();

		source.setPropertyValue(id(StaticContentSpecLoader.PROPERTY_SIZE), new Dimension(280, 120));

		assertEquals(List.of("left size=" + new Dimension(100, 40), "left location=" + new Point(10, 10), "right size=" + new Dimension(100, 40),
			"right location=" + new Point(190, 90)), sets);
	}

	@Test
	@DisplayName("the same size, or a group without a size, changes nothing")
	void setSizeNoChange()
	{
		source().setSize(new Dimension(140, 60));

		assertTrue(sets.isEmpty());
	}

	@Test
	@DisplayName("visible and enabled are set on every element; reset puts both on true and the name on a new group id; location and size have no reset")
	void visibleEnabledAndReset()
	{
		FormElementGroupPropertySource source = source();

		source.setPropertyValue(id(StaticContentSpecLoader.PROPERTY_VISIBLE), Boolean.FALSE);
		source.setPropertyValue(id(StaticContentSpecLoader.PROPERTY_ENABLED), Boolean.FALSE);
		source.resetPropertyValue(id(StaticContentSpecLoader.PROPERTY_VISIBLE));
		source.resetPropertyValue(id(StaticContentSpecLoader.PROPERTY_LOCATION));
		source.resetPropertyValue(id(StaticContentSpecLoader.PROPERTY_SIZE));

		assertEquals(List.of("left visible=false", "right visible=false", "left enabled=false", "right enabled=false", "left visible=true", "right visible=true"), sets);
	}

	@Test
	@DisplayName("a new name is checked and becomes the group id of every element; the group is renamed after the elements")
	void setName()
	{
		FormElementGroupPropertySource source = source();

		source.setPropertyValue(id(StaticContentSpecLoader.PROPERTY_NAME), "renamed");

		assertAll(() -> assertEquals(List.of("left groupID=renamed", "right groupID=renamed"), sets), () -> assertEquals("renamed", group.getGroupID()));
	}

	@Test
	@DisplayName("a group with a generated id (a uuid) is anonymous: its name is empty and the label of the property source is anonymous")
	void anonymousGroup() throws Exception
	{
		left.setGroupID(com.servoy.j2db.util.UUID.randomUUID().toString());
		right.setGroupID(left.getGroupID());
		FormElementGroup anonymous = new FormElementGroup(left.getGroupID(), group.getParent() == null ? null : DesignerTestSolution.flattened(form.getSolution()), form);
		FormElementGroupPropertySource source = new FormElementGroupPropertySource(anonymous, form);

		assertAll(() -> assertEquals("", source.getPropertyValue(id(StaticContentSpecLoader.PROPERTY_NAME))),
			() -> assertEquals(com.servoy.eclipse.ui.Messages.LabelAnonymous, source.toString()));
	}

	@Test
	@DisplayName("a name that the validator refuses changes nothing; resetting the name gives the group a generated id on every element")
	void setNameRefused() throws Exception
	{
		IValidateName refusing = mock(IValidateName.class);
		Mockito.doThrow(new RepositoryException("name in use")).when(refusing).checkName(eq("taken"), any(), any(), anyBoolean());
		validator = refusing;
		FormElementGroupPropertySource source = source();

		source.setPropertyValue(id(StaticContentSpecLoader.PROPERTY_NAME), "taken");
		boolean unchanged = sets.isEmpty() && "group_1".equals(group.getGroupID());
		source.resetPropertyValue(id(StaticContentSpecLoader.PROPERTY_NAME));

		assertAll(() -> assertTrue(unchanged), () -> assertEquals(2, sets.size()), () -> assertTrue(sets.get(0).startsWith("left groupID=")),
			() -> assertFalse(sets.get(0).equals("left groupID=group_1")));
		verify(refusing).checkName(eq("taken"), any(), any(), anyBoolean());
	}
}
