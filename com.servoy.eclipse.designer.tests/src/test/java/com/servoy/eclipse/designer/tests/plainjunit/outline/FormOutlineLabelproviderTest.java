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

package com.servoy.eclipse.designer.tests.plainjunit.outline;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;

import org.eclipse.swt.graphics.Image;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.outline.FormOutlineContentProvider;
import com.servoy.eclipse.designer.outline.FormOutlineLabelprovider;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.Messages;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

/**
 * {@link FormOutlineLabelprovider}: the text, image and tooltip of the nodes of the form outline. The two group nodes (parts and elements) have a fixed
 * text and image, a pair gives its own text and image, an element is shown by its name (anonymous when it has none), a part by its editor name, a
 * group by its name or anonymous, anything unknown as question marks. The tooltip is the name of the element. The persist behind a node is the one in
 * its persist context. The images come from the ui bundle, which is a mock here; the elements are real.
 */
class FormOutlineLabelproviderTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private final FormOutlineLabelprovider provider = new FormOutlineLabelprovider();
	private MockedStatic<Activator> activatorStatic;
	private Image partsImage;
	private Image elementImage;
	private Image groupImage;
	private Form form;
	private GraphicalComponent button;

	@BeforeEach
	void setUp() throws Exception
	{
		partsImage = mock(Image.class);
		elementImage = mock(Image.class);
		groupImage = mock(Image.class);
		Activator activator = mock(Activator.class);
		when(activator.loadImageFromBundle("parts.png")).thenReturn(partsImage);
		when(activator.loadImageFromBundle("element.png")).thenReturn(elementImage);
		when(activator.loadImageFromBundle("group.png")).thenReturn(groupImage);
		activatorStatic = Mockito.mockStatic(Activator.class);
		activatorStatic.when(Activator::getDefault).thenReturn(activator);
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewGraphicalComponent(new Point(0, 0));
		button.setName("b1");
	}

	@AfterEach
	void tearDown()
	{
		activatorStatic.close();
	}

	@Test
	@DisplayName("the nodes for the parts and the elements have a fixed text and image")
	void groupNodes()
	{
		assertAll(() -> assertEquals("parts", provider.getText(FormOutlineContentProvider.PARTS)), () -> assertEquals("elements", provider.getText(FormOutlineContentProvider.ELEMENTS)),
			() -> assertSame(partsImage, provider.getImage(FormOutlineContentProvider.PARTS)),
			() -> assertSame(elementImage, provider.getImage(FormOutlineContentProvider.ELEMENTS)));
	}

	@Test
	@DisplayName("a pair gives its own text and image")
	void pair()
	{
		Image image = mock(Image.class);
		Pair<String, Image> pair = new Pair<>("by type", image);

		assertAll(() -> assertEquals("by type", provider.getText(pair)), () -> assertSame(image, provider.getImage(pair)));
	}

	@Test
	@DisplayName("an element is shown by its name, a part by its editor name")
	void elementAndPart() throws Exception
	{
		Part body = form.createNewPart(Part.BODY, 200);

		assertAll(() -> assertEquals("b1", provider.getText(PersistContext.create(button, form))),
			() -> assertEquals(body.getEditorName(), provider.getText(PersistContext.create(body, form))));
	}

	@Test
	@DisplayName("a layout container is shown by its description")
	void layoutContainer() throws Exception
	{
		LayoutContainer container = form.createNewLayoutContainer();
		container.setTagType("div");
		container.setName("wrapper");

		assertEquals(com.servoy.eclipse.designer.util.DesignerUtil.getLayoutContainerAsString(container), provider.getText(PersistContext.create(container, form)));
	}

	@Test
	@DisplayName("a group is shown by its name, or as anonymous when its id is a generated one")
	void group() throws Exception
	{
		button.setGroupID("group_1");
		FormElementGroup named = new FormElementGroup("group_1", DesignerTestSolution.flattened(form.getSolution()), form);
		String uuid = com.servoy.j2db.util.UUID.randomUUID().toString();
		FormElementGroup anonymous = new FormElementGroup(uuid, DesignerTestSolution.flattened(form.getSolution()), form);

		assertAll(() -> assertEquals("group_1", provider.getText(named)), () -> assertEquals(Messages.LabelAnonymous, provider.getText(anonymous)),
			() -> assertSame(groupImage, provider.getImage(named)));
	}

	@Test
	@DisplayName("anything else is shown as question marks, and has no image")
	void unknown()
	{
		assertAll(() -> assertEquals("???", provider.getText("text")), () -> assertNull(provider.getImage("text")));
	}

	@Test
	@DisplayName("the tooltip is the name of the element, also behind a persist context; nothing for something without a name")
	void tooltip()
	{
		assertAll(() -> assertEquals("b1", provider.getToolTipText(button)), () -> assertEquals("b1", provider.getToolTipText(PersistContext.create(button, form))),
			() -> assertNull(provider.getToolTipText("text")));
	}

	@Test
	@DisplayName("the persist of a node is the persist in its context; other values have none; there is no background color")
	void persistAndBackground()
	{
		assertAll(() -> assertSame(button, provider.getPersist(PersistContext.create(button, form))), () -> assertNull(provider.getPersist("text")),
			() -> assertNull(provider.getBackground(button)));
	}
}
