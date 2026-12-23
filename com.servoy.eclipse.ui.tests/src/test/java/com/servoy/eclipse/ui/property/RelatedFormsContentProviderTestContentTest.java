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
package com.servoy.eclipse.ui.property;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.elements.ElementFactory.RelatedForm;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IDataSourceManager;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.ui.Messages;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Solution;

/**
 * SVY-21490: the form picker of tab panels and form components
 * ({@link RelatedFormsContentProvider}) offers test forms only when the form
 * being edited is a test form itself.
 */
class RelatedFormsContentProviderTestContentTest {
	private MockedStatic<ServoyModelFinder> finder;
	private final FlattenedSolution flattenedSolution = mock(FlattenedSolution.class);
	private Form productionForm;
	private Form testForm;

	@BeforeEach
	void setUp() {
		IServoyModel model = mock(IServoyModel.class);
		doReturn(mock(IDataSourceManager.class)).when(model).getDataSourceManager();
		finder = mockStatic(ServoyModelFinder.class);
		finder.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		doReturn(mock(Solution.class)).when(flattenedSolution).getSolution();
		productionForm = form("pf", false);
		testForm = form("tf", true);
	}

	@AfterEach
	void tearDown() {
		finder.close();
	}

	/** a form without table, so it is listed under "no table" */
	private Form form(String name, boolean test) {
		Form form = mock(Form.class);
		doReturn(name).when(form).getName();
		doReturn(Boolean.FALSE).when(form).isFormComponent();
		if (test)
			doReturn(Boolean.TRUE).when(form).getRuntimeProperty(Form.TEST_FORM);
		return form;
	}

	/** the forms the provider lists for a root form, under the "no table" node */
	private List<Form> offeredForms(Form rootForm) {
		doAnswer(invocation -> List.of(rootForm, productionForm, testForm).iterator()).when(flattenedSolution)
				.getForms(true);
		Object[] children = new RelatedFormsContentProvider(rootForm, flattenedSolution)
				.getChildren(Messages.LabelNoTable);
		return Arrays.stream(children).map(child -> ((RelatedForm) child).form).toList();
	}

	@Test
	@DisplayName("a production form is offered production forms only, a test form also test forms")
	void testFormsOnlyForTestContext() {
		Form productionRoot = form("root", false);
		Form testRoot = form("troot", true);

		assertAll(() -> assertEquals(List.of(productionForm), offeredForms(productionRoot)),
				() -> assertEquals(List.of(productionForm, testForm), offeredForms(testRoot)));
	}
}
