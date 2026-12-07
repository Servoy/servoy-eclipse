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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb.actions.handlers;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.rfb.actions.handlers.SameSizeCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ToggleAnchoringCommand;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CompoundCommand;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.BaseComponent;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IAnchorConstants;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link ToggleAnchoringCommand} and {@link SameSizeCommand}: the form editor actions that flip one anchor of the selected components, and that
 * give every selected component the width or the height of the first one. Each builds one compound command with one property change per
 * component: an anchor is switched on when it is off and off when it is on, and the size keeps the other dimension. Same size needs at least
 * two components. The components are real; the property commands are recorded instead of being run through a property source.
 */
class AnchoringAndSameSizeCommandsTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private GraphicalComponent a;
	private GraphicalComponent b;
	private final List<String> changes = new ArrayList<>();

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		a = form.createNewGraphicalComponent(new Point(0, 0));
		a.setName("a");
		a.setSize(new Dimension(100, 20));
		a.setAnchors(IAnchorConstants.NORTH | IAnchorConstants.WEST);
		b = form.createNewGraphicalComponent(new Point(0, 30));
		b.setName("b");
		b.setSize(new Dimension(60, 40));
		b.setAnchors(IAnchorConstants.NORTH | IAnchorConstants.WEST | IAnchorConstants.EAST);
		changes.clear();
	}

	private Command recorder(String label, BaseComponent comp, String propertyName, Object value)
	{
		return new Command(label)
		{
			@Override
			public void execute()
			{
				changes.add(comp.getName() + " " + label + " " + propertyName + "=" + value);
			}
		};
	}

	private Command toggle(int anchor, Object... selected)
	{
		return new ToggleAnchoringCommand(anchor)
		{
			@Override
			protected Command createSetPropertyCommand(String label, BaseComponent comp, String propertyName, Object value)
			{
				return recorder(label, comp, propertyName, value);
			}

			@Override
			protected List< ? > getSelectedObjects()
			{
				return List.of(selected);
			}

			@Override
			public Command createCommand()
			{
				return super.createCommand();
			}
		}.createCommand();
	}

	private Command sameSize(boolean width, Object... selected)
	{
		return new SameSizeCommand(width)
		{
			@Override
			protected Command createSetPropertyCommand(String label, BaseComponent comp, String propertyName, Object value)
			{
				return recorder(label, comp, propertyName, value);
			}

			@Override
			protected List< ? > getSelectedObjects()
			{
				return List.of(selected);
			}

			@Override
			public Command createCommand()
			{
				return super.createCommand();
			}
		}.createCommand();
	}

	@Test
	@DisplayName("toggling an anchor that is off switches it on, one that is on switches it off, for each selected component")
	void toggleAnchor()
	{
		Command command = toggle(IAnchorConstants.EAST, a, b);

		command.execute();

		assertAll(() -> assertInstanceOf(CompoundCommand.class, command),
			() -> assertEquals(List.of("a anchor anchors=" + (IAnchorConstants.NORTH | IAnchorConstants.WEST | IAnchorConstants.EAST),
				"b anchor anchors=" + (IAnchorConstants.NORTH | IAnchorConstants.WEST)), changes));
	}

	@Test
	@DisplayName("a persist context in the selection is unwrapped to its component")
	void toggleWithContext()
	{
		toggle(IAnchorConstants.SOUTH, PersistContext.create(a, a.getParent() instanceof Form f ? f : null)).execute();

		assertEquals(List.of("a anchor anchors=" + (IAnchorConstants.NORTH | IAnchorConstants.WEST | IAnchorConstants.SOUTH)), changes);
	}

	@Test
	@DisplayName("with an empty selection or something that is not a component there is nothing to toggle")
	void toggleNothing()
	{
		assertAll(() -> assertNull(toggle(IAnchorConstants.EAST)), () -> assertNull(toggle(IAnchorConstants.EAST, "not a component")));
	}

	@Test
	@DisplayName("the same width makes every other component as wide as the first and keeps its height")
	void sameWidth()
	{
		sameSize(true, a, b).execute();

		assertEquals(List.of("b resize size=" + new Dimension(100, 40)), changes);
	}

	@Test
	@DisplayName("the same height makes every other component as high as the first and keeps its width")
	void sameHeight()
	{
		sameSize(false, a, b).execute();

		assertEquals(List.of("b resize size=" + new Dimension(60, 20)), changes);
	}

	@Test
	@DisplayName("one selected component is not enough for the same size")
	void sameSizeNeedsTwo()
	{
		assertAll(() -> assertNull(sameSize(true, a)), () -> assertNull(sameSize(true)));
	}
}
