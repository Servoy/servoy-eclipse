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

package com.servoy.eclipse.designer.actions.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.util.Collections;

import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Display;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.Activator;
import com.servoy.eclipse.designer.actions.PasteCommand;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.integration.AbstractFormEditorIntegrationTest;
import com.servoy.eclipse.designer.editor.rfb.menu.IsPasteAllowed;
import com.servoy.eclipse.dnd.FormElementDragData.PersistDragData;
import com.servoy.eclipse.dnd.FormElementTransfer;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IRepository;

/**
 * Pasting form elements from the real clipboard of the workbench: what a copy puts on the clipboard is read back by {@link PasteCommand} and by
 * the {@link IsPasteAllowed} tester of the context menu; pasting a copied field on an absolute form adds a copy of it to the form, and undo takes it
 * away again; text on the clipboard is not allowed on a form element by the tester, but pasting it on the form adds a label with that text.
 */
@DisplayName("paste from the clipboard in the form editor")
public class PasteCommandIntegrationTest extends AbstractFormEditorIntegrationTest
{
	private static final String TEST_SOLUTION = "test_svy21831_paste";

	private VisualFormEditor editor;
	private Form form;
	private Field field;

	public PasteCommandIntegrationTest()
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
		Form saved = newForm("svy21831_paste");
		Field f = saved.createNewField(new Point(20, 20));
		f.setName("copied_field");
		save(saved);
		editor = openFormEditor(saved);
		form = editor.getForm();
		field = (Field)form.getChild(f.getUUID());
	}

	@AfterEach
	public void tearDown() throws Throwable
	{
		runOnDisplayThread(() -> {
			Clipboard clipboard = new Clipboard(Display.getCurrent());
			try
			{
				clipboard.clearContents();
			}
			finally
			{
				clipboard.dispose();
			}
		});
		closeWithoutSaving(editor);
		editor = null;
	}

	/** puts the data on the clipboard of the workbench, as a copy in the form editor does */
	private static void clipboard(Object data, Transfer transfer)
	{
		Clipboard clipboard = new Clipboard(Display.getCurrent());
		try
		{
			clipboard.setContents(new Object[] { data }, new Transfer[] { transfer });
		}
		finally
		{
			clipboard.dispose();
		}
	}

	private void copyTheField()
	{
		clipboard(new Object[] { new PersistDragData(TEST_SOLUTION, field.getUUID(), IRepository.FIELDS, 140, 20, -1) },
			FormElementTransfer.getInstance());
	}

	private long fieldCount()
	{
		return form.getAllObjectsAsList().stream().filter(Field.class::isInstance).count();
	}

	@Test
	@DisplayName("a copied field is on the clipboard as drag data of that field")
	public void clipboardContents() throws Throwable
	{
		Object[] contents = new Object[2];
		runOnDisplayThread(() -> {
			copyTheField();
			contents[0] = PasteCommand.getClipboardContents();
			contents[1] = IsPasteAllowed.getClipboardContents();
		});

		assertAll(() -> assertInstanceOf(Object[].class, contents[0]), () -> assertEquals(1, ((Object[])contents[0]).length),
			() -> assertEquals(field.getUUID(), ((PersistDragData)((Object[])contents[0])[0]).uuid),
			() -> assertEquals(field.getUUID(), ((PersistDragData)((Object[])contents[1])[0]).uuid));
	}

	@Test
	@DisplayName("pasting a copied field on an absolute form adds a copy of it, undo takes it away")
	public void pasteAndUndo() throws Throwable
	{
		long before = fieldCount();
		PasteCommand[] command = new PasteCommand[1];
		runOnDisplayThread(() -> {
			copyTheField();
			command[0] = new PasteCommand(Activator.getDefault().getDesignClient(), form, Collections.emptyMap(), form, null);
			command[0].execute();
		});
		long afterPaste = fieldCount();
		Object[] models = command[0].getModels();
		boolean canUndo = command[0].canUndo();
		runOnDisplayThread(() -> command[0].undo());

		assertAll(() -> assertEquals(before + 1, afterPaste), () -> assertEquals(1, models.length), () -> assertInstanceOf(Field.class, models[0]),
			() -> assertNotEquals(field.getUUID(), ((Field)models[0]).getUUID(), "the paste is a new element"), () -> assertTrue(canUndo),
			() -> assertEquals(before, fieldCount()));
	}

	@Test
	@DisplayName("a copied element can be pasted on an element of an absolute form, text on the clipboard cannot")
	public void isPasteAllowed() throws Throwable
	{
		IsPasteAllowed tester = new IsPasteAllowed();
		PersistContext target = PersistContext.create(field, form);
		boolean[] allowed = new boolean[2];
		runOnDisplayThread(() -> {
			copyTheField();
			allowed[0] = tester.test(target, "ispasteallowed", new Object[0], null);
			clipboard("just text", TextTransfer.getInstance());
			allowed[1] = tester.test(target, "ispasteallowed", new Object[0], null);
		});

		assertAll(() -> assertTrue(allowed[0], "a copied element"), () -> assertFalse(allowed[1], "text"));
	}

	@Test
	@DisplayName("pasting text from the clipboard on an absolute form adds a label with that text")
	public void pasteText() throws Throwable
	{
		long labelsBefore = form.getAllObjectsAsList().stream().filter(GraphicalComponent.class::isInstance).count();
		PasteCommand[] command = new PasteCommand[1];
		runOnDisplayThread(() -> {
			clipboard("just text", TextTransfer.getInstance());
			command[0] = new PasteCommand(Activator.getDefault().getDesignClient(), form, Collections.emptyMap(), form, null);
			command[0].execute();
		});
		Object[] models = command[0].getModels();

		assertAll(() -> assertEquals(1, models.length), () -> assertInstanceOf(GraphicalComponent.class, models[0]),
			() -> assertEquals("just text", ((GraphicalComponent)models[0]).getText()), () -> assertEquals(labelsBefore + 1,
				form.getAllObjectsAsList().stream().filter(GraphicalComponent.class::isInstance).count()));
	}
}
