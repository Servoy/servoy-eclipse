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

package com.servoy.eclipse.designer.tests.plainjunit.editor.commands;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.commands.FormElementCopyCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.dnd.IDragData;
import com.servoy.eclipse.model.util.WebFormComponentChildType;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link FormElementCopyCommand}: copies the selected elements to the clipboard as drag data (what the form editor pastes) and as text (the
 * text, or else the name, of each element, joined). The elements are put in order, a parent before its children; an element that is a form
 * component child is copied as the element it belongs to; nothing is put on the clipboard when there is neither drag data nor text. The
 * command cannot be undone. The elements are real; the adapter that gives the drag data is a recorder and the clipboard is replaced by a
 * list.
 */
class FormElementCopyCommandTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<Platform> platformStatic;
	private Form form;
	private WebComponent a;
	private WebComponent b;
	private GraphicalComponent label;
	private final List<Object> adapted = new ArrayList<>();
	private final List<String> texts = new ArrayList<>();
	private final List<List<IDragData>> dragDatas = new ArrayList<>();
	private final IDragData dragData = mock(IDragData.class);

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
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		a = form.createNewWebComponent("a", DesignerTestSolution.BUTTON);
		b = form.createNewWebComponent("b", DesignerTestSolution.BUTTON);
		label = form.createNewGraphicalComponent(new java.awt.Point(0, 0));
		label.setText("Label text");
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(Mockito.any(), Mockito.<Class<Object>> any())).thenAnswer(i -> {
			adapted.add(i.getArgument(0));
			return i.getArgument(0) == b ? null : dragData;
		});
		platformStatic = Mockito.mockStatic(Platform.class);
		platformStatic.when(Platform::getAdapterManager).thenReturn(adapters);
	}

	@AfterEach
	void tearDown()
	{
		platformStatic.close();
	}

	private FormElementCopyCommand copy(Object... elements)
	{
		return new FormElementCopyCommand(elements)
		{
			@Override
			protected void setClipboard(List<IDragData> data, String text)
			{
				dragDatas.add(data);
				texts.add(text);
			}
		};
	}

	@Test
	@DisplayName("the elements with drag data are copied as drag data, in the order given for elements that are not parent and child")
	void copiesDragData()
	{
		copy(a, label).execute();

		assertAll(() -> assertEquals(1, dragDatas.size()), () -> assertEquals(List.of(dragData, dragData), dragDatas.get(0)),
			() -> assertEquals(List.of(a, label), adapted));
	}

	@Test
	@DisplayName("the text of an element is its text, or else its name; the texts are joined, an element without drag data adds only text")
	void copiesText()
	{
		copy(a, b, label).execute();

		assertAll(() -> assertEquals("abLabel text", texts.get(0)), () -> assertEquals(List.of(dragData, dragData), dragDatas.get(0)));
	}

	@Test
	@DisplayName("an element without a name or text gives no text, and with no drag data nothing is left to copy")
	void nothingToCopy() throws Exception
	{
		WebComponent unnamed = form.createNewWebComponent(null, DesignerTestSolution.BUTTON);
		FormElementCopyCommand command = new FormElementCopyCommand(new Object[] { unnamed })
		{
			@Override
			protected void setClipboard(List<IDragData> data, String text)
			{
				dragDatas.add(data);
				texts.add(text);
			}
		};

		command.execute();

		assertAll(() -> assertEquals(1, dragDatas.size()), () -> assertNull(texts.get(0)), () -> assertEquals(List.of(dragData), dragDatas.get(0)));
	}

	@Test
	@DisplayName("a form component child is copied as the element it belongs to")
	void formComponentChild()
	{
		WebFormComponentChildType child = mock(WebFormComponentChildType.class);
		when(child.getElement()).thenReturn(a);

		copy(child).execute();

		assertAll(() -> assertEquals(List.of(a), adapted), () -> assertEquals("a", texts.get(0)));
	}

	@Test
	@DisplayName("an element that has other elements as children is sorted before them")
	void parentsFirst() throws Exception
	{
		com.servoy.j2db.persistence.LayoutContainer container = form.createNewLayoutContainer();
		com.servoy.j2db.persistence.WebComponent inside = container.createNewWebComponent("inside", DesignerTestSolution.BUTTON);

		copy(inside, container).execute();

		assertEquals(List.of(container, inside), adapted);
	}

	@Test
	@DisplayName("the copy cannot be undone")
	void cannotUndo()
	{
		assertFalse(copy(a).canUndo());
		assertTrue(copy(a).canExecute());
	}
}
