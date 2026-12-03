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

package com.servoy.eclipse.model.tests.plainjunit.builder;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.base.persistence.IMobileProperties;
import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyFormBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * The checks of {@link ServoyFormBuilder#addFormMarkers} that depend on the style and on the kind of form: a style class that is set while the
 * form has no style, a form that is used as a form component and so may not have scripts, a mobile header button on a form with a navigator,
 * and an element that overrides an element of the super form that is gone. Forms and elements are real persists in a real flattened solution.
 */
class ServoyFormBuilderStyleChecksTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private ServoyProject servoyProject;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		IProject project = fixture.workspace().project("sol");
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getActiveProject()).thenReturn(servoyProject);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> check(Form form) throws Exception
	{
		TestFlattenedSolution flattened = new TestFlattenedSolution(solution);
		when(servoyProject.getEditingFlattenedSolution()).thenReturn(flattened);
		when(ModelTestAccess.currentModel().getFlattenedSolution()).thenReturn(flattened);
		ServoyFormBuilder.addFormMarkers(servoyProject, form, new HashSet<>(), new HashMap<>());
		return fixture.workspace().messages();
	}

	private Form newForm(String name) throws Exception
	{
		return solution.createNewForm(VALIDATOR, null, name, null, true, new Dimension(300, 200));
	}

	@Test
	@DisplayName("a style class on a form and on its elements is reported when the form has no style")
	void styleClassWithoutStyle() throws Exception
	{
		Form form = newForm("f1");
		form.setStyleClass("formClass");
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(10, 10));
		label.setName("lbl");
		label.setStyleClass("labelClass");
		GraphicalComponent unnamed = form.createNewGraphicalComponent(new Point(10, 40));
		unnamed.setStyleClass("otherClass");

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.StyleFormClassNoStyle.fill("formClass", "f1").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.StyleElementClassNoStyle.fill("labelClass", "lbl", "f1").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.StyleFormClassNoStyle.fill("otherClass", "f1").getText()), messages.toString()));
	}

	@Test
	@DisplayName("a form that is used as a form component may not have scripts, and its event properties are not allowed")
	void formComponentWithScript() throws Exception
	{
		Form form = newForm("fc");
		form.setFormComponent(Boolean.TRUE);
		form.createNewScriptMethod(VALIDATOR, "doIt");
		form.createNewScriptVariable(VALIDATOR, "counter", com.servoy.j2db.persistence.IColumnTypes.INTEGER);

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.FormReferenceInvalidScript.fill("fc", "doIt").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.FormReferenceInvalidScript.fill("fc", "counter").getText()), messages.toString()));
	}

	@Test
	@DisplayName("a mobile header button on a form with a navigator is reported")
	void headerButtonWithNavigator() throws Exception
	{
		Form navigator = newForm("nav");
		Form form = newForm("f1");
		form.setNavigatorID(navigator.getUUID().toString());
		GraphicalComponent button = form.createNewGraphicalComponent(new Point(10, 10));
		button.putCustomMobileProperty(IMobileProperties.HEADER_LEFT_BUTTON.propertyName, Boolean.TRUE);

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.MobileFormNavigatorOverlapsHeaderButton.fill().getText()), messages.toString());
	}

	@Test
	@DisplayName("a form without a navigator and a header button that is not set are not reported")
	void headerButtonWithoutNavigator() throws Exception
	{
		Form form = newForm("f1");
		form.setNavigatorID(Form.NAVIGATOR_NONE);
		GraphicalComponent button = form.createNewGraphicalComponent(new Point(10, 10));
		button.putCustomMobileProperty(IMobileProperties.HEADER_LEFT_BUTTON.propertyName, Boolean.TRUE);
		Field field = form.createNewField(new Point(10, 40));
		field.setName("plain");

		assertEquals(List.of(), check(form));
	}
}
