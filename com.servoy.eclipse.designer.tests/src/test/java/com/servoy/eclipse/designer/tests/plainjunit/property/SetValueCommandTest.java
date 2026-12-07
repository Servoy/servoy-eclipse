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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.ui.views.properties.IPropertyDescriptor;
import org.eclipse.ui.views.properties.IPropertySource;
import org.eclipse.ui.views.properties.IPropertySource2;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.property.SetValueCommand;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CompoundCommand;
import com.servoy.eclipse.ui.property.ISetterAwarePropertySource;

/**
 * {@link SetValueCommand}: sets a property on a property source and undoes it. Undo puts back the value that was there, or resets the property when
 * it was not set before; the value to restore can be taken before the execute (preExecute); a value that is itself a property source is replaced by
 * its editable value; a property source that handles its own undo is asked first. {@code createSetPropertiesCommand} builds one command for the
 * prefixed entries of a request, sorted by name so that a sub property follows its main property. The property source is a small in-memory fake.
 */
class SetValueCommandTest
{
	/** a property source over a map; a property is set when it has a value, and every property can be reset */
	private static class MapSource implements IPropertySource2
	{
		final Map<Object, Object> values = new LinkedHashMap<>();
		final List<String> calls = new ArrayList<>();

		@Override
		public Object getEditableValue()
		{
			return "editable:" + values;
		}

		@Override
		public IPropertyDescriptor[] getPropertyDescriptors()
		{
			return new IPropertyDescriptor[0];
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
			calls.add("reset " + id);
			values.remove(id);
		}

		@Override
		public void setPropertyValue(Object id, Object value)
		{
			calls.add("set " + id + "=" + value);
			values.put(id, value);
		}

		@Override
		public boolean isPropertyResettable(Object id)
		{
			return true;
		}
	}

	/** a property source that handles the undo of a property by itself */
	private static class SelfUndoSource extends MapSource implements ISetterAwarePropertySource
	{
		final Set<Object> handled = new HashSet<>();

		@Override
		public void defaultSetProperty(Object id, Object value)
		{
		}

		@Override
		public Object defaultGetProperty(Object id)
		{
			return null;
		}

		@Override
		public boolean defaultIsPropertySet(Object id)
		{
			return false;
		}

		@Override
		public void defaultResetProperty(Object id)
		{
		}

		@Override
		public boolean undoSetProperty(Object id)
		{
			calls.add("undoSet " + id);
			return handled.contains(id);
		}
	}

	@Test
	@DisplayName("a command sets the value; undo puts back the value that was there; redo sets it again")
	void setUndoRedo()
	{
		MapSource source = new MapSource();
		source.values.put("width", 80);
		source.values.put("other", 1);
		Command command = SetValueCommand.createSetvalueCommand("width", source, "width", 120);

		command.execute();
		Object after = source.values.get("width");
		command.undo();
		Object undone = source.values.get("width");
		command.redo();

		assertAll(() -> assertEquals("Set width Property", command.getLabel()), () -> assertEquals(120, after), () -> assertEquals(80, undone),
			() -> assertEquals(120, source.values.get("width")), () -> assertEquals(1, source.values.get("other")));
	}

	@Test
	@DisplayName("a property that was not set before is reset by undo, not set to null")
	void resetOnUndo()
	{
		MapSource source = new MapSource();
		Command command = SetValueCommand.createSetvalueCommand("text", source, "text", "Hello");

		command.execute();
		command.undo();

		assertAll(() -> assertFalse(source.values.containsKey("text")), () -> assertEquals(List.of("set text=Hello", "reset text"), source.calls));
	}

	@Test
	@DisplayName("a command without a label has an empty label")
	void noLabel()
	{
		MapSource source = new MapSource();

		assertAll(() -> assertEquals("", SetValueCommand.createSetvalueCommand(null, source, "a", 1).getLabel()),
			() -> assertEquals("", SetValueCommand.createSetvalueCommand("", source, "a", 1).getLabel()));
	}

	@Test
	@DisplayName("with preExecute the value to restore is the one at preExecute, not the one at execute")
	void preExecute()
	{
		MapSource source = new MapSource();
		source.values.put("width", 80);
		Command command = SetValueCommand.createSetvalueCommand("width", source, "width", 120, true);

		((com.servoy.eclipse.designer.editor.IPreExecuteCommand)command).preExecute();
		source.values.put("width", 99);
		command.execute();
		command.undo();

		assertEquals(80, source.values.get("width"));
	}

	@Test
	@DisplayName("a value that is a property source is replaced by its editable value, for the new value and for the value to restore")
	void editableValues()
	{
		MapSource before = new MapSource();
		MapSource newValue = new MapSource();
		MapSource source = new MapSource();
		source.values.put("border", before);
		Command command = SetValueCommand.createSetvalueCommand("border", source, "border", newValue);

		command.execute();
		Object after = source.values.get("border");
		command.undo();

		assertAll(() -> assertEquals("editable:{}", after), () -> assertEquals("editable:{}", source.values.get("border")));
	}

	@Test
	@DisplayName("a property source that handles the undo itself is asked first; when it did nothing the old value is set")
	void selfUndo()
	{
		SelfUndoSource source = new SelfUndoSource();
		source.values.put("a", 1);
		source.values.put("b", 1);
		source.handled.add("a");
		Command first = SetValueCommand.createSetvalueCommand("a", source, "a", 2);
		Command second = SetValueCommand.createSetvalueCommand("b", source, "b", 2);
		first.execute();
		second.execute();
		source.calls.clear();

		first.undo();
		second.undo();

		assertAll(() -> assertEquals(List.of("undoSet a", "undoSet b", "set b=1"), source.calls), () -> assertEquals(2, source.values.get("a")),
			() -> assertEquals(1, source.values.get("b")));
	}

	@Test
	@DisplayName("a source that is not resettable and had no value is not reset by undo")
	void notResettable()
	{
		MapSource source = new MapSource()
		{
			@Override
			public boolean isPropertyResettable(Object id)
			{
				return false;
			}
		};
		Command command = SetValueCommand.createSetvalueCommand("text", source, "text", "Hello");

		command.execute();
		command.undo();

		assertEquals(List.of("set text=Hello", "set text=null"), source.calls);
	}

	@Test
	@DisplayName("no target, no data or no prefixed entry gives no command")
	void noEntries()
	{
		MapSource source = new MapSource();
		Map<Object, Object> plain = new HashMap<>();
		plain.put("width", 1);
		plain.put(5, 2);

		assertAll(() -> assertNull(SetValueCommand.createSetPropertiesCommand(null, plain)),
			() -> assertNull(SetValueCommand.createSetPropertiesCommand(source, null)),
			() -> assertNull(SetValueCommand.createSetPropertiesCommand(source, plain)));
	}

	@Test
	@DisplayName("the prefixed entries become one command, in name order so a sub property follows its property")
	void setProperties()
	{
		MapSource source = new MapSource();
		Map<Object, Object> data = new LinkedHashMap<>();
		data.put(SetValueCommand.REQUEST_PROPERTY_PREFIX + "border.color", "red");
		data.put(SetValueCommand.REQUEST_PROPERTY_PREFIX + "border", "solid");
		data.put("ignored", "x");
		IPropertySource marker = source;

		Command command = SetValueCommand.createSetPropertiesCommand(marker, data);
		command.execute();

		assertAll(() -> assertSame(CompoundCommand.class, command.getClass()), () -> assertEquals(List.of("set border=solid", "set border.color=red"), source.calls));
	}
}
