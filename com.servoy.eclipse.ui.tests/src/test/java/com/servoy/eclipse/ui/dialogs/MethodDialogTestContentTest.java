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
package com.servoy.eclipse.ui.dialogs;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.eclipse.ui.Activator;
import com.servoy.eclipse.ui.dialogs.MethodDialog.MethodTreeContentProvider;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.eclipse.ui.util.ScopeWithContext;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IRootObject;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

/**
 * SVY-21490: the method dialog only offers test content when the persist being
 * edited is test content. For a production form the test scopes (and so their
 * methods) and the test super forms are left out of the tree; for a test form
 * they are shown. The solution, forms and the flattened solution are mocks;
 * {@link ModelUtils#getEditingFlattenedSolution} and the UI activator (images
 * of the dialog) are static mocks.
 */
class MethodDialogTestContentTest {
	private MockedStatic<Activator> uiActivator;
	private MockedStatic<ModelUtils> modelUtils;
	private final Solution solution = mock(Solution.class);
	private final FlattenedSolution flattened = mock(FlattenedSolution.class);

	@BeforeEach
	void setUp() {
		// the dialog loads its images in static fields; without a workbench there are
		// none
		Activator activator = mock(Activator.class);
		uiActivator = mockStatic(Activator.class);
		uiActivator.when(Activator::getDefault).thenReturn(activator);
		doReturn(null).when(activator).loadImageFromBundle(anyString());

		doReturn("sol").when(solution).getName();
		doReturn(new String[] { "mytests" }).when(solution).getRuntimeProperty(Solution.TEST_SCOPE_NAMES);
		doReturn(List.of(new Pair<String, IRootObject>("globals", solution),
				new Pair<String, IRootObject>("mytests", solution))).when(flattened).getScopes();
		doReturn(new Solution[0]).when(flattened).getModules();
		modelUtils = mockStatic(ModelUtils.class);
		modelUtils.when(() -> ModelUtils.getEditingFlattenedSolution(org.mockito.ArgumentMatchers.any()))
				.thenReturn(flattened);
	}

	@AfterEach
	void tearDown() {
		modelUtils.close();
		uiActivator.close();
	}

	private Form form(String name, boolean test, Form superForm) {
		Form form = mock(Form.class);
		doReturn(name).when(form).getName();
		if (test)
			doReturn(Boolean.TRUE).when(form).getRuntimeProperty(Form.TEST_FORM);
		doReturn(solution).when(form).getAncestor(IRepository.SOLUTIONS);
		doReturn(form).when(form).getAncestor(IRepository.FORMS);
		doReturn(superForm).when(form).getExtendsForm();
		doReturn(Collections.emptyIterator()).when(form).getScriptMethods(anyBoolean());
		return form;
	}

	private static List<String> scopeNames(Object[] children) {
		return Arrays.stream(children).map(child -> ((ScopeWithContext) child).getName()).toList();
	}

	private static List<String> formNames(Object[] children) {
		return Arrays.stream(children).map(child -> ((Form) child).getName()).toList();
	}

	@Nested
	@DisplayName("scope methods")
	class Scopes {
		@Test
		@DisplayName("for a production form the test scope is not offered, neither under Scope methods nor under the solution node")
		void productionContextHidesTestScopes() {
			MethodTreeContentProvider provider = new MethodTreeContentProvider(
					PersistContext.create(form("pf", false, null)));

			assertAll(
					() -> assertEquals(List.of("globals"),
							scopeNames(provider.getChildren(MethodDialog.SCOPE_METHODS))),
					() -> assertEquals(List.of("globals"), scopeNames(provider.getChildren(solution))));
		}

		@Test
		@DisplayName("for a test form the test scope is offered next to the production scopes")
		void testContextShowsTestScopes() {
			MethodTreeContentProvider provider = new MethodTreeContentProvider(
					PersistContext.create(form("tf", true, null)));

			assertAll(
					() -> assertEquals(List.of("globals", "mytests"),
							scopeNames(provider.getChildren(MethodDialog.SCOPE_METHODS))),
					() -> assertEquals(List.of("globals", "mytests"), scopeNames(provider.getChildren(solution))));
		}
	}

	@Nested
	@DisplayName("form methods")
	class SuperForms {
		@Test
		@DisplayName("for a production form a test super form is left out of the form hierarchy, a production super form stays")
		void productionContextHidesTestSuperForm() {
			Form testBase = form("testBase", true, null);
			Form mid = form("mid", false, testBase);
			MethodTreeContentProvider provider = new MethodTreeContentProvider(
					PersistContext.create(form("pf", false, mid)));

			assertEquals(List.of("mid"), formNames(provider.getChildren(MethodDialog.FORM_METHODS)));
		}

		@Test
		@DisplayName("for a test form the test super form is in the form hierarchy")
		void testContextShowsTestSuperForm() {
			Form testBase = form("testBase", true, null);
			MethodTreeContentProvider provider = new MethodTreeContentProvider(
					PersistContext.create(form("tf", true, testBase)));

			assertEquals(List.of("testBase"), formNames(provider.getChildren(MethodDialog.FORM_METHODS)));
		}
	}
}
