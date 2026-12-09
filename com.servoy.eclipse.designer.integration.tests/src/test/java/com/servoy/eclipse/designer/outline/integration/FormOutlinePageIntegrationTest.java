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

package com.servoy.eclipse.designer.outline.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.util.List;

import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.views.contentoutline.ContentOutline;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.integration.AbstractFormEditorIntegrationTest;
import com.servoy.eclipse.designer.outline.FormOutlineContentProvider;
import com.servoy.eclipse.designer.outline.FormOutlinePage;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;

/**
 * {@link FormOutlinePage} as the outline view of the workbench shows it for an open form editor: the page is created and initialized by the view (with
 * its real site, action bars and model listener), shows the elements and parts of the form with their names, follows the selection of the editor,
 * refreshes when an element of the form changes, expands and collapses the selected node with its children, and is disposed with the editor.
 */
@DisplayName("FormOutlinePage in the outline view")
public class FormOutlinePageIntegrationTest extends AbstractFormEditorIntegrationTest
{
	private static final String TEST_SOLUTION = "test_svy21831_outline";

	private VisualFormEditor editor;
	private FormOutlinePage page;
	private Form form;
	private Field field;
	private GraphicalComponent label;

	public FormOutlinePageIntegrationTest()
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
		Form saved = newForm("svy21831_outline");
		Field f = saved.createNewField(new Point(20, 20));
		f.setName("outline_field");
		GraphicalComponent l = saved.createNewGraphicalComponent(new Point(20, 60));
		l.setName("outline_label");
		save(saved);
		editor = openFormEditor(saved);
		form = editor.getForm();
		field = (Field)form.getChild(f.getUUID());
		label = (GraphicalComponent)form.getChild(l.getUUID());
		page = outlinePage();
	}

	@AfterEach
	public void tearDown() throws Throwable
	{
		closeWithoutSaving(editor);
		editor = null;
	}

	/** shows the outline view and waits until it shows the page of the form editor */
	private FormOutlinePage outlinePage() throws Throwable
	{
		ContentOutline[] view = new ContentOutline[1];
		runOnDisplayThread(() -> {
			IWorkbenchPage workbenchPage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			view[0] = (ContentOutline)workbenchPage.showView("org.eclipse.ui.views.ContentOutline");
			workbenchPage.activate(editor);
		});
		waitOnDisplayUntil(10_000, () -> assertInstanceOf(FormOutlinePage.class, view[0].getCurrentPage(), "the outline should show the page of the form"));
		return (FormOutlinePage)view[0].getCurrentPage();
	}

	private List<String> itemTexts(TreeItem[] items)
	{
		return java.util.Arrays.stream(items).map(TreeItem::getText).toList();
	}

	@Test
	@DisplayName("the outline view shows the page of the form editor, with the elements and parts nodes of an absolute form")
	public void rootNodes() throws Throwable
	{
		List<String> roots = new java.util.ArrayList<>();
		runOnDisplayThread(() -> roots.addAll(itemTexts(((Tree)page.getControl()).getItems())));

		assertEquals(List.of("elements", "parts"), roots);
	}

	@Test
	@DisplayName("the elements node is expanded by default and shows the elements of the form by name")
	public void elementsByName() throws Throwable
	{
		List<String> elements = new java.util.ArrayList<>();
		boolean[] expanded = new boolean[1];
		runOnDisplayThread(() -> {
			TreeItem elementsItem = ((Tree)page.getControl()).getItem(0);
			expanded[0] = elementsItem.getExpanded();
			elements.addAll(itemTexts(elementsItem.getItems()));
		});

		assertAll(() -> assertTrue(expanded[0], "the elements node should be expanded by default"),
			() -> assertTrue(elements.contains("outline_field"), elements.toString()), () -> assertTrue(elements.contains("outline_label"), elements.toString()));
	}

	@Test
	@DisplayName("a selection of an element in the editor is shown as the selection of the outline")
	public void followsTheEditorSelection() throws Throwable
	{
		runOnDisplayThread(() -> page.selectionChanged(editor, new StructuredSelection(PersistContext.create(field, form))));

		Object[] selected = new Object[1];
		runOnDisplayThread(() -> selected[0] = ((IStructuredSelection)page.getSelection()).getFirstElement());
		assertAll(() -> assertInstanceOf(PersistContext.class, selected[0]), () -> assertEquals(field.getUUID(), ((PersistContext)selected[0]).getPersist().getUUID()));
	}

	@Test
	@DisplayName("a selection of something that is not of this form does not change the selection of the outline")
	public void ignoresOtherSelections() throws Throwable
	{
		runOnDisplayThread(() -> page.selectionChanged(editor, new StructuredSelection(PersistContext.create(label, form))));
		Form other = newForm("svy21831_other");
		save(other);
		runOnDisplayThread(() -> page.selectionChanged(editor, new StructuredSelection(other)));

		Object[] selected = new Object[1];
		runOnDisplayThread(() -> selected[0] = ((IStructuredSelection)page.getSelection()).getFirstElement());
		assertEquals(label.getUUID(), ((PersistContext)selected[0]).getPersist().getUUID());
	}

	@Test
	@DisplayName("a new element of the form appears in the outline after the change is told")
	public void refreshesOnChange() throws Throwable
	{
		runOnDisplayThread(() -> {
			Field added = form.createNewField(new Point(20, 100));
			added.setName("outline_added");
			page.persistChanges(List.of(added));
		});

		List<String> elements = new java.util.ArrayList<>();
		waitOnDisplayUntil(5_000, () -> {
			elements.clear();
			elements.addAll(itemTexts(((Tree)page.getControl()).getItem(0).getItems()));
			assertTrue(elements.contains("outline_added"), elements.toString());
		});
	}

	@Test
	@DisplayName("collapsing the selected elements node collapses it, expanding it expands it again")
	public void collapseAndExpandSelection() throws Throwable
	{
		boolean[] states = new boolean[2];
		runOnDisplayThread(() -> {
			page.setSelection(new StructuredSelection(FormOutlineContentProvider.ELEMENTS));
			page.collapseSelection();
			states[0] = ((Tree)page.getControl()).getItem(0).getExpanded();
			page.expandSelection();
			states[1] = ((Tree)page.getControl()).getItem(0).getExpanded();
		});

		assertAll(() -> assertFalse(states[0], "collapsed"), () -> assertTrue(states[1], "expanded again"));
	}

	@Test
	@DisplayName("the page is disposed when the editor is closed")
	public void disposedWithTheEditor() throws Throwable
	{
		closeWithoutSaving(editor);
		editor = null;

		waitOnDisplayUntil(5_000, () -> assertTrue(page.getControl() == null || page.getControl().isDisposed(), "the page should be disposed"));
		assertNotNull(page);
	}
}
