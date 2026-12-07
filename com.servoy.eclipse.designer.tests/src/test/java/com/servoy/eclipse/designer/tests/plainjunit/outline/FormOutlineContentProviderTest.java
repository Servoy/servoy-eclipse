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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.outline.FormOutlineContentProvider;
import com.servoy.eclipse.designer.outline.FormOutlineContentProvider.PersistContextLocationComparator;
import com.servoy.eclipse.designer.outline.FormOutlineContentProvider.PersistContextNameComparator;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link FormOutlineContentProvider}: the tree of the form outline. The root has the elements and, for a form that is not responsive, the parts;
 * the elements are the components (sorted by name, or by position in a responsive form), the groups of components are one node each, and the
 * children of a container or group follow below it. The parent of a node goes back up, and an inherited element comes from the flattened form
 * unless the editor hides the inherited ones. The form, its elements and the groups are real; the model lookup is a mock.
 */
class FormOutlineContentProviderTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private boolean hideInherited;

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
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		hideInherited = false;
		FormOutlineContentProvider.setDisplayType(false);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	private FormOutlineContentProvider provider(Form of)
	{
		FormOutlineContentProvider provider = new FormOutlineContentProvider(of)
		{
			@Override
			protected boolean readDisplayType()
			{
				return false;
			}

			@Override
			protected boolean isHideInheritedElements()
			{
				return hideInherited;
			}
		};
		FormOutlineContentProvider.setDisplayType(false);
		return provider;
	}

	private static List<String> names(Object[] nodes)
	{
		return Arrays.stream(nodes).map(node -> node instanceof PersistContext pc ? ((com.servoy.j2db.persistence.ISupportName)pc.getPersist()).getName()
			: node instanceof FormElementGroup group ? "group:" + group.getGroupID() : String.valueOf(node)).collect(Collectors.toList());
	}

	private WebComponent button(Form on, String name) throws Exception
	{
		return on.createNewWebComponent(name, DesignerTestSolution.BUTTON);
	}

	@Test
	@DisplayName("the root of an absolute form has the elements and the parts, of a responsive form only the elements")
	void rootElements()
	{
		FormOutlineContentProvider provider = provider(form);

		List<Object> absolute = Arrays.asList(provider.getElements(form));
		form.setResponsiveLayout(true);
		List<Object> responsive = Arrays.asList(provider.getElements(form));

		assertAll(() -> assertEquals(List.of(FormOutlineContentProvider.ELEMENTS, FormOutlineContentProvider.PARTS), absolute),
			() -> assertEquals(List.of(FormOutlineContentProvider.ELEMENTS), responsive));
	}

	@Test
	@DisplayName("the elements are the components sorted by name without regard to case; a group is one node; the parts are listed apart")
	void elementsAndParts() throws Exception
	{
		button(form, "banana");
		button(form, "Apple");
		WebComponent grouped = button(form, "inGroup");
		grouped.setGroupID("group_1");
		WebComponent alsoGrouped = button(form, "alsoInGroup");
		alsoGrouped.setGroupID("group_1");
		form.createNewPart(Part.BODY, 150);
		FormOutlineContentProvider provider = provider(form);

		Object[] elements = provider.getChildren(FormOutlineContentProvider.ELEMENTS);
		Object[] parts = provider.getChildren(FormOutlineContentProvider.PARTS);

		assertAll(() -> assertEquals(List.of("Apple", "banana", "group:group_1"), names(elements).stream().sorted(String.CASE_INSENSITIVE_ORDER).collect(Collectors.toList())),
			() -> assertEquals(3, elements.length), () -> assertEquals(1, parts.length), () -> assertTrue(((PersistContext)parts[0]).getPersist() instanceof Part));
	}

	@Test
	@DisplayName("the children of a group are its elements, sorted by name")
	void groupChildren() throws Exception
	{
		button(form, "zeta").setGroupID("group_1");
		button(form, "alpha").setGroupID("group_1");
		FormElementGroup group = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);

		assertEquals(List.of("alpha", "zeta"), names(provider(form).getChildren(group)));
	}

	@Test
	@DisplayName("the children of a container are its elements in their order, each in the context of the form; a persist without children has none")
	void containerChildren() throws Exception
	{
		form.setResponsiveLayout(true);
		LayoutContainer container = form.createNewLayoutContainer();
		WebComponent second = container.createNewWebComponent("second", DesignerTestSolution.BUTTON);
		second.setLocation(new Point(2, 2));
		WebComponent first = container.createNewWebComponent("first", DesignerTestSolution.BUTTON);
		first.setLocation(new Point(1, 1));
		FormOutlineContentProvider provider = provider(form);

		Object[] children = provider.getChildren(PersistContext.create(container, form));

		assertAll(() -> assertEquals(List.of("first", "second"), names(children)), () -> assertSame(form, ((PersistContext)children[0]).getContext()),
			() -> assertTrue(provider.hasChildren(PersistContext.create(container, form))), () -> assertNull(provider.getChildren("something else")));
	}

	@Test
	@DisplayName("the elements of a responsive form are sorted by position, not by name")
	void responsiveOrder() throws Exception
	{
		form.setResponsiveLayout(true);
		WebComponent b = button(form, "a_last");
		b.setLocation(new Point(2, 2));
		WebComponent a = button(form, "z_first");
		a.setLocation(new Point(1, 1));

		assertEquals(List.of("z_first", "a_last"), names(provider(form).getChildren(FormOutlineContentProvider.ELEMENTS)));
	}

	@Test
	@DisplayName("an element of a super form is in the outline unless the editor hides the inherited ones")
	void inheritedElements() throws Exception
	{
		Form base = solution.createNewForm(VALIDATOR, null, "base", null, false, new Dimension(100, 100));
		button(base, "fromBase");
		form.setExtendsID(base.getUUID().toString());
		button(form, "own");
		FormOutlineContentProvider provider = provider(form);

		hideInherited = false;
		List<String> all = names(provider.getChildren(FormOutlineContentProvider.ELEMENTS));
		hideInherited = true;
		List<String> own = names(provider.getChildren(FormOutlineContentProvider.ELEMENTS));

		assertAll(() -> assertEquals(List.of("fromBase", "own"), all), () -> assertEquals(List.of("own"), own));
	}

	@Test
	@DisplayName("the parent of an element of the form is the elements node, of a part the parts node, of a grouped element its group")
	void parents() throws Exception
	{
		WebComponent plain = button(form, "plain");
		WebComponent grouped = button(form, "grouped");
		grouped.setGroupID("group_1");
		Part part = form.createNewPart(Part.BODY, 150);
		FormOutlineContentProvider provider = provider(form);

		assertAll(() -> assertSame(FormOutlineContentProvider.ELEMENTS, provider.getParent(PersistContext.create(plain, form))),
			() -> assertSame(FormOutlineContentProvider.PARTS, provider.getParent(PersistContext.create(part, form))),
			() -> assertEquals("group_1", ((FormElementGroup)provider.getParent(PersistContext.create(grouped, form))).getGroupID()),
			() -> assertNull(provider.getParent("not a persist context")));
	}

	@Test
	@DisplayName("the parent of an element in a container is the container; the parent of a part and of a script is found the same way when grouped")
	void containerParent() throws Exception
	{
		form.setResponsiveLayout(true);
		LayoutContainer container = form.createNewLayoutContainer();
		WebComponent inside = container.createNewWebComponent("inside", DesignerTestSolution.BUTTON);
		FormOutlineContentProvider provider = provider(form);

		Object parent = provider.getParent(PersistContext.create(inside, form));
		FormOutlineContentProvider.setDisplayType(true);
		Object groupedParent = provider.getParent(PersistContext.create(inside, form));
		FormOutlineContentProvider.setDisplayType(false);

		assertAll(() -> assertSame(container, ((PersistContext)parent).getPersist()), () -> assertSame(container, ((PersistContext)groupedParent).getPersist()),
			() -> assertSame(FormOutlineContentProvider.ELEMENTS, provider.getGroupedParent(new com.servoy.j2db.util.Pair<String, String>("a", "b"))),
			() -> assertNull(provider.getGroupedParent("other")));
	}

	@Test
	@DisplayName("a root node, a group and a name and image pair always have children")
	void hasChildren()
	{
		FormOutlineContentProvider provider = provider(form);

		assertAll(() -> assertTrue(provider.hasChildren(FormOutlineContentProvider.ELEMENTS)), () -> assertTrue(provider.hasChildren(FormOutlineContentProvider.PARTS)),
			() -> assertTrue(provider.hasChildren(new FormElementGroup("g", null, form))),
			() -> assertTrue(provider.hasChildren(new com.servoy.j2db.util.Pair<String, String>("a", "b"))), () -> assertFalse(provider.hasChildren("leaf")));
	}

	@Test
	@DisplayName("the display type is shared by all providers")
	void displayType()
	{
		FormOutlineContentProvider.setDisplayType(true);
		boolean grouped = FormOutlineContentProvider.getDisplayType();
		FormOutlineContentProvider.setDisplayType(false);

		assertAll(() -> assertTrue(grouped), () -> assertFalse(FormOutlineContentProvider.getDisplayType()));
	}

	@Test
	@DisplayName("the name comparator ignores case and puts a nameless element last; the location comparator orders by position; other objects are equal")
	void comparators() throws Exception
	{
		form.setResponsiveLayout(true);
		WebComponent a = button(form, "Alpha");
		a.setLocation(new Point(2, 2));
		WebComponent b = button(form, "beta");
		b.setLocation(new Point(1, 1));
		LayoutContainer nameless = form.createNewLayoutContainer();
		PersistContext ca = PersistContext.create(a, form);
		PersistContext cb = PersistContext.create(b, form);
		PersistContext cn = PersistContext.create((IPersist)nameless, form);

		PersistContextNameComparator byName = PersistContextNameComparator.INSTANCE;
		PersistContextLocationComparator byLocation = PersistContextLocationComparator.INSTANCE;

		assertAll(() -> assertTrue(byName.compare(ca, cb) < 0), () -> assertTrue(byName.compare(cb, ca) > 0), () -> assertEquals(0, byName.compare(ca, ca)),
			() -> assertEquals(0, byName.compare("x", ca)), () -> assertTrue(byName.compare(cn, ca) != 0),
			() -> assertTrue(byLocation.compare(cb, ca) < 0), () -> assertTrue(byLocation.compare(ca, cb) > 0), () -> assertEquals(0, byLocation.compare("x", cb)));
	}
}
