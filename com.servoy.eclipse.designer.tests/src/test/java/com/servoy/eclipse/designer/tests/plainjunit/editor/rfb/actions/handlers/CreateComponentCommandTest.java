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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.designer.editor.rfb.actions.handlers.CreateComponentCommand;
import com.servoy.eclipse.designer.editor.rfb.actions.handlers.CreateComponentCommand.CreateComponentOptions;
import com.servoy.eclipse.designer.tests.plainjunit.utils.DesignerTestSolution;
import com.servoy.eclipse.model.ServoyModelFinder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.ui.property.PersistContext;
import com.servoy.j2db.persistence.CSSPositionUtils;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IChildWebObject;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.ISupportBounds;
import com.servoy.j2db.persistence.RectShape;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.Tab;
import com.servoy.j2db.persistence.TabPanel;
import com.servoy.j2db.persistence.WebComponent;
import com.servoy.j2db.persistence.WebCustomType;
import com.servoy.j2db.util.PersistIdentifier;

/**
 * {@link CreateComponentCommand}: the persists a drop on the form editor
 * creates. Elements known by name (button, label, fields, tab panels,
 * rectangle) are created as the persist types of the form, other names as web
 * components of their spec (with the initial values of the spec, the properties
 * of the drop, and a default size), a ghost dragged from the palette becomes a
 * custom type of its component, and an element dragged with its uuid is cloned.
 * In a responsive form the location is the order among the siblings, which are
 * renumbered when the element is dropped before one of them. The form, persists
 * and specs are real; the model lookup is a mock and the persist changes are
 * collected.
 */
class CreateComponentCommandTest {
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private MockedStatic<ServoyModelFinder> finderStatic;
	private Solution solution;
	private Form form;
	private final List<List<IPersist>> fired = new ArrayList<>();

	@BeforeAll
	static void loadSpecs() {
		DesignerTestSolution.loadComponentSpecs();
	}

	@AfterAll
	static void unloadSpecs() {
		DesignerTestSolution.unloadComponentSpecs();
	}

	@BeforeEach
	void setUp() throws Exception {
		solution = DesignerTestSolution.newSolution("sol");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, false, new Dimension(600, 400));
		ServoyProject project = mock(ServoyProject.class);
		when(project.getEditingFlattenedSolution()).thenReturn(DesignerTestSolution.flattened(solution));
		IServoyModel model = mock(IServoyModel.class);
		when(model.getServoyProject("sol")).thenReturn(project);
		finderStatic = Mockito.mockStatic(ServoyModelFinder.class);
		finderStatic.when(ServoyModelFinder::getServoyModel).thenReturn(model);
	}

	@AfterEach
	void tearDown() {
		finderStatic.close();
	}

	/**
	 * the options of a drop of the named element at the location, with the size (0
	 * x 0 is no size)
	 */
	private static CreateComponentOptions drop(String name, int x, int y, int width, int height) {
		CreateComponentOptions options = new CreateComponentOptions(new JSONObject());
		options.setName(name);
		options.setLocation(new Point(x, y));
		options.setSize(new Dimension(width, height));
		return options;
	}

	/**
	 * the command with the persist changes collected instead of told to the
	 * developer model
	 */
	private CreateComponentCommand command(CreateComponentOptions options, IStructuredSelection[] selection) {
		return new CreateComponentCommand(form, options, selection) {
			@Override
			protected void firePersistsChanged(List<IPersist> changes) {
				fired.add(new ArrayList<>(changes));
			}
		};
	}

	private IPersist[] create(CreateComponentOptions options) throws Exception {
		return CreateComponentCommand.createComponent(form, options, new ArrayList<>());
	}

	private IPersist single(CreateComponentOptions options) throws Exception {
		IPersist[] created = create(options);
		assertNotNull(created);
		assertEquals(1, created.length);
		return created[0];
	}

	@Test
	@DisplayName("a button and a label are graphical components with their default text, the style class of the drop, and the location and size")
	void buttonAndLabel() throws Exception {
		CreateComponentOptions button = drop("servoydefault-button", 10, 20, 90, 30);
		button.setStyleClass("btn");
		CreateComponentOptions label = drop("servoydefault-label", 30, 40, 0, 0);
		label.setText("Name:");

		GraphicalComponent createdButton = assertInstanceOf(GraphicalComponent.class, single(button));
		GraphicalComponent createdLabel = assertInstanceOf(GraphicalComponent.class, single(label));

		assertAll(() -> assertEquals("button", createdButton.getText()),
				() -> assertEquals("btn", createdButton.getStyleClass()),
				() -> assertEquals(new Point(10, 20), CSSPositionUtils.getLocation(createdButton)),
				() -> assertEquals(new Dimension(90, 30), CSSPositionUtils.getSize(createdButton)),
				() -> assertEquals("Name:", createdLabel.getText()), () -> assertNull(createdLabel.getStyleClass()),
				() -> assertEquals(new Point(30, 40), CSSPositionUtils.getLocation(createdLabel)),
				() -> assertEquals(2, form.getAllObjectsAsList().size()));
	}

	@Test
	@DisplayName("a label without text gets the text label")
	void labelDefaultText() throws Exception {
		assertEquals("label",
				assertInstanceOf(GraphicalComponent.class, single(drop("servoydefault-label", 0, 0, 0, 0))).getText());
	}

	@Test
	@DisplayName("each field component is a field with its own display type")
	void fields() throws Exception {
		Map<String, Integer> displayTypes = Map.ofEntries(
				Map.entry("servoydefault-combobox", Integer.valueOf(Field.COMBOBOX)),
				Map.entry("servoydefault-textfield", Integer.valueOf(Field.TEXT_FIELD)),
				Map.entry("servoydefault-textarea", Integer.valueOf(Field.TEXT_AREA)),
				Map.entry("servoydefault-password", Integer.valueOf(Field.PASSWORD)),
				Map.entry("servoydefault-calendar", Integer.valueOf(Field.CALENDAR)),
				Map.entry("servoydefault-typeahead", Integer.valueOf(Field.TYPE_AHEAD)),
				Map.entry("servoydefault-spinner", Integer.valueOf(Field.SPINNER)),
				Map.entry("servoydefault-check", Integer.valueOf(Field.CHECKS)),
				Map.entry("servoydefault-checkgroup", Integer.valueOf(Field.CHECKS)),
				Map.entry("servoydefault-radio", Integer.valueOf(Field.RADIOS)),
				Map.entry("servoydefault-radiogroup", Integer.valueOf(Field.RADIOS)),
				Map.entry("servoydefault-imagemedia", Integer.valueOf(Field.IMAGE_MEDIA)),
				Map.entry("servoydefault-listbox", Integer.valueOf(Field.LIST_BOX)),
				Map.entry("servoydefault-htmlarea", Integer.valueOf(Field.HTML_AREA)));

		for (Map.Entry<String, Integer> entry : displayTypes.entrySet()) {
			Field field = assertInstanceOf(Field.class, single(drop(entry.getKey(), 5, 6, 70, 20)), entry.getKey());
			assertAll(entry.getKey(), () -> assertEquals(entry.getValue().intValue(), field.getDisplayType()),
					() -> assertEquals(new Point(5, 6), CSSPositionUtils.getLocation(field)),
					() -> assertEquals(new Dimension(70, 20), CSSPositionUtils.getSize(field)));
		}
		assertTrue(assertInstanceOf(Field.class, single(drop("servoydefault-htmlarea", 0, 0, 0, 0))).getEditable());
	}

	@Test
	@DisplayName("a tab panel, a split pane (horizontal) and a rectangle are created with a unique name, orientation and line size")
	void panelsAndRectangle() throws Exception {
		TabPanel tabs = assertInstanceOf(TabPanel.class, single(drop("servoydefault-tabpanel", 1, 2, 300, 200)));
		TabPanel split = assertInstanceOf(TabPanel.class, single(drop("servoydefault-splitpane", 3, 4, 300, 200)));
		RectShape rectangle = assertInstanceOf(RectShape.class, single(drop("servoydefault-rectangle", 5, 6, 40, 40)));

		assertAll(() -> assertTrue(tabs.getName().startsWith("tabpanel_"), tabs.getName()),
				() -> assertEquals(new Dimension(300, 200), CSSPositionUtils.getSize(tabs)),
				() -> assertEquals(TabPanel.SPLIT_HORIZONTAL, split.getTabOrientation()),
				() -> assertTrue(split.getName().startsWith("tabpanel_")),
				() -> assertEquals(1, rectangle.getLineSize()),
				() -> assertEquals(new Point(5, 6), CSSPositionUtils.getLocation(rectangle)),
				() -> assertEquals(false, tabs.getName().equals(split.getName())));
	}

	@Test
	@DisplayName("another name creates the web component of that spec, with the initial values of the spec and a default size of 200 by 100")
	void webComponentFromSpec() throws Exception {
		WebComponent button = assertInstanceOf(WebComponent.class,
				single(drop(DesignerTestSolution.BUTTON, 15, 25, 0, 0)));

		assertAll(() -> assertEquals(DesignerTestSolution.BUTTON, button.getTypeName()),
				() -> assertTrue(button.getName().startsWith("button_"), button.getName()),
				() -> assertEquals("Button", button.getProperty("text")),
				() -> assertEquals(new Point(15, 25), CSSPositionUtils.getLocation(button)),
				() -> assertEquals(new Dimension(200, 100), CSSPositionUtils.getSize(button)));
	}

	@Test
	@DisplayName("the properties of the drop that the spec knows are set on the web component instead of the initial value; the size of the drop wins over the default")
	void webComponentProperties() throws Exception {
		CreateComponentOptions options = new CreateComponentOptions(
				new JSONObject().put("text", "Save").put("unknown", "x"));
		options.setName(DesignerTestSolution.BUTTON);
		options.setLocation(new Point(0, 0));
		options.setSize(new Dimension(120, 40));

		WebComponent button = assertInstanceOf(WebComponent.class, single(options));

		assertAll(() -> assertEquals("Save", button.getProperty("text")),
				() -> assertNull(button.getProperty("unknown")),
				() -> assertEquals(new Dimension(120, 40), CSSPositionUtils.getSize(button)));
	}

	@Test
	@DisplayName("a ghost dragged on a component becomes a custom type in the array property of that component, at the given index")
	void ghostCustomType() throws Exception {
		WebComponent panel = form.createNewWebComponent("panel1", DesignerTestSolution.TABPANEL);
		CreateComponentOptions first = new CreateComponentOptions(new JSONObject());
		first.setType("tab");
		first.setDropTarget(PersistIdentifier.fromPersist(panel));
		first.setGhostPropertyName("tabs");

		IPersist[] firstCreated = create(first);
		CreateComponentOptions second = new CreateComponentOptions(new JSONObject());
		second.setType("tab");
		second.setDropTarget(PersistIdentifier.fromPersist(panel));
		second.setGhostPropertyName("tabs");
		second.setIndex(Integer.valueOf(0));
		IPersist[] secondCreated = create(second);

		IChildWebObject[] tabs = (IChildWebObject[]) panel.getProperty("tabs");
		assertAll(() -> assertEquals(1, firstCreated.length),
				() -> assertInstanceOf(WebCustomType.class, firstCreated[0]), () -> assertEquals(2, tabs.length),
				() -> assertSame(secondCreated[0], tabs[0]), () -> assertSame(firstCreated[0], tabs[1]));
	}

	@Test
	@DisplayName("an element dragged with its uuid is cloned with a new name at the location of the drop")
	void cloneByUuid() throws Exception {
		GraphicalComponent original = form.createNewGraphicalComponent(new Point(10, 10));
		original.setName("original");
		original.setSize(new Dimension(50, 20));
		CreateComponentOptions options = new CreateComponentOptions(new JSONObject());
		options.setUuid(PersistIdentifier.fromPersist(original));
		options.setLocation(new Point(100, 120));
		options.setSize(new Dimension(0, 0));

		IPersist[] created = CreateComponentCommand.createComponent(form, options, new ArrayList<>(), () -> VALIDATOR);

		GraphicalComponent copy = assertInstanceOf(GraphicalComponent.class, created[0]);
		assertAll(() -> assertEquals(1, created.length),
				() -> assertEquals(false, copy.getUUID().equals(original.getUUID())),
				() -> assertEquals(new Point(100, 120), CSSPositionUtils.getLocation(copy)),
				() -> assertEquals(new Dimension(50, 20), CSSPositionUtils.getSize(copy)),
				() -> assertEquals(2, form.getAllObjectsAsList().size()));
	}

	@Test
	@DisplayName("nothing is created without a name, a type or a uuid, or for a uuid that is not on the form")
	void nothingToCreate() throws Exception {
		CreateComponentOptions unknownUuid = new CreateComponentOptions(new JSONObject());
		unknownUuid.setUuid(PersistIdentifier.fromSimpleUUID(com.servoy.j2db.util.UUID.randomUUID()));

		assertAll(() -> assertNull(create(new CreateComponentOptions(new JSONObject()))),
				() -> assertNull(create(unknownUuid)), () -> assertEquals(0, form.getAllObjectsAsList().size()));
	}

	@Test
	@DisplayName("in a responsive form a component dropped last (the editor sends 0, 0 as location) gets the location after the last sibling")
	void responsiveLast() throws Exception {
		form.setResponsiveLayout(true);
		WebComponent first = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		first.setLocation(new Point(1, 1));
		WebComponent second = form.createNewWebComponent("b2", DesignerTestSolution.BUTTON);
		second.setLocation(new Point(2, 2));

		WebComponent created = assertInstanceOf(WebComponent.class,
				single(drop(DesignerTestSolution.BUTTON, 0, 0, 0, 0)));

		assertEquals(new Point(3, 3), created.getLocation());
	}

	@Test
	@DisplayName("in a responsive form a component dropped before a sibling is ordered before it: the siblings are renumbered, and the order is first, new, second")
	void responsiveBeforeSibling() throws Exception {
		form.setResponsiveLayout(true);
		WebComponent first = form.createNewWebComponent("b1", DesignerTestSolution.BUTTON);
		first.setLocation(new Point(1, 1));
		WebComponent second = form.createNewWebComponent("b2", DesignerTestSolution.BUTTON);
		second.setLocation(new Point(2, 2));
		CreateComponentOptions options = drop(DesignerTestSolution.BUTTON, 0, 0, 0, 0);
		options.setRightSibling(PersistIdentifier.fromPersist(second));
		List<IPersist> changed = new ArrayList<>();

		WebComponent created = assertInstanceOf(WebComponent.class,
				CreateComponentCommand.createComponent(form, options, changed)[0]);

		// the new component is one of the siblings while they are numbered, with the
		// location 0, 0 it is the first and takes the number 1 for a moment;
		// the numbers 2 (first), 3 (new) and 4 (second) keep the order first, new,
		// second
		assertAll(() -> assertEquals(new Point(2, 2), ((ISupportBounds) first).getLocation()),
				() -> assertEquals(new Point(3, 3), created.getLocation()),
				() -> assertEquals(new Point(4, 4), ((ISupportBounds) second).getLocation()),
				() -> assertTrue(changed.contains(first)), () -> assertTrue(changed.contains(second)));
	}

	@Test
	@DisplayName("in an empty responsive form the first component is at 1; an unknown right sibling puts the component after the last one")
	void responsiveUnknownSibling() throws Exception {
		form.setResponsiveLayout(true);
		CreateComponentOptions onEmpty = drop(DesignerTestSolution.BUTTON, 0, 0, 0, 0);
		WebComponent firstCreated = assertInstanceOf(WebComponent.class, single(onEmpty));
		CreateComponentOptions unknownSibling = drop(DesignerTestSolution.BUTTON, 0, 0, 0, 0);
		unknownSibling.setRightSibling(PersistIdentifier.fromSimpleUUID(com.servoy.j2db.util.UUID.randomUUID()));

		WebComponent secondCreated = assertInstanceOf(WebComponent.class, single(unknownSibling));

		assertAll(() -> assertEquals(new Point(1, 1), firstCreated.getLocation()),
				() -> assertEquals(new Point(2, 2), secondCreated.getLocation()));
	}

	@Test
	@DisplayName("executing the command creates the elements, tells the model about them and selects the first one unless the old selection is kept")
	void execute() throws Exception {
		IStructuredSelection[] selection = new IStructuredSelection[] { new StructuredSelection("old") };
		CreateComponentCommand command = command(drop("servoydefault-label", 1, 2, 0, 0), selection);

		command.execute();

		GraphicalComponent label = assertInstanceOf(GraphicalComponent.class, form.getAllObjectsAsList().get(0));
		CreateComponentOptions keep = drop("servoydefault-button", 1, 2, 0, 0);
		keep.setKeepOldSelection(true);
		IStructuredSelection[] kept = new IStructuredSelection[] { new StructuredSelection("old") };
		command(keep, kept).execute();

		assertAll(() -> assertEquals(1, fired.size() >= 1 ? 1 : 0), () -> assertTrue(fired.get(0).contains(label)),
				() -> assertEquals(PersistContext.create(label, form), selection[0].getFirstElement()),
				() -> assertEquals("old", kept[0].getFirstElement()), () -> assertEquals(2, fired.size()));
	}

	@Test
	@DisplayName("executing a command that creates nothing tells nobody and keeps the selection")
	void executeNothing() throws Exception {
		IStructuredSelection[] selection = new IStructuredSelection[] { new StructuredSelection("old") };

		command(new CreateComponentOptions(new JSONObject()), selection).execute();

		assertAll(() -> assertTrue(fired.isEmpty()), () -> assertEquals("old", selection[0].getFirstElement()));
	}

	@Test
	@DisplayName("undo deletes what the command created and tells the model about it")
	void undo() throws Exception {
		CreateComponentCommand command = command(drop("servoydefault-label", 1, 2, 0, 0), null);
		command.execute();
		IPersist label = form.getAllObjectsAsList().get(0);

		command.undo();

		assertAll(() -> assertEquals(0, form.getAllObjectsAsList().size()), () -> assertEquals(2, fired.size()),
				() -> assertEquals(List.of(label), fired.get(1)));
	}

	@Test
	@DisplayName("a tab ghost dropped on a tab panel becomes a new tab of that panel, with a unique text and the location of the drop")
	void tabOnTabPanel() throws Exception {
		TabPanel panel = form.createNewTabPanel("tabs");
		CreateComponentOptions options = new CreateComponentOptions(new JSONObject());
		options.setType("tab");
		options.setDropTarget(PersistIdentifier.fromPersist(panel));
		options.setLocation(new Point(7, 8));

		IPersist[] created = create(options);

		Tab tab = assertInstanceOf(Tab.class, created[0]);
		assertAll(() -> assertEquals(1, created.length), () -> assertSame(panel, tab.getParent()),
				() -> assertTrue(tab.getText().startsWith("tab_"), tab.getText()),
				() -> assertEquals(new Point(7, 8), tab.getLocation()));
	}

	@Test
	@DisplayName("a web component dropped on a portal is created in the portal as a component of the dropped spec")
	void webComponentInPortal() throws Exception {
		Portal portal = form.createNewPortal("portal", new Point(0, 0));
		CreateComponentOptions options = drop(DesignerTestSolution.BUTTON, 3, 4, 50, 20);
		options.setDropTarget(PersistIdentifier.fromPersist(portal));

		WebComponent button = assertInstanceOf(WebComponent.class, single(options));

		assertAll(() -> assertSame(portal, button.getParent()), () -> assertEquals(DesignerTestSolution.BUTTON, button.getTypeName()),
				() -> assertEquals(1, portal.getAllObjectsAsList().size()), () -> assertEquals(1, form.getAllObjectsAsList().size()));
	}
}
