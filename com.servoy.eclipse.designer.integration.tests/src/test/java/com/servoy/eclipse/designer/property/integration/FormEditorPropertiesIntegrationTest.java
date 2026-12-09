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

package com.servoy.eclipse.designer.property.integration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Point;

import org.eclipse.core.runtime.Platform;
import org.eclipse.ui.views.properties.IPropertyDescriptor;
import org.eclipse.ui.views.properties.IPropertySource;
import org.eclipse.ui.views.properties.IPropertySourceProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.designer.editor.VisualFormEditor;
import com.servoy.eclipse.designer.editor.integration.AbstractFormEditorIntegrationTest;
import com.servoy.eclipse.designer.property.UndoablePropertySource;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.property.RetargetToEditorPersistProperties;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.StaticContentSpecLoader;

/**
 * The properties view of the form editor, on a real form and element of the active solution: the adapter factory of the designer that the platform
 * registers gives an element its property source, retargeted to the editor when the element comes without a form context; the property source
 * provider of an open editor gives an undoable source, so that a value set in the properties view goes on the command stack of the editor (dirty,
 * undo puts the old value back, redo the new one) and a reset is undoable too. The descriptors of the element are those of the property view.
 */
@DisplayName("properties view of the form editor")
public class FormEditorPropertiesIntegrationTest extends AbstractFormEditorIntegrationTest
{
	private static final String TEST_SOLUTION = "test_svy21831_properties";
	private static final String TEXT = StaticContentSpecLoader.PROPERTY_TEXT.getPropertyName();

	private VisualFormEditor editor;
	private Form form;
	private GraphicalComponent label;

	public FormEditorPropertiesIntegrationTest()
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
		Form saved = newForm("svy21831_props");
		GraphicalComponent l = saved.createNewGraphicalComponent(new Point(20, 20));
		l.setName("props_label");
		l.setText("before");
		save(saved);
		editor = openFormEditor(saved);
		form = editor.getForm();
		label = (GraphicalComponent)form.getChild(l.getUUID());
	}

	@AfterEach
	public void tearDown() throws Throwable
	{
		closeWithoutSaving(editor);
		editor = null;
	}

	private IPropertySource editorSource() throws Throwable
	{
		IPropertySource[] source = new IPropertySource[1];
		runOnDisplayThread(() -> {
			IPropertySourceProvider provider = editor.getAdapter(IPropertySourceProvider.class);
			source[0] = provider.getPropertySource(PersistContext.create(label, form));
		});
		return source[0];
	}

	@Test
	@DisplayName("the platform gives an element of the form a property source with its descriptors; without a form context it is retargeted to the editor")
	public void adapterFactory() throws Throwable
	{
		IPropertySource[] sources = new IPropertySource[2];
		IPersist[] persist = new IPersist[1];
		runOnDisplayThread(() -> {
			sources[0] = Platform.getAdapterManager().getAdapter(PersistContext.create(label, form), IPropertySource.class);
			sources[1] = Platform.getAdapterManager().getAdapter(label, IPropertySource.class);
			persist[0] = Platform.getAdapterManager().getAdapter(label, IPersist.class);
		});
		IPropertyDescriptor[] descriptors = sources[0].getPropertyDescriptors();

		assertAll(() -> assertNotNull(sources[0]), () -> assertInstanceOf(RetargetToEditorPersistProperties.class, sources[1]),
			() -> assertEquals(label.getUUID(), persist[0].getUUID()), () -> assertTrue(descriptors.length > 5, "a label has many properties"),
			() -> assertTrue(java.util.Arrays.stream(descriptors).anyMatch(d -> TEXT.equals(d.getId())), "the text is one of them"),
			() -> assertEquals("before", sources[0].getPropertyValue(TEXT)));
	}

	@Test
	@DisplayName("the property source of the open editor is undoable: a new value goes on the command stack, undo and redo change it back and forth")
	public void undoableValue() throws Throwable
	{
		IPropertySource source = editorSource();

		runOnDisplayThread(() -> source.setPropertyValue(TEXT, "after"));
		String afterSet = label.getText();
		boolean dirty = editor.isDirty();
		runOnDisplayThread(() -> editor.getCommandStack().undo());
		String afterUndo = label.getText();
		runOnDisplayThread(() -> editor.getCommandStack().redo());

		assertAll(() -> assertInstanceOf(UndoablePropertySource.class, source), () -> assertEquals("after", afterSet), () -> assertTrue(dirty),
			() -> assertEquals("before", afterUndo), () -> assertEquals("after", label.getText()));
	}

	@Test
	@DisplayName("a reset of a property through the editor is undoable too")
	public void undoableReset() throws Throwable
	{
		IPropertySource source = editorSource();

		boolean setBefore = source.isPropertySet(TEXT);
		runOnDisplayThread(() -> source.resetPropertyValue(TEXT));
		boolean setAfterReset = source.isPropertySet(TEXT);
		runOnDisplayThread(() -> editor.getCommandStack().undo());

		assertAll(() -> assertTrue(setBefore), () -> assertFalse(setAfterReset), () -> assertEquals("before", label.getText()));
	}
}
