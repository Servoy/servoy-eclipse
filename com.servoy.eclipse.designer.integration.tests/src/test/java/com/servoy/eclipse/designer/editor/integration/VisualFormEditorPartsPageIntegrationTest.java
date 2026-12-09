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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import org.eclipse.swt.widgets.Control;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Part;

/**
 * The parts page of {@link VisualFormEditor} on a real absolute form of an NG client solution, used as a user does: the parts of the form are in the
 * list of the form, the part types the form can still get (for an NG client only solution: title header, header and footer) in the list of the
 * available ones; adding and removing parts go through the command stack of the editor, so that undo puts the form
 * back.
 */
@DisplayName("parts page of the form editor")
public class VisualFormEditorPartsPageIntegrationTest extends AbstractFormEditorIntegrationTest
{
	private static final String TEST_SOLUTION = "test_svy21831_parts";

	private VisualFormEditor editor;
	private Form form;
	private Control page;

	public VisualFormEditorPartsPageIntegrationTest()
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
		Form saved = newForm("svy21831_parts");
		save(saved);
		editor = openFormEditor(saved);
		form = editor.getForm();
		runOnDisplayThread(() -> page = showPage(editor, "Parts"));
	}

	@AfterEach
	public void tearDown() throws Throwable
	{
		closeWithoutSaving(editor);
		editor = null;
	}

	/** the lists of the page in the order of the widgets: the available part types, the parts of the form, the group-by fields */
	private org.eclipse.swt.widgets.List list(int index)
	{
		return widgets(page, org.eclipse.swt.widgets.List.class).get(index);
	}

	private List<String> items(int index) throws Throwable
	{
		List<String> items = new ArrayList<>();
		runOnDisplayThread(() -> items.addAll(Arrays.asList(list(index).getItems())));
		return items;
	}

	private List<Integer> partTypes()
	{
		List<Integer> types = new ArrayList<>();
		for (Iterator<Part> parts = form.getParts(); parts.hasNext();)
			types.add(Integer.valueOf(parts.next().getPartType()));
		return types;
	}

	@Test
	@DisplayName("the form has its body part, and can still get a title header, a header and a footer")
	public void listsOfTheForm() throws Throwable
	{
		assertAll(() -> assertEquals(List.of("Title Header", "Header", "Footer"), items(0)), () -> assertEquals(List.of("Body"), items(1)));
	}

	@Test
	@DisplayName("only a selection enables the add and remove buttons; a body part cannot move")
	public void buttonStates() throws Throwable
	{
		boolean[] states = new boolean[6];
		runOnDisplayThread(() -> {
			states[0] = button(page, "&>>").isEnabled();
			states[1] = button(page, "&<<").isEnabled();
			select(list(0), 0);
			select(list(1), 0);
			states[2] = button(page, "&>>").isEnabled();
			states[3] = button(page, "&<<").isEnabled();
			states[4] = button(page, "up").isEnabled();
			states[5] = button(page, "down").isEnabled();
		});

		assertAll(() -> assertFalse(states[0], "add without selection"), () -> assertFalse(states[1], "remove without selection"),
			() -> assertTrue(states[2], "add with a selected type"), () -> assertTrue(states[3], "remove with a selected part"),
			() -> assertFalse(states[4], "up of the body"), () -> assertFalse(states[5], "down of the body"));
	}

	@Test
	@DisplayName("adding a header adds the part to the form and takes it from the available types, undo removes it again")
	public void addAndUndo() throws Throwable
	{
		runOnDisplayThread(() -> {
			select(list(0), 1);
			click(button(page, "&>>"));
		});
		List<Integer> afterAdd = partTypes();
		List<String> availableAfterAdd = items(0);
		List<String> formPartsAfterAdd = items(1);
		boolean dirty = editor.isDirty();
		runOnDisplayThread(() -> editor.getCommandStack().undo());

		assertAll(() -> assertEquals(List.of(Integer.valueOf(Part.HEADER), Integer.valueOf(Part.BODY)), afterAdd),
			() -> assertEquals(List.of("Title Header", "Footer"), availableAfterAdd), () -> assertEquals(List.of("Header", "Body"), formPartsAfterAdd),
			() -> assertTrue(dirty), () -> assertEquals(List.of(Integer.valueOf(Part.BODY)), partTypes()));
	}

	@Test
	@DisplayName("removing the body takes it from the form, undo puts it back")
	public void removeAndUndo() throws Throwable
	{
		runOnDisplayThread(() -> {
			select(list(1), 0);
			click(button(page, "&<<"));
		});
		List<Integer> afterRemove = partTypes();
		runOnDisplayThread(() -> editor.getCommandStack().undo());

		assertAll(() -> assertEquals(List.of(), afterRemove), () -> assertEquals(List.of(Integer.valueOf(Part.BODY)), partTypes()));
	}
}
