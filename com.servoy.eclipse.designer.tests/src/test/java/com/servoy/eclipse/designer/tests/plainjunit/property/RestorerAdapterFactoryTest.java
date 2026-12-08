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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.awt.Point;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.property.RestorerAdapterFactory;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.property.IRestorer;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;
import com.servoy.j2db.util.UUID;

/**
 * {@link RestorerAdapterFactory}: the state that the form editor keeps of an element or a group before a change, for undo. An element gives a copy
 * of its properties and puts them back on restore; an element that did not exist before gives the removed state; a group gives its id and the state
 * of each of its elements, and puts them all back. The factory adapts only to the restorer. The elements are real. Restoring the removed state
 * deletes the element through the developer repository and is not covered here.
 */
class RestorerAdapterFactoryTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private final RestorerAdapterFactory factory = new RestorerAdapterFactory();
	private Form form;
	private GraphicalComponent first;
	private GraphicalComponent second;
	private FormElementGroup group;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		first = form.createNewGraphicalComponent(new Point(1, 2));
		first.setText("one");
		first.setGroupID("group_1");
		second = form.createNewGraphicalComponent(new Point(3, 4));
		second.setText("two");
		second.setGroupID("group_1");
		group = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);
	}

	private IRestorer restorer(Object object)
	{
		return (IRestorer)factory.getAdapter(object, IRestorer.class);
	}

	@Test
	@DisplayName("only the restorer is an adapter; an element and a group have one, anything else has none")
	void adapters()
	{
		assertAll(() -> assertEquals(1, factory.getAdapterList().length), () -> assertEquals(IRestorer.class, factory.getAdapterList()[0]),
			() -> assertNotNull(restorer(first)), () -> assertNotNull(restorer(group)), () -> assertNull(restorer("text")),
			() -> assertNull(factory.getAdapter(first, String.class)));
	}

	@Test
	@DisplayName("the state of an element is a copy of its properties; restoring it undoes a change")
	void restoreElement()
	{
		IRestorer restorer = restorer(first);
		Object state = restorer.getState(first);
		first.setText("changed");
		first.setLocation(new Point(50, 60));

		restorer.restoreState(first, state);

		assertAll(() -> assertTrue(state instanceof Map), () -> assertNotSame(first.getPropertiesMap(), state), () -> assertEquals("one", first.getText()),
			() -> assertEquals(new Point(1, 2), first.getLocation()));
	}

	@Test
	@DisplayName("the state of an element that does not exist yet is the removed state")
	void removedState()
	{
		assertSame(RestorerAdapterFactory.REMOVED_OBJECT, restorer(first).getRemoveState(first));
	}

	private java.util.List<GraphicalComponent> members()
	{
		java.util.List<GraphicalComponent> members = new java.util.ArrayList<>();
		group.getElements().forEachRemaining(element -> members.add((GraphicalComponent)element));
		members.sort((a, b) -> a.getLocation().x - b.getLocation().x);
		return members;
	}

	@Test
	@DisplayName("the state of a group is its id with the state of each element; restoring puts every element and the id back")
	void restoreGroup()
	{
		IRestorer restorer = restorer(group);
		Object state = restorer.getState(group);
		// a rename of the group, as the properties view does it: the id goes to every element first, then to the group
		for (GraphicalComponent member : members())
		{
			member.setText("changed " + member.getText());
			member.setGroupID("other");
		}
		group.setGroupID("other");

		restorer.restoreState(group, state);

		@SuppressWarnings("unchecked")
		Pair<String, Map<UUID, Object>> saved = (Pair<String, Map<UUID, Object>>)state;
		assertAll(() -> assertEquals("group_1", saved.getLeft()), () -> assertEquals(2, saved.getRight().size()),
			() -> assertTrue(saved.getRight().containsKey(first.getUUID())), () -> assertEquals("group_1", group.getGroupID()),
			() -> assertEquals(java.util.List.of("one", "two"), members().stream().map(GraphicalComponent::getText).toList()));
	}

	@Test
	@DisplayName("the removed state of a group has the removed state for each element")
	void removedGroupState()
	{
		@SuppressWarnings("unchecked")
		Pair<String, Map<UUID, Object>> removed = (Pair<String, Map<UUID, Object>>)restorer(group).getRemoveState(group);

		assertAll(() -> assertEquals("group_1", removed.getLeft()), () -> assertEquals(2, removed.getRight().size()),
			() -> assertSame(RestorerAdapterFactory.REMOVED_OBJECT, removed.getRight().get(first.getUUID())),
			() -> assertSame(RestorerAdapterFactory.REMOVED_OBJECT, removed.getRight().get(second.getUUID())));
	}
}
