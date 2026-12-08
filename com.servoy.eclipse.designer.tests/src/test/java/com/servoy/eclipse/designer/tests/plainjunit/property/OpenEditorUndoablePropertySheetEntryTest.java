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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.views.properties.IPropertyDescriptor;
import org.eclipse.ui.views.properties.IPropertySheetEntry;
import org.eclipse.ui.views.properties.IPropertySource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.property.OpenEditorUndoablePropertySheetEntry;
import com.servoy.eclipse.designer.property.ServoyViewPropertySheetPageAdapterFactory;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.util.EditorUtil;

/**
 * {@link OpenEditorUndoablePropertySheetEntry}: the root entry of the properties view when a persist is selected outside the form editor. It
 * finds the command stack of the editor of the first selected object (opening the editor without activating it), a value a child gets goes on
 * that stack, and a change of the stack (undo) refreshes the entries; disposing removes the listener from the stack again. The editor lookup is a
 * mocked static; the stack is a real one (a spy, to see the listener removed). The adapter factory only adapts the solution explorer views.
 */
class OpenEditorUndoablePropertySheetEntryTest
{
	private final Map<Object, Object> values = new HashMap<>();
	private final Object selected = new Object();
	private MockedStatic<EditorUtil> editorUtilStatic;
	private CommandStack stack;
	private OpenEditorUndoablePropertySheetEntry root;

	@BeforeEach
	void setUp()
	{
		values.put("width", 80);
		IPropertyDescriptor descriptor = mock(IPropertyDescriptor.class);
		when(descriptor.getId()).thenReturn("width");
		when(descriptor.getDisplayName()).thenReturn("width");
		when(descriptor.isCompatibleWith(Mockito.any())).thenReturn(true);
		IPropertySource source = mock(IPropertySource.class);
		when(source.getPropertyDescriptors()).thenReturn(new IPropertyDescriptor[] { descriptor });
		when(source.getPropertyValue("width")).thenAnswer(i -> values.get("width"));
		Mockito.doAnswer(i -> values.put("width", i.getArgument(1))).when(source).setPropertyValue(Mockito.eq("width"), Mockito.any());

		stack = spy(new CommandStack());
		IEditorPart editor = mock(IEditorPart.class);
		when(editor.getAdapter(CommandStack.class)).thenReturn(stack);
		editorUtilStatic = Mockito.mockStatic(EditorUtil.class);
		editorUtilStatic.when(() -> EditorUtil.openPersistEditor(selected, false)).thenReturn(editor);

		root = new OpenEditorUndoablePropertySheetEntry();
		root.setPropertySourceProvider(object -> selected.equals(object) ? source : null);
		root.setValues(new Object[] { selected });
	}

	@AfterEach
	void tearDown()
	{
		editorUtilStatic.close();
	}

	private IPropertySheetEntry width()
	{
		return root.getChildEntries()[0];
	}

	@Test
	@DisplayName("the command stack is the one of the editor of the first selected object, opened without activating it; without values there is none")
	void resolveStack()
	{
		OpenEditorUndoablePropertySheetEntry empty = new OpenEditorUndoablePropertySheetEntry();

		assertAll(() -> assertSame(stack, root.resolveCommandStack()), () -> assertNull(empty.resolveCommandStack()),
			() -> assertSame(stack, ((OpenEditorUndoablePropertySheetEntry)width()).resolveCommandStack()));
	}

	@Test
	@DisplayName("a value a child gets goes on the stack of the editor; undo puts the old value back and the entries show it")
	void valueUndoRefreshes()
	{
		((OpenEditorUndoablePropertySheetEntry)width()).setValue(120);
		String shownAfter = width().getValueAsString();
		boolean canUndo = stack.canUndo();
		stack.undo();

		assertAll(() -> assertEquals("120", shownAfter), () -> assertTrue(canUndo), () -> assertEquals(80, values.get("width")),
			() -> assertEquals("80", width().getValueAsString()));
	}

	@Test
	@DisplayName("disposing removes the refresh listener from the stack")
	void disposeRemovesListener()
	{
		((OpenEditorUndoablePropertySheetEntry)width()).setValue(120);

		root.dispose();

		verify(stack).removeCommandStackListener(Mockito.any());
	}

	@Test
	@DisplayName("the page adapter factory adapts to the property sheet page only, and not an object that is not a solution explorer view")
	void adapterFactory()
	{
		ServoyViewPropertySheetPageAdapterFactory factory = new ServoyViewPropertySheetPageAdapterFactory();

		assertAll(() -> assertEquals(1, factory.getAdapterList().length), () -> assertEquals(org.eclipse.ui.views.properties.IPropertySheetPage.class, factory.getAdapterList()[0]),
			() -> assertNull(factory.getAdapter("not a view", org.eclipse.ui.views.properties.IPropertySheetPage.class)));
	}
}
