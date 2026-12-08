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

package com.servoy.eclipse.designer.tests.plainjunit.property;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;

import org.eclipse.ui.views.properties.IPropertySource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.property.DesignerPropertyAdapterFactory;
import com.servoy.eclipse.designer.property.FormElementGroupPropertySource;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.editors.PersistEditor;
import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.property.DimensionPropertySource;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.property.PointPropertySource;
import com.servoy.eclipse.ui.property.RetargetToEditorPersistProperties;
import com.servoy.eclipse.ui.property.SavingPersistPropertySource;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * {@link DesignerPropertyAdapterFactory}: what the properties view and the designer get when they adapt an object. A size and a point get their
 * own property sources; a persist adapts to its editing version of the persist; an editor adapts to the property source of its form, which is not
 * retargeted to an editor; a persist elsewhere is retargeted to the editor that handles it; and an object whose project is not found adapts to
 * nothing. The persists and specs are real; the developer model is a mock behind the factory's model seam.
 */
class DesignerPropertyAdapterFactoryTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Solution solution;
	private Form form;
	private WebComponent button;
	private ServoyProject project;
	private IDeveloperServoyModel model;
	private DesignerPropertyAdapterFactory factory;

	@BeforeAll
	static void loadSpecs()
	{
		DesignerTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void unloadSpecs()
	{
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		button = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		project = mock(ServoyProject.class);
		when(project.getEditingSolution()).thenReturn(solution);
		when(project.getSolution()).thenReturn(solution);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		model = mock(IDeveloperServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		factory = new DesignerPropertyAdapterFactory()
		{
			@Override
			protected IDeveloperServoyModel getServoyModel()
			{
				return model;
			}
		};
	}

	@Test
	@DisplayName("a size and a point adapt to their own property sources")
	void sizeAndPoint()
	{
		assertAll(() -> assertInstanceOf(DimensionPropertySource.class, factory.getAdapter(new Dimension(1, 2), IPropertySource.class)),
			() -> assertInstanceOf(PointPropertySource.class, factory.getAdapter(new Point(1, 2), IPropertySource.class)),
			() -> assertNull(factory.getAdapter(new Point(1, 2), IPersist.class)));
	}

	@Test
	@DisplayName("a persist adapts to its persist in the editing solution, also when it comes with a context")
	void persistAdapter()
	{
		assertAll(() -> assertSame(button, factory.getAdapter(button, IPersist.class)),
			() -> assertSame(button, factory.getAdapter(PersistContext.create(button, form), IPersist.class)));
	}

	@Test
	@DisplayName("an editor adapts to the persist of its form")
	void editorAdapter()
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);

		assertSame(form, factory.getAdapter(editor, IPersist.class));
	}

	@Test
	@DisplayName("a persist outside an editor adapts to a property source retargeted to the editor; one with a context is not retargeted")
	void propertySources()
	{
		Object retargeted = factory.getAdapter(button, IPropertySource.class);
		Object plain = factory.getAdapter(PersistContext.create(button, form), IPropertySource.class);

		assertAll(() -> assertInstanceOf(RetargetToEditorPersistProperties.class, retargeted),
			() -> assertInstanceOf(com.servoy.eclipse.ui.property.WebComponentPropertySource.class, plain));
	}

	@Test
	@DisplayName("a persist whose project is not found adapts to nothing")
	void unknownProject()
	{
		when(model.getServoyProject("sol")).thenReturn(null);

		assertAll(() -> assertNull(factory.getAdapter(button, IPersist.class)), () -> assertNull(factory.getAdapter(button, IPropertySource.class)));
	}

	private SimpleUserNode node(Object realObject, Form nodeForm)
	{
		SimpleUserNode node = mock(SimpleUserNode.class);
		when(node.isEnabled()).thenReturn(true);
		when(node.getRealObject()).thenReturn(realObject);
		when(node.getForm()).thenReturn(nodeForm);
		return node;
	}

	@Test
	@DisplayName("a solution explorer node of a project adapts to the solution, saved straight through; a form node is retargeted to the editor")
	void userNodes()
	{
		Object projectProperties = factory.getAdapter(node(project, null), IPropertySource.class);
		Object formProperties = factory.getAdapter(node(form, null), IPropertySource.class);

		assertAll(() -> assertInstanceOf(SavingPersistPropertySource.class, projectProperties),
			() -> assertInstanceOf(RetargetToEditorPersistProperties.class, formProperties), () -> assertSame(solution, factory.getAdapter(node(project, null), IPersist.class)),
			() -> assertSame(form, factory.getAdapter(node(new Object[] { form }, null), IPersist.class)));
	}

	@Test
	@DisplayName("a script element, a disabled node and a node of something that is no persist: saved straight through, nothing, nothing")
	void userNodeKinds() throws Exception
	{
		ScriptMethod method = form.createNewScriptMethod(VALIDATOR, "doIt");
		SimpleUserNode disabled = node(form, null);
		when(disabled.isEnabled()).thenReturn(false);

		assertAll(() -> assertInstanceOf(SavingPersistPropertySource.class, factory.getAdapter(node(method, form), IPropertySource.class)),
			() -> assertNull(factory.getAdapter(disabled, IPersist.class)), () -> assertNull(factory.getAdapter(node("text", null), IPersist.class)));
	}

	@Test
	@DisplayName("a group adapts to a property source of its editing version, and from a node to the group itself in the editing solution")
	void groups() throws Exception
	{
		button.setGroupID("group_1");
		FormElementGroup group = new FormElementGroup("group_1", DesignerTestSolution.flattened(solution), form);
		SimpleUserNode groupNode = node(group, null);
		SimpleUserNode formNode = node(form, null);
		when(groupNode.getAncestorOfType(Form.class)).thenReturn(formNode);

		Object direct = factory.getAdapter(group, IPropertySource.class);
		Object fromNode = factory.getAdapter(groupNode, IPropertySource.class);
		Object editingGroup = factory.getAdapter(groupNode, FormElementGroup.class);

		assertAll(() -> assertInstanceOf(FormElementGroupPropertySource.class, direct), () -> assertInstanceOf(RetargetToEditorPersistProperties.class, fromNode),
			() -> assertEquals("group_1", ((FormElementGroup)editingGroup).getGroupID()), () -> assertSame(form, ((FormElementGroup)editingGroup).getParent()));
	}

	@Test
	@DisplayName("a persist editor adapts to the properties of its persist, not retargeted")
	void persistEditor()
	{
		PersistEditor editor = mock(PersistEditor.class);
		when(editor.getPersist()).thenReturn(form);

		assertAll(() -> assertSame(form, factory.getAdapter(editor, IPersist.class)),
			() -> assertInstanceOf(com.servoy.eclipse.ui.property.PersistPropertySource.class, factory.getAdapter(editor, IPropertySource.class)));
	}

	@Test
	@DisplayName("a layout container adapts to the property source of its layout specification")
	void layoutContainer() throws Exception
	{
		LayoutContainer row = form.createNewLayoutContainer();
		row.setPackageName(DesignerTestSolution.PACKAGE);
		row.setSpecName(DesignerTestSolution.ROW);

		assertInstanceOf(com.servoy.eclipse.ui.property.WebComponentPropertySource.class, factory.getAdapter(PersistContext.create(row, form), IPropertySource.class));
	}

	@Test
	@DisplayName("a context in another project that is not found adapts to nothing")
	void unknownContextProject()
	{
		Solution other = mock(Solution.class);
		when(other.getRootObject()).thenReturn(other);
		when(other.getName()).thenReturn("other");
		Form foreign = mock(Form.class);
		when(foreign.getRootObject()).thenReturn(other);

		assertNull(factory.getAdapter(PersistContext.create(button, foreign), IPersist.class));
	}

	@Test
	@DisplayName("the factory lists the types it adapts to")
	void adapterList()
	{
		assertEquals(5, factory.getAdapterList().length);
	}
}
