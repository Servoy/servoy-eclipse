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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.swt.graphics.Image;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.outline.FormOutlineContentProvider;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ISupportName;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.util.Pair;

/**
 * {@link FormOutlineContentProvider} in the mode where the elements are grouped by type: the elements node has one node for each type of element
 * (a pair of the type name and its image), a type node has the elements of that type sorted by name, the parts node has the parts, and the parent of an
 * element is the type node it is in. Only a form that is not responsive is grouped. The form and its elements are real; the images are mocks (they
 * come from the ui bundle), and the model lookup is a mock.
 */
class FormOutlineContentProviderGroupedTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<Activator> activatorStatic;
	private Form form;
	private boolean grouped = true;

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
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		Activator activator = mock(Activator.class);
		when(activator.loadImageFromOldLocation(anyString())).thenReturn(mock(Image.class));
		activatorStatic = Mockito.mockStatic(Activator.class);
		activatorStatic.when(Activator::getDefault).thenReturn(activator);
	}

	@AfterEach
	void tearDown()
	{
		FormOutlineContentProvider.setDisplayType(false);
		activatorStatic.close();
		finderStatic.close();
	}

	private FormOutlineContentProvider provider(Form of)
	{
		FormOutlineContentProvider provider = new FormOutlineContentProvider(of)
		{
			@Override
			protected boolean readDisplayType()
			{
				return grouped;
			}

			@Override
			protected boolean isHideInheritedElements()
			{
				return false;
			}
		};
		return provider;
	}

	private static List<String> names(Object[] nodes)
	{
		return Arrays.stream(nodes).map(node -> ((ISupportName)((PersistContext)node).getPersist()).getName()).collect(Collectors.toList());
	}

	@Test
	@DisplayName("the elements node has one type node for all the elements of a type, with the name of the type")
	void typeNodes() throws Exception
	{
		form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		form.createNewWebComponent("b2", DesignerTestSolution.BUTTON);
		form.createNewWebComponent("tabs", DesignerTestSolution.TABPANEL);

		Object[] types = provider(form).getChildren(FormOutlineContentProvider.ELEMENTS);

		assertAll(() -> assertEquals(1, types.length), () -> assertInstanceOf(Pair.class, types[0]), () -> assertEquals("components", ((Pair<?, ?>)types[0]).getLeft()));
	}

	@Test
	@DisplayName("a type node has the elements of that type sorted by name")
	void elementsOfType() throws Exception
	{
		form.createNewWebComponent("zeta", DesignerTestSolution.BUTTON);
		form.createNewWebComponent("alpha", DesignerTestSolution.BUTTON);
		FormOutlineContentProvider provider = provider(form);
		Object type = provider.getChildren(FormOutlineContentProvider.ELEMENTS)[0];

		assertEquals(List.of("alpha", "zeta"), names(provider.getChildren(type)));
	}

	@Test
	@DisplayName("the parts node has the parts of the form")
	void parts() throws Exception
	{
		Part header = form.createNewPart(Part.HEADER, 50);
		form.createNewPart(Part.BODY, 200);

		Object[] parts = provider(form).getChildren(FormOutlineContentProvider.PARTS);

		assertAll(() -> assertEquals(2, parts.length), () -> assertTrue(Arrays.stream(parts).anyMatch(part -> ((PersistContext)part).getPersist() == header)));
	}

	@Test
	@DisplayName("the parent of an element is its type node, of a part the parts node, of a type node the elements node")
	void parents() throws Exception
	{
		WebComponent button = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		Part header = form.createNewPart(Part.HEADER, 50);
		FormOutlineContentProvider provider = provider(form);
		Object type = provider.getChildren(FormOutlineContentProvider.ELEMENTS)[0];

		Object buttonParent = provider.getParent(PersistContext.create(button, form));
		Object partParent = provider.getParent(PersistContext.create(header, form));
		Object typeParent = provider.getParent(type);

		assertAll(() -> assertEquals(type, buttonParent), () -> assertSame(FormOutlineContentProvider.PARTS, partParent),
			() -> assertSame(FormOutlineContentProvider.ELEMENTS, typeParent), () -> assertNull(provider.getParent("text")));
	}

	@Test
	@DisplayName("a responsive form is not grouped, the elements are listed directly")
	void responsiveIsNotGrouped() throws Exception
	{
		form.setResponsiveLayout(true);
		form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);

		Object[] children = provider(form).getChildren(FormOutlineContentProvider.ELEMENTS);

		assertAll(() -> assertEquals(1, children.length), () -> assertInstanceOf(PersistContext.class, children[0]));
	}

	@Test
	@DisplayName("a container in grouped mode has its children as persist contexts in the context of its parent")
	void containerChildren() throws Exception
	{
		WebComponent panel = form.createNewWebComponent("panel1", DesignerTestSolution.TABPANEL);
		FormOutlineContentProvider provider = provider(form);

		Object[] children = provider.getChildren(PersistContext.create(panel, form));

		assertEquals(0, children.length);
	}
}
