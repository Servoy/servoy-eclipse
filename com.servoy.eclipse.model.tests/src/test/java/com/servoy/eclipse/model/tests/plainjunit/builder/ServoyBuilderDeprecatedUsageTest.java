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
import java.util.List;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyBuilder;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.eclipse.model.tests.plainjunit.utils.WorkspaceMarkers.RecordedMarker;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IColumnTypes;
import com.servoy.j2db.persistence.Portal;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.ValueList;

/**
 * {@link ServoyBuilder#checkDeprecatedElementUsage} and {@link ServoyBuilder#checkDeprecatedPropertyUsage}: a persist that refers to a
 * form, relation, valuelist or media that is marked deprecated is reported, with the deprecation text. Real persists come from the
 * {@link RepositoryFixture}, the flattened solution is the real one of the new solution.
 */
class ServoyBuilderDeprecatedUsageTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private FlattenedSolution flattenedSolution;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		flattenedSolution = new TestFlattenedSolution(solution);
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		ServoyProject project = mock(ServoyProject.class);
		IProject workspaceProject = fixture.workspace().project("sol");
		when(project.getProject()).thenReturn(workspaceProject);
		when(model.getActiveProject()).thenReturn(project);
		when(model.getFlattenedSolution()).thenReturn(flattenedSolution);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> messages()
	{
		return fixture.workspace().messages();
	}

	@Test
	@DisplayName("a form that extends a deprecated form is reported with the deprecation text")
	void deprecatedSuperForm() throws Exception
	{
		Form superForm = solution.createNewForm(VALIDATOR, null, "superForm", null, true, new Dimension(100, 100));
		superForm.setDeprecated("use newForm");
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		form.setExtendsID(superForm.getUUID().toString());

		ServoyBuilder.checkDeprecatedElementUsage(form, fixture.workspace().file("/sol/forms/f1.frm"), flattenedSolution);

		assertEquals(List.of("Form \"f1\" extends a deprecated form \"superForm\". use newForm"), messages());
	}

	@Test
	@DisplayName("a form that extends a non deprecated form is not reported")
	void superFormNotDeprecated() throws Exception
	{
		Form superForm = solution.createNewForm(VALIDATOR, null, "superForm", null, true, new Dimension(100, 100));
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		form.setExtendsID(superForm.getUUID().toString());

		ServoyBuilder.checkDeprecatedElementUsage(form, fixture.workspace().file("/sol/forms/f1.frm"), flattenedSolution);

		assertEquals(List.of(), messages());
	}

	@Test
	@DisplayName("a field with a deprecated valuelist and a dataprovider through a deprecated relation are reported")
	void fieldUsage() throws Exception
	{
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setDeprecated("vl is old");
		Relation relation = solution.createNewRelation(VALIDATOR, "rel1", "db:/srv/orders", "db:/srv/customers", com.servoy.base.query.IQueryConstants.INNER_JOIN);
		relation.setDeprecated("rel is old");
		Form form = solution.createNewForm(VALIDATOR, null, "f1", "db:/srv/orders", true, new Dimension(100, 100));
		Field field = form.createNewField(new Point(0, 0));
		field.setName("fld");
		field.setValuelistID(valueList.getUUID().toString());
		field.setDataProviderID("rel1.name");

		ServoyBuilder.checkDeprecatedElementUsage(field, fixture.workspace().file("/sol/forms/f1.frm"), flattenedSolution);

		assertEquals(List.of("Field \"fld\" has a deprecated valuelist \"vl1\". vl is old",
			"Element \"fld\" has a dataprovider with a deprecated relation \"rel1\". rel is old"), messages());
	}

	@Test
	@DisplayName("a portal, a relation and a valuelist with deprecated relations are reported")
	void relationUsage() throws Exception
	{
		Relation relation = solution.createNewRelation(VALIDATOR, "rel1", "db:/srv/orders", "db:/srv/customers", com.servoy.base.query.IQueryConstants.INNER_JOIN);
		relation.setDeprecated("rel is old");
		Form form = solution.createNewForm(VALIDATOR, null, "f1", "db:/srv/orders", true, new Dimension(100, 100));
		Portal portal = form.createNewPortal("portal1", new Point(0, 0));
		portal.setRelationName("rel1");
		portal.setInitialSort("rel1");
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setRelationName("rel1");
		valueList.setSortOptions("rel1");
		relation.setInitialSort("rel1");

		ServoyBuilder.checkDeprecatedElementUsage(portal, fixture.workspace().file("/sol/forms/f1.frm"), flattenedSolution);
		ServoyBuilder.checkDeprecatedElementUsage(valueList, fixture.workspace().file("/sol/valuelists/vl1.val"), flattenedSolution);
		ServoyBuilder.checkDeprecatedElementUsage(relation, fixture.workspace().file("/sol/relations/rel1.rel"), flattenedSolution);

		assertEquals(List.of("Portal \"portal1\" has a deprecated relation \"rel1\". rel is old",
			"Valuelist \"vl1\" has a deprecated relation \"rel1\". rel is old",
			"Valuelist \"vl1\" has a deprecated relation \"rel1\" as sort option. rel is old",
			"Relation \"rel1\" has a deprecated relation \"rel1\" as initial sort. rel is old"), messages());
	}

	@Test
	@DisplayName("a valuelist with a deprecated fallback valuelist is reported, and a fallback of a fallback is a separate problem")
	void fallbackValueList() throws Exception
	{
		ValueList fallbackOfFallback = solution.createNewValueList(VALIDATOR, "last");
		ValueList fallback = solution.createNewValueList(VALIDATOR, "fallback");
		fallback.setDeprecated("fallback is old");
		fallback.setFallbackValueListID(fallbackOfFallback.getUUID().toString());
		ValueList valueList = solution.createNewValueList(VALIDATOR, "vl1");
		valueList.setFallbackValueListID(fallback.getUUID().toString());

		ServoyBuilder.checkDeprecatedElementUsage(valueList, fixture.workspace().file("/sol/valuelists/vl1.val"), flattenedSolution);

		assertAll(() -> assertEquals(2, messages().size(), messages().toString()),
			() -> assertEquals("Valuelist \"vl1\" has a deprecated fallback valuelist \"fallback\". fallback is old", messages().get(0)),
			() -> assertEquals(MarkerMessages.ValuelistFallbackOfFallbackFound.fill("vl1", "fallback").getText(), messages().get(1)));
	}

	@Test
	@DisplayName("a solution with a deprecated first form is reported")
	void firstForm() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "first", null, true, new Dimension(100, 100));
		form.setDeprecated("not the start anymore");
		solution.setFirstFormID(form.getUUID().toString());

		ServoyBuilder.checkDeprecatedElementUsage(solution, fixture.workspace().file("/sol/solution_settings.obj"), flattenedSolution);

		assertEquals(List.of("Solution \"sol\" has a deprecated first form \"first\". not the start anymore"), messages());
	}

	@Test
	@DisplayName("a form with a rowBGColorCalculation is reported as deprecated property usage with the property attributes")
	void deprecatedProperty() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		form.setRowBGColorCalculation("calcColor");

		ServoyBuilder.checkDeprecatedPropertyUsage(form, fixture.workspace().file("/sol/forms/f1.frm"), fixture.workspace().project("sol"));

		RecordedMarker marker = fixture.workspace().markers().get(0);
		assertAll(() -> assertEquals(1, fixture.workspace().markers().size()),
			() -> assertEquals("Form 'f1' has rowBGColorCalculation property set which is deprecated, use CSS (odd/even/selected) or onRender event instead.", marker.message()),
			() -> assertEquals("rowBGColorCalculation", marker.attributes().get("PropertyName")), () -> assertEquals("sol", marker.attributes().get("SolutionName")),
			() -> assertEquals(form.getUUID().toString(), marker.attributes().get("Uuid")));
	}

	@Test
	@DisplayName("a form without rowBGColorCalculation is not reported")
	void noDeprecatedProperty() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));

		ServoyBuilder.checkDeprecatedPropertyUsage(form, fixture.workspace().file("/sol/forms/f1.frm"), fixture.workspace().project("sol"));

		assertEquals(0, fixture.workspace().markers().size());
	}

	private List<String> checkElement(com.servoy.j2db.persistence.IPersist persist) throws Exception
	{
		ServoyBuilder.checkDeprecatedElementUsage(persist, fixture.workspace().file("/sol/forms/f1.frm"), flattenedSolution);
		return messages();
	}

	@Test
	@DisplayName("a tab panel with a tab that shows a deprecated form, or uses a deprecated relation, is reported for both")
	void tabPanelDeprecated() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		Form tabForm = solution.createNewForm(VALIDATOR, null, "tabForm", null, true, new Dimension(100, 100));
		tabForm.setDeprecated("x");
		Relation relation = solution.createNewRelation(VALIDATOR, "rel1", "db:/srv/a", "db:/srv/b", com.servoy.base.query.IQueryConstants.INNER_JOIN);
		relation.setDeprecated("y");
		com.servoy.j2db.persistence.TabPanel panel = form.createNewTabPanel("tabs");
		panel.createNewTab("tab1", "rel1", tabForm);

		List<String> messages = checkElement(panel);

		assertEquals(List.of("Element \"tabs\" contains a deprecated form \"tabForm\". x", "Element \"tabs\" has a deprecated relation \"rel1\". y"), messages);
	}

	@Test
	@DisplayName("a graphical component with a deprecated image media is reported")
	void deprecatedMedia() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		com.servoy.j2db.persistence.GraphicalComponent label = form.createNewGraphicalComponent(new java.awt.Point(1, 1));
		label.setName("gc");
		com.servoy.j2db.persistence.Media media = solution.createNewMedia(VALIDATOR, "pic.png");
		media.setDeprecated("old pic");
		label.setImageMediaID(media.getUUID().toString());

		assertEquals(List.of("Element \"gc\" has a deprecated image media \"pic.png\". old pic"), checkElement(label));
	}

	@Test
	@DisplayName("an absolute layout form that extends a css position form with elements is reported, with the form attributes")
	void superFormOtherLayout() throws Exception
	{
		Form parent = solution.createNewForm(VALIDATOR, null, "parent", null, true, new Dimension(100, 100));
		parent.setUseCssPosition(Boolean.TRUE);
		parent.createNewField(new java.awt.Point(5, 5));
		Form child = solution.createNewForm(VALIDATOR, null, "child", null, true, new Dimension(100, 100));
		child.setUseCssPosition(Boolean.FALSE);
		child.setExtendsID(parent.getUUID().toString());

		List<String> messages = checkElement(child);

		assertAll(() -> assertEquals(List.of("The absolute layout form 'child' should not extend the css position layout form 'parent'."), messages),
			() -> assertEquals(child.getUUID().toString(), fixture.workspace().markers().get(0).attributes().get("Uuid")),
			() -> assertEquals("sol", fixture.workspace().markers().get(0).attributes().get("SolutionName")));
	}

	@Test
	@DisplayName("a form that extends a css position form without elements is not reported for its layout")
	void superFormOtherLayoutWithoutElements() throws Exception
	{
		Form parent = solution.createNewForm(VALIDATOR, null, "parent", null, true, new Dimension(100, 100));
		parent.setUseCssPosition(Boolean.TRUE);
		Form child = solution.createNewForm(VALIDATOR, null, "child", null, true, new Dimension(100, 100));
		child.setUseCssPosition(Boolean.FALSE);
		child.setExtendsID(parent.getUUID().toString());

		assertEquals(List.of(), checkElement(child));
	}
}
