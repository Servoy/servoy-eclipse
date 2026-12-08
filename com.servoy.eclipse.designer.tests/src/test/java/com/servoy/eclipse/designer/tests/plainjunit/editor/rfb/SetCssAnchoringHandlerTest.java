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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;

import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.rfb.SetCssAnchoringHandler;
import com.servoy.eclipse.designer.property.RestorerAdapterFactory;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.ui.commands.CommandStack;
import com.servoy.j2db.persistence.CSSPosition;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link SetCssAnchoringHandler}: the websocket call of the browser editor that sets the css anchors (top, right, bottom, left) of the selected
 * components. With the anchors in the call, one command per found component goes on the command stack and the model is told; a selected component
 * that cannot be found is skipped, and when none is found nothing happens. The anchors that are checked in the dialog are the ones that all the
 * selected components have set. The components and form are real; the model, the editor and the platform adapter manager (for the undo state) are
 * mocks.
 */
class SetCssAnchoringHandlerTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final RestorerAdapterFactory RESTORER = new RestorerAdapterFactory();

	private MockedStatic<Platform> platformStatic;
	private MockedStatic<com.servoy.eclipse.model.ServoyModelFinder> finderStatic;
	private IDeveloperServoyModel model;
	private CommandStack stack;
	private Form form;
	private GraphicalComponent label;
	private GraphicalComponent other;
	private SetCssAnchoringHandler handler;

	@BeforeEach
	void setUp() throws Exception
	{
		Solution solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		form.setUseCssPosition(Boolean.TRUE);
		label = form.createNewGraphicalComponent(new Point(0, 0));
		label.setName("label");
		label.setCssPosition(new CSSPosition("10", "-1", "-1", "20", "80", "30"));
		other = form.createNewGraphicalComponent(new Point(0, 50));
		other.setName("other");
		other.setCssPosition(new CSSPosition("50", "10", "-1", "-1", "80", "30"));
		model = mock(IDeveloperServoyModel.class);
		com.servoy.eclipse.model.nature.ServoyProject project = mock(com.servoy.eclipse.model.nature.ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(com.servoy.eclipse.model.ServoyModelFinder.class);
		finderStatic.when(com.servoy.eclipse.model.ServoyModelFinder::getServoyModel).thenReturn(model);
		ServoyModelManager.setModelForTests(model);
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(Mockito.any(), Mockito.<Class<Object>> any())).thenAnswer(i -> RESTORER.getAdapter(i.getArgument(0), i.getArgument(1)));
		platformStatic = Mockito.mockStatic(Platform.class);
		platformStatic.when(Platform::getAdapterManager).thenReturn(adapters);
		stack = new CommandStack();
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		when(editor.getCommandStack()).thenReturn(stack);
		handler = new SetCssAnchoringHandler(editor);
	}

	@AfterEach
	void tearDown()
	{
		platformStatic.close();
		finderStatic.close();
		ServoyModelManager.setModelForTests(null);
	}

	private static String id(GraphicalComponent component)
	{
		return com.servoy.j2db.util.PersistIdentifier.fromPersist(component).toJSONString();
	}

	private static JSONObject anchors(String top, String right, String bottom, String left)
	{
		return new JSONObject().put("top", top).put("right", right).put("bottom", bottom).put("left", left);
	}

	@Test
	@DisplayName("with the anchors in the call, the selected components get them in one command on the stack and keep their place (right and bottom become the distance to the form edge, top and left are unset), and the model is told")
	void setsAnchors() throws Exception
	{
		JSONObject args = new JSONObject().put("selection", new JSONArray(List.of(id(label)))).put("anchors", anchors("-1", "0", "0", "-1"));

		Point location = new Point(com.servoy.j2db.persistence.CSSPositionUtils.getLocation(label));
		Object result = handler.executeMethod("setCssAnchoring", args);

		CSSPosition position = label.getCssPosition();
		assertAll(() -> assertNull(result), () -> assertTrue(stack.canUndo()), () -> assertEquals("200", position.right), () -> assertEquals("160", position.bottom),
			() -> assertEquals("-1", position.top), () -> assertEquals("-1", position.left),
			() -> assertEquals(location, com.servoy.j2db.persistence.CSSPositionUtils.getLocation(label)));
		verify(model).firePersistsChanged(Mockito.eq(false), Mockito.argThat(list -> list.size() == 1 && list.contains(label)));
	}

	@Test
	@DisplayName("a selected component that cannot be found is skipped; with none found nothing is executed and nobody is told")
	void unknownSelection() throws Exception
	{
		JSONObject args = new JSONObject().put("selection", new JSONArray(List.of(com.servoy.j2db.util.PersistIdentifier.fromSimpleUUID(com.servoy.j2db.util.UUID.randomUUID()).toJSONString()))).put("anchors",
			anchors("0", "-1", "-1", "0"));

		handler.executeMethod("setCssAnchoring", args);

		assertFalse(stack.canUndo());
		verify(model, never()).firePersistsChanged(Mockito.anyBoolean(), Mockito.anyCollection());
	}

	@Test
	@DisplayName("the anchors to check are the ones that every selected component has set")
	void anchorsToCheck() throws Exception
	{
		List<String> labelOnly = handler.getAnchorsForSelectedElements(new JSONArray(List.of(id(label))));
		List<String> both = handler.getAnchorsForSelectedElements(new JSONArray(List.of(id(label), id(other))));
		List<String> none = handler.getAnchorsForSelectedElements(new JSONArray());

		assertAll(() -> assertEquals(List.of("top", "left"), labelOnly), () -> assertEquals(List.of("top"), both),
			() -> assertEquals(List.of("top", "right", "bottom", "left"), none));
	}
}
