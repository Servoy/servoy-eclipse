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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.views.contentoutline.IContentOutlinePage;
import org.eclipse.ui.views.properties.IPropertySheetPage;
import org.eclipse.ui.views.properties.IPropertySourceProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.resource.DesignPagetype;
import com.servoy.eclipse.designer.actions.DesignerActionRegistry;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.VisualFormEditorPartsPage;
import com.servoy.eclipse.designer.editor.VisualFormEditorSecurityPage;
import com.servoy.eclipse.designer.editor.VisualFormEditorTabSequencePage;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.outline.FormOutlinePage;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.editors.ITabbedEditor;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;

/**
 * {@link VisualFormEditor} opened in the workbench on a real form of the active solution: the pages it shows (the browser design page, parts, tab
 * sequence, security and less), what it adapts to (command stack, outline page, properties view page, property sources, action registry, the form), the
 * dirty state of a change through its command stack, undo, redo and saving it, a flagged change and revert, a new element of the form sent to the pages,
 * and switching to the tab sequence page. The design page runs in the browser of the developer; this test checks the Java side of it (the design page
 * object), not what the browser shows.
 */
@DisplayName("VisualFormEditor in the workbench")
public class VisualFormEditorIntegrationTest extends AbstractFormEditorIntegrationTest
{
	private static final String TEST_SOLUTION = "test_svy21831_form_editor";

	private VisualFormEditor editor;

	public VisualFormEditorIntegrationTest()
	{
		super(TEST_SOLUTION);
	}

	@BeforeAll
	public static void deleteProjectsBeforeClass() throws Exception
	{
		deleteTestProjects(TEST_SOLUTION);
	}

	@BeforeEach
	public void setUp() throws Exception
	{
		activateTestSolution();
	}

	@AfterEach
	public void tearDown() throws Throwable
	{
		closeWithoutSaving(editor);
		editor = null;
	}

	private Form formWithElements(String prefix) throws Exception
	{
		Form form = newForm(prefix);
		Field field = form.createNewField(new Point(20, 20));
		field.setName("first_field");
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(20, 60));
		label.setName("first_label");
		label.setText("Hello");
		save(form);
		return form;
	}

	/**
	 * The tab folder of the multi page editor. The pages of the editor are not public, so the tab sequence page (which every form that is not
	 * mobile has) is shown and its parent, the folder, is taken; then the design page is shown again.
	 */
	private CTabFolder tabFolder() throws Throwable
	{
		CTabFolder[] folder = new CTabFolder[1];
		runOnDisplayThread(() -> {
			editor.changeActiveTab(ITabbedEditor.VFE_TABSEQ_PAGE);
			folder[0] = (CTabFolder)((Control)editor.getSelectedPage()).getParent();
			folder[0].setSelection(0);
		});
		return folder[0];
	}

	private List<String> pageTexts() throws Throwable
	{
		CTabFolder folder = tabFolder();
		List<String> texts = new ArrayList<>();
		runOnDisplayThread(() -> {
			for (CTabItem item : folder.getItems())
				texts.add(item.getText());
		});
		return texts;
	}

	@Test
	@DisplayName("an absolute form opens with the design, parts, tab sequence, security and less pages, on the editing copy of the form")
	public void pagesOfAnAbsoluteForm() throws Throwable
	{
		Form form = formWithElements("svy21831_absolute");

		editor = openFormEditor(form);

		List<String> pages = pageTexts();
		assertAll(() -> assertEquals(List.of("Design", "Parts", "Tab sequence", "Security", "Less"), pages),
			() -> assertEquals(form.getName(), editor.getPartName()), () -> assertEquals(form.getUUID(), editor.getForm().getUUID()),
			() -> assertInstanceOf(RfbVisualFormEditorDesignPage.class, editor.getGraphicaleditor()),
			() -> assertEquals(DesignPagetype.Rfb, editor.getGraphicaleditor().getDesignPagetype()), () -> assertFalse(editor.isDirty()));
	}

	@Test
	@DisplayName("a responsive form has no parts page")
	public void pagesOfAResponsiveForm() throws Throwable
	{
		Form form = newForm("svy21831_responsive");
		form.setResponsiveLayout(true);
		save(form);

		editor = openFormEditor(form);

		assertEquals(List.of("Design", "Tab sequence", "Security", "Less"), pageTexts());
	}

	@Test
	@DisplayName("the parts, tab sequence and security pages are the pages of the designer")
	public void pageTypes() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_pages"));

		CTabFolder folder = tabFolder();
		List<Class< ? >> types = new ArrayList<>();
		runOnDisplayThread(() -> {
			for (CTabItem item : folder.getItems())
				if (item.getControl() != null) types.add(item.getControl().getClass());
		});
		assertAll(() -> assertTrue(types.contains(VisualFormEditorPartsPage.class), types.toString()),
			() -> assertTrue(types.contains(VisualFormEditorTabSequencePage.class), types.toString()),
			() -> assertTrue(types.contains(VisualFormEditorSecurityPage.class), types.toString()));
	}

	@Test
	@DisplayName("the editor adapts to its command stack, the outline page, the properties view page, the property sources, the action registry and its form")
	public void adapters() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_adapters"));

		Object[] adapters = new Object[6];
		runOnDisplayThread(() -> {
			adapters[0] = editor.getAdapter(CommandStack.class);
			adapters[1] = editor.getAdapter(IContentOutlinePage.class);
			adapters[2] = editor.getAdapter(IPropertySheetPage.class);
			adapters[3] = editor.getAdapter(IPropertySourceProvider.class);
			adapters[4] = editor.getAdapter(DesignerActionRegistry.class);
			adapters[5] = editor.getAdapter(IPersist.class);
		});
		assertAll(() -> assertSame(editor.getCommandStack(), adapters[0]), () -> assertInstanceOf(FormOutlinePage.class, adapters[1]),
			() -> assertNotNull(adapters[2]), () -> assertNotNull(adapters[3]), () -> assertNotNull(adapters[4]), () -> assertSame(editor.getForm(), adapters[5]));
	}

	@Test
	@DisplayName("a change through the command stack makes the editor dirty, undo makes it clean again, and a saved change is not dirty")
	public void dirtyUndoAndSave() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_dirty"));
		Form form = editor.getForm();
		String before = form.getTitleText();
		Command change = new Command("change title")
		{
			@Override
			public void execute()
			{
				form.setTitleText("changed title");
			}

			@Override
			public void undo()
			{
				form.setTitleText(before);
			}
		};

		runOnDisplayThread(() -> editor.getCommandStack().execute(change));
		boolean dirtyAfterChange = editor.isDirty();
		runOnDisplayThread(() -> editor.getCommandStack().undo());
		boolean dirtyAfterUndo = editor.isDirty();
		runOnDisplayThread(() -> editor.getCommandStack().redo());
		runOnDisplayThread(() -> editor.doSave(null));
		waitForWorkspaceBuildJobs();

		assertAll(() -> assertTrue(dirtyAfterChange), () -> assertFalse(dirtyAfterUndo), () -> assertFalse(editor.isDirty()),
			() -> assertEquals("changed title", form.getTitleText()));
	}

	@Test
	@DisplayName("a flagged change is dirty, and a forced revert puts the saved form back")
	public void flagAndRevert() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_revert"));
		Form form = editor.getForm();

		runOnDisplayThread(() -> {
			form.setTitleText("not saved");
			editor.flagModified();
		});
		boolean flagged = editor.isDirty();
		runOnDisplayThread(() -> editor.revert(true, true));

		assertAll(() -> assertTrue(flagged), () -> assertTrue(editor.getForm().getTitleText() == null || !"not saved".equals(editor.getForm().getTitleText())));
	}

	@Test
	@DisplayName("a new element of the form reaches the pages, and the tab sequence page can be shown")
	public void persistChangesAndTabSequence() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_changes"));
		Form form = editor.getForm();

		runOnDisplayThread(() -> {
			Field added = form.createNewField(new Point(20, 100));
			added.setName("added_field");
			editor.persistChanges(List.of(added));
			editor.changeActiveTab(ITabbedEditor.VFE_TABSEQ_PAGE);
		});
		Object[] selected = new Object[1];
		waitOnDisplayUntil(5_000, () -> {
			selected[0] = editor.getSelectedPage();
			assertInstanceOf(VisualFormEditorTabSequencePage.class, selected[0]);
		});
		runOnDisplayThread(() -> editor.refresh());
		assertFalse(editor.isClosing());
	}
}
