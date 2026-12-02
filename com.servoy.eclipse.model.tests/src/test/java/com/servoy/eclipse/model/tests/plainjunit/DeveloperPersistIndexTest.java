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

package com.servoy.eclipse.model.tests.plainjunit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.awt.Dimension;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.DeveloperPersistIndex;
import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestPersists;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.Relation;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.util.UUID;

/**
 * {@link DeveloperPersistIndex}: besides the persist caches of its parent it keeps the forms by data source and by named foundset up to date while
 * persists are created, changed and removed, and records the duplicate names and uuids. The solutions and forms are real persists.
 */
class DeveloperPersistIndexTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final String ORDERS = "db:/srv/orders";
	private static final String CUSTOMERS = "db:/srv/customers";

	private RepositoryFixture fixture;
	private Solution solution;
	private Form orders;
	private Form customers;
	private Form noTable;
	private DeveloperPersistIndex index;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		orders = solution.createNewForm(VALIDATOR, null, "orders", ORDERS, true, new Dimension(100, 100));
		orders.setNamedFoundSet("shared");
		customers = solution.createNewForm(VALIDATOR, null, "customers", CUSTOMERS, true, new Dimension(100, 100));
		noTable = solution.createNewForm(VALIDATOR, null, "plain", null, true, new Dimension(100, 100));
		index = new DeveloperPersistIndex(List.of(solution));
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private static List<String> names(Set<Form> forms)
	{
		return forms.stream().map(Form::getName).toList();
	}

	@Test
	@DisplayName("the forms of a data source, of all data sources, and of a data source with the forms without table, are found by name order")
	void formsByDatasource()
	{
		assertEquals(List.of("orders"), names(ModelTestAccess.formsByDatasource(index, ORDERS, false)));
		assertEquals(List.of("customers", "orders", "plain"), names(ModelTestAccess.formsByDatasource(index, null, false)));
		assertEquals(List.of("orders", "plain"), names(ModelTestAccess.formsByDatasource(index, ORDERS, true)));
		assertEquals(List.of("plain"), names(ModelTestAccess.formsByDatasource(index, Form.DATASOURCE_NONE, false)));
		assertEquals(List.of(), names(ModelTestAccess.formsByDatasource(index, "db:/srv/unknown", false)));
		assertEquals(List.of("plain"), names(ModelTestAccess.formsByDatasource(index, "db:/srv/unknown", true)));
	}

	@Test
	@DisplayName("the forms of a named foundset are found, an unknown one gives an empty list that cannot be changed")
	void formsByNamedFoundset()
	{
		assertEquals(List.of(orders), index.getFormsByNamedFoundset("shared"));
		assertEquals(List.of(), index.getFormsByNamedFoundset("unknown"));
		assertEquals(List.of(), index.getFormsByNamedFoundset(null));
		assertThrows(UnsupportedOperationException.class, () -> index.getFormsByNamedFoundset("shared").add(customers));
	}

	@Test
	@DisplayName("a created form is added to its data source, to all forms and to its named foundset")
	void itemCreated() throws Exception
	{
		Form created = solution.createNewForm(VALIDATOR, null, "extra", ORDERS, true, new Dimension(100, 100));
		created.setNamedFoundSet("shared");

		index.itemCreated(created);

		assertEquals(List.of("extra", "orders"), names(ModelTestAccess.formsByDatasource(index, ORDERS, false)));
		assertTrue(names(ModelTestAccess.formsByDatasource(index, null, false)).contains("extra"));
		assertEquals(List.of(orders, created), index.getFormsByNamedFoundset("shared"));
	}

	@Test
	@DisplayName("a form that moved to another data source is moved in the caches, and a form component change is announced")
	void itemChangedDatasource()
	{
		orders.setDataSource(CUSTOMERS);
		orders.setFormComponent(Boolean.TRUE);

		index.itemChanged(orders);

		assertEquals(List.of(), names(ModelTestAccess.formsByDatasource(index, ORDERS, false)));
		assertEquals(List.of("customers", "orders"), names(ModelTestAccess.formsByDatasource(index, CUSTOMERS, false)));
		assertEquals(3, ModelTestAccess.formsByDatasource(index, null, false).size());
		verify(ModelTestAccess.currentModel()).fireFormComponentChanged();
	}

	@Test
	@DisplayName("a form that is changed but stays on its data source does not announce anything")
	void itemChangedSameDatasource()
	{
		orders.setFormComponent(Boolean.TRUE);

		index.itemChanged(orders);

		assertEquals(List.of("orders"), names(ModelTestAccess.formsByDatasource(index, ORDERS, false)));
		verify(ModelTestAccess.currentModel(), never()).fireFormComponentChanged();
	}

	@Test
	@DisplayName("a form that got another named foundset is moved to it")
	void itemChangedNamedFoundset()
	{
		orders.setNamedFoundSet("other");

		index.itemChanged(orders);

		assertEquals(List.of(), index.getFormsByNamedFoundset("shared"));
		assertEquals(List.of(orders), index.getFormsByNamedFoundset("other"));
	}

	@Test
	@DisplayName("a removed form leaves all the form caches, and a removed form component is announced")
	void itemRemoved()
	{
		orders.setFormComponent(Boolean.TRUE);

		index.itemRemoved(orders);

		assertEquals(List.of(), names(ModelTestAccess.formsByDatasource(index, ORDERS, false)));
		assertEquals(List.of("customers", "plain"), names(ModelTestAccess.formsByDatasource(index, null, false)));
		assertEquals(List.of(), index.getFormsByNamedFoundset("shared"));
		verify(ModelTestAccess.currentModel()).fireFormComponentChanged();
	}

	@Test
	@DisplayName("two solutions with a form of the same name are listed as duplicate names, a unique name is not")
	void duplicateNames() throws Exception
	{
		Solution second = fixture.newSolution("sol2");
		second.createNewForm(VALIDATOR, null, "orders", CUSTOMERS, true, new Dimension(100, 100));
		DeveloperPersistIndex both = new DeveloperPersistIndex(List.of(solution, second));

		Map<String, Map<String, List<IPersist>>> duplicates = both.getDuplicateNamesList();

		assertNotNull(duplicates.get("orders"));
		assertEquals(2, duplicates.get("orders").get(Form.class.getName()).size());
		assertNull(duplicates.get("customers"));
	}

	@Test
	@DisplayName("a persist that is removed from a group of two with the same uuid ends the duplicate")
	void duplicateUuidRemoved()
	{
		DeveloperPersistIndex empty = new DeveloperPersistIndex(Collections.<Solution> emptyList());
		UUID shared = UUID.randomUUID();
		Relation first = TestPersists.relation(shared);
		Relation second = TestPersists.relation(shared);
		ModelTestAccess.putInCache(empty, first);
		ModelTestAccess.putInCache(empty, second);
		assertNotNull(empty.getDuplicateUUIDList().get(shared));

		empty.itemRemoved(second);

		assertNull(empty.getDuplicateUUIDList().get(shared));
	}

	@Test
	@DisplayName("the solution model hooks of the developer index do nothing")
	void solutionModelHooks()
	{
		index.setSolutionModelSolution(solution);
		index.addRemoved(orders);
		index.removeRemoved(orders);

		assertTrue(index.getRemoved().isEmpty());
		assertFalse(index.isRemoved(orders));
	}

	@Test
	@DisplayName("a destroyed index has no forms by named foundset")
	void destroy()
	{
		index.destroy();

		assertEquals(List.of(), index.getFormsByNamedFoundset("shared"));
		assertTrue(index.getDuplicateUUIDList().isEmpty());
	}
}
