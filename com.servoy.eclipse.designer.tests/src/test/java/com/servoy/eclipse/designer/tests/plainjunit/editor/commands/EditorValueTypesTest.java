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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.gef.commands.Command;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.ElementAlignmentItem;
import com.servoy.eclipse.designer.editor.commands.DataFieldRequest;
import com.servoy.eclipse.designer.editor.commands.RefreshingCommand;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.util.Pair;

/**
 * Small value and wrapper types of the form editor: {@link RefreshingCommand} runs its command and then the refresher (told whether the command
 * was executed or undone), {@link DataFieldRequest} is the request of the place field wizard as the editor reads it, and
 * {@link ElementAlignmentItem} is one alignment guide, compared by all its values.
 */
class EditorValueTypesTest
{
	/** a command that records what was called on it */
	private static final class RecordingCommand extends Command
	{
		final List<String> calls = new ArrayList<>();
		boolean executable = true;

		RecordingCommand()
		{
			super("move");
		}

		@Override
		public boolean canExecute()
		{
			return executable;
		}

		@Override
		public void execute()
		{
			calls.add("execute");
			setLabel("moved");
		}

		@Override
		public void redo()
		{
			calls.add("redo");
		}

		@Override
		public void undo()
		{
			calls.add("undo");
			setLabel("unmoved");
		}
	}

	@Test
	@DisplayName("the refresher runs after execute and redo with true and after undo with false, and the wrapper takes the label of its command")
	void refreshingCommand()
	{
		RecordingCommand inner = new RecordingCommand();
		List<String> calls = inner.calls;
		RefreshingCommand<RecordingCommand> command = new RefreshingCommand<>(inner, (Boolean executed) -> calls.add("refresh " + executed));

		String initialLabel = command.getLabel();
		command.execute();
		String executedLabel = command.getLabel();
		command.undo();
		command.redo();

		assertAll(() -> assertEquals("move", initialLabel), () -> assertEquals("moved", executedLabel), () -> assertEquals("unmoved", command.getLabel()),
			() -> assertEquals(List.of("execute", "refresh true", "undo", "refresh false", "redo", "refresh true"), calls),
			() -> assertSame(inner, command.getCommand()), () -> assertTrue(command.canExecute()), () -> assertTrue(command.canUndo()));
	}

	@Test
	@DisplayName("a refreshing command without a command does nothing and cannot run; a plain runnable refresher runs every time")
	void refreshingCommandEdges()
	{
		RefreshingCommand<Command> empty = new RefreshingCommand<>(null);
		empty.execute();
		empty.undo();
		empty.redo();
		RecordingCommand inner = new RecordingCommand();
		inner.executable = false;
		int[] refreshed = { 0 };
		RefreshingCommand<RecordingCommand> withRunnable = new RefreshingCommand<>(inner, () -> refreshed[0]++);
		withRunnable.execute();
		withRunnable.undo();

		assertAll(() -> assertFalse(empty.canExecute()), () -> assertFalse(empty.canUndo()), () -> assertNull(empty.getCommand()),
			() -> assertFalse(withRunnable.canExecute()), () -> assertEquals(2, refreshed[0]),
			() -> assertEquals(List.of("execute", "undo"), inner.calls));
	}

	@Test
	@DisplayName("the place field request gives its data providers as pairs, from a list or from an array, and its placing options")
	void dataFieldRequest()
	{
		IDataProvider first = org.mockito.Mockito.mock(IDataProvider.class);
		IDataProvider second = org.mockito.Mockito.mock(IDataProvider.class);
		Dimension fieldSize = new Dimension(140, 20);
		Dimension labelSize = new Dimension(80, 20);
		List<Pair<IDataProvider, Object>> config = List.of(new Pair<>(first, "textfield"));
		DataFieldRequest wizard = new DataFieldRequest("type", config, false, true, true, true, false, 5, 10, "label", true, fieldSize, labelSize, true,
			"orders.");
		DataFieldRequest plain = new DataFieldRequest("type", new Object[] { first, second }, Map.of("x", "y"));

		List<Pair<IDataProvider, Object>> fromArray = plain.getDataProvidersConfig();
		assertAll(() -> assertSame(config, wizard.getDataProvidersConfig()), () -> assertTrue(wizard.isPlaceWithLabels()),
			() -> assertTrue(wizard.isPlaceHorizontally()), () -> assertTrue(wizard.isFillText()), () -> assertFalse(wizard.isFillName()),
			() -> assertEquals(5, wizard.getFieldSpacing()), () -> assertEquals(10, wizard.getLabelSpacing()), () -> assertEquals("label", wizard.getLabelComponent()),
			() -> assertTrue(wizard.isPlaceOnTop()), () -> assertSame(fieldSize, wizard.getFieldSize()), () -> assertSame(labelSize, wizard.getLabelSize()),
			() -> assertTrue(wizard.isAutomaticI18N()), () -> assertEquals("orders.", wizard.getI18NPrefix()), () -> assertEquals(2, fromArray.size()),
			() -> assertSame(second, fromArray.get(1).getLeft()), () -> assertNull(fromArray.get(1).getRight()), () -> assertEquals(-1, plain.getFieldSpacing()),
			() -> assertNull(plain.getLabelComponent()), () -> assertFalse(plain.isAutomaticI18N()), () -> assertEquals("y", plain.getExtendedData().get("x")),
			() -> assertNull(new DataFieldRequest("type", (Object[])null, false, false, false, false, false).getDataProvidersConfig()));
	}

	@Test
	@DisplayName("alignment guides are equal when all their values are, and show them")
	void alignmentItem()
	{
		ElementAlignmentItem item = new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_EAST, ElementAlignmentItem.ALIGN_TYPE_SIDE, 100, 5, 10, 90,
			true);
		ElementAlignmentItem same = new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_EAST, ElementAlignmentItem.ALIGN_TYPE_SIDE, 100, 5, 10, 90,
			true);

		assertAll(() -> assertEquals(item, same), () -> assertEquals(item.hashCode(), same.hashCode()), () -> assertEquals(item, item),
			() -> assertNotEquals(item, new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_WEST, ElementAlignmentItem.ALIGN_TYPE_SIDE, 100, 5, 10, 90, true)),
			() -> assertNotEquals(item, new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_EAST, ElementAlignmentItem.ALIGN_TYPE_INDENT, 100, 5, 10, 90, true)),
			() -> assertNotEquals(item, new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_EAST, ElementAlignmentItem.ALIGN_TYPE_SIDE, 101, 5, 10, 90, true)),
			() -> assertNotEquals(item, new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_EAST, ElementAlignmentItem.ALIGN_TYPE_SIDE, 100, 6, 10, 90, true)),
			() -> assertNotEquals(item, new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_EAST, ElementAlignmentItem.ALIGN_TYPE_SIDE, 100, 5, 11, 90, true)),
			() -> assertNotEquals(item, new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_EAST, ElementAlignmentItem.ALIGN_TYPE_SIDE, 100, 5, 10, 91, true)),
			() -> assertNotEquals(item, new ElementAlignmentItem(ElementAlignmentItem.ALIGN_DIRECTION_EAST, ElementAlignmentItem.ALIGN_TYPE_SIDE, 100, 5, 10, 90, false)),
			() -> assertNotEquals(item, new ElementAlignmentItem(null, null, 100, 5, 10, 90, true)),
			() -> assertEquals(new ElementAlignmentItem(null, null, 1, 1, 1, 1, false), new ElementAlignmentItem(null, null, 1, 1, 1, 1, false)),
			() -> assertNotEquals(item, null), () -> assertNotEquals(item, "east"),
			() -> assertTrue(item.toString().contains("alignDirection=east") && item.toString().contains("anchor=true"), item.toString()));
	}
}
