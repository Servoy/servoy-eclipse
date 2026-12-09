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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DragSource;
import org.eclipse.swt.dnd.DragSourceEvent;
import org.eclipse.swt.dnd.DragSourceListener;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.DropTargetListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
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
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.integration.AbstractFormEditorIntegrationTest;
import com.servoy.eclipse.designer.outline.FormOutlineContentProvider;
import com.servoy.eclipse.designer.outline.FormOutlineLabelprovider;
import com.servoy.eclipse.designer.outline.FormOutlinePage;
import com.servoy.eclipse.dnd.FormElementTransfer;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.WebComponent;

/**
 * What {@link FormOutlinePage} shows in the outline view for the different kinds of forms, and how it reacts to dragging: the parts of an absolute
 * form by their editor name; the elements grouped by type when the outline is switched to the grouped view; a group of elements under its own node;
 * the elements a form inherits, in red; only the elements node for a responsive form; dragging an element of an absolute form, which is not allowed
 * to be dropped on another element (in an absolute form only ghost components are moved by drag and drop).
 */
@DisplayName("FormOutlinePage display modes and drag and drop")
public class FormOutlinePageDisplayIntegrationTest extends AbstractFormEditorIntegrationTest
{
	private static final String TEST_SOLUTION = "test_svy21831_outline_display";

	private VisualFormEditor editor;
	private FormOutlinePage page;

	public FormOutlinePageDisplayIntegrationTest()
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
		FormOutlineContentProvider.setDisplayType(false);
		closeWithoutSaving(editor);
		editor = null;
	}

	/** opens the form in the editor and gives the page that the outline view shows for it */
	private FormOutlinePage open(Form form) throws Throwable
	{
		editor = openFormEditor(form);
		ContentOutline[] view = new ContentOutline[1];
		runOnDisplayThread(() -> {
			IWorkbenchPage workbenchPage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			view[0] = (ContentOutline)workbenchPage.showView("org.eclipse.ui.views.ContentOutline");
			workbenchPage.activate(editor);
		});
		waitOnDisplayUntil(10_000, () -> assertInstanceOf(FormOutlinePage.class, view[0].getCurrentPage(), "the outline should show the page of the form"));
		page = (FormOutlinePage)view[0].getCurrentPage();
		return page;
	}

	private Tree tree()
	{
		return (Tree)page.getControl();
	}

	private static List<String> texts(TreeItem[] items)
	{
		return Arrays.stream(items).map(TreeItem::getText).toList();
	}

	private Form absoluteForm(String prefix) throws Exception
	{
		Form form = newForm(prefix);
		Field field = form.createNewField(new Point(20, 20));
		field.setName("display_field");
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(20, 60));
		label.setName("display_label");
		save(form);
		return form;
	}

	@Test
	@DisplayName("the parts node of an absolute form shows its parts by their editor name")
	public void partsByName() throws Throwable
	{
		Form saved = absoluteForm("svy21831_display_parts");
		open(saved);
		IPersist body = editor.getForm().getParts().next();

		List<String> parts = new ArrayList<>();
		runOnDisplayThread(() -> {
			// a selection of the part reveals it, so the parts node is expanded
			page.selectionChanged(editor, new StructuredSelection(PersistContext.create(body, editor.getForm())));
			parts.addAll(texts(tree().getItem(1).getItems()));
		});

		assertEquals(List.of("Body"), parts);
	}

	@Test
	@DisplayName("in the grouped view the elements are under a node per type, with the elements of that type in it")
	public void groupedView() throws Throwable
	{
		open(absoluteForm("svy21831_display_grouped"));

		Set<String> categories = new HashSet<>();
		List<String> labels = new ArrayList<>();
		runOnDisplayThread(() -> {
			FormOutlineContentProvider.setDisplayType(true);
			page.refresh();
			TreeItem elements = tree().getItem(0);
			elements.setExpanded(true);
			for (TreeItem category : elements.getItems())
			{
				categories.add(category.getText());
			}
			page.setSelection(new StructuredSelection(FormOutlineContentProvider.ELEMENTS));
			page.expandSelection();
			for (TreeItem category : elements.getItems())
			{
				if ("labels".equals(category.getText())) labels.addAll(texts(category.getItems()));
			}
		});

		assertAll(() -> assertEquals(Set.of("labels", "textfields"), categories), () -> assertEquals(List.of("display_label"), labels));
	}

	@Test
	@DisplayName("elements of a named group are under the node of the group, not directly under the elements node")
	public void groupNode() throws Throwable
	{
		Form saved = newForm("svy21831_display_group");
		Field first = saved.createNewField(new Point(20, 20));
		first.setName("grouped_first");
		first.setGroupID("my_group");
		Field second = saved.createNewField(new Point(20, 60));
		second.setName("grouped_second");
		second.setGroupID("my_group");
		Field alone = saved.createNewField(new Point(20, 100));
		alone.setName("not_grouped");
		save(saved);
		open(saved);

		List<String> elements = new ArrayList<>();
		List<String> inGroup = new ArrayList<>();
		runOnDisplayThread(() -> {
			TreeItem elementsItem = tree().getItem(0);
			elements.addAll(texts(elementsItem.getItems()));
			for (TreeItem item : elementsItem.getItems())
			{
				if ("my_group".equals(item.getText())) inGroup.addAll(texts(item.getItems()));
			}
		});

		// the elements node sorts by name, a group node has no name of its own to sort by, so only what is there is checked
		assertAll(() -> assertEquals(Set.of("my_group", "not_grouped"), new HashSet<>(elements)), () -> assertEquals(2, elements.size()),
			() -> assertEquals(List.of("grouped_first", "grouped_second"), inGroup));
	}

	@Test
	@DisplayName("a form that extends another one shows the inherited element with the name of its form, in red, and its own element without")
	public void inheritedInRed() throws Throwable
	{
		Form base = newForm("svy21831_display_base");
		base.createNewField(new Point(20, 20)).setName("from_base");
		save(base);
		Form sub = newForm("svy21831_display_sub");
		sub.setExtendsID(base.getUUID().toString());
		sub.createNewField(new Point(20, 60)).setName("own_element");
		save(sub);
		open(sub);

		// the tree draws the colors of its label provider as styled text, so the color is the one the label provider of the outline gives for the
		// data of the item that the tree shows
		List<String> shown = new ArrayList<>();
		Object[] colors = new Object[3];
		runOnDisplayThread(() -> {
			for (TreeItem item : tree().getItem(0).getItems())
			{
				shown.add(item.getText());
				Color color = FormOutlineLabelprovider.FORM_OUTLINE_LABEL_PROVIDER_INSTANCE.getForeground(item.getData());
				if (item.getText().startsWith("from_base")) colors[0] = color == null ? null : color.getRGB();
				if (item.getText().startsWith("own_element")) colors[1] = color == null ? null : color.getRGB();
			}
			colors[2] = Display.getCurrent().getSystemColor(SWT.COLOR_RED).getRGB();
		});

		assertAll(() -> assertEquals(List.of("from_base [" + base.getName() + "]", "own_element"), shown),
			() -> assertEquals(colors[2], colors[0], "the inherited element is red"), () -> assertNull(colors[1], "the own element has the default color"));
	}

	@Test
	@DisplayName("a responsive form only has the elements node, with its components by name; a selection of a component is shown in the outline")
	public void responsiveForm() throws Throwable
	{
		Form saved = newForm("svy21831_display_responsive");
		saved.setResponsiveLayout(true);
		WebComponent component = saved.createNewWebComponent("responsive_component", "servoydefault-textfield");
		save(saved);
		open(saved);
		IPersist editingComponent = editor.getForm().getChild(component.getUUID());

		List<String> roots = new ArrayList<>();
		List<String> elements = new ArrayList<>();
		Object[] selected = new Object[1];
		runOnDisplayThread(() -> {
			roots.addAll(texts(tree().getItems()));
			elements.addAll(texts(tree().getItem(0).getItems()));
			page.selectionChanged(editor, new StructuredSelection(PersistContext.create(editingComponent, editor.getForm())));
			selected[0] = ((StructuredSelection)page.getSelection()).getFirstElement();
		});

		assertAll(() -> assertEquals(List.of("elements"), roots), () -> assertEquals(List.of("responsive_component"), elements),
			() -> assertEquals(component.getUUID(), ((PersistContext)selected[0]).getPersist().getUUID()));
	}

	@Test
	@DisplayName("dragging an element of an absolute form gives it as the drag data, and dropping it on another element is not allowed")
	public void dragAndDropInAnAbsoluteForm() throws Throwable
	{
		open(absoluteForm("svy21831_display_dnd"));
		IPersist field = editor.getForm().getChild(editor.getForm().getFields().next().getUUID());

		Object[] result = new Object[3];
		runOnDisplayThread(() -> {
			page.selectionChanged(editor, new StructuredSelection(PersistContext.create(field, editor.getForm())));
			DragSourceListener dragListener = ((DragSource)tree().getData(DND.DRAG_SOURCE_KEY)).getDragListeners()[0];
			DragSourceEvent drag = Mockito.mock(DragSourceEvent.class);
			drag.doit = true;
			drag.dataType = FormElementTransfer.getInstance().getSupportedTypes()[0];
			dragListener.dragStart(drag);
			dragListener.dragSetData(drag);
			result[0] = Boolean.valueOf(drag.doit);
			result[1] = drag.data;

			TreeItem target = null;
			for (TreeItem item : tree().getItem(0).getItems())
			{
				if ("display_label".equals(item.getText())) target = item;
			}
			DropTargetListener dropListener = null;
			for (DropTargetListener listener : ((DropTarget)tree().getData(DND.DROP_TARGET_KEY)).getDropListeners())
			{
				if (listener instanceof org.eclipse.jface.viewers.ViewerDropAdapter) dropListener = listener;
			}
			Rectangle bounds = target.getBounds();
			org.eclipse.swt.graphics.Point onTarget = tree().toDisplay(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
			DropTargetEvent over = Mockito.mock(DropTargetEvent.class);
			over.item = target;
			over.x = onTarget.x;
			over.y = onTarget.y;
			over.detail = DND.DROP_MOVE;
			over.operations = DND.DROP_MOVE;
			over.currentDataType = FormElementTransfer.getInstance().getSupportedTypes()[0];
			dropListener.dragEnter(over);
			dropListener.dragOver(over);
			result[2] = Integer.valueOf(over.detail);
			dragListener.dragFinished(drag);
		});

		assertAll(() -> assertTrue(((Boolean)result[0]).booleanValue(), "an element of an absolute form can be dragged"),
			() -> assertInstanceOf(IPersist[].class, result[1]), () -> assertEquals(field.getUUID(), ((IPersist[])result[1])[0].getUUID()),
			() -> assertEquals(Integer.valueOf(DND.DROP_NONE), result[2], "dropping on another element of an absolute form is not allowed"));
	}
}
