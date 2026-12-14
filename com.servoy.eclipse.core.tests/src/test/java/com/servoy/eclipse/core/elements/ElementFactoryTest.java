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
package com.servoy.eclipse.core.elements;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Cursor;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.swing.border.EmptyBorder;

import org.eclipse.swt.graphics.Point;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.sablo.specification.WebObjectSpecification;

import com.servoy.base.persistence.IMobileProperties;
import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.core.elements.ElementFactory.INameGenerate;
import com.servoy.eclipse.core.elements.ElementFactory.RelatedForm;
import com.servoy.eclipse.core.tests.utils.CoreTestSolution;
import com.servoy.eclipse.core.util.TemplateElementHolder;
import com.servoy.j2db.FormController;
import com.servoy.j2db.persistence.BaseComponent;
import com.servoy.j2db.persistence.Bean;
import com.servoy.j2db.persistence.CSSPosition;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.FormElementGroup;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.IAnchorConstants;
import com.servoy.j2db.persistence.IDataProvider;
import com.servoy.j2db.persistence.IFormElement;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IValidateName;
import com.servoy.j2db.persistence.Media;
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.RectShape;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Tab;
import com.servoy.j2db.persistence.TabPanel;
import com.servoy.j2db.persistence.Template;
import com.servoy.j2db.persistence.ValidatorSearchContext;
import com.servoy.j2db.util.Pair;
import com.servoy.j2db.util.UUID;

/**
 * ElementFactory on real persists: an in-memory solution with real forms, the model replaced by a mock that returns a name
 * validator and a flattened solution over that solution.
 */
class ElementFactoryTest
{
	/** a name validator that rejects the names in a set, as the real one rejects names that are in use */
	private static final class TakenNames implements IValidateName
	{
		final Set<String> taken = new HashSet<>();

		@Override
		public void checkName(String nameToCheck, UUID skip_element_uuid, ValidatorSearchContext searchContext, boolean sqlRelated)
			throws RepositoryException
		{
			if (taken.contains(nameToCheck)) throw new RepositoryException("name in use: " + nameToCheck);
		}
	}

	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final TakenNames validator = new TakenNames();
	private Solution solution;
	private Form form;

	@BeforeEach
	void setUp() throws Exception
	{
		solution = CoreTestSolution.newSolution("elements");
		form = solution.createNewForm(validator, null, "orders", null, false, new Dimension(300, 200));
		ServoyModelManager.setModelForTests(model);
		when(model.getNameValidator()).thenReturn(validator);
		when(model.getEditingFlattenedSolution(org.mockito.ArgumentMatchers.any())).thenReturn(CoreTestSolution.flattened(solution));
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
	}

	private static java.awt.Point location(BaseComponent component)
	{
		return component.getLocation();
	}

	@Test
	void aNewLabelIsTransparentAndPlacedOnTopOfTheOtherElements() throws RepositoryException
	{
		GraphicalComponent first = ElementFactory.createLabel(form, "first", new Point(5, 6));
		first.setFormIndex(4);

		GraphicalComponent label = ElementFactory.createLabel(form, "Name", null);

		assertEquals("Name", label.getText());
		assertTrue(label.getTransparent());
		assertEquals(new java.awt.Point(0, 0), location(label));
		assertEquals(new java.awt.Point(5, 6), location(first));
		assertEquals(5, label.getFormIndex());
	}

	@Test
	void theFirstElementKeepsFormIndexZero() throws RepositoryException
	{
		assertEquals(0, ElementFactory.createLabel(form, "only", null).getFormIndex());
	}

	@Test
	void aNewButtonCallsTheMethodAndHasAHandCursor() throws RepositoryException
	{
		ScriptMethod method = form.createNewScriptMethod(validator, "onSave");

		GraphicalComponent button = ElementFactory.createButton(form, method, "Save", new Point(10, 20));
		GraphicalComponent withoutMethod = ElementFactory.createButton(form, null, "None", null);

		assertEquals(method.getUUID().toString(), button.getOnActionMethodID());
		assertEquals("Save", button.getText());
		assertEquals(Cursor.HAND_CURSOR, button.getRolloverCursor());
		assertEquals(new java.awt.Point(10, 20), location(button));
		assertNull(withoutMethod.getOnActionMethodID());
	}

	@Test
	void aRectangleAndABeanAreCreatedWhereAsked() throws RepositoryException
	{
		RectShape rect = (RectShape)ElementFactory.createRectShape(form, new Point(3, 4));
		Bean bean = (Bean)ElementFactory.createBean(form, "com.example.Bean", new Point(7, 8));

		assertEquals(1, rect.getLineSize());
		assertEquals(new Dimension(70, 70), rect.getSize());
		assertEquals(new java.awt.Point(3, 4), rect.getLocation());
		assertEquals("com.example.Bean", bean.getBeanClassName());
		assertTrue(bean.getName().startsWith("bean_"), bean.getName());
		assertEquals(new java.awt.Point(7, 8), bean.getLocation());
	}

	@Test
	void theFormListItemsAreMarkedForTheMobileList() throws RepositoryException
	{
		IPersist[] items = ElementFactory.addFormListItems(form, null, new Point(100, 200));

		GraphicalComponent button = (GraphicalComponent)items[0];
		GraphicalComponent subtext = (GraphicalComponent)items[1];
		Field count = (Field)items[2];
		Field image = (Field)items[3];
		assertEquals(Boolean.TRUE, button.getCustomMobileProperty(IMobileProperties.LIST_ITEM_BUTTON.propertyName));
		assertEquals(Boolean.TRUE, subtext.getCustomMobileProperty(IMobileProperties.LIST_ITEM_SUBTEXT.propertyName));
		assertEquals(Boolean.TRUE, count.getCustomMobileProperty(IMobileProperties.LIST_ITEM_COUNT.propertyName));
		assertEquals(Boolean.TRUE, image.getCustomMobileProperty(IMobileProperties.LIST_ITEM_IMAGE.propertyName));
		assertFalse(count.getEditable());
		assertFalse(image.getEditable());
		assertEquals("list", button.getText());
		assertEquals(new java.awt.Point(110, 220), button.getLocation());
		assertEquals(new java.awt.Point(140, 240), count.getLocation());
	}

	@Test
	void theFormListItemsOfAnInsetListGoInThePortal() throws RepositoryException
	{
		Portal portal = form.createNewPortal("inset", new java.awt.Point(0, 0));

		IPersist[] items = ElementFactory.addFormListItems(form, portal, null);

		for (IPersist item : items)
		{
			assertEquals(portal, item.getParent());
		}
	}

	@Test
	void aMobileFieldWithTitleIsALabelAndAFieldInOneGroup() throws RepositoryException
	{
		Pair<Field, GraphicalComponent> pair = ElementFactory.createMobileFieldWithTitle(form, new Point(10, 10));

		Field field = pair.getLeft();
		GraphicalComponent title = pair.getRight();
		assertNotNull(field.getGroupID());
		assertEquals(field.getGroupID(), title.getGroupID());
		assertEquals("Title", title.getText());
		assertEquals(Boolean.TRUE, title.getCustomMobileProperty(IMobileProperties.COMPONENT_TITLE.propertyName));
		int anchors = IAnchorConstants.EAST | IAnchorConstants.WEST | IAnchorConstants.NORTH;
		assertEquals(anchors, field.getAnchors());
		assertEquals(anchors, title.getAnchors());
		// the field is one pixel lower so the order by y position puts it after the title
		assertEquals(new java.awt.Point(10, 11), field.getLocation());
	}

	@Test
	void aFreeNameIsKeptAndATakenNameIsGeneratedUntilItIsFree() throws RepositoryException
	{
		validator.taken.add("field");
		validator.taken.add("fieldc");

		assertEquals("label", ElementFactory.createUniqueName(form, 13, "label", INameGenerate.GENERATE_NAME_PREPEND_CHAR));
		assertEquals("fieldcc", ElementFactory.createUniqueName(form, 13, "field", INameGenerate.GENERATE_NAME_PREPEND_CHAR));
		assertEquals("field_1", ElementFactory.createUniqueName(form, 13, "field", INameGenerate.GENERATE_NAME_PREPEND_N));
		assertNull(ElementFactory.createUniqueName(form, 13, null, INameGenerate.GENERATE_NAME_PREPEND_N));
	}

	@Test
	void aNameThatStaysTakenFailsAfterAHundredTries()
	{
		INameGenerate alwaysTaken = (name, i) -> {
			validator.taken.add(name + i);
			return name + i;
		};
		validator.taken.add("x");

		RepositoryException e = assertThrows(RepositoryException.class, () -> ElementFactory.createUniqueName(form, 13, "x", alwaysTaken));
		assertTrue(e.getMessage().startsWith("Cannot create new unique name for 'x'"), e.getMessage());
	}

	@Test
	void aCopyInTheSameFormGetsANewNameTheGivenLocationAndANewNamedGroup() throws RepositoryException
	{
		GraphicalComponent original = ElementFactory.createLabel(form, "Name", new Point(5, 5));
		original.setName("lbl");
		original.setGroupID("header");
		validator.taken.add("header");
		Map<String, String> groupMap = new HashMap<>();

		GraphicalComponent copy = (GraphicalComponent)ElementFactory.copyComponent(form, original, 40, 50, 13, groupMap);

		assertNotEquals(original.getUUID(), copy.getUUID());
		assertTrue(copy.getName().matches("lbl_copy\\d+"), copy.getName());
		assertEquals(new java.awt.Point(40, 50), copy.getLocation());
		assertEquals("headerc", copy.getGroupID());
		assertEquals(Map.of("header", "headerc"), groupMap);
		assertEquals("Name", copy.getText());
	}

	@Test
	void copiesOfTheSameGroupStayInOneNewGroupAndAnAnonymousGroupGetsAUuid() throws RepositoryException
	{
		String anonymous = UUID.randomUUID().toString();
		GraphicalComponent a = ElementFactory.createLabel(form, "a", null);
		GraphicalComponent b = ElementFactory.createLabel(form, "b", null);
		a.setGroupID(anonymous);
		b.setGroupID(anonymous);
		Map<String, String> groupMap = new HashMap<>();

		IFormElement copyA = (IFormElement)ElementFactory.copyComponent(form, a, 0, 0, 13, groupMap);
		IFormElement copyB = (IFormElement)ElementFactory.copyComponent(form, b, 0, 0, 13, groupMap);

		assertNotEquals(anonymous, copyA.getGroupID());
		assertNotNull(UUID.fromString(copyA.getGroupID()));
		assertEquals(copyA.getGroupID(), copyB.getGroupID());
		assertNull(((IFormElement)ElementFactory.copyComponent(form, a, 0, 0, 13, null)).getGroupID());
	}

	@Test
	void aCopyToAnotherFormKeepsTheOriginalNameWhenItIsFreeThere() throws RepositoryException
	{
		Form other = solution.createNewForm(validator, null, "customers", null, false, new Dimension(300, 200));
		GraphicalComponent original = ElementFactory.createLabel(form, "Name", null);
		original.setName("lbl");

		GraphicalComponent copy = (GraphicalComponent)ElementFactory.copyComponent(other, original, 1, 2, 13, null);

		assertEquals(other, copy.getParent());
		assertEquals("lbl", copy.getName());
	}

	@Test
	void aCopyInACssPositionFormMovesTheLeftAndTopThatAreInPixels() throws RepositoryException
	{
		form.setUseCssPosition(Boolean.TRUE);
		GraphicalComponent original = form.createNewGraphicalComponent(new java.awt.Point(0, 0));
		original.setCssPosition(new CSSPosition("10", "-1", "-1", "20", "80", "20"));

		GraphicalComponent copy = (GraphicalComponent)ElementFactory.copyComponent(form, original, 70, 90, 13, null);

		CSSPosition position = copy.getCssPosition();
		assertEquals("90", position.top);
		assertEquals("70", position.left);
		assertEquals("80", position.width);
		assertEquals("10", original.getCssPosition().top);
	}

	@Test
	void theFormBorderIsBuiltFromTheBorderTypeOfTheForm()
	{
		assertNull(ElementFactory.getFormBorder(null, null));
		assertNull(ElementFactory.getFormBorder(null, form));
		form.setBorderType("EmptyBorder,1,2,3,4");

		assertInstanceOf(EmptyBorder.class, ElementFactory.getFormBorder(null, form));
	}

	@Test
	void theFormSizeAddsTheBorderAndTheDefaultNavigator()
	{
		// no border: 2 pixels around; the default navigator of a record view is 70 wide and 160 high
		assertEquals(new Dimension(304 + 70, 204), ElementFactory.calculateFormSize(null, form));

		form.setBorderType("EmptyBorder,1,2,3,4");
		form.setNavigatorID(Form.NAVIGATOR_NONE);
		assertEquals(new Dimension(306, 204), ElementFactory.calculateFormSize(null, form));
	}

	@Test
	void aTableViewHasNoDefaultNavigator()
	{
		form.setView(FormController.TABLE_VIEW);

		assertEquals(new Dimension(304, 204), ElementFactory.calculateFormSize(null, form));
	}

	@Test
	void aCustomNavigatorFormAddsItsOwnSizeAndANavigatorCycleStops() throws RepositoryException
	{
		Form navigator = solution.createNewForm(validator, null, "nav", null, false, new Dimension(100, 400));
		form.setNavigatorID(navigator.getUUID().toString());
		navigator.setNavigatorID(form.getUUID().toString());

		// the navigator's own navigator (form again) was already processed, so it adds nothing
		assertEquals(new Dimension(304 + 104, 404), ElementFactory.calculateFormSize(null, form));
		assertNull(ElementFactory.calculateFormSize(null, null));
	}

	@Test
	void tabsOnAFormMakeANewTabPanelWithAFreeNameSizedToTheLargestForm() throws RepositoryException
	{
		form.createNewTabPanel("tabs");
		Form detail = solution.createNewForm(validator, null, "detail", null, false, new Dimension(200, 100));
		detail.setNavigatorID(Form.NAVIGATOR_NONE);
		Relation relation = solution.createNewRelation(validator, "orders_to_detail", null, null, 0);

		IPersist[] created = ElementFactory.createTabs(null, form, new Object[] { new RelatedForm(new Relation[] { relation }, detail), "not a form" },
			new Point(100, 50), 1, null);

		TabPanel tabPanel = (TabPanel)created[0];
		assertEquals(1, created.length);
		assertEquals("tabs_1", tabPanel.getName());
		assertEquals(1, tabPanel.getTabOrientation());
		assertTrue(tabPanel.getTransparent());
		assertEquals(new Dimension(204, 104), tabPanel.getSize());
		Tab tab = (Tab)tabPanel.getTabs().next();
		assertEquals("detail", tab.getText());
		assertEquals("orders_to_detail", tab.getRelationName());
		assertEquals(detail.getUUID().toString(), tab.getContainsFormID());
		assertEquals(new java.awt.Point(100, 80), tab.getLocation());
	}

	@Test
	void tabsWithoutFormsGetTheDefaultSizeAndANameHint() throws RepositoryException
	{
		TabPanel tabPanel = (TabPanel)ElementFactory.createTabs(null, form, null, null, 0, "details")[0];

		assertEquals("details", tabPanel.getName());
		assertEquals(new Dimension(280, 150), tabPanel.getSize());
	}

	@Test
	void tabsAddedToATabPanelFollowTheLineOfTheLastTwoTabs() throws RepositoryException
	{
		TabPanel tabPanel = form.createNewTabPanel("tabs");
		Form detail = solution.createNewForm(validator, null, "detail", null, false, new Dimension(200, 100));
		tabPanel.createNewTab("one", null, detail).setLocation(new java.awt.Point(10, 30));
		tabPanel.createNewTab("two", null, detail).setLocation(new java.awt.Point(90, 30));

		IPersist[] created = ElementFactory.createTabs(null, tabPanel, new Object[] { new RelatedForm(new Relation[0], detail) }, null, 0, null);

		assertEquals(1, created.length);
		assertEquals(new java.awt.Point(170, 30), ((Tab)created[0]).getLocation());
		assertNull(ElementFactory.createTabs(null, form.createNewPortal("p", new java.awt.Point(0, 0)), null, null, 0, null));
	}

	@Test
	void anEmptyPortalGetsAFreeNameAndIsPlacedOnTop() throws RepositoryException
	{
		validator.taken.add("portal");
		ElementFactory.createLabel(form, "x", null).setFormIndex(3);

		Portal portal = ElementFactory.createPortal(form, new Object[0], false, false, false, false, new Point(4, 5), "portal");

		assertEquals("portal_1", portal.getName());
		assertEquals(new java.awt.Point(4, 5), portal.getLocation());
		assertEquals(4, portal.getFormIndex());
	}

	@Test
	void relatedFormsAreEqualForTheSameFormAndRelations() throws RepositoryException
	{
		Relation relation = solution.createNewRelation(validator, "r", null, null, 0);
		RelatedForm a = new RelatedForm(new Relation[] { relation }, form);
		RelatedForm b = new RelatedForm(new Relation[] { relation }, form);

		assertEquals(a, b);
		assertEquals(a.hashCode(), b.hashCode());
		assertNotEquals(a, new RelatedForm(null, form));
		assertNotEquals(a, new RelatedForm(new Relation[] { relation }, null));
		assertNotEquals(new RelatedForm(null, null), a);
		assertEquals(new RelatedForm(null, null), new RelatedForm(null, null));
		assertNotEquals(a, "a");
		assertFalse(a.equals(null));
	}

	/** a place-fields configuration whose answers the tests set */
	private static final class Configuration implements IPlaceDataProviderConfiguration
	{
		List<Pair<IDataProvider, Object>> dataProviders = new ArrayList<>();
		boolean withLabels;
		boolean horizontally;
		boolean onTop;
		boolean fillText;
		boolean fillName;
		boolean i18n;
		String i18nPrefix;
		Dimension fieldSize = new Dimension(-1, -1);
		Dimension labelSize = new Dimension(-1, -1);

		@Override
		public List<Pair<IDataProvider, Object>> getDataProvidersConfig()
		{
			return dataProviders;
		}

		@Override
		public int getFieldSpacing()
		{
			return -1;
		}

		@Override
		public boolean isFillName()
		{
			return fillName;
		}

		@Override
		public boolean isFillText()
		{
			return fillText;
		}

		@Override
		public boolean isPlaceOnTop()
		{
			return onTop;
		}

		@Override
		public boolean isPlaceWithLabels()
		{
			return withLabels;
		}

		@Override
		public String getLabelComponent()
		{
			return null;
		}

		@Override
		public int getLabelSpacing()
		{
			return -1;
		}

		@Override
		public boolean isPlaceHorizontally()
		{
			return horizontally;
		}

		@Override
		public Dimension getFieldSize()
		{
			return fieldSize;
		}

		@Override
		public Dimension getLabelSize()
		{
			return labelSize;
		}

		@Override
		public boolean isAutomaticI18N()
		{
			return i18n;
		}

		@Override
		public String getI18NPrefix()
		{
			return i18nPrefix;
		}

		/** places the data provider as the given servoydefault component */
		Configuration add(String dataProviderID, String component)
		{
			IDataProvider dataProvider = mock(IDataProvider.class);
			when(dataProvider.getDataProviderID()).thenReturn(dataProviderID);
			WebObjectSpecification spec = mock(WebObjectSpecification.class);
			when(spec.getName()).thenReturn(component);
			dataProviders.add(new Pair<>(dataProvider, spec));
			return this;
		}
	}

	@Test
	void withoutDataProvidersOneEmptyFieldIsPlaced() throws RepositoryException
	{
		Configuration configuration = new Configuration();
		configuration.dataProviders = null;

		IPersist[] placed = ElementFactory.createFields(form, configuration, null, new Point(3, 4));

		assertEquals(1, placed.length);
		assertNull(((Field)placed[0]).getDataProviderID());
		assertEquals(new java.awt.Point(3, 4), ((Field)placed[0]).getLocation());
		assertNull(ElementFactory.createFields(form, new Configuration(), null, null));
	}

	@ParameterizedTest
	@CsvSource({ "servoydefault-combobox, 2", "servoydefault-textfield, 0", "servoydefault-textarea, 1", "servoydefault-password, 6", "servoydefault-calendar, 5", "servoydefault-typeahead, 10", "servoydefault-spinner, 13", "servoydefault-check, 4", "servoydefault-checkgroup, 4", "servoydefault-radio, 3", "servoydefault-radiogroup, 3", "servoydefault-imagemedia, 9", "servoydefault-listbox, 11", "servoydefault-htmlarea, 8" })
	void eachServoydefaultFieldGetsItsDisplayTypeAndTheDataProvider(String component, int displayType) throws RepositoryException
	{
		IPersist[] placed = ElementFactory.createFields(form, new Configuration().add("orders.amount", component), null, new Point(0, 0));

		Field field = (Field)placed[0];
		assertEquals(displayType, field.getDisplayType());
		assertEquals("orders.amount", field.getDataProviderID());
	}

	@Test
	void theDisplayTypeConstantsMatchTheTableOfTheParameterizedTest()
	{
		assertArrayEquals(new int[] { 0, 1, 2, 3, 4, 5, 6, 8, 9, 10, 11, 13 },
			new int[] { Field.TEXT_FIELD, Field.TEXT_AREA, Field.COMBOBOX, Field.RADIOS, Field.CHECKS, Field.CALENDAR, Field.PASSWORD, Field.HTML_AREA, Field.IMAGE_MEDIA, Field.TYPE_AHEAD, Field.LIST_BOX, Field.SPINNER });
	}

	@Test
	void aServoydefaultButtonLabelAndRectangleAreGraphicalComponentsAndAShape() throws RepositoryException
	{
		Configuration configuration = new Configuration().add("orders.status", "servoydefault-button").add("orders.note", "servoydefault-label")
			.add("orders.box", "servoydefault-rectangle");

		IPersist[] placed = ElementFactory.createFields(form, configuration, null, new Point(0, 0));

		GraphicalComponent button = (GraphicalComponent)placed[0];
		assertEquals("button", button.getText());
		assertEquals("orders.status", button.getDataProviderID());
		assertEquals(Cursor.HAND_CURSOR, button.getRolloverCursor());
		assertEquals("orders.note", ((GraphicalComponent)placed[1]).getDataProviderID());
		assertEquals(1, ((RectShape)placed[2]).getLineSize());
	}

	@Test
	void fieldsArePlacedUnderEachOtherWithTheirNameAndText() throws RepositoryException
	{
		ElementFactory.createLabel(form, "taken", null).setName("ORDER_DATE");
		Configuration configuration = new Configuration().add("orders.order_date", "servoydefault-calendar").add("amount", "servoydefault-textfield");
		configuration.fillName = true;
		configuration.fillText = true;

		IPersist[] placed = ElementFactory.createFields(form, configuration, null, new Point(10, 20));

		Field date = (Field)placed[0];
		Field amount = (Field)placed[1];
		// the name is compared without case with the names on the form
		assertEquals("order_date1", date.getName());
		assertEquals("Order Date", date.getText());
		assertEquals(new java.awt.Point(10, 20), date.getLocation());
		assertEquals("amount", amount.getName());
		assertEquals("Amount", amount.getText());
		// 20 high plus the default spacing of 10
		assertEquals(new java.awt.Point(10, 50), amount.getLocation());
	}

	@Test
	void fieldsPlacedHorizontallyFollowTheWidthOfThePreviousField() throws RepositoryException
	{
		Configuration configuration = new Configuration().add("a", "servoydefault-textfield").add("b", "servoydefault-textfield");
		configuration.horizontally = true;
		configuration.fieldSize = new Dimension(200, 30);

		IPersist[] placed = ElementFactory.createFields(form, configuration, null, new Point(10, 20));

		assertEquals(new Dimension(200, 30), ((Field)placed[0]).getSize());
		assertEquals(new java.awt.Point(220, 20), ((Field)placed[1]).getLocation());
		assertNull(((Field)placed[0]).getName());
		assertNull(((Field)placed[0]).getText());
	}

	@Test
	void aLabelIsPlacedLeftOfItsFieldAndPointsToIt() throws RepositoryException
	{
		Configuration configuration = new Configuration().add("orders.order_date", "servoydefault-textfield");
		configuration.withLabels = true;
		configuration.fillName = true;

		IPersist[] placed = ElementFactory.createFields(form, configuration, null, new Point(10, 20));

		GraphicalComponent label = (GraphicalComponent)placed[0];
		Field field = (Field)placed[1];
		assertEquals("order_date_label", label.getName());
		assertEquals("order_date", label.getLabelFor());
		// a label always gets the text, also without fill text
		assertEquals("Order Date", label.getText());
		assertNull(field.getText());
		assertEquals(new Dimension(80, 20), label.getSize());
		// label width 80 plus the default label spacing of 20
		assertEquals(new java.awt.Point(110, 20), field.getLocation());
	}

	@Test
	void aLabelOnTopOrWhenPlacingHorizontallyIsAboveItsField() throws RepositoryException
	{
		Configuration onTop = new Configuration().add("a", "servoydefault-textfield");
		onTop.withLabels = true;
		onTop.onTop = true;
		onTop.labelSize = new Dimension(100, 25);
		Configuration horizontal = new Configuration().add("b", "servoydefault-textfield");
		horizontal.withLabels = true;
		horizontal.horizontally = true;

		IPersist[] above = ElementFactory.createFields(form, onTop, null, new Point(0, 0));
		IPersist[] horizontally = ElementFactory.createFields(form, horizontal, null, new Point(0, 100));

		assertEquals(new Dimension(100, 25), ((GraphicalComponent)above[0]).getSize());
		assertEquals(new java.awt.Point(0, 45), ((Field)above[1]).getLocation());
		assertEquals(140, ((GraphicalComponent)horizontally[0]).getSize().width);
		assertEquals(new java.awt.Point(0, 140), ((Field)horizontally[1]).getLocation());
	}

	@Test
	void automaticI18nGivesTheLabelAndTheFieldAnI18nKeyWithThePrefix() throws RepositoryException
	{
		Configuration configuration = new Configuration().add("orders.order_date", "servoydefault-textfield");
		configuration.withLabels = true;
		configuration.i18n = true;
		configuration.i18nPrefix = "orders";

		IPersist[] placed = ElementFactory.createFields(form, configuration, null, new Point(0, 0));

		assertEquals("i18n:orders.order_date_label", ((GraphicalComponent)placed[0]).getText());
		assertEquals("i18n:orders.order_date", ((Field)placed[1]).getText());
	}

	@Test
	void theFieldPositionerSnapsEveryLocation() throws RepositoryException
	{
		IFieldPositioner positioner = new IFieldPositioner()
		{
			@Override
			public Point getNextLocation(Point location)
			{
				return location == null ? new Point(1, 1) : new Point(location.x + 5, location.y + 5);
			}

			@Override
			public void setDefaultLocation(Point location)
			{
			}
		};

		IPersist[] placed = ElementFactory.createFields(form, new Configuration().add("a", "servoydefault-textfield"), positioner, null);

		// the start location from the positioner, then snapped again for the field
		assertEquals(new java.awt.Point(6, 6), ((Field)placed[0]).getLocation());
	}

	private static final String TEMPLATE = "{\"location\":\"10,10\",\"grouping\":true,\"elements\":[" +
		"{\"typeid\":7,\"name\":\"lbl\",\"text\":\"Hello\",\"location\":\"10,10\",\"size\":\"80,20\"}," +
		"{\"typeid\":4,\"name\":\"fld\",\"location\":\"10,40\",\"size\":\"140,20\"}," + "{\"typeid\":19,\"height\":300}]}";

	@Test
	void aTemplateIsAppliedAtTheLocationAsAGroup() throws RepositoryException
	{
		Template template = CoreTestSolution.newTemplate("tpl", TEMPLATE);

		Object[] applied = ElementFactory.applyTemplate(form, new TemplateElementHolder(template), new Point(100, 100), false);

		FormElementGroup group = (FormElementGroup)applied[0];
		assertEquals(1, applied.length);
		assertEquals("tpl", group.getName());
		GraphicalComponent label = findElement(GraphicalComponent.class);
		Field field = findElement(Field.class);
		assertEquals("Hello", label.getText());
		assertEquals(new java.awt.Point(110, 110), label.getLocation());
		assertEquals(new java.awt.Point(110, 140), field.getLocation());
		assertEquals("tpl", label.getGroupID());
		assertEquals("tpl", field.getGroupID());
		// the part of the template is not added to an existing form
		assertFalse(form.getParts().hasNext());
	}

	private <T extends IPersist> T findElement(Class<T> type)
	{
		for (IPersist persist : com.servoy.j2db.util.Utils.iterate(form.getAllObjects()))
		{
			if (type.isInstance(persist)) return type.cast(persist);
		}
		return null;
	}

	@Test
	void aTemplateWithoutGroupingGivesTheElementsAndATakenGroupNameIsNumbered() throws RepositoryException
	{
		validator.taken.add("tpl");
		Template template = CoreTestSolution.newTemplate("tpl", TEMPLATE.replace("\"grouping\":true", "\"grouping\":false"));

		Object[] applied = ElementFactory.applyTemplate(form, new TemplateElementHolder(template), new Point(0, 0), false);

		assertEquals(2, applied.length);
		for (Object element : applied)
		{
			assertNull(((IFormElement)element).getGroupID());
		}
	}

	@Test
	void oneElementOfATemplateIsPlacedExactlyAtTheLocation() throws RepositoryException
	{
		Template template = CoreTestSolution.newTemplate("tpl", TEMPLATE);

		Object[] applied = ElementFactory.applyTemplate(form, new TemplateElementHolder(template, 1), new Point(30, 40), false);

		assertEquals(1, applied.length);
		assertEquals(new java.awt.Point(30, 40), ((Field)applied[0]).getLocation());
	}

	@Test
	void aFormTemplateAlsoSetsTheFormPropertiesAndAddsItsParts() throws RepositoryException
	{
		Template template = CoreTestSolution.newTemplate("tpl",
			"{\"form\":{\"name\":\"ignored\",\"titleText\":\"From template\"},\"elements\":[{\"typeid\":19,\"height\":300}," +
				"{\"typeid\":7,\"text\":\"x\",\"location\":\"5,6\"}]}");

		Object[] applied = ElementFactory.applyTemplate(form, new TemplateElementHolder(template), null, true);

		assertEquals(2, applied.length);
		assertEquals("From template", form.getTitleText());
		// the form properties are replaced by those of the template, without its name: the new form wizard sets the name afterwards
		assertNull(form.getName());
		assertTrue(form.getParts().hasNext());
		// no location given and none in the template: the elements keep their own
		assertEquals(new java.awt.Point(5, 6), findElement(GraphicalComponent.class).getLocation());
	}

	@Test
	void theBoundsOfATemplateCoverItsSizedElementsOnly() throws RepositoryException
	{
		Template template = CoreTestSolution.newTemplate("tpl", TEMPLATE);
		Template unsized = CoreTestSolution.newTemplate("u", "{\"elements\":[{\"typeid\":7,\"size\":\"0,20\"}]}");

		assertEquals(new Dimension(140, 50), ElementFactory.getTemplateBoundsize(new TemplateElementHolder(template), form));
		assertEquals(new Dimension(140, 20), ElementFactory.getTemplateBoundsize(new TemplateElementHolder(template, 1), form));
		assertNull(ElementFactory.getTemplateBoundsize(new TemplateElementHolder(unsized), form));
		assertNull(ElementFactory.getTemplateBoundsize(null, form));
		assertNull(ElementFactory.getTemplateBoundsize(new TemplateElementHolder(null), form));
	}

	@Test
	void theBoundsOfACssPositionTemplateNeedTheForm() throws RepositoryException
	{
		Template template = CoreTestSolution.newTemplate("css", "{\"elements\":[{\"typeid\":7,\"cssPosition\":\"10,-1,-1,20,80,30\"}]}");

		assertEquals(new Dimension(80, 30), ElementFactory.getTemplateBoundsize(new TemplateElementHolder(template), form));
		assertNull(ElementFactory.getTemplateBoundsize(new TemplateElementHolder(template), null));
	}

	@Test
	void theElementsOfATemplateAreAllOrOne() throws RepositoryException
	{
		Template template = CoreTestSolution.newTemplate("tpl", TEMPLATE);

		assertEquals(3, ElementFactory.getTemplateElements(template, -1).size());
		assertEquals("fld", ElementFactory.getTemplateElements(template, 1).get(0).getString("name"));
		assertTrue(ElementFactory.getTemplateElements(template, 5).isEmpty());
		assertNull(ElementFactory.getTemplateElements(CoreTestSolution.newTemplate("e", "{}"), -1));
		assertNull(ElementFactory.getTemplateElements(CoreTestSolution.newTemplate("bad", "not json"), -1));
		assertNull(ElementFactory.getTemplateElements(null, -1));
	}

	@Test
	void cleaningATemplateElementMakesItsLocationRelativeAndUsesFormNames() throws Exception
	{
		Form detail = solution.createNewForm(validator, null, "detail", null, false, new Dimension(10, 10));
		JSONObject tab = new JSONObject().put("containsFormID", detail.getUUID().toString()).put("location", "30,40");
		JSONObject element = new JSONObject().put("uuid", UUID.randomUUID().toString()).put("typeid", 16).put("location", "30,40")
			.put("onActionMethodID", "not a uuid").put("items", new org.json.JSONArray().put(tab));

		JSONObject cleaned = ElementFactory.cleanTemplateElement(null, CoreTestSolution.flattened(solution), form, element, new java.awt.Point(10, 15));

		assertFalse(cleaned.has("uuid"));
		assertEquals("20,25", cleaned.getString("location"));
		assertEquals("not a uuid", cleaned.getString("onActionMethodID"));
		JSONObject cleanedTab = cleaned.getJSONArray("items").getJSONObject(0);
		assertEquals("detail", cleanedTab.getString("containsFormID"));
		assertEquals("20,25", cleanedTab.getString("location"));
	}

	@Test
	void cleaningACssPositionMovesOnlyThePixelLeftAndTop() throws Exception
	{
		JSONObject pixels = new JSONObject().put("cssPosition", "50,-1,-1,60,80,20").put("location", "60,50").put("size", "80,20");
		JSONObject percent = new JSONObject().put("cssPosition", "10%,-1,-1,20%,80,20");

		JSONObject cleaned = ElementFactory.cleanTemplateElement(null, CoreTestSolution.flattened(solution), form, pixels, new java.awt.Point(10, 20));
		JSONObject cleanedPercent = ElementFactory.cleanTemplateElement(null, CoreTestSolution.flattened(solution), form, percent,
			new java.awt.Point(10, 20));

		assertEquals("30,-1,-1,50,80,20", cleaned.getString("cssPosition"));
		assertFalse(cleaned.has("location"));
		assertFalse(cleaned.has("size"));
		assertEquals("10%,-1,-1,20%,80,20", cleanedPercent.getString("cssPosition"));
	}

	@Test
	void resolvingATemplateElementTurnsMethodAndFormNamesIntoUuids() throws Exception
	{
		ScriptMethod method = form.createNewScriptMethod(validator, "onSave");
		Form detail = solution.createNewForm(validator, null, "detail", null, false, new Dimension(10, 10));
		JSONObject tab = new JSONObject().put("containsFormID", "detail");
		JSONObject element = new JSONObject().put("onActionMethodID", "onSave").put("onDoubleClickMethodID", "-1").put("onRightClickMethodID", "unknown")
			.put("items", new org.json.JSONArray().put(tab)).put("text", "kept");

		JSONObject resolved = ElementFactory.resolveCleanedProperties(form, element);

		assertEquals(method.getUUID().toString(), resolved.getString("onActionMethodID"));
		assertEquals("-1", resolved.getString("onDoubleClickMethodID"));
		assertEquals("unknown", resolved.getString("onRightClickMethodID"));
		assertEquals(detail.getUUID().toString(), resolved.getJSONArray("items").getJSONObject(0).getString("containsFormID"));
		assertEquals("kept", resolved.getString("text"));
	}

	@Test
	void theNameGeneratorsAppendCharactersOrANumber()
	{
		assertEquals("ac", INameGenerate.GENERATE_NAME_PREPEND_CHAR.generateName("a", 1));
		assertEquals("accc", INameGenerate.GENERATE_NAME_PREPEND_CHAR.generateName("a", 3));
		assertEquals("a_3", INameGenerate.GENERATE_NAME_PREPEND_N.generateName("a", 3));
	}

	/** the flattened solution indexes the media when it is first asked for one; give every lookup one that sees the media added since */
	private void freshFlattenedSolutionPerLookup()
	{
		when(model.getEditingFlattenedSolution(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation -> CoreTestSolution.flattened(solution));
	}

	private Media media(String name, int width, int height) throws Exception
	{
		freshFlattenedSolutionPerLookup();
		Media media = solution.createNewMedia(validator, name);
		java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
		javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", png);
		media.setPermMediaData(png.toByteArray());
		return media;
	}

	@Test
	void anImageIsALabelWithTheMediaInTheSizeOfTheImage() throws Exception
	{
		Media logo = media("logo.png", 120, 45);

		GraphicalComponent label = (GraphicalComponent)ElementFactory.createImage(form, logo, new Point(15, 25));

		assertEquals("", label.getText());
		assertEquals(logo.getUUID().toString(), label.getImageMediaID());
		assertEquals(new java.awt.Point(15, 25), label.getLocation());
		assertEquals(new Dimension(120, 45), label.getSize());
		assertTrue(label.getTransparent(), "the png has an alpha channel");
	}

	@Test
	void aVerySmallImageGetsALabelOfAtLeastTenPixelsKeepingTheDifference() throws Exception
	{
		Media wideImage = media("wide.png", 4, 2);
		Media tallImage = media("tall.png", 3, 8);

		GraphicalComponent wide = (GraphicalComponent)ElementFactory.createImage(form, wideImage, null);
		GraphicalComponent tall = (GraphicalComponent)ElementFactory.createImage(form, tallImage, null);

		assertEquals(new Dimension(12, 10), wide.getSize());
		assertEquals(new Dimension(10, 15), tall.getSize());
		assertEquals(new java.awt.Point(0, 0), wide.getLocation());
	}

	@Test
	void aMediaThatIsNoImageGivesNoLabel() throws Exception
	{
		freshFlattenedSolutionPerLookup();
		Media text = solution.createNewMedia(validator, "readme.txt");
		text.setPermMediaData("not an image".getBytes(java.nio.charset.StandardCharsets.UTF_8));

		assertNull(ElementFactory.createImage(form, text, new Point(0, 0)));
		assertNull(findElement(GraphicalComponent.class));
	}

	@Test
	void aLayoutContainerCopiedToAnotherFormKeepsItsNameAndTheNamesOfItsChildren() throws Exception
	{
		com.servoy.j2db.persistence.LayoutContainer row = form.createNewLayoutContainer();
		row.setName("row");
		com.servoy.j2db.persistence.LayoutContainer column = row.createNewLayoutContainer();
		column.setName("column");
		column.createNewWebComponent("btn", "bootstrapcomponents-button");
		Form other = solution.createNewForm(validator, null, "customers", null, false, new Dimension(300, 200));

		com.servoy.j2db.persistence.LayoutContainer copy = (com.servoy.j2db.persistence.LayoutContainer)ElementFactory.copyComponent(other, row, 0, 0,
			com.servoy.j2db.persistence.IRepository.LAYOUTCONTAINERS, null);

		assertEquals("row", copy.getName());
		com.servoy.j2db.persistence.LayoutContainer copiedColumn = (com.servoy.j2db.persistence.LayoutContainer)copy.getAllObjects().next();
		assertEquals("column", copiedColumn.getName());
		assertEquals("btn", ((com.servoy.j2db.persistence.WebComponent)copiedColumn.getAllObjects().next()).getName());
	}

	@Test
	void aLayoutContainerCopiedNextToATakenNameGetsAGeneratedName() throws Exception
	{
		com.servoy.j2db.persistence.LayoutContainer row = form.createNewLayoutContainer();
		row.setName("row");
		row.createNewWebComponent("btn", "bootstrapcomponents-button");
		Form other = solution.createNewForm(validator, null, "customers", null, false, new Dimension(300, 200));
		validator.taken.add("btn");

		com.servoy.j2db.persistence.LayoutContainer copy = (com.servoy.j2db.persistence.LayoutContainer)ElementFactory.copyComponent(other, row, 0, 0,
			com.servoy.j2db.persistence.IRepository.LAYOUTCONTAINERS, null);

		assertEquals("row", copy.getName());
		String copiedButton = ((com.servoy.j2db.persistence.WebComponent)copy.getAllObjects().next()).getName();
		assertNotEquals("btn", copiedButton, "the taken name is not used");
		assertTrue(copiedButton.startsWith("btn"), copiedButton);
	}

	private static com.servoy.eclipse.model.repository.EclipseRepository serializingRepository()
	{
		return mock(com.servoy.eclipse.model.repository.EclipseRepository.class,
			org.mockito.Mockito.withSettings().defaultAnswer(org.mockito.Mockito.CALLS_REAL_METHODS));
	}

	@Test
	void anElementsTemplateHasTheElementsSortedRelativeToTheTopLeftWithTheirSize() throws Exception
	{
		GraphicalComponent below = ElementFactory.createLabel(form, "below", new Point(40, 90));
		GraphicalComponent above = ElementFactory.createLabel(form, "above", new Point(60, 30));
		above.setSize(new Dimension(80, 20));
		below.setSize(new Dimension(50, 20));

		JSONObject template = new JSONObject(ElementFactory.createTemplateContent(serializingRepository(), form, List.of(below, above),
			com.servoy.j2db.persistence.StringResource.ELEMENTS_TEMPLATE, true));

		assertEquals("40,30", template.getString(Template.PROP_LOCATION));
		assertTrue(template.getBoolean(Template.PROP_GROUPING));
		assertEquals(Template.LAYOUT_TYPE_ABSOLUTE, template.getString(Template.PROP_LAYOUT));
		assertFalse(template.has(Template.PROP_FORM), "only a form template has the form");
		org.json.JSONArray elements = template.getJSONArray(Template.PROP_ELEMENTS);
		assertEquals(2, elements.length());
		assertEquals("above", elements.getJSONObject(0).getString("text"), "sorted from top to bottom");
		assertEquals("20,0", elements.getJSONObject(0).getString("location"));
		assertEquals("80,20", elements.getJSONObject(0).getString(Template.PROP_SIZE));
		assertEquals("0,60", elements.getJSONObject(1).getString("location"));
		assertFalse(elements.getJSONObject(0).has("uuid"));
	}

	@Test
	void aFormTemplateAlsoHasTheFormAndTheLayoutOfTheForm() throws Exception
	{
		form.setTitleText("Orders");
		form.setUseCssPosition(Boolean.TRUE);
		GraphicalComponent label = ElementFactory.createLabel(form, "name", null);
		label.setCssPosition(new CSSPosition("10", "-1", "-1", "20", "80", "20"));

		JSONObject template = new JSONObject(ElementFactory.createTemplateContent(serializingRepository(), form, List.of(label),
			com.servoy.j2db.persistence.StringResource.FORM_TEMPLATE, false));

		assertEquals(Template.LAYOUT_TYPE_CSS_POSITION, template.getString(Template.PROP_LAYOUT));
		assertFalse(template.getBoolean(Template.PROP_GROUPING));
		assertEquals("Orders", template.getJSONObject(Template.PROP_FORM).getString("titleText"));
		assertFalse(template.getJSONObject(Template.PROP_FORM).has("uuid"));
		assertEquals("20,10", template.getString(Template.PROP_LOCATION));
		assertEquals("0,-1,-1,0,80,20", template.getJSONArray(Template.PROP_ELEMENTS).getJSONObject(0).getString("cssPosition"));
	}
}
