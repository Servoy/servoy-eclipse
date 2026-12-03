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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.jar.Manifest;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.sablo.specification.PackageSpecification;
import org.sablo.specification.SpecProviderState;
import org.sablo.specification.WebComponentSpecProvider;
import org.sablo.specification.WebLayoutSpecification;
import org.sablo.websocket.WebsocketSessionKey;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.DesignerWebsocketSession;
import com.servoy.eclipse.designer.editor.rfb.RfbVisualFormEditorDesignPage;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.LayoutContainer;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.server.ngclient.FormElement;
import com.servoy.j2db.util.PersistIdentifier;
import com.servoy.j2db.util.UUID;

/**
 * {@link DesignerWebsocketSession}: the websocket session of one form editor. It answers the editor page with the style sheets of the
 * solution and of the responsive layout packages, a template or "render the ghosts again" for a component, and, after a change, which
 * containers were deleted and whether the ghosts must be rendered again. The editor, the model and the form are mocks.
 */
class DesignerWebsocketSessionTest
{
	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<WebComponentSpecProvider> specsStatic;
	private FlattenedSolution flattened;
	private Solution solution;
	private Form form;
	private BaseVisualFormEditor editor;
	private final Map<String, PackageSpecification<WebLayoutSpecification>> layouts = new LinkedHashMap<>();

	@BeforeEach
	void setUp()
	{
		solution = mock(Solution.class);
		when(solution.getName()).thenReturn("sol");
		form = mock(Form.class);
		when(form.getSolution()).thenReturn(solution);
		when(form.getName()).thenReturn("f1");
		when(form.getNavigatorID()).thenReturn(Form.NAVIGATOR_NONE);
		flattened = mock(FlattenedSolution.class);
		when(flattened.getSolution()).thenReturn(solution);
		when(flattened.getFlattenedForm(form)).thenReturn(form);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(flattened);
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		when(model.getFlattenedSolution()).thenReturn(flattened);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		SpecProviderState specs = mock(SpecProviderState.class);
		doReturn(layouts).when(specs).getLayoutSpecifications();
		specsStatic = Mockito.mockStatic(WebComponentSpecProvider.class, Mockito.CALLS_REAL_METHODS);
		specsStatic.when(WebComponentSpecProvider::getSpecProviderState).thenReturn(specs);
		editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
	}

	@AfterEach
	void tearDown()
	{
		specsStatic.close();
		finderStatic.close();
	}

	private DesignerWebsocketSession session()
	{
		return new DesignerWebsocketSession(new WebsocketSessionKey("http-session", 1), editor);
	}

	private void styleSheet(String name)
	{
		when(solution.getStyleSheetID()).thenReturn(name);
		Media media = mock(Media.class);
		when(media.getName()).thenReturn(name);
		when(flattened.getMedia(name)).thenReturn(media);
	}

	@SuppressWarnings("unchecked")
	private void layoutPackage(String name, String responsive, List<String> designCss)
	{
		Manifest manifest = new Manifest();
		if (responsive != null) manifest.getMainAttributes().putValue("Responsive-Layout", responsive);
		PackageSpecification<WebLayoutSpecification> pkg = mock(PackageSpecification.class);
		when(pkg.getManifest()).thenReturn(manifest);
		when(pkg.getNg2CssDesignLibrary()).thenReturn(designCss);
		layouts.put(name, pkg);
	}

	@Test
	@DisplayName("the designer never expires, has no window activity check, uses the default locale and serves the editor content service")
	void sessionBasics()
	{
		DesignerWebsocketSession session = session();

		assertAll(() -> assertTrue(session.isValid()), () -> assertFalse(session.shouldTest()), () -> assertFalse(session.checkForWindowActivity()),
			() -> assertEquals(Locale.getDefault(), session.getLocale()), () -> assertEquals("", session.getLogInformation()),
			() -> assertEquals(session, session.getServerService("$editor")),
			() -> assertNotNull(session.getClientService(DesignerWebsocketSession.EDITOR_CONTENT_SERVICE)));
	}

	@Test
	@DisplayName("the solution sheet is served from the flattened solution path, the _ng2 variant when there is one")
	void solutionStyleSheets()
	{
		styleSheet("main.css");
		String plain = session().getSolutionStyleSheets(flattened)[0];
		Media ng2 = mock(Media.class);
		when(flattened.getMedia("main_ng2.css")).thenReturn(ng2);
		String preferred = session().getSolutionStyleSheets(flattened)[0];

		assertAll(() -> assertTrue(plain.startsWith("resources/fs/sol/main.css?t="), plain),
			() -> assertTrue(preferred.startsWith("resources/fs/sol/main_ng2.css?t="), preferred),
			() -> assertArrayEquals(new String[0], sessionWithoutSheets()));
	}

	private String[] sessionWithoutSheets()
	{
		when(solution.getStyleSheetID()).thenReturn(null);
		return session().getSolutionStyleSheets(flattened);
	}

	@Test
	@DisplayName("a responsive form gets the design css of the responsive layout packages and the solution sheet, sorted")
	void designerStyleSheets() throws Exception
	{
		styleSheet("main.css");
		when(Boolean.valueOf(form.isResponsiveLayout())).thenReturn(Boolean.TRUE);
		layoutPackage("bootstrap", "True", List.of("bootstrap/design.css", "bootstrap/a.css"));
		layoutPackage("absolute", null, List.of("absolute/design.css"));
		layoutPackage("noCss", "True", null);

		String[] sheets = (String[])session().executeMethod("getStyleSheets", new JSONObject());
		when(Boolean.valueOf(form.isResponsiveLayout())).thenReturn(Boolean.FALSE);
		String[] absolute = (String[])session().executeMethod("getStyleSheets", new JSONObject());

		assertAll(() -> assertEquals(3, sheets.length), () -> assertEquals("bootstrap/a.css", sheets[0]),
			() -> assertEquals("bootstrap/design.css", sheets[1]), () -> assertTrue(sheets[2].startsWith("resources/fs/sol/main.css"), sheets[2]),
			() -> assertEquals(1, absolute.length));
	}

	@Test
	@DisplayName("a template for a component or a layout container that is not on the form asks the editor to render the ghosts again")
	void templateNotFound() throws Exception
	{
		JSONObject byName = new JSONObject((String)session().executeMethod("getTemplate", new JSONObject().put("name", "missing")));
		JSONObject byLayout = new JSONObject(
			(String)session().executeMethod("getTemplate", new JSONObject().put("layoutId", UUID.randomUUID().toString())));

		assertAll(() -> assertTrue(byName.getBoolean("renderGhosts")), () -> assertTrue(byLayout.getBoolean("renderGhosts")),
			() -> assertNull(session().executeMethod("unknownMethod", new JSONObject())));
	}

	@Test
	@DisplayName("the id of a form element is its design id when it has one, else its name")
	void designIdOrName()
	{
		FormElement named = mock(FormElement.class);
		when(named.getName()).thenReturn("button1");
		FormElement designed = mock(FormElement.class);
		PersistIdentifier id = PersistIdentifier.fromSimpleUUID(UUID.randomUUID());
		when(designed.getDesignId()).thenReturn(id);

		assertAll(() -> assertEquals("button1", DesignerWebsocketSession.getDesignIDOrFeName(named)),
			() -> assertEquals(id.toJSONString(), DesignerWebsocketSession.getDesignIDOrFeName(designed)));
	}

	private RfbVisualFormEditorDesignPage designPage(LayoutContainer showed)
	{
		RfbVisualFormEditorDesignPage page = mock(RfbVisualFormEditorDesignPage.class);
		when(page.getShowedContainer()).thenReturn(showed);
		when(editor.getGraphicaleditor()).thenReturn(page);
		return page;
	}

	private LayoutContainer deletedContainer()
	{
		LayoutContainer container = mock(LayoutContainer.class);
		UUID uuid = UUID.randomUUID();
		when(container.getUUID()).thenReturn(uuid);
		when(container.getParent()).thenReturn(form);
		return container;
	}

	@Test
	@DisplayName("a deleted layout container is listed as deleted, a changed child of a component asks to render the ghosts again")
	void deletedContainerAndGhosts()
	{
		designPage(null);
		LayoutContainer deleted = deletedContainer();
		IPersist child = mock(IPersist.class);
		when(child.getParent()).thenReturn(form);

		JSONObject containers = new JSONObject(session().getComponentsJSON(flattened, Set.of(deleted)));
		JSONObject ghosts = new JSONObject(session().getComponentsJSON(flattened, Set.of(child)));

		assertAll(() -> assertEquals(deleted.getUUID().toString(), containers.getJSONArray("deletedContainers").getString(0)),
			() -> assertFalse(containers.has("renderGhosts")), () -> assertEquals(0, containers.getJSONObject("formComponentContainers").length()),
			() -> assertTrue(ghosts.getBoolean("renderGhosts")), () -> verify(editor, Mockito.times(2)).setRenderGhosts(false));
	}

	@Test
	@DisplayName("deleting the container the editor is zoomed into zooms out and sends nothing")
	void deletedShowedContainer()
	{
		LayoutContainer deleted = deletedContainer();
		RfbVisualFormEditorDesignPage page = designPage(deleted);

		String json = session().getComponentsJSON(flattened, Set.of(deleted));

		assertAll(() -> assertNull(json), () -> verify(page).showContainer(null));
	}

	@Test
	@DisplayName("ghosts that the editor still had to render are asked for in the next update")
	void pendingGhosts()
	{
		designPage(null);
		when(Boolean.valueOf(editor.isRenderGhosts())).thenReturn(Boolean.TRUE);

		JSONObject json = new JSONObject(session().getComponentsJSON(flattened, Set.of()));

		assertAll(() -> assertTrue(json.getBoolean("renderGhosts")), () -> verify(editor, never()).setRenderGhosts(true));
	}
}
