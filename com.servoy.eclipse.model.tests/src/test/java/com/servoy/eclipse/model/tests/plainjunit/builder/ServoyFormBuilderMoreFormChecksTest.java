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
import java.util.concurrent.TimeUnit;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.Mockito;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyFormBuilder;
import com.servoy.eclipse.model.extensions.IDataSourceManager;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.repository.SolutionDeserializer;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.FormController;
import com.servoy.j2db.persistence.Field;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IScriptProvider;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.Part;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.TabPanel;
import com.servoy.j2db.component.ComponentFactory;

/**
 * More of the form level checks of {@link ServoyFormBuilder#addFormMarkers}: the table of the form, super forms, the limits that warn about
 * performance, the bounds of the elements, names that are used twice or reserved, method overrides and the file a form was read from. Forms and
 * elements are real persists in a real flattened solution; the data source manager is a mock.
 */
class ServoyFormBuilderMoreFormChecksTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private ServoyProject servoyProject;
	private IDataSourceManager dataSources;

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
		dataSources = mock(IDataSourceManager.class);
		when(model.getDataSourceManager()).thenReturn(dataSources);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private List<String> check(Form form) throws Exception
	{
		return check(form, new TestFlattenedSolution(solution));
	}

	private List<String> check(Form form, TestFlattenedSolution flattened) throws Exception
	{
		when(servoyProject.getEditingFlattenedSolution()).thenReturn(flattened);
		when(ModelTestAccess.currentModel().getFlattenedSolution()).thenReturn(flattened);
		ServoyFormBuilder.addFormMarkers(servoyProject, form, new HashSet<>(), new HashMap<>());
		return fixture.workspace().messages();
	}

	private Form newForm(String name, String dataSource) throws Exception
	{
		return solution.createNewForm(VALIDATOR, null, name, dataSource, true, new Dimension(300, 200));
	}

	@SuppressWarnings("deprecation")
	private static Part body(Form form, int height) throws Exception
	{
		return form.createNewPart(Part.BODY, height);
	}

	@Test
	@DisplayName("a form on a table that cannot be found is reported as not accessible")
	void tableNotAccessible() throws Exception
	{
		Form form = newForm("f1", "db:/srv/missing");

		assertTrue(check(form).contains(MarkerMessages.FormTableNotAccessible.fill("f1", form.getTableName()).getText()), fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("a form on a table without primary key, and one on a table that is hidden in developer, are reported")
	void tableProblems() throws Exception
	{
		ITable table = mock(ITable.class);
		when(table.getDataSource()).thenReturn("db:/srv/orders");
		when(table.getRowIdentColumnsCount()).thenReturn(Integer.valueOf(0));
		when(table.isMarkedAsHiddenInDeveloper()).thenReturn(Boolean.TRUE);
		when(dataSources.getDataSource("db:/srv/orders")).thenReturn(table);
		Form form = newForm("f1", "db:/srv/orders");
		TestFlattenedSolution flattened = Mockito.spy(new TestFlattenedSolution(solution));
		Mockito.doReturn(table).when(flattened).getTable("db:/srv/orders");

		List<String> messages = check(form, flattened);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.FormTableNoPK.fill("f1", form.getTableName()).getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.TableMarkedAsHiddenButUsedIn.fill("db:/srv/orders", "form ", "f1").getText()), messages.toString()));
	}

	@Test
	@DisplayName("a form that extends a form with another datasource is reported")
	void derivedFormDifferentTable() throws Exception
	{
		Form parent = newForm("parent", "db:/srv/a");
		Form child = newForm("child", "db:/srv/b");
		child.setExtendsID(parent.getUUID().toString());

		assertTrue(check(child).contains(MarkerMessages.FormDerivedFormDifferentTable.fill("child", "parent").getText()), fixture.workspace().messages().toString());
	}

	@Test
	@Timeout(value = 60, unit = TimeUnit.SECONDS)
	@DisplayName("forms that extend each other are reported as a cycle")
	void extendsCycle() throws Exception
	{
		Form a = newForm("a", null);
		Form b = newForm("b", null);
		a.setExtendsID(b.getUUID().toString());
		b.setExtendsID(a.getUUID().toString());

		assertTrue(check(a).contains(MarkerMessages.FormExtendsCycle.fill("a").getText()), fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("more tab panels than the limit warn about the performance of the form")
	void tooManyTabPanels() throws Exception
	{
		Form form = newForm("f1", null);
		for (int i = 0; i <= 3; i++)
		{
			TabPanel panel = form.createNewTabPanel("tabs" + i);
			panel.setTabSeq(i + 1);
		}

		assertTrue(check(form).contains(MarkerMessages.FormHasTooManyThingsAndProbablyLowPerformance.fill("3", "portals/tab panels", "").getText()),
			fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("a table view form with more columns than the limit warns about the performance of the form")
	void tooManyColumns() throws Exception
	{
		Form form = newForm("f1", null);
		form.setView(FormController.TABLE_VIEW);
		body(form, 200);
		for (int i = 0; i <= 20; i++)
		{
			form.createNewField(new Point(5, 5)).setName("fld" + i);
		}

		assertTrue(check(form).contains(MarkerMessages.FormHasTooManyThingsAndProbablyLowPerformance.fill("20", "columns", " table view").getText()),
			fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("an element that is wider than the form is reported as outside the form")
	void elementOutsideForm() throws Exception
	{
		Form form = newForm("f1", null);
		body(form, 200);
		form.createNewField(new Point(290, 10)).setName("fld");

		assertTrue(check(form).contains(MarkerMessages.FormNamedElementOutsideBoundsOfForm.fill("fld", "f1").getText()), fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("an element that sticks out under its part is reported as outside the part")
	void elementOutsidePart() throws Exception
	{
		Form form = newForm("f1", null);
		body(form, 100);
		Field field = form.createNewField(new Point(10, 95));
		field.setName("fld");
		field.setSize(new Dimension(50, 30));

		assertTrue(check(form).contains(MarkerMessages.FormNamedElementOutsideBoundsOfPart.fill("fld", "f1", Part.getDisplayName(Part.BODY)).getText()),
			fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("an element name that starts with the reserved prefix is reported")
	void reservedPrefix() throws Exception
	{
		Form form = newForm("f1", null);
		form.createNewField(new Point(10, 10)).setName(ComponentFactory.WEB_ID_PREFIX + "x");

		assertTrue(check(form).contains(MarkerMessages.ElementNameReservedPrefixIdentifier.fill(ComponentFactory.WEB_ID_PREFIX + "x", ComponentFactory.WEB_ID_PREFIX).getText()),
			fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("two elements with the same name, and two methods with the same name, are each reported as duplicates")
	void duplicateNames() throws Exception
	{
		Form form = newForm("f1", null);
		form.createNewField(new Point(10, 10)).setName("dup");
		form.createNewField(new Point(10, 40)).setName("dup");
		form.createNewScriptMethod(VALIDATOR, "first");
		form.createNewScriptMethod(VALIDATOR, "second").setName("first");

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.DuplicateEntityFound.fill("form element", "dup", "f1").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.DuplicateEntityFound.fill("method", "first", "f1").getText()), messages.toString()));
	}

	@Test
	@DisplayName("a method that must override a super form method without a super form is reported")
	void methodOverride() throws Exception
	{
		Form form = newForm("f1", null);
		ScriptMethod method = form.createNewScriptMethod(VALIDATOR, "doIt");
		method.setDeclaration("/** @override */\nfunction doIt() {\n}");

		List<String> messages = check(form);

		assertAll(() -> assertTrue(messages.contains(MarkerMessages.MethodOverrideProblem.fill("doIt", "f1").getText()), messages.toString()),
			() -> assertEquals(method.getUUID().toString(), fixture.workspace().markers().stream().filter(m -> m.attributes().containsKey("Uuid")).findFirst().get().attributes().get("Uuid")));
	}

	@Test
	@DisplayName("a form that was read from a file with another name is reported")
	void fileNameInconsistent() throws Exception
	{
		Form form = newForm("f1", null);
		form.setSerializableRuntimeProperty(IScriptProvider.FILENAME, "/sol/forms/other.frm");

		assertTrue(check(form).contains(MarkerMessages.FormFileNameInconsistent.fill("f1", "/sol/forms/other.frm").getText()), fixture.workspace().messages().toString());
	}

	@Test
	@DisplayName("a form that was marked as a possible duplicate is checked against the duplicates of the index")
	void possibleDuplicate() throws Exception
	{
		Form form = newForm("f1", null);
		form.setRuntimeProperty(SolutionDeserializer.POSSIBLE_DUPLICATE_UUID, Boolean.TRUE);

		assertEquals(List.of(), check(form));
	}
}
