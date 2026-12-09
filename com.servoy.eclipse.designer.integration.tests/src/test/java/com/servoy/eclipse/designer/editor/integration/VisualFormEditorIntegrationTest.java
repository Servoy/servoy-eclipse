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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IGotoMarker;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.views.contentoutline.IContentOutlinePage;
import org.eclipse.ui.views.properties.IPropertySheetPage;
import org.eclipse.ui.views.properties.IPropertySourceProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.resource.DesignPagetype;
import com.servoy.eclipse.core.resource.PersistEditorInput;
import com.servoy.eclipse.designer.actions.DesignerActionRegistry;
import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.VisualFormEditorPartsPage;
import com.servoy.eclipse.designer.editor.VisualFormEditorSecurityPage;
import com.servoy.eclipse.designer.editor.VisualFormEditorTabSequencePage;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.outline.FormOutlinePage;
import com.servoy.eclipse.model.repository.SolutionSerializer;
import com.servoy.eclipse.ui.commands.Command;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.eclipse.ui.editors.ITabbedEditor;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IDeveloperRepository;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.util.PersistIdentifier;
import com.servoy.j2db.util.UUID;

/**
 * {@link VisualFormEditor} opened in the workbench on a real form of the active solution: the pages it shows (the browser design page, parts, tab
 * sequence, security and less), what it adapts to (command stack, outline page, properties view page, property sources, action registry, the form), the
 * dirty state of a change through its command stack, undo, redo and saving it, a flagged change and revert, a new element of the form sent to the pages,
 * switching to the tab sequence page, a renamed and a deleted form, the removal of orphan overrides on save, going to a marker, showing the file
 * of the form as input, and creating the less file of the form from the less page. The design page runs in the browser of the developer; this test checks the Java side of it (the design page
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

	/** the persist of the first element of the selection of the design page, whether it holds the persist or a context of it */
	private IPersist selectedPersist() throws Throwable
	{
		Object[] first = new Object[1];
		runOnDisplayThread(() -> first[0] = ((IStructuredSelection)editor.getGraphicaleditor().getSite().getSelectionProvider().getSelection()).getFirstElement());
		if (first[0] instanceof PersistContext context) return context.getPersist();
		return first[0] instanceof IPersist persist ? persist : Platform.getAdapterManager().getAdapter(first[0], IPersist.class);
	}

	private Field fieldNamed(Form form, String name)
	{
		for (Iterator<Field> fields = form.getFields(); fields.hasNext();)
		{
			Field field = fields.next();
			if (name.equals(field.getName())) return field;
		}
		throw new AssertionError("no field " + name + " in " + form.getName());
	}

	@Test
	@DisplayName("a renamed form is shown with its new name in the tab of the editor")
	public void renamedForm() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_rename"));
		Form form = editor.getForm();
		String newName = "svy21831_renamed_" + System.nanoTime();

		runOnDisplayThread(() -> {
			form.updateName(nameValidator(), newName);
			editor.persistChanges(List.of(form));
		});

		waitOnDisplayUntil(5_000, () -> assertEquals(newName, editor.getPartName()));
	}

	@Test
	@DisplayName("a deleted form closes its editor")
	public void deletedFormClosesTheEditor() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_deleted"));
		Form form = editor.getForm();
		VisualFormEditor open = editor;

		runOnDisplayThread(() -> {
			((IDeveloperRepository)form.getRootObject().getRepository()).deleteObject(form);
			open.persistChanges(List.of(form));
		});

		waitOnDisplayUntil(5_000, () -> assertNull(PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage().findEditor(open.getEditorInput()),
			"the editor of the deleted form should be closed"));
		assertTrue(open.isClosing());
		editor = null;
	}

	@Test
	@DisplayName("saving removes an override element whose element in the parent form does not exist anymore")
	public void saveRemovesOrphanOverrides() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_orphan"));
		Form form = editor.getForm();
		Field[] orphan = new Field[1];

		runOnDisplayThread(() -> {
			orphan[0] = form.createNewField(new Point(20, 140));
			orphan[0].setName("orphan_override");
			orphan[0].setExtendsID(UUID.randomUUID().toString());
			editor.flagModified();
			editor.doSave(null);
		});
		waitForWorkspaceBuildJobs();

		assertAll(() -> assertNull(form.getChild(orphan[0].getUUID()), "the orphan override is removed"),
			() -> assertNotNull(fieldNamed(form, "first_field"), "the other elements stay"), () -> assertFalse(editor.isDirty()));
	}

	@Test
	@DisplayName("going to a marker of an element selects that element in the design page")
	public void gotoMarker() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_marker"));
		Field field = fieldNamed(editor.getForm(), "first_field");
		IFile file = ((PersistEditorInput)editor.getEditorInput()).getFile();
		IMarker[] marker = new IMarker[1];

		try
		{
			runOnDisplayThread(() -> {
				marker[0] = file.createMarker(IMarker.PROBLEM);
				marker[0].setAttribute("persistIdentifier", PersistIdentifier.fromPersist(field).toJSONString());
				IGotoMarker gotoMarker = editor.getAdapter(IGotoMarker.class);
				gotoMarker.gotoMarker(marker[0]);
			});

			assertEquals(field.getUUID(), selectedPersist().getUUID());
		}
		finally
		{
			if (marker[0] != null) marker[0].delete();
		}
	}

	@Test
	@DisplayName("showing the file of the form as input changes the selection of the design page from an element to the form")
	public void showEditorInput() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_show"));
		IFile file = ((PersistEditorInput)editor.getEditorInput()).getFile();

		Field field = fieldNamed(editor.getForm(), "first_field");
		runOnDisplayThread(() -> editor.getGraphicaleditor().getSite().getSelectionProvider().setSelection(new StructuredSelection(field)));
		UUID selectedBefore = selectedPersist().getUUID();

		runOnDisplayThread(() -> editor.showEditorInput(new FileEditorInput(file)));

		assertAll(() -> assertEquals(field.getUUID(), selectedBefore), () -> assertEquals(editor.getForm().getUUID(), selectedPersist().getUUID()));
	}

	@Test
	@DisplayName("a form without a less file gets one from the button on the less page, which then shows the file")
	public void createLessFile() throws Throwable
	{
		editor = openFormEditor(formWithElements("svy21831_less"));
		IFile less = SolutionSerializer.getFormLESSFile(editor.getForm());
		boolean existedBefore = less.exists();

		runOnDisplayThread(() -> click(button(showPage(editor, "Less"), "Create Form Less file")));

		List<String> pages = pageTexts();
		assertAll(() -> assertFalse(existedBefore), () -> assertTrue(less.exists(), "the less file is created"),
			() -> assertEquals(List.of("Design", "Parts", "Tab sequence", "Security", "Less"), pages));
	}
}
