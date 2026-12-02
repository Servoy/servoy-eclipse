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
 * {@link ServoyFormBuilder#addFormMarkers}: the form level checks of the builder, run on real forms from the {@link RepositoryFixture} that are
 * loaded in a real flattened solution. Only the project, the model and the workspace are mocks.
 */
class ServoyFormBuilderFormChecksTest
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

	private void reload() throws Exception
	{
		TestFlattenedSolution flattened = new TestFlattenedSolution(solution);
		when(servoyProject.getEditingFlattenedSolution()).thenReturn(flattened);
		when(ModelTestAccess.currentModel().getFlattenedSolution()).thenReturn(flattened);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> check(Form form) throws Exception
	{
		reload();
		ServoyFormBuilder.addFormMarkers(servoyProject, form, new HashSet<>(), new HashMap<>());
		return fixture.workspace().messages();
	}

	private Form newForm(String name) throws Exception
	{
		return solution.createNewForm(VALIDATOR, null, name, null, true, new Dimension(300, 200));
	}

	@Test
	@DisplayName("a plain form without problems gets no markers")
	void cleanForm() throws Exception
	{
		Form form = newForm("f1");

		assertEquals(List.of(), check(form));
	}

	@Test
	@DisplayName("a form that has a style that does not exist is reported with the clearStyle attribute")
	void missingStyle() throws Exception
	{
		Form form = newForm("f1");
		form.setStyleName("nostyle");

		List<String> messages = check(form);

		assertAll(() -> assertEquals(List.of(MarkerMessages.StyleNotFound.fill("nostyle", "f1").getText()), messages),
			() -> assertEquals(Boolean.TRUE, fixture.workspace().markers().get(0).attributes().get("clearStyle")));
	}

	@Test
	@DisplayName("the internal mobile style is not looked up")
	void mobileStyle() throws Exception
	{
		Form form = newForm("f1");
		form.setStyleName("_servoy_mobile");

		assertEquals(List.of(), check(form));
	}

	@Test
	@DisplayName("an element with a name that is not a valid identifier is reported")
	void invalidElementName() throws Exception
	{
		Form form = newForm("f1");
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(10, 10));
		label.setName("not valid");

		List<String> messages = check(form);

		// the check is written twice in the form visitor (SVY-21828 possible bug: the marker is added twice), so compare the distinct messages
		assertEquals(java.util.Set.of(MarkerMessages.ElementNameInvalidIdentifier.fill("not valid").getText()), new HashSet<>(messages));
	}

	@Test
	@DisplayName("a form that extends a form that cannot be found is reported")
	void extendsNotFound() throws Exception
	{
		Form form = newForm("f1");
		form.setExtendsID(com.servoy.j2db.util.UUID.randomUUID().toString());

		List<String> messages = check(form);

		// the form itself is also an override element without a super element, which is reported too
		assertEquals(List.of(MarkerMessages.FormExtendsFormElementNotFound.fill("f1").getText(), MarkerMessages.ElementExtendsDeletedElement.fill(form).getText()),
			messages);
	}

	@Test
	@DisplayName("two elements with the same tab sequence are reported")
	void duplicateTabSequence() throws Exception
	{
		Form form = newForm("f1");
		Field a = form.createNewField(new Point(10, 10));
		a.setName("a");
		a.setTabSeq(1);
		Field b = form.createNewField(new Point(10, 40));
		b.setName("b");
		b.setTabSeq(1);

		List<String> messages = check(form);

		assertEquals(List.of(MarkerMessages.FormNamedElementDuplicateTabSequence.fill("f1", "b").getText()), messages);
	}
}