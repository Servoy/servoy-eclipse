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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.ui.views.properties.IPropertyDescriptor;
import org.eclipse.ui.views.properties.IPropertySource2;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor.VfeCommandStackEventListener;
import com.servoy.eclipse.designer.property.ResetValueCommand;
import com.servoy.eclipse.designer.property.UndoablePropertySource;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.commands.CommandStackEvent;
import com.servoy.eclipse.ui.property.ComplexProperty;
import com.servoy.eclipse.ui.property.ComplexPropertySourceWithStandardReset;
import com.servoy.eclipse.ui.views.properties.PropertySheetEntry;

/**
 * {@link UndoablePropertySource} and {@link ResetValueCommand}: the properties view of the form editor changes a value through a wrapper that
 * puts the change on the command stack of the editor, so it can be undone, and resets a value with a command that remembers the value it replaced.
 * While the stack is already running a command the change is made directly, so that one user action is one undo. The property source is a small
 * in-memory fake; the editor is a mock, its stack is a real one, and the model that the stack listener tells about the change is a mock.
 */
class UndoablePropertySourceTest
{
	/** a property source over a map, where a property is set when it has a value and every property can be reset */
	private static class MapSource implements IPropertySource2
	{
		final Map<Object, Object> values = new LinkedHashMap<>();
		final List<IPropertyDescriptor> descriptors = new ArrayList<>();
		boolean resettable = true;

		@Override
		public Object getEditableValue()
		{
			return "editable";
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
			values.put(id, value);
		}

		@Override
		public boolean isPropertyResettable(Object id)
		{
			return resettable;
		}
	}

	private MapSource source;
	private BaseVisualFormEditor editor;
	private CommandStack stack;

	@BeforeEach
	void setUp()
	{
		source = new MapSource();
		IPropertyDescriptor width = mock(IPropertyDescriptor.class);
		when(width.getId()).thenReturn("width");
		when(width.getDisplayName()).thenReturn("Width");
		source.descriptors.add(width);
		source.values.put("width", 80);
		editor = mock(BaseVisualFormEditor.class);
		stack = new CommandStack();
		when(editor.getCommandStack()).thenReturn(stack);
		when(editor.getCommandStackEventListener()).thenReturn(new VfeCommandStackEventListener());
		ServoyModelManager.setModelForTests(mock(IDeveloperServoyModel.class));
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	private UndoablePropertySource undoable()
	{
		return new UndoablePropertySource(source, editor);
	}

	@Test
	@DisplayName("everything but changing a value is passed to the wrapped property source")
	void delegates()
	{
		UndoablePropertySource wrapper = undoable();

		assertAll(() -> assertEquals("editable", wrapper.getEditableValue()), () -> assertEquals(80, wrapper.getPropertyValue("width")),
			() -> assertTrue(wrapper.isPropertySet("width")), () -> assertFalse(wrapper.isPropertySet("height")),
			() -> assertEquals(1, wrapper.getPropertyDescriptors().length), () -> assertEquals(source.toString(), wrapper.toString()));
	}

	@Test
	@DisplayName("a value is set through the command stack, so one undo puts the old value back and a redo the new one")
	void setThroughStack()
	{
		UndoablePropertySource wrapper = undoable();

		wrapper.setPropertyValue("width", 120);
		Object after = source.values.get("width");
		boolean canUndo = stack.canUndo();
		String label = stack.getUndoCommand().getLabel();
		stack.undo();
		Object undone = source.values.get("width");
		stack.redo();

		assertAll(() -> assertEquals(120, after), () -> assertTrue(canUndo), () -> assertEquals(80, undone), () -> assertEquals(120, source.values.get("width")),
			() -> assertEquals("Set Width Property", label));
	}

	@Test
	@DisplayName("while the stack runs a command the value is set directly and nothing new goes on the stack")
	void setWhileRunningCommand()
	{
		CommandStack runningStack = mock(CommandStack.class);
		when(editor.getCommandStack()).thenReturn(runningStack);
		VfeCommandStackEventListener listener = new VfeCommandStackEventListener();
		listener.stackChanged(new CommandStackEvent(stack, null, CommandStack.PRE_EXECUTE));
		when(editor.getCommandStackEventListener()).thenReturn(listener);

		undoable().setPropertyValue("width", 200);

		assertEquals(200, source.values.get("width"));
		verifyNoInteractions(runningStack);
	}

	@Test
	@DisplayName("a property that is set is reset through a command that undo puts back; one that is not set puts nothing on the stack")
	void resetThroughStack()
	{
		UndoablePropertySource wrapper = undoable();

		wrapper.resetPropertyValue("width");
		boolean gone = !source.values.containsKey("width");
		stack.undo();
		Object restored = source.values.get("width");
		wrapper.resetPropertyValue("height");

		assertAll(() -> assertTrue(gone), () -> assertEquals(80, restored), () -> assertFalse(stack.canUndo() && stack.getUndoCommand() != null && !source.values.containsKey("width")),
			() -> assertEquals(1, stack.getCommands().length));
	}

	@Test
	@DisplayName("an unknown property is set with an empty label")
	void unknownPropertyLabel()
	{
		undoable().setPropertyValue("height", 5);

		assertAll(() -> assertEquals(5, source.values.get("height")), () -> assertEquals("", stack.getUndoCommand().getLabel()));
	}

	@Test
	@DisplayName("a reset command can run when the target and the property are given and the property is set and resettable")
	void resetCanExecute()
	{
		ResetValueCommand command = new ResetValueCommand();
		assertFalse(command.canExecute());

		command.setTarget(source);
		assertFalse(command.canExecute());

		command.setPropertyId("width");
		assertTrue(command.canExecute());

		source.resettable = false;
		assertFalse(command.canExecute());

		source.resettable = true;
		source.values.remove("width");
		assertFalse(command.canExecute());
		assertEquals("Restore Default Value", command.getLabel());
	}

	@Test
	@DisplayName("a reset command remembers the value it replaced, hands the value after the reset to the property sheet entry, and undo sets the old value again")
	void resetRemembersValue()
	{
		PropertySheetEntry entry = mock(PropertySheetEntry.class);
		ResetValueCommand command = new ResetValueCommand();
		command.setTarget(source);
		command.setPropertyId("width");
		command.setPropertySheetEntry(entry);

		command.execute();
		boolean reset = !source.values.containsKey("width");
		command.undo();

		assertAll(() -> assertTrue(reset), () -> assertEquals(80, source.values.get("width")));
		verify(entry).setValue(null);
	}

	@Test
	@DisplayName("a source with a standard reset gives the reset value that it calculates to the property sheet entry, and does not set it itself: the entry does")
	void resetStandardSource()
	{
		ComplexProperty<String> property = new ComplexProperty<String>("before");
		ComplexPropertySourceWithStandardReset<String> standard = new ComplexPropertySourceWithStandardReset<String>(property)
		{
			@Override
			protected String setComplexPropertyValue(Object id, Object v)
			{
				return id + "=" + v;
			}

			@Override
			public Object resetComplexPropertyValue(Object id)
			{
				return "standard";
			}
		};
		PropertySheetEntry entry = mock(PropertySheetEntry.class);
		ResetValueCommand command = new ResetValueCommand();
		command.setTarget(standard);
		command.setPropertyId("x");
		command.setPropertySheetEntry(entry);

		command.execute();

		verify(entry).setValue("standard");
		assertEquals("before", property.getValue());
	}
}
