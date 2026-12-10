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

package com.servoy.eclipse.designer.tests.plainjunit.editor;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.CreateOverrideIfNeeededCommandWrapper;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.property.PersistPropertySource;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.UUID;

/**
 * {@link CreateOverrideIfNeeededCommandWrapper}: wraps a change of an element of the form editor. When the element is inherited, the property
 * source first creates its override in the form; the wrapped command is then created for the uuid of that override instead of the original, and
 * undo takes the override out of the form again and gives the property source its old context back. When no override is needed the wrapped
 * command gets the original uuid and undo only undoes it. The forms and elements are real; the property source is a mock that creates the
 * override the way the designer does (a copy in the form that extends the original).
 */
class CreateOverrideIfNeeededCommandWrapperTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Form base;
	private Form sub;
	private GraphicalComponent label;
	private PersistPropertySource source;
	private PersistContext current;
	private GraphicalComponent override;
	private final List<String> calls = new ArrayList<>();
	private final List<UUID> createdFor = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		base = solution.createNewForm(VALIDATOR, null, "base", null, false, new Dimension(300, 200));
		label = base.createNewGraphicalComponent(new Point(10, 10));
		label.setName("label");
		sub = solution.createNewForm(VALIDATOR, null, "sub", null, false, new Dimension(300, 200));
		sub.setExtendsID(base.getUUID().toString());
		current = PersistContext.create(label, sub);
		source = mock(PersistPropertySource.class);
		when(source.getPersistContext()).thenAnswer(i -> current);
		doAnswer(i -> {
			current = i.getArgument(0);
			calls.add("setPersistContext " + current.getPersist().getUUID());
			return null;
		}).when(source).setPersistContext(Mockito.any());
	}

	/** the property source creates the override of the label in the sub form, as PersistPropertySource does through ElementUtil */
	private void overrideNeeded() throws Exception
	{
		when(source.createOverrideElementIfNeeded()).thenAnswer(i -> {
			override = sub.createNewGraphicalComponent(new Point(10, 10));
			override.setExtendsID(label.getUUID().toString());
			current = PersistContext.create(override, sub);
			return Boolean.TRUE;
		});
	}

	private CreateOverrideIfNeeededCommandWrapper wrapper()
	{
		return new CreateOverrideIfNeeededCommandWrapper(source, label.getUUID(), uuid -> {
			createdFor.add(uuid);
			return new Command("change text")
			{
				@Override
				public void execute()
				{
					calls.add("execute " + uuid);
				}

				@Override
				public void undo()
				{
					calls.add("undo " + uuid);
				}
			};
		});
	}

	@Test
	@DisplayName("for an inherited element the command is made for the override, and undo removes the override and puts the old context back")
	void createsOverride() throws Exception
	{
		overrideNeeded();
		CreateOverrideIfNeeededCommandWrapper wrapper = wrapper();

		wrapper.execute();
		String label = wrapper.getLabel();
		boolean overrideInForm = sub.getChild(override.getUUID()) != null;
		wrapper.undo();

		assertAll(() -> assertEquals(List.of(override.getUUID()), createdFor), () -> assertEquals("change text", label), () -> assertTrue(overrideInForm),
			() -> assertNull(sub.getChild(override.getUUID()), "the override is taken out of the form"),
			() -> assertSame(this.label, current.getPersist(), "the property source has its old context back"),
			() -> assertEquals(List.of("execute " + override.getUUID(), "undo " + override.getUUID(), "setPersistContext " + this.label.getUUID()), calls));
	}

	@Test
	@DisplayName("for an element of the form itself the command is made for the element, and undo only undoes the command")
	void noOverrideNeeded() throws Exception
	{
		when(source.createOverrideElementIfNeeded()).thenReturn(Boolean.FALSE);
		CreateOverrideIfNeeededCommandWrapper wrapper = wrapper();

		wrapper.execute();
		wrapper.undo();

		assertAll(() -> assertEquals(List.of(label.getUUID()), createdFor),
			() -> assertEquals(List.of("execute " + label.getUUID(), "undo " + label.getUUID()), calls), () -> assertEquals(0, sub.getAllObjectsAsList().size()));
		verify(source, never()).setPersistContext(Mockito.any());
	}

	@Test
	@DisplayName("an undo without an execute, or a second undo, does nothing")
	void undoWithoutExecute() throws Exception
	{
		overrideNeeded();
		CreateOverrideIfNeeededCommandWrapper wrapper = wrapper();

		wrapper.undo();
		wrapper.execute();
		wrapper.undo();
		wrapper.undo();

		assertAll(() -> assertEquals(1, calls.stream().filter(c -> c.startsWith("undo")).count()), () -> assertFalse(createdFor.isEmpty()));
	}
}
