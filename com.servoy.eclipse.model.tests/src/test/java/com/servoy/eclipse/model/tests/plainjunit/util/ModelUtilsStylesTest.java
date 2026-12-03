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

package com.servoy.eclipse.model.tests.plainjunit.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.component.ComponentFactory;
import com.servoy.j2db.persistence.BaseComponent;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.Pair;

/**
 * {@link ModelUtils} style support: the lookup name of a persist, and the style classes that a form element can choose from, taken from the
 * solution style sheets (css or less media) or, for solutions without them, from the style of the form. The persists are real, the style sheets, the
 * media and the flattened solutions are mocks.
 */
class ModelUtilsStylesTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private MockedStatic<ComponentFactory> factory;
	private Solution solution;
	private Form form;
	private IServoyModel model;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		model = ModelTestAccess.currentModel();
		solution = fixture.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		factory = Mockito.mockStatic(ComponentFactory.class);
	}

	@AfterEach
	void tearDown()
	{
		factory.close();
		fixture.close();
	}

	@Test
	@DisplayName("the lookup name is form for a form, the css selector of the part type for a part, the component lookup name for a component, else none")
	void lookupName()
	{
		Part part = mock(Part.class);
		when(part.getPartType()).thenReturn(Part.HEADER);
		BaseComponent component = mock(BaseComponent.class);
		factory.when(() -> ComponentFactory.getLookupName(component)).thenReturn("label");

		assertEquals("form", ModelUtils.getStyleLookupname(form));
		assertEquals("header", ModelUtils.getStyleLookupname(part));
		assertEquals("label", ModelUtils.getStyleLookupname(component));
		assertNull(ModelUtils.getStyleLookupname(solution));
	}

	@Test
	@DisplayName("without a flattened solution or a form there are no style classes")
	void noFlattenedSolution()
	{
		Pair<String[], String> withoutSolution = ModelUtils.getStyleClasses(null, form, form, "styleClass", "form");
		Pair<String[], String> withoutForm = ModelUtils.getStyleClasses(mock(FlattenedSolution.class), null, form, "styleClass", "form");

		assertEquals(0, withoutSolution.getLeft().length);
		assertNull(withoutSolution.getRight());
		assertEquals(0, withoutForm.getLeft().length);
	}

	private FlattenedSolution flattened(Solution editingSolution)
	{
		FlattenedSolution flattened = mock(FlattenedSolution.class);
		when(flattened.getFlattenedForm(form)).thenReturn(form);
		ServoyProject project = mock(ServoyProject.class);
		FlattenedSolution editing = mock(FlattenedSolution.class);
		when(editing.getSolution()).thenReturn(editingSolution);
		when(editing.getMedia("themeid")).thenReturn(media);
		when(project.getEditingFlattenedSolution()).thenReturn(editing);
		when(model.getServoyProject("sol")).thenReturn(project);
		return flattened;
	}

	private Media media;

	@Test
	@DisplayName("a solution with a style sheet gets the classes of its css, read once while the media does not change")
	void cssStyleSheet() throws Exception
	{
		Solution withSheet = mock(Solution.class);
		when(withSheet.getStyleSheetID()).thenReturn("themeid");
		media = mock(Media.class);
		when(media.getName()).thenReturn("theme-css-test.css");
		when(media.getLastModifiedTime()).thenReturn(100L);
		when(media.getMediaData()).thenReturn("label.big { color: red; }\n.card.primary { margin: 0; }\n".getBytes(StandardCharsets.UTF_8));
		FlattenedSolution flattened = flattened(withSheet);
		when(flattened.getMedia("theme-css-test.css")).thenReturn(media);

		Pair<String[], String> first = ModelUtils.getStyleClasses(flattened, form, form, "styleClass", "label");
		Pair<String[], String> second = ModelUtils.getStyleClasses(flattened, form, form, "styleClass", "label");

		assertTrue(List.of(first.getLeft()).contains("big") || List.of(first.getLeft()).contains("primary"), List.of(first.getLeft()).toString());
		assertArrayEquals(first.getLeft(), second.getLeft());
		verify(media, times(1)).getMediaData();
	}
}
