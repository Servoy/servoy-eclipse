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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import org.eclipse.core.resources.IProject;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.node.SimpleUserNode;
import com.servoy.eclipse.ui.node.UserNodeType;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

/**
 * SVY-21490: the Solution Explorer actions that create or move scopes and forms
 * treat test content apart: "Create test scope" is offered on the Tests and
 * test Scopes nodes only, and test scopes and test forms cannot be moved to a
 * module.
 */
class TestContentActionsEnablementTest {
	private MockedStatic<Activator> uiActivator;
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final Solution solution = mock(Solution.class);
	private SimpleUserNode projectNode;

	@BeforeEach
	void setUp() {
		// the actions load their icon in the constructor; without a workbench there is
		// none
		uiActivator = mockStatic(Activator.class, CALLS_REAL_METHODS);
		uiActivator.when(() -> Activator.loadImageDescriptorFromBundle(anyString())).thenReturn(null);
		ServoyModelManager.setModelForTests(model);

		doReturn("sol").when(solution).getName();
		doReturn(new String[] { "mytests" }).when(solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
		ServoyProject active = project("sol");
		doReturn(new ServoyProject[] { active, project("mod") }).when(model).getModulesOfActiveProject();
		projectNode = new SimpleUserNode("sol", UserNodeType.SOLUTION, active, null);
	}

	@AfterEach
	void tearDown() {
		ServoyModelManager.setModelForTests(null);
		uiActivator.close();
	}

	private static ServoyProject project(String name) {
		ServoyProject project = mock(ServoyProject.class);
		IProject eclipseProject = mock(IProject.class);
		doReturn(name).when(eclipseProject).getName();
		doReturn(eclipseProject).when(project).getProject();
		return project;
	}

	private SimpleUserNode child(String name, UserNodeType type, Object realObject) {
		SimpleUserNode node = new SimpleUserNode(name, type, realObject, null);
		node.parent = projectNode;
		return node;
	}

	private static boolean enabledFor(Action action, SimpleUserNode... selected) {
		((ISelectionChangedListener) action).selectionChanged(
				new SelectionChangedEvent(mock(ISelectionProvider.class), new StructuredSelection(selected)));
		return action.isEnabled();
	}

	@Nested
	class CreateScope {
		@ParameterizedTest
		@EnumSource(value = UserNodeType.class, names = { "TESTS", "TEST_SCOPES" })
		@DisplayName("Create test scope is enabled on the Tests node and on the test Scopes node")
		void testModeOnTestNodes(UserNodeType type) {
			assertTrue(enabledFor(new NewScopeAction(null, true), child("Tests", type, solution)));
		}

		@ParameterizedTest
		@EnumSource(value = UserNodeType.class, names = { "SCOPES_ITEM", "SCOPES_ITEM_CALCULATION_MODE", "TEST_FORMS",
				"SOLUTION" })
		@DisplayName("Create test scope is disabled on the production Scopes nodes and on other nodes")
		void testModeNotOnOtherNodes(UserNodeType type) {
			assertFalse(enabledFor(new NewScopeAction(null, true), child("node", type, solution)));
		}

		@Test
		@DisplayName("Create new scope stays on the production Scopes node only, not on the Tests nodes")
		void productionMode() {
			NewScopeAction action = new NewScopeAction(null);
			assertAll(() -> assertTrue(enabledFor(action, child("Scopes", UserNodeType.SCOPES_ITEM, solution))),
					() -> assertFalse(enabledFor(action, child("Tests", UserNodeType.TESTS, solution))),
					() -> assertFalse(enabledFor(action, child("Scopes", UserNodeType.TEST_SCOPES, solution))));
		}

		@Test
		@DisplayName("Create test scope needs exactly one selected node")
		void multipleSelection() {
			assertFalse(enabledFor(new NewScopeAction(null, true), child("Tests", UserNodeType.TESTS, solution),
					child("Scopes", UserNodeType.TEST_SCOPES, solution)));
		}
	}

	@Nested
	class NewForm {
		@BeforeEach
		void activeProject() {
			ServoyProject active = project("sol");
			doReturn(active).when(model).getActiveProject();
		}

		@ParameterizedTest
		@EnumSource(value = UserNodeType.class, names = { "TESTS", "TEST_FORMS" })
		@DisplayName("Create test form is enabled on the Tests node and on the test Forms node")
		void testModeOnTestNodes(UserNodeType type) {
			assertTrue(enabledFor(new OpenNewFormWizardAction(false, false, true), child("Tests", type, solution)));
		}

		@ParameterizedTest
		@EnumSource(value = UserNodeType.class, names = { "FORMS", "TEST_SCOPES", "SOLUTION" })
		@DisplayName("Create test form is disabled on the production Forms node, on the test Scopes node and on other nodes")
		void testModeNotOnOtherNodes(UserNodeType type) {
			assertFalse(enabledFor(new OpenNewFormWizardAction(false, false, true), child("node", type, solution)));
		}

		@Test
		@DisplayName("Create test form needs exactly one selected node")
		void multipleSelection() {
			assertFalse(enabledFor(new OpenNewFormWizardAction(false, false, true),
					child("Tests", UserNodeType.TESTS, solution), child("Forms", UserNodeType.TEST_FORMS, solution)));
		}

		@Test
		@DisplayName("Create new form stays on the production Forms node, not on the Tests nodes")
		void productionMode() {
			OpenNewFormWizardAction action = new OpenNewFormWizardAction(false, false);
			assertAll(() -> assertTrue(enabledFor(action, child("Forms", UserNodeType.FORMS, solution))),
					() -> assertFalse(enabledFor(action, child("Tests", UserNodeType.TESTS, solution))),
					() -> assertFalse(enabledFor(action, child("Forms", UserNodeType.TEST_FORMS, solution))));
		}
	}

	@Nested
	class MoveScope {
		@Test
		@DisplayName("a production scope can be moved to a module, a test scope cannot")
		void testScopeIsNotMoved() {
			MoveScopeAction action = new MoveScopeAction(null);
			assertAll(
					() -> assertTrue(enabledFor(action,
							child("utils", UserNodeType.GLOBALS_ITEM, new Pair<>(solution, "utils")))),
					() -> assertFalse(enabledFor(action,
							child("mytests", UserNodeType.GLOBALS_ITEM, new Pair<>(solution, "mytests")))));
		}
	}

	@Nested
	class MovePersist {
		private Form form(boolean test) {
			Form form = mock(Form.class);
			doReturn(Boolean.FALSE).when(form).isFormComponent();
			if (test)
				doReturn(Boolean.TRUE).when(form).getRuntimeProperty(Form.TEST_FORM);
			return form;
		}

		@Test
		@DisplayName("a production form can be moved to a module, a test form cannot, also not together with a production form")
		void testFormIsNotMoved() {
			MovePersistAction action = new MovePersistAction(null);
			SimpleUserNode production = child("pf", UserNodeType.FORM, form(false));
			SimpleUserNode test = child("tf", UserNodeType.FORM, form(true));

			assertAll(() -> assertTrue(enabledFor(action, production)), () -> assertFalse(enabledFor(action, test)),
					() -> assertFalse(enabledFor(action, production, test)));
		}

		@Test
		@DisplayName("without a module to move to, a production form cannot be moved either")
		void noModules() {
			doReturn(new ServoyProject[] { project("sol") }).when(model).getModulesOfActiveProject();
			assertFalse(enabledFor(new MovePersistAction(null), child("pf", UserNodeType.FORM, form(false))));
		}
	}
}
