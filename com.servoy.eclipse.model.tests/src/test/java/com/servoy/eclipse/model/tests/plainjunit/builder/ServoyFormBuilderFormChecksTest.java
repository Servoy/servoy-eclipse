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

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyFormBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.Tab;
import com.servoy.j2db.persistence.TabPanel;
import com.servoy.j2db.persistence.ValueList;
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

		// one marker per element (the check used to be in the form visitor twice)
		assertEquals(List.of(MarkerMessages.ElementNameInvalidIdentifier.fill("not valid").getText()), messages);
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

	@Test
	@DisplayName("two parts of the same type that cannot be moved are reported as duplicate parts")
	@SuppressWarnings("deprecation")
	void duplicatePart() throws Exception
	{
		Form form = newForm("f1");
		form.createNewPart(Part.BODY, 100);
		form.createNewPart(Part.BODY, 200);

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormDuplicatePart.fill("f1", Part.getDisplayName(Part.BODY)).getText()), messages.toString());
	}

	@Test
	@DisplayName("a css position form without a body part is reported with the marker attributes")
	void cssPositionNoBody() throws Exception
	{
		Form form = newForm("f1");
		form.setUseCssPosition(Boolean.TRUE);

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.FormCssPositionNoBodyPart.fill("f1").getText()), messages.toString()),
			() -> assertEquals(form.getUUID().toString(), fixture.workspace().markers().stream().filter(m -> m.attributes().containsKey("Uuid")).findFirst().get().attributes().get("Uuid")));
	}

	@Test
	@DisplayName("a tab panel without tab sequence is reported")
	void tabPanelTabSequence() throws Exception
	{
		Form form = newForm("f1");
		TabPanel panel = form.createNewTabPanel("tabs");
		panel.setTabSeq(-1);

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormTabPanelTabSequenceNotSet.fill("f1", "tabs").getText()), messages.toString());
	}

	@Test
	@DisplayName("a portal with a relation that does not exist is reported, also when it got a default name")
	void portalInvalidRelation() throws Exception
	{
		Form form = newForm("f1");
		Portal named = form.createNewPortal("portal1", new Point(0, 0));
		named.setRelationName("nope");
		Portal defaultNamed = form.createNewPortal(null, new Point(0, 50));
		defaultNamed.setRelationName("nope2");

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.FormPortalNamedInvalidRelationName.fill("portal1").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.FormPortalNamedInvalidRelationName.fill(defaultNamed.getName()).getText()), messages.toString()));
	}

	@Test
	@DisplayName("a portal element whose dataprovider is in another relation is reported")
	void portalMismatchedRelation() throws Exception
	{
		solution.createNewRelation(VALIDATOR, "rel1", "db:/srv/orders", "db:/srv/customers", com.servoy.base.query.IQueryConstants.INNER_JOIN);
		Form form = newForm("f1");
		Portal portal = form.createNewPortal("portal1", new Point(0, 0));
		portal.setRelationName("rel1");
		Field field = portal.createNewField(new Point(0, 0));
		field.setName("fld");
		field.setDataProviderID("otherRelation.name");

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormPortalNamedElementNamedMismatchedRelation.fill("fld", "portal1", "otherRelation", "rel1").getText()),
			messages.toString());
	}

	@Test
	@DisplayName("a related tab with a relation that cannot be resolved is reported")
	void tabUnsolvedRelation() throws Exception
	{
		Form form = newForm("f1");
		Form tabForm = newForm("tabForm");
		TabPanel panel = form.createNewTabPanel("tabs");
		panel.setTabSeq(1);
		Tab tab = panel.createNewTab("tab1", "missingRelation", tabForm);

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormRelatedTabUnsolvedRelation.fill("missingRelation").getText()), messages.toString());
	}

	@Test
	@DisplayName("a label for an element that does not exist is reported")
	void labelForMissing() throws Exception
	{
		Form form = newForm("f1");
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(10, 10));
		label.setName("lbl");
		label.setLabelFor("nothing");

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormLabelForElementNotFound.fill("f1", "nothing").getText()), messages.toString());
	}

	@Test
	@DisplayName("a label that has a label for an existing element is not reported")
	void labelForFound() throws Exception
	{
		Form form = newForm("f1");
		Field field = form.createNewField(new Point(10, 40));
		field.setName("target");
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(10, 10));
		label.setName("lbl");
		label.setLabelFor("target");

		List<String> messages = check(form);

		assertEquals(List.of(), messages);
	}

	@Test
	@DisplayName("a rollover image without an image media is reported")
	void rolloverWithoutImage() throws Exception
	{
		Form form = newForm("f1");
		GraphicalComponent label = form.createNewGraphicalComponent(new Point(10, 10));
		label.setName("lbl");
		label.setRolloverImageMediaID(com.servoy.j2db.util.UUID.randomUUID().toString());

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.ImageMediaNotSet.fill("f1").getText()), messages.toString());
	}

	@Test
	@DisplayName("a list box field without a valuelist is reported as missing a required property")
	void listBoxWithoutValuelist() throws Exception
	{
		Form form = newForm("f1");
		Field field = form.createNewField(new Point(10, 10));
		field.setName("list");
		field.setDisplayType(Field.LIST_BOX);

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.RequiredPropertyMissingOnElement.fill("valuelist", "list", "f1").getText()), messages.toString());
	}

	@Test
	@DisplayName("an editable combobox with a custom valuelist that has real values is reported")
	void editableComboboxRealValues() throws Exception
	{
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setValueListType(com.servoy.base.persistence.constants.IValueListConstants.CUSTOM_VALUES);
		valueList.setCustomValues("a|1\nb|2");
		Form form = newForm("f1");
		Field field = form.createNewField(new Point(10, 10));
		field.setName("combo");
		field.setDisplayType(Field.COMBOBOX);
		field.setEditable(true);
		field.setValuelistID(valueList.getUUID().toString());

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormEditableNamedComboboxCustomValuelist.fill("combo").getText()), messages.toString());
	}

	@Test
	@DisplayName("a named foundset that is not a global relation is reported as an invalid property target")
	void namedFoundsetNotFound() throws Exception
	{
		Form form = newForm("f1");
		form.setNamedFoundSet("nonexistentRelation");

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.PropertyInFormTargetNotFound.fill("namedFoundset", "f1").getText()), messages.toString());
	}

	@Test
	@DisplayName("a row background calculation that does not exist is reported")
	void rowBgCalculationMissing() throws Exception
	{
		Form form = newForm("f1");
		form.setRowBGColorCalculation("globals.noSuchMethod");

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormRowBGCalcTargetNotFound.fill("f1").getText()), messages.toString());
	}
}
