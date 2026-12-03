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

package com.servoy.eclipse.designer.tests.plainjunit.editor.rfb.actions.handlers;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.Platform;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.BaseVisualFormEditor;
import com.servoy.eclipse.designer.editor.commands.AddContainerCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.GhostHandler;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.LocationCache;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.ReorderCustomTypesCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.SetCssAnchoringCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.SetCustomArrayPropertiesCommand;
import com.servoy.eclipse.designer.property.RestorerAdapterFactory;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.CSSPosition;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IChildWebObject;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;

/**
 * The editor commands that change custom types and css positions: {@link SetCustomArrayPropertiesCommand} applies the rows of the custom array
 * editor (new rows become new custom types, known rows are updated, missing rows are removed), {@link ReorderCustomTypesCommand} sorts the
 * custom types in the order of their ghosts, and {@link SetCssAnchoringCommand} anchors a css positioned component while it keeps its place.
 * Undo goes through the restorer adapter of the designer. The persists and specs are real; the model lookup is a mock and the change
 * notifications are collected.
 */
class CustomTypeAndAnchoringCommandsTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final RestorerAdapterFactory RESTORER = new RestorerAdapterFactory();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private MockedStatic<Platform> platformStatic;
	private Solution solution;
	private Form form;
	private WebComponent panel;
	private final List<Object> changed = new ArrayList<>();

	@BeforeAll
	static void setUpAll()
	{
		DesignerTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void tearDownAll()
	{
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception
	{
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(300, 200));
		panel = form.createNewWebComponent("panel1", DesignerTestSolution.TABPANEL);
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
		// the restorer of the designer, which a running platform finds through its adapter manager
		IAdapterManager adapters = mock(IAdapterManager.class);
		when(adapters.getAdapter(Mockito.any(), Mockito.<Class<Object>> any())).thenAnswer(i -> RESTORER.getAdapter(i.getArgument(0), i.getArgument(1)));
		platformStatic = Mockito.mockStatic(Platform.class);
		platformStatic.when(Platform::getAdapterManager).thenReturn(adapters);
	}

	@AfterEach
	void tearDown()
	{
		platformStatic.close();
		finderStatic.close();
	}

	private IChildWebObject[] tabs()
	{
		return (IChildWebObject[])panel.getProperty("tabs");
	}

	private SetCustomArrayPropertiesCommand setRows(List<Map<String, Object>> rows, Set<Object> previous)
	{
		BaseVisualFormEditor editor = mock(BaseVisualFormEditor.class);
		when(editor.getForm()).thenReturn(form);
		return new SetCustomArrayPropertiesCommand("tabs", PersistContext.create(panel, form), rows, previous, editor)
		{
			@Override
			protected void firePersistChanged(Object object)
			{
				changed.add(object);
			}
		};
	}

	private static Map<String, Object> row(Object uuid, String text)
	{
		Map<String, Object> row = new LinkedHashMap<>();
		if (uuid != null) row.put("svyUUID", uuid.toString());
		row.put("text", text);
		return row;
	}

	@Test
	@DisplayName("new rows become custom types named after their type and a number no form element has, known rows are updated, rows that are gone are removed")
	void customArrayRows() throws Exception
	{
		form.createNewGraphicalComponent(new Point(0, 0)).setName("tab_1");
		WebCustomType kept = AddContainerCommand.addCustomType(panel, "tabs", "kept", -1, null);
		WebCustomType removed = AddContainerCommand.addCustomType(panel, "tabs", "gone", -1, null);
		Set<Object> previous = new HashSet<>(Set.of(kept.getUUID().toString(), removed.getUUID().toString()));

		setRows(new ArrayList<>(List.of(row(kept.getUUID(), "Kept"), row(null, "Added"))), previous).execute();

		IChildWebObject[] tabs = tabs();
		assertAll(() -> assertEquals(2, tabs.length), () -> assertSame(kept, tabs[0]), () -> assertEquals("Kept", kept.getProperty("text")),
			() -> assertEquals("Added", tabs[1].getProperty("text")), () -> assertEquals("tab_2", ((WebCustomType)tabs[1]).getName()),
			() -> assertNull(panel.getChild(removed.getUUID())), () -> assertEquals(2, previous.size()), () -> assertTrue(changed.contains(panel)));
	}

	@Test
	@DisplayName("undo of the custom array rows restores the property values of the component")
	void customArrayUndo() throws Exception
	{
		WebCustomType kept = AddContainerCommand.addCustomType(panel, "tabs", "tab_1", -1, null);
		kept.setProperty("text", "Before");
		SetCustomArrayPropertiesCommand command = setRows(new ArrayList<>(List.of(row(kept.getUUID(), "After"))),
			new HashSet<>(Set.of(kept.getUUID().toString())));

		command.execute();
		String after = (String)kept.getProperty("text");
		command.undo();

		assertAll(() -> assertEquals("After", after), () -> assertEquals(1, tabs().length));
	}

	private String ghostId(WebCustomType tab)
	{
		return GhostHandler.getGhostPersistIdentifier(panel, tab).toJSONString();
	}

	private ReorderCustomTypesCommand reorder(WebCustomType source)
	{
		return new ReorderCustomTypesCommand(source)
		{
			@Override
			protected void firePersistChanged()
			{
				changed.add(source.getParent());
			}
		};
	}

	@Test
	@DisplayName("custom types are sorted on the place of their ghosts, and undo puts back the old order")
	void reorderOnGhostLocation() throws Exception
	{
		WebCustomType a = AddContainerCommand.addCustomType(panel, "tabs", "a", -1, null);
		WebCustomType b = AddContainerCommand.addCustomType(panel, "tabs", "b", -1, null);
		WebCustomType c = AddContainerCommand.addCustomType(panel, "tabs", "c", -1, null);
		String parentKey = panel.getUUID() + "tabs";
		LocationCache.getINSTANCE().putLocation(parentKey, ghostId(a), new Point(160, 0));
		LocationCache.getINSTANCE().putLocation(parentKey, ghostId(b), new Point(0, 0));
		LocationCache.getINSTANCE().putLocation(parentKey, ghostId(c), new Point(80, 0));
		ReorderCustomTypesCommand command = reorder(a);

		command.execute();
		IChildWebObject[] sorted = tabs().clone();
		command.undo();
		IChildWebObject[] restored = tabs();
		LocationCache.getINSTANCE().clearParent(parentKey);

		assertAll(() -> assertSame(b, sorted[0]), () -> assertSame(c, sorted[1]), () -> assertSame(a, sorted[2]), () -> assertSame(a, restored[0]),
			() -> assertSame(b, restored[1]), () -> assertSame(c, restored[2]), () -> assertEquals(2, changed.size()));
	}

	private SetCssAnchoringCommand anchor(String top, String right, String bottom, String left, GraphicalComponent label)
	{
		return new SetCssAnchoringCommand(top, right, bottom, left, label)
		{
			@Override
			protected void firePersistChanged(Object object)
			{
				changed.add(object);
			}
		};
	}

	@Test
	@DisplayName("anchoring right and bottom keeps the component in place, a side without an anchor keeps its own, and undo restores it")
	void cssAnchoring() throws Exception
	{
		form.setUseCssPosition(Boolean.TRUE);
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(0, 0));
		label.setCssPosition(new CSSPosition("10", "-1", "-1", "20", "80", "30"));
		Point location = new Point(com.servoy.j2db.persistence.CSSPositionUtils.getLocation(label));
		SetCssAnchoringCommand command = anchor("-1", "0", "0", "-1", label);

		command.execute();
		CSSPosition anchored = label.getCssPosition();
		Point after = com.servoy.j2db.persistence.CSSPositionUtils.getLocation(label);
		command.undo();

		assertAll(() -> assertTrue(com.servoy.j2db.persistence.CSSPositionUtils.isSet(anchored.right), anchored.toString()),
			() -> assertTrue(com.servoy.j2db.persistence.CSSPositionUtils.isSet(anchored.bottom), anchored.toString()),
			() -> assertEquals(location, after), () -> assertEquals("10", label.getCssPosition().top),
			() -> assertEquals("-1", label.getCssPosition().right), () -> assertTrue(changed.contains(label)));
	}

	@Test
	@DisplayName("anchoring only left and right of a component without top and bottom anchors it at the top")
	void cssAnchoringDefaultsTop() throws Exception
	{
		form.setUseCssPosition(Boolean.TRUE);
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(0, 0));
		label.setCssPosition(new CSSPosition("-1", "-1", "-1", "20", "80", "30"));

		anchor("-1", "10", "-1", "20", label).execute();

		CSSPosition anchored = label.getCssPosition();
		assertAll(() -> assertTrue(com.servoy.j2db.persistence.CSSPositionUtils.isSet(anchored.top), anchored.toString()),
			() -> assertTrue(com.servoy.j2db.persistence.CSSPositionUtils.isSet(anchored.right), anchored.toString()));
	}
}
