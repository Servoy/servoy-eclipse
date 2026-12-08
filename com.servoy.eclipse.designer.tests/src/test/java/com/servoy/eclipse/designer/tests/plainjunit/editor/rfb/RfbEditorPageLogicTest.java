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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.rfb.RfbRefreshState;
import com.servoy.eclipse.designer.editor.rfb.RfbRefreshState.RefreshType;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Menu;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * The logic of the browser form editor page that does not need a browser: which layout the editor shows, the url it loads, which of the changed
 * persists belong to the form (or the shown container, or a super form) and so have to be sent to the editor, and when a change has to refresh the
 * editor (at once, or when the editor is shown again). The forms and persists are real; the model lookup is a mock.
 */
class RfbEditorPageLogicTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private Solution solution;
	private Form form;
	private GraphicalComponent own;
	private MockedStatic<ServoyModelFinder> finderStatic;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		own = form.createNewGraphicalComponent(new Point(0, 0));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
	}

	@Test
	@DisplayName("the layout is csspos in a CSS position container, flow for a responsive form, csspos for a form with CSS position, otherwise absolute")
	void layout()
	{
		String plain = RfbVisualFormEditorDesignPage.computeLayout(form, false);
		String container = RfbVisualFormEditorDesignPage.computeLayout(form, true);
		form.setUseCssPosition(Boolean.TRUE);
		String cssPosition = RfbVisualFormEditorDesignPage.computeLayout(form, false);
		form.setResponsiveLayout(true);
		String responsive = RfbVisualFormEditorDesignPage.computeLayout(form, false);

		assertAll(() -> assertEquals("absolute", plain), () -> assertEquals("csspos", container), () -> assertEquals("csspos", cssPosition),
			() -> assertEquals("flow", responsive));
	}

	@Test
	@DisplayName("the url has the solution, layout, form, size, client numbers and settings; the shown container and the form component flag only when they apply")
	void url() throws Exception
	{
		String plain = RfbVisualFormEditorDesignPage.buildUrl(8080, form, "absolute", new Dimension(300, 200), 1, 2, false, true, null);
		LayoutContainer container = form.createNewLayoutContainer();
		form.setFormComponent(Boolean.TRUE);
		String zoomed = RfbVisualFormEditorDesignPage.buildUrl(8080, form, "flow", new Dimension(10, 20), 3, 4, true, false, container);

		assertAll(
			() -> assertEquals("http://localhost:8080/rfb/angular2/index.html?s=sol&l=absolute&f=f1&w=300.0&h=200.0&clientnr=1&c_clientnr=2&hd=false&mso=true",
				plain),
			() -> assertEquals("http://localhost:8080/rfb/angular2/index.html?s=sol&l=flow&f=f1&w=10.0&h=20.0&clientnr=3&c_clientnr=4&hd=true&mso=false&cont=" +
				container.getUUID() + "&fc=true", zoomed));
	}

	@Test
	@DisplayName("without a shown container the persists of the form are kept and those of another form dropped; no persists gives none")
	void filterWithoutContainer() throws Exception
	{
		Form other = solution.createNewForm(VALIDATOR, null, "f2", null, false, new Dimension(300, 200));
		GraphicalComponent foreign = other.createNewGraphicalComponent(new Point(0, 0));

		Set<IPersist> filtered = RfbVisualFormEditorDesignPage.filterByParent(List.of(own, foreign), form, null);

		assertAll(() -> assertEquals(Set.of(own), filtered), () -> assertTrue(RfbVisualFormEditorDesignPage.filterByParent(null, form, null).isEmpty()));
	}

	@Test
	@DisplayName("with a shown container only the persists inside that container are kept, the container itself too")
	void filterWithContainer() throws Exception
	{
		LayoutContainer container = form.createNewLayoutContainer();
		GraphicalComponent inside = container.createNewGraphicalComponent(new Point(0, 0));

		Set<IPersist> filtered = RfbVisualFormEditorDesignPage.filterByParent(List.of(own, inside, container), form, container);

		assertEquals(Set.of(inside, container), filtered);
	}

	@Test
	@DisplayName("a persist of a super form is kept for a form that extends it, unless an override of it is already there")
	void filterSuperForm() throws Exception
	{
		Form sub = solution.createNewForm(VALIDATOR, null, "sub", null, false, new Dimension(300, 200));
		sub.setExtendsID(form.getUUID().toString());
		GraphicalComponent subOwn = sub.createNewGraphicalComponent(new Point(5, 5));
		com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution.flattened(solution);

		Set<IPersist> filtered = RfbVisualFormEditorDesignPage.filterByParent(List.of(subOwn, own), sub, null);

		assertEquals(Set.of(subOwn, own), filtered);
	}

	@Test
	@DisplayName("a change while the editor is visible is refreshed at once; while hidden it waits for the editor to be shown, and a full refresh wins")
	void refreshState()
	{
		RfbRefreshState state = new RfbRefreshState();
		RefreshType visibleFull = state.fullRefreshWanted();
		RefreshType visiblePalette = state.paletteRefreshWanted();
		state.hidden();
		RefreshType hiddenPalette = state.paletteRefreshWanted();
		RefreshType hiddenFull = state.fullRefreshWanted();
		RefreshType hiddenPaletteAfterFull = state.paletteRefreshWanted();
		RefreshType whenShown = state.shown();
		RefreshType shownAgain = state.shown();

		assertAll(() -> assertEquals(RefreshType.FULL_REFRESH, visibleFull), () -> assertEquals(RefreshType.PALETTE_REFRESH, visiblePalette),
			() -> assertEquals(RefreshType.NO_REFRESH, hiddenPalette), () -> assertEquals(RefreshType.NO_REFRESH, hiddenFull),
			() -> assertEquals(RefreshType.NO_REFRESH, hiddenPaletteAfterFull), () -> assertEquals(RefreshType.FULL_REFRESH, whenShown),
			() -> assertEquals(RefreshType.NO_REFRESH, shownAgain));
	}

	@Test
	@DisplayName("only a palette change while hidden gives a palette refresh when shown")
	void refreshStatePaletteOnly()
	{
		RfbRefreshState state = new RfbRefreshState();
		state.hidden();
		state.paletteRefreshWanted();

		assertEquals(RefreshType.PALETTE_REFRESH, state.shown());
	}

	@Test
	@DisplayName("a style file or the variants need a full refresh, a menu a palette refresh, any other media or persist none")
	void persistChangeRefresh()
	{
		Media variants = mock(Media.class);
		when(variants.getName()).thenReturn("variants.json");
		Media less = mock(Media.class);
		when(less.getName()).thenReturn("theme.less");
		Media css = mock(Media.class);
		when(css.getName()).thenReturn("theme.css");
		Media image = mock(Media.class);
		when(image.getName()).thenReturn("logo.png");

		assertAll(() -> assertEquals(RefreshType.FULL_REFRESH, RfbRefreshState.persistChangeRefresh(variants)),
			() -> assertEquals(RefreshType.FULL_REFRESH, RfbRefreshState.persistChangeRefresh(less)),
			() -> assertEquals(RefreshType.FULL_REFRESH, RfbRefreshState.persistChangeRefresh(css)),
			() -> assertEquals(RefreshType.NO_REFRESH, RfbRefreshState.persistChangeRefresh(image)),
			() -> assertEquals(RefreshType.PALETTE_REFRESH, RfbRefreshState.persistChangeRefresh(mock(Menu.class))),
			() -> assertEquals(RefreshType.NO_REFRESH, RfbRefreshState.persistChangeRefresh(own)));
		assertFalse(RfbRefreshState.persistChangeRefresh("x") != RefreshType.NO_REFRESH);
	}
}
