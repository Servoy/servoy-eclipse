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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb.menu;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.menu.HasSuperFormPropertyTester;
import com.servoy.eclipse.designer.editor.rfb.menu.HasWizardPropertiesPropertyTester;
import com.servoy.eclipse.designer.editor.rfb.menu.IsAbsoluteFormPropertyTester;
import com.servoy.eclipse.designer.editor.rfb.menu.IsContainerPropertyTester;
import com.servoy.eclipse.designer.editor.rfb.menu.IsMovablePropertyTester;
import com.servoy.eclipse.designer.outline.FormOutlineContentProvider;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.designer.util.DesignerUtil;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;

/**
 * The property testers that decide which context menu entries the form editor and the outline show: whether the selection is a container that
 * takes children, whether it can be moved, whether a component has more than one wizard property, and whether the active form extends
 * another one or is absolute. The forms and components are real and so are their specs; the active editor is a mock.
 */
class MenuPropertyTestersTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<DesignerUtil> designerStatic;
	private Solution solution;
	private Form form;
	private BaseVisualFormEditor editor;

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
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		designerStatic = Mockito.mockStatic(DesignerUtil.class);
		designerStatic.when(DesignerUtil::getActiveEditor).thenReturn(editor);
	}

	@AfterEach
	void tearDown()
	{
		designerStatic.close();
		finderStatic.close();
	}

	private static boolean test(org.eclipse.core.expressions.PropertyTester tester, Object receiver, Object... args)
	{
		return tester.test(receiver, "property", args, null);
	}

	@Test
	@DisplayName("a layout container and a component with a droppable property are containers; a plain component and a css position container for add are not")
	void isContainer() throws Exception
	{
		LayoutContainer row = form.createNewLayoutContainer();
		LayoutContainer cssContainer = form.createNewLayoutContainer();
		cssContainer.setSpecName("csspositioncontainer");
		WebComponent panel = form.createNewWebComponent("panel1", DesignerTestSolution.TABPANEL);
		WebComponent button = form.createNewWebComponent("button1", DesignerTestSolution.BUTTON);
		IsContainerPropertyTester tester = new IsContainerPropertyTester();

		assertAll(() -> assertTrue(test(tester, PersistContext.create(row, form))), () -> assertTrue(test(tester, row)),
			() -> assertTrue(test(tester, PersistContext.create(panel, form))), () -> assertFalse(test(tester, PersistContext.create(button, form))),
			() -> assertFalse(test(tester, PersistContext.create(cssContainer, form), "add")),
			() -> assertTrue(test(tester, PersistContext.create(cssContainer, form), "move")), () -> assertFalse(test(tester, "something else")));
	}

	@Test
	@DisplayName("the elements node of the outline takes children only in a responsive form")
	void elementsNode()
	{
		IsContainerPropertyTester tester = new IsContainerPropertyTester();
		boolean absolute = test(tester, FormOutlineContentProvider.ELEMENTS);
		form.setResponsiveLayout(true);

		assertAll(() -> assertFalse(absolute), () -> assertTrue(test(tester, FormOutlineContentProvider.ELEMENTS)));
	}

	@Test
	@DisplayName("an element of a responsive form is movable when its parent has another child; one in an absolute form or alone is not")
	void isMovable() throws Exception
	{
		IsMovablePropertyTester tester = new IsMovablePropertyTester();
		LayoutContainer absoluteChild = form.createNewLayoutContainer();
		boolean inAbsolute = test(tester, absoluteChild);
		form.setResponsiveLayout(true);
		LayoutContainer row = form.createNewLayoutContainer();
		LayoutContainer onlyChild = row.createNewLayoutContainer();
		boolean alone = test(tester, PersistContext.create(onlyChild, form));
		row.createNewLayoutContainer();

		assertAll(() -> assertFalse(inAbsolute), () -> assertFalse(alone), () -> assertTrue(test(tester, PersistContext.create(onlyChild, form))),
			() -> assertTrue(test(tester, row)), () -> assertFalse(test(tester, "something else")));
	}

	@Test
	@DisplayName("a component has wizard properties when more than one of its properties is shown in the autoshow wizard")
	void hasWizardProperties() throws Exception
	{
		HasWizardPropertiesPropertyTester tester = new HasWizardPropertiesPropertyTester();
		WebComponent table = form.createNewWebComponent("table1", DesignerTestSolution.TABLE);
		WebComponent panel = form.createNewWebComponent("panel1", DesignerTestSolution.TABPANEL);

		assertAll(() -> assertTrue(test(tester, PersistContext.create(table, form))), () -> assertFalse(test(tester, PersistContext.create(panel, form))),
			() -> assertFalse(test(tester, PersistContext.create(form.createNewLayoutContainer(), form))), () -> assertFalse(test(tester, table)));
	}

	@Test
	@DisplayName("the active form has a super form when it extends one, and is absolute until it is responsive; without an editor both are false")
	void activeForm() throws Exception
	{
		HasSuperFormPropertyTester superForm = new HasSuperFormPropertyTester();
		IsAbsoluteFormPropertyTester absolute = new IsAbsoluteFormPropertyTester();
		boolean noSuper = test(superForm, null);
		boolean wasAbsolute = test(absolute, null);
		form.setExtendsID(solution.createNewForm(VALIDATOR, null, "base", null, false, new Dimension(300, 200)).getUUID().toString());
		form.setResponsiveLayout(true);
		boolean hasSuper = test(superForm, null);
		boolean isAbsolute = test(absolute, null);
		designerStatic.when(DesignerUtil::getActiveEditor).thenReturn(null);

		assertAll(() -> assertFalse(noSuper), () -> assertTrue(wasAbsolute), () -> assertTrue(hasSuper), () -> assertFalse(isAbsolute),
			() -> assertFalse(test(superForm, null)), () -> assertFalse(test(absolute, null)));
	}
}
