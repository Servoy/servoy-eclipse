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

package com.servoy.eclipse.designer.editor.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.util.Arrays;
import java.util.List;

import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Table;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ISupportTabSeq;
import com.servoy.j2db.util.UUID;

/**
 * The tab sequence page of {@link VisualFormEditor} on a real form, used as a user does: the elements with a tab sequence are in the table of the
 * selected elements in their order, the others in the list of the available ones; the buttons are enabled for what the selection allows; the add,
 * remove, up, down and default buttons change the tab sequence of the elements through the command stack of the editor, so that undo puts it back.
 */
@DisplayName("tab sequence page of the form editor")
public class VisualFormEditorTabSequencePageIntegrationTest extends AbstractFormEditorIntegrationTest
{
	private static final String TEST_SOLUTION = "test_svy21831_tabsequence";

	private VisualFormEditor editor;
	private Form form;
	private UUID first;
	private UUID second;
	private UUID skipped;
	private Control page;

	public VisualFormEditorTabSequencePageIntegrationTest()
	{
		super(TEST_SOLUTION);
	}

	@BeforeAll
	public static void deleteProjectsBeforeClass() throws Exception
	{
		deleteTestProjects(TEST_SOLUTION);
	}

	@BeforeEach
	public void setUp() throws Throwable
	{
		activateTestSolution();
		Form saved = newForm("svy21831_tabseq");
		first = field(saved, "tab_a", 20, 1);
		second = field(saved, "tab_b", 60, 2);
		skipped = field(saved, "tab_c", 100, ISupportTabSeq.SKIP);
		save(saved);
		editor = openFormEditor(saved);
		form = editor.getForm();
		runOnDisplayThread(() -> page = showPage(editor, "Tab sequence"));
		waitForLists(2, 1);
	}

	@AfterEach
	public void tearDown() throws Throwable
	{
		closeWithoutSaving(editor);
		editor = null;
	}

	private static UUID field(Form parent, String name, int y, int tabSeq) throws Exception
	{
		Field field = parent.createNewField(new Point(20, y));
		field.setName(name);
		field.setTabSeq(tabSeq);
		return field.getUUID();
	}

	private int tabSeq(UUID uuid)
	{
		return ((ISupportTabSeq)form.getChild(uuid)).getTabSeq();
	}

	private Table selectedTable()
	{
		return widgets(page, Table.class).get(0);
	}

	private org.eclipse.swt.widgets.List availableList()
	{
		return widgets(page, org.eclipse.swt.widgets.List.class).get(0);
	}

	/** the page fills its lists in a job, then on the display thread */
	private void waitForLists(int selected, int available)
	{
		waitOnDisplayUntil(10_000, () -> {
			assertEquals(selected, selectedTable().getItemCount(), "elements in the tab sequence");
			assertEquals(available, availableList().getItemCount(), "available elements");
		});
	}

	@Test
	@DisplayName("the elements with a tab sequence are selected in their order, the skipped one is available")
	public void listsOfTheForm() throws Throwable
	{
		String[] texts = new String[3];
		runOnDisplayThread(() -> {
			texts[0] = selectedTable().getItem(0).getText();
			texts[1] = selectedTable().getItem(1).getText();
			texts[2] = availableList().getItem(0);
		});

		assertAll(() -> assertTrue(texts[0].startsWith("tab_a"), texts[0]), () -> assertTrue(texts[1].startsWith("tab_b"), texts[1]),
			() -> assertTrue(texts[2].startsWith("tab_c"), texts[2]));
	}

	@Test
	@DisplayName("without a selection only default is enabled; the first selected element can move down but not up")
	public void buttonStates() throws Throwable
	{
		boolean[] states = new boolean[8];
		runOnDisplayThread(() -> {
			states[0] = button(page, "up").isEnabled();
			states[1] = button(page, "down").isEnabled();
			states[2] = button(page, "<<").isEnabled();
			states[3] = button(page, ">>").isEnabled();
			states[4] = button(page, "Default").isEnabled();
			select(selectedTable(), 0);
			states[5] = button(page, "up").isEnabled();
			states[6] = button(page, "down").isEnabled();
			states[7] = button(page, "<<").isEnabled();
		});

		assertAll(() -> assertFalse(states[0], "up"), () -> assertFalse(states[1], "down"), () -> assertFalse(states[2], "remove"),
			() -> assertFalse(states[3], "add"), () -> assertTrue(states[4], "default"), () -> assertFalse(states[5], "up of the first"),
			() -> assertTrue(states[6], "down of the first"), () -> assertTrue(states[7], "remove of a selected one"));
	}

	@Test
	@DisplayName("adding the available element puts it at the end of the sequence, undo makes it available again")
	public void addAndUndo() throws Throwable
	{
		runOnDisplayThread(() -> {
			select(availableList(), 0);
			click(button(page, ">>"));
		});
		int added = tabSeq(skipped);
		boolean dirty = editor.isDirty();
		waitForLists(3, 0);
		runOnDisplayThread(() -> editor.getCommandStack().undo());
		waitForLists(2, 1);

		assertAll(() -> assertEquals(3, added), () -> assertTrue(dirty), () -> assertEquals(ISupportTabSeq.SKIP, tabSeq(skipped)),
			() -> assertEquals(1, tabSeq(first)), () -> assertEquals(2, tabSeq(second)));
	}

	@Test
	@DisplayName("removing the first element of the sequence skips it and numbers the rest from 1")
	public void remove() throws Throwable
	{
		runOnDisplayThread(() -> {
			select(selectedTable(), 0);
			click(button(page, "<<"));
		});
		waitForLists(1, 2);

		assertAll(() -> assertEquals(ISupportTabSeq.SKIP, tabSeq(first)), () -> assertEquals(1, tabSeq(second)),
			() -> assertEquals(ISupportTabSeq.SKIP, tabSeq(skipped)));
	}

	@Test
	@DisplayName("down swaps the first element with the second, up swaps it back")
	public void downAndUp() throws Throwable
	{
		runOnDisplayThread(() -> {
			select(selectedTable(), 0);
			click(button(page, "down"));
		});
		int[] afterDown = { tabSeq(first), tabSeq(second) };
		waitOnDisplayUntil(10_000, () -> assertTrue(selectedTable().getItem(0).getText().startsWith("tab_b"), "tab_b should be first now"));
		runOnDisplayThread(() -> {
			select(selectedTable(), 1);
			click(button(page, "up"));
		});

		assertAll(() -> assertEquals(2, afterDown[0]), () -> assertEquals(1, afterDown[1]), () -> assertEquals(1, tabSeq(first)),
			() -> assertEquals(2, tabSeq(second)));
	}

	@Test
	@DisplayName("default gives every element the default tab sequence")
	public void defaultSequence() throws Throwable
	{
		runOnDisplayThread(() -> click(button(page, "Default")));

		assertEquals(List.of(ISupportTabSeq.DEFAULT, ISupportTabSeq.DEFAULT, ISupportTabSeq.DEFAULT),
			Arrays.asList(tabSeq(first), tabSeq(second), tabSeq(skipped)));
	}
}
