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
package com.servoy.eclipse.ui.views.solutionexplorer.actions;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.dnd.FormElementDragData.PersistDragData;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.node.UserNodeType;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.util.UUID;

/**
 * SVY-21490: pasting forms in the Solution Explorer keeps test and production
 * forms apart: a test form is only pasted onto the test Forms node (or a test
 * form), a production form only onto the production Forms node (or a production
 * form). The source forms are found through a mocked
 * {@link ServoyProject#getEditingPersist}; the workbench that the constructor
 * asks for the paste icon is a mock.
 */
class PasteActionTestFormsTest {
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final ServoyProject project = mock(ServoyProject.class);
	private MockedStatic<PlatformUI> platformUI;
	private PasteAction action;
	private Form productionForm;
	private Form testForm;

	@BeforeEach
	void setUp() {
		IWorkbench workbench = mock(IWorkbench.class);
		doReturn(mock(ISharedImages.class)).when(workbench).getSharedImages();
		platformUI = mockStatic(PlatformUI.class);
		platformUI.when(PlatformUI::getWorkbench).thenReturn(workbench);
		ServoyModelManager.setModelForTests(model);
		doReturn(project).when(model).getServoyProject("sol");

		productionForm = form(false);
		testForm = form(true);
		action = new PasteAction(null);
	}

	@AfterEach
	void tearDown() {
		ServoyModelManager.setModelForTests(null);
		platformUI.close();
	}

	private Form form(boolean test) {
		Form form = mock(Form.class);
		if (test)
			doReturn(Boolean.TRUE).when(form).getRuntimeProperty(Form.TEST_FORM);
		UUID uuid = UUID.randomUUID();
		doReturn(uuid).when(form).getUUID();
		doReturn(form).when(project).getEditingPersist(uuid);
		return form;
	}

	private static Object[] copied(Form form) {
		return new Object[] { new PersistDragData("sol", form.getUUID(), IRepository.FORMS, 0, 0, 0) };
	}

	private static SimpleUserNode node(UserNodeType type, Object realObject) {
		return new SimpleUserNode("node", type, realObject, null);
	}

	@Test
	@DisplayName("a test form can be pasted onto the test Forms node, not onto the production Forms node")
	void testForm() {
		assertAll(
				() -> assertTrue(action.isValidFormsPaste(node(UserNodeType.TEST_FORMS, null), copied(testForm)),
						"test form -> TEST_FORMS"),
				() -> assertFalse(action.isValidFormsPaste(node(UserNodeType.FORMS, null), copied(testForm)),
						"test form -> FORMS"));
	}

	@Test
	@DisplayName("a production form can be pasted onto the production Forms node, not onto a test form")
	void productionForm() {
		assertAll(
				() -> assertTrue(action.isValidFormsPaste(node(UserNodeType.FORMS, null), copied(productionForm)),
						"production form -> FORMS"),
				() -> assertFalse(action.isValidFormsPaste(node(UserNodeType.FORM, testForm), copied(productionForm)),
						"production form -> test form"));
	}
}
