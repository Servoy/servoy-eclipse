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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.ui.views.properties.IPropertyDescriptor;
import org.eclipse.ui.views.properties.IPropertySheetEntry;
import org.eclipse.ui.views.properties.IPropertySource2;
import org.eclipse.ui.views.properties.IPropertySourceProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.property.UndoablePropertySheetEntry;
import com.servoy.eclipse.ui.commands.CommandStack;

/**
 * {@link UndoablePropertySheetEntry}: the root entry of the properties view of the form editor. Its child entries are one per property of the
 * selected object, and a change a child makes goes on the command stack of the editor as one command, so it can be undone, while a reset is
 * one command for all the selected objects that have the property set. Everything runs on a real stack, with an in-memory property source
 * that a provider hands out for each selected object; the entry is built without a viewer, as the properties view does it before it shows it.
 */
class UndoablePropertySheetEntryTest
{
	/** a property source over a map; a property is set when it has a value, and every property can be reset */
	private static class MapSource implements IPropertySource2
	{
		final Map<Object, Object> values = new LinkedHashMap<>();
		final List<IPropertyDescriptor> descriptors = new ArrayList<>();
		final String name;

		MapSource(String name)
		{
			this.name = name;
		}

		MapSource property(String id, Object value)
		{
			IPropertyDescriptor descriptor = mock(IPropertyDescriptor.class);
			when(descriptor.getId()).thenReturn(id);
			when(descriptor.getDisplayName()).thenReturn(id);
			when(descriptor.isCompatibleWith(org.mockito.ArgumentMatchers.any())).thenReturn(true);
			descriptors.add(descriptor);
			if (value != null) values.put(id, value);
			return this;
		}

		@Override
		public Object getEditableValue()
		{
			return name;
		}

		@Override
		public IPropertyDescriptor[] getPropertyDescriptors()
		{
			return descriptors.toArray(new IPropertyDescriptor[0]);
		}

		@Override
		public Object getPropertyValue(Object id)
		{
			return values.get(id);
		}

		@Override
		public boolean isPropertySet(Object id)
		{
			return values.containsKey(id);
		}

		@Override
		public void resetPropertyValue(Object id)
		{
			values.remove(id);
		}

		@Override
		public void setPropertyValue(Object id, Object value)
		{
			// like a real property source: null is the default, not a value that is set
			if (value == null) values.remove(id);
			else values.put(id, value);
		}

		@Override
		public boolean isPropertyResettable(Object id)
		{
			return true;
		}
	}

	private CommandStack stack;
	private MapSource first;
	private MapSource second;
	private UndoablePropertySheetEntry root;

	@BeforeEach
	void setUp()
	{
		stack = new CommandStack();
		first = new MapSource("first").property("width", 80).property("text", "one");
		second = new MapSource("second").property("width", 90).property("text", null);
		root = new UndoablePropertySheetEntry(stack);
		IPropertySourceProvider provider = object -> object == first ? first : object == second ? second : null;
		root.setPropertySourceProvider(provider);
	}

	private IPropertySheetEntry child(String id)
	{
		for (IPropertySheetEntry entry : root.getChildEntries())
		{
			if (entry.getDisplayName().equals(id)) return entry;
		}
		return null;
	}

	@Test
	@DisplayName("a root entry has one child entry per property of the selected object, with the values of the object")
	void childEntries()
	{
		root.setValues(new Object[] { first });

		assertAll(() -> assertEquals(2, root.getChildEntries().length), () -> assertNotNull(child("width")), () -> assertNotNull(child("text")),
			() -> assertEquals("80", child("width").getValueAsString()), () -> assertEquals("one", child("text").getValueAsString()));
	}

	@Test
	@DisplayName("with several selected objects only the properties that all of them have are shown")
	void sharedProperties()
	{
		first.property("onlyFirst", 1);

		root.setValues(new Object[] { first, second });

		assertAll(() -> assertEquals(2, root.getChildEntries().length), () -> assertEquals(null, child("onlyFirst")));
	}

	@Test
	@DisplayName("a value that a child entry gets goes on the command stack as one command; undo puts the old value back")
	void childValueGoesOnStack()
	{
		root.setValues(new Object[] { first });
		IPropertySheetEntry width = child("width");

		((UndoablePropertySheetEntry)width).setValue(120);
		boolean canUndo = stack.canUndo();
		Object after = first.values.get("width");
		stack.undo();

		assertAll(() -> assertTrue(canUndo), () -> assertEquals(120, after), () -> assertEquals(80, first.values.get("width")),
			() -> assertEquals(1, stack.getCommands().length));
	}

	@Test
	@DisplayName("a value for several selected objects is set on each of them by the one command")
	void valueForSeveralObjects()
	{
		root.setValues(new Object[] { first, second });

		((UndoablePropertySheetEntry)child("width")).setValue(150);

		assertAll(() -> assertEquals(150, first.values.get("width")), () -> assertEquals(150, second.values.get("width")),
			() -> assertEquals(1, stack.getCommands().length));
	}

	@Test
	@DisplayName("a reset of a child entry resets the property on every selected object that has it set, through the command stack")
	void resetThroughStack()
	{
		root.setValues(new Object[] { first, second });

		child("text").resetPropertyValue();

		assertAll(() -> assertFalse(first.values.containsKey("text")), () -> assertFalse(second.values.containsKey("text")), () -> assertTrue(stack.canUndo()));
	}

	@Test
	@DisplayName("a reset on a property that no selected object has set puts nothing on the stack; the root entry has nothing to reset")
	void resetNothing()
	{
		second.values.remove("text");
		first.values.remove("text");
		root.setValues(new Object[] { first, second });

		child("text").resetPropertyValue();
		root.resetPropertyValue();

		assertFalse(stack.canUndo());
	}

	@Test
	@DisplayName("a change of the command stack refreshes the entries, and a disposed root entry no longer listens")
	void stackChangeRefreshes()
	{
		root.setValues(new Object[] { first });
		first.values.put("width", 200);

		stack.execute(new com.servoy.eclipse.ui.commands.Command("noop")
		{
			@Override
			public void execute()
			{
			}
		});
		String refreshed = child("width").getValueAsString();
		root.dispose();
		first.values.put("width", 300);
		stack.execute(new com.servoy.eclipse.ui.commands.Command("noop")
		{
			@Override
			public void execute()
			{
			}
		});

		assertEquals("200", refreshed);
	}

	@Test
	@DisplayName("without a command stack the change is run directly")
	void withoutStack()
	{
		UndoablePropertySheetEntry noStack = new UndoablePropertySheetEntry(null);
		noStack.setPropertySourceProvider(object -> "anything".equals(object) ? first : null);
		noStack.setValues(new Object[] { "anything" });

		for (IPropertySheetEntry entry : noStack.getChildEntries())
		{
			if (entry.getDisplayName().equals("width")) ((UndoablePropertySheetEntry)entry).setValue(111);
		}

		assertSame(111, first.values.get("width"));
		verify(mock(CommandStack.class), org.mockito.Mockito.never()).execute(org.mockito.ArgumentMatchers.any());
	}
}
