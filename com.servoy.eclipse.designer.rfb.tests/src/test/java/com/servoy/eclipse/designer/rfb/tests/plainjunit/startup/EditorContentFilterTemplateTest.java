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

package com.servoy.eclipse.designer.rfb.tests.plainjunit.startup;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.io.PrintWriter;
import java.io.StringWriter;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.rfb.startup.EditorContentFilter;
import com.servoy.eclipse.designer.rfb.tests.plainjunit.utils.RfbTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * {@link EditorContentFilter}: /designertemplate/&lt;solution&gt;/&lt;form&gt;.html serves the html template of a form for the form editor: the
 * record view of an absolute form, the layout of a responsive form, or one layout container of it. A form that no longer exists (renamed) gets
 * nothing. The solution, its forms and the component specs are real; only the model lookup is a mock.
 */
@SuppressWarnings("deprecation") // an absolute form has its parts
class EditorContentFilterTemplateTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private ServoyProject project;

	@BeforeAll
	static void loadSpecs()
	{
		RfbTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void unloadSpecs()
	{
		RfbTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		solution = RfbTestSolution.newSolution("sol");
		RfbTestSolution.installApplicationServer(solution);
		project = mock(ServoyProject.class);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown()
	{
		finderStatic.close();
		RfbTestSolution.uninstallApplicationServer();
	}

	private Form form(String name) throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, name, null, false, new Dimension(300, 200));
		form.setNavigatorID(Form.NAVIGATOR_NONE);
		return form;
	}

	private HttpServletResponse response;

	private String get(String uri, String container, FilterChain chain) throws Exception
	{
		when(project.getEditingFlattenedSolution()).thenReturn(RfbTestSolution.flattened(solution));
		HttpServletRequest request = mock(HttpServletRequest.class);
		when(request.getRequestURI()).thenReturn(uri);
		when(request.getParameter("cont")).thenReturn(container);
		response = mock(HttpServletResponse.class);
		StringWriter written = new StringWriter();
		when(response.getWriter()).thenReturn(new PrintWriter(written, true));
		new EditorContentFilter().doFilter(request, response, chain);
		return written.toString();
	}

	@Test
	@DisplayName("an absolute form is served as its record view template with its parts and components, without caching")
	void absoluteForm() throws Exception
	{
		Form orders = form("orders");
		orders.createNewPart(com.servoy.j2db.persistence.Part.BODY, 200);
		orders.createNewWebComponent("button1", RfbTestSolution.BUTTON).setSize(new Dimension(80, 30));

		String html = get("/designertemplate/sol/orders.html", null, mock(FilterChain.class));

		assertAll(() -> assertTrue(html.contains("button1"), html), () -> assertTrue(html.contains("bodyStyle"), html),
			() -> verify(response).setContentType("text/html"),
			() -> verify(response).setHeader(ArgumentMatchers.eq("Cache-Control"), anyString()));
	}

	@Test
	@DisplayName("a responsive form is served as its layout, and one container of it when that container is asked for")
	void responsiveForm() throws Exception
	{
		Form form = form("layout");
		form.setResponsiveLayout(true);
		LayoutContainer row = form.createNewLayoutContainer();
		row.setCssClasses("row");
		LayoutContainer other = form.createNewLayoutContainer();
		other.setCssClasses("other-row");

		String whole = get("/designertemplate/sol/layout.html", null, mock(FilterChain.class));
		String onlyRow = get("/designertemplate/sol/layout.html", row.getUUID().toString(), mock(FilterChain.class));

		assertAll(() -> assertTrue(whole.contains("row") && whole.contains("other-row"), whole), () -> assertTrue(onlyRow.contains("row"), onlyRow),
			() -> assertTrue(!onlyRow.contains("other-row"), onlyRow));
	}

	@Test
	@DisplayName("a form that no longer exists gets nothing, and other urls go on to the next filter")
	void missingFormAndOtherUrls() throws Exception
	{
		FilterChain chain = mock(FilterChain.class);

		String missing = get("/designertemplate/sol/renamed.html", null, chain);
		verify(chain, never()).doFilter(ArgumentMatchers.any(), ArgumentMatchers.any());
		get("/designer/palette", null, chain);

		assertAll(() -> assertEquals("", missing), () -> verify(chain).doFilter(ArgumentMatchers.any(), ArgumentMatchers.any()));
	}
}
