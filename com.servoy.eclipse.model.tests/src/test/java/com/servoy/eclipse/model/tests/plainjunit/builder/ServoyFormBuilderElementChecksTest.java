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

import com.servoy.base.persistence.constants.IValueListConstants;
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
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.Tab;
import com.servoy.j2db.persistence.TabPanel;
import com.servoy.j2db.persistence.ValueList;

/**
 * The valuelist, tab, portal, label and shape checks of {@link ServoyFormBuilder#addFormMarkers} that need more than a plain form: valuelists
 * with fallbacks and relations on fields, tabs with a relation to another table, portals with elements, labels for elements and obsolete shapes.
 * Forms, relations and valuelists are real persists in a real flattened solution.
 */
class ServoyFormBuilderElementChecksTest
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

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> check(Form form) throws Exception
	{
		TestFlattenedSolution flattened = new TestFlattenedSolution(solution);
		when(servoyProject.getEditingFlattenedSolution()).thenReturn(flattened);
		when(ModelTestAccess.currentModel().getFlattenedSolution()).thenReturn(flattened);
		ServoyFormBuilder.addFormMarkers(servoyProject, form, new HashSet<>(), new HashMap<>());
		return fixture.workspace().messages();
	}

	private Form newForm(String name, String dataSource) throws Exception
	{
		return solution.createNewForm(VALIDATOR, null, name, dataSource, true, new Dimension(300, 200));
	}

	private Relation relation(String name, String primary, String foreign) throws Exception
	{
		return solution.createNewRelation(VALIDATOR, name, primary, foreign, com.servoy.base.query.IQueryConstants.INNER_JOIN);
	}

	private Field fieldWithValuelist(Form form, ValueList valueList, int displayType) throws Exception
	{
		Field field = form.createNewField(new Point(10, 10));
		field.setName("fld");
		field.setDisplayType(displayType);
		field.setValuelistID(valueList.getUUID().toString());
		return field;
	}

	@Test
	@DisplayName("a valuelist on a field whose relation does not start at the datasource of the form is reported")
	void relatedValuelist() throws Exception
	{
		relation("rel1", "db:/srv/other", "db:/srv/values");
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setValueListType(IValueListConstants.DATABASE_VALUES);
		valueList.setRelationName("rel1");
		Form form = newForm("f1", "db:/srv/orders");
		fieldWithValuelist(form, valueList, Field.TEXT_FIELD);

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormNamedFieldRelatedValuelist.fill("fld", "vl1", "form \"f1\"").getText()), messages.toString());
	}

	@Test
	@DisplayName("a related valuelist is fine when the dataprovider of the field goes through a relation to the primary table")
	void relatedValuelistThroughDataprovider() throws Exception
	{
		relation("rel1", "db:/srv/other", "db:/srv/values");
		relation("toOther", "db:/srv/orders", "db:/srv/other");
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setValueListType(IValueListConstants.DATABASE_VALUES);
		valueList.setRelationName("rel1");
		Form form = newForm("f1", "db:/srv/orders");
		fieldWithValuelist(form, valueList, Field.TEXT_FIELD).setDataProviderID("toOther.name");

		List<String> messages = check(form);

		assertTrue(messages.stream().noneMatch(m -> m.equals(MarkerMessages.FormNamedFieldRelatedValuelist.fill("fld", "vl1", "form \"f1\"").getText())),
			messages.toString());
	}

	@Test
	@DisplayName("a fallback valuelist with a relation from another table is reported")
	void fallbackRelatedValuelist() throws Exception
	{
		relation("rel1", "db:/srv/other", "db:/srv/values");
		ValueList fallback = solution.createNewValueList(VALIDATOR, "fallback");
		fallback.setValueListType(IValueListConstants.DATABASE_VALUES);
		fallback.setRelationName("rel1");
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setValueListType(IValueListConstants.CUSTOM_VALUES);
		valueList.setCustomValues("a\nb");
		valueList.setFallbackValueListID(fallback.getUUID().toString());
		Form form = newForm("f1", "db:/srv/orders");
		fieldWithValuelist(form, valueList, Field.TEXT_FIELD);

		List<String> messages = check(form);

		assertTrue(messages.contains(MarkerMessages.FormNamedFieldFallbackRelatedValuelist.fill("fld", "vl1", "fallback", "form \"f1\"").getText()),
			messages.toString());
	}

	@Test
	@DisplayName("an editable combobox with a database valuelist that returns another column than it shows is reported")
	void comboboxDatabaseValuelist() throws Exception
	{
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setValueListType(IValueListConstants.DATABASE_VALUES);
		valueList.setReturnDataProviders(1);
		valueList.setShowDataProviders(2);
		Form form = newForm("f1", null);
		Field field = fieldWithValuelist(form, valueList, Field.COMBOBOX);
		field.setEditable(true);

		assertTrue(check(form).contains(MarkerMessages.FormEditableNamedComboboxCustomValuelist.fill("fld").getText()), fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("a tab that has a relation from another table than its form, or to another table than the form it shows, is reported")
	void tabRelationTables() throws Exception
	{
		relation("rel1", "db:/srv/other", "db:/srv/values");
		Form form = newForm("f1", "db:/srv/orders");
		Form tabForm = newForm("tabForm", "db:/srv/different");
		TabPanel panel = form.createNewTabPanel("tabs");
		panel.setTabSeq(1);
		panel.createNewTab("tab1", "rel1", tabForm);

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.FormRelatedTabDifferentTable.fill("f1", "rel1").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.FormRelatedTabDifferentTable.fill("tabForm", "rel1").getText()), messages.toString()));
	}

	@Test
	@DisplayName("a tab with a relation that is still a uuid is reported with the property that is wrong")
	void tabRelationUuid() throws Exception
	{
		Form form = newForm("f1", null);
		Form tabForm = newForm("tabForm", null);
		TabPanel panel = form.createNewTabPanel("tabs");
		panel.setTabSeq(1);
		String uuid = com.servoy.j2db.util.UUID.randomUUID().toString();
		Tab tab = panel.createNewTab("tab1", uuid, tabForm);

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.FormRelatedTabUnsolvedUuid.fill(uuid).getText()), messages.toString()),
			() -> assertEquals("relationName", fixture.workspace().markers().stream().map(m -> m.attributes().get("PropertyName")).filter(java.util.Objects::nonNull)
				.findFirst().orElse(null)),
			() -> assertEquals(tab.getUUID().toString(), fixture.workspace().markers().stream().map(m -> m.attributes().get("Uuid")).filter(java.util.Objects::nonNull)
				.findFirst().orElse(null)));
	}

	@Test
	@DisplayName("a portal with a relation lets its elements use that relation, other relations are reported by the element")
	void portalElements() throws Exception
	{
		relation("rel1", "db:/srv/orders", "db:/srv/items");
		Form form = newForm("f1", "db:/srv/orders");
		Portal portal = form.createNewPortal("portal1", new Point(10, 10));
		portal.setRelationName("rel1");
		Field named = portal.createNewField(new Point(5, 5));
		named.setName("named");
		named.setDataProviderID("rel2.name");
		Field unnamed = portal.createNewField(new Point(5, 30));
		unnamed.setDataProviderID("rel3.name");
		Field fine = portal.createNewField(new Point(5, 60));
		fine.setName("fine");
		fine.setDataProviderID("rel1.name");

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.FormPortalNamedElementNamedMismatchedRelation.fill("named", "portal1", "rel2", "rel1").getText()),
			messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.FormPortalNamedElementUnnamedMismatchedRelation.fill("portal1", "rel3", "rel1").getText()),
				messages.toString()),
			() -> assertTrue(messages.stream().noneMatch(m -> m.contains("\"fine\"") && m.contains("relation")), messages.toString()));
	}

	@Test
	@DisplayName("a label for an element in the same portal is found")
	void labelForInPortal() throws Exception
	{
		Form form = newForm("f1", null);
		Portal portal = form.createNewPortal("portal1", new Point(10, 10));
		portal.setRelationName("rel1");
		relation("rel1", "db:/srv/a", "db:/srv/b");
		portal.createNewField(new Point(5, 5)).setName("target");
		GraphicalComponent label = portal.createNewGraphicalComponent(new Point(5, 40));
		label.setLabelFor("target");
		GraphicalComponent missing = portal.createNewGraphicalComponent(new Point(5, 70));
		missing.setLabelFor("nothing");

		List<String> messages = check(form);

		assertEquals(List.of(MarkerMessages.FormLabelForElementNotFound.fill("f1", "nothing").getText()),
			messages.stream().filter(m -> m.equals(MarkerMessages.FormLabelForElementNotFound.fill("f1", "nothing").getText()) ||
				m.equals(MarkerMessages.FormLabelForElementNotFound.fill("f1", "target").getText())).toList());
	}

	@Test
	@DisplayName("a shape on a form is reported as an obsolete element")
	void obsoleteShape() throws Exception
	{
		Form form = newForm("f1", null);
		form.createNewShape(new Point(10, 10));

		assertTrue(check(form).contains(MarkerMessages.ObsoleteElement.fill("f1").getText()), fixture.workspace().messages().toString());
	}
}
