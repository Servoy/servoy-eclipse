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

package com.servoy.eclipse.model.tests.plainjunit.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.rmi.RemoteException;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.IAdapterManager;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtension;
import org.eclipse.core.runtime.IExtensionPoint;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.extensions.IUnexpectedSituationHandler;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.util.ModelUtils;
import com.servoy.j2db.FlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IDeveloperRepository;
import com.servoy.j2db.persistence.IPersist;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IScriptProvider;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;
import com.servoy.j2db.persistence.TableNode;

/**
 * {@link ModelUtils} lookups: the editing flattened solution of a persist, the script method of a form element (respecting the form hierarchy), the
 * server proxies of a solution, the extensions of the platform and the adapter conversion. The persists are real, the model, the repository and the
 * platform registry are mocks.
 */
class ModelUtilsLookupTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private IServoyModel model;
	private Solution solution;
	private FlattenedSolution editing;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		model = ModelTestAccess.currentModel();
		solution = fixture.newSolution("sol");
		ServoyProject project = mock(ServoyProject.class);
		editing = mock(FlattenedSolution.class);
		when(project.getEditingFlattenedSolution()).thenReturn(editing);
		when(model.getServoyProject("sol")).thenReturn(project);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	@Test
	@DisplayName("the editing flattened solution is that of the project of the solution the persist is in, none for unknown persists and solutions")
	void editingFlattenedSolution() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		IPersist stray = mock(IPersist.class);
		Solution unknown = fixture.newSolution("unknown");
		Form unknownForm = unknown.createNewForm(VALIDATOR, null, "f2", null, true, new Dimension(100, 100));

		assertSame(editing, ModelUtils.getEditingFlattenedSolution(form));
		assertNull(ModelUtils.getEditingFlattenedSolution(null));
		assertNull(ModelUtils.getEditingFlattenedSolution(stray));
		assertNull(ModelUtils.getEditingFlattenedSolution(unknownForm));
		assertSame(editing, ModelUtils.getEditingFlattenedSolution(form, form));
	}

	@Test
	@DisplayName("a script method without a uuid is none")
	void scriptMethodWithoutId()
	{
		assertNull(ModelUtils.getScriptMethod(solution, null, null, null));
	}

	@Test
	@DisplayName("a method that is not on a form is found in the flattened solution")
	void scriptMethodOutsideForm() throws Exception
	{
		ScriptMethod method = solution.createNewGlobalScriptMethod(VALIDATOR, "scope", "gm");
		when(editing.getScriptMethod(method.getUUID().toString())).thenReturn(method);

		assertSame(method, ModelUtils.getScriptMethod(solution, null, null, method.getUUID().toString()));
	}

	@Test
	@DisplayName("a method that is not found in the solution is looked for in the table nodes of the table")
	void scriptMethodInTableNode() throws Exception
	{
		ITable table = mock(ITable.class);
		TableNode tableNode = solution.getOrCreateTableNode("db:/srv/orders");
		ScriptMethod method = tableNode.createNewFoundsetMethod(VALIDATOR, "fm", null);
		when(editing.getTableNodes(table)).thenReturn(List.of(tableNode).iterator());

		IScriptProvider found = ModelUtils.getScriptMethod(solution, null, table, method.getUUID().toString());

		assertSame(method, found);
	}

	@Test
	@DisplayName("a method that is not found anywhere is none")
	void scriptMethodNotFound() throws Exception
	{
		ITable table = mock(ITable.class);
		Iterator<TableNode> none = Collections.emptyIterator();
		when(editing.getTableNodes(table)).thenReturn(none);

		assertNull(ModelUtils.getScriptMethod(solution, null, table, "unknown"));
	}

	@Test
	@DisplayName("a form method is resolved by name through the form hierarchy, so the override of the form wins")
	void scriptMethodOfFormHierarchy() throws Exception
	{
		Form base = solution.createNewForm(VALIDATOR, null, "base", null, true, new Dimension(100, 100));
		Form derived = solution.createNewForm(VALIDATOR, null, "derived", null, true, new Dimension(100, 100));
		ScriptMethod inBase = base.createNewScriptMethod(VALIDATOR, "m");
		ScriptMethod inDerived = derived.createNewScriptMethod(VALIDATOR, "m");
		when(editing.getScriptMethod(inBase.getUUID().toString())).thenReturn(inBase);
		when(editing.getFormHierarchy(derived)).thenReturn(List.of(derived, base));

		assertSame(inDerived, ModelUtils.getScriptMethod(derived, null, null, inBase.getUUID().toString()));
		assertSame(inDerived, ModelUtils.getScriptMethod(base, derived, null, inBase.getUUID().toString()));
	}

	@Test
	@DisplayName("a method of a form outside the hierarchy is returned as it is")
	void scriptMethodOutsideHierarchy() throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		Form other = solution.createNewForm(VALIDATOR, null, "other", null, true, new Dimension(100, 100));
		ScriptMethod inOther = other.createNewScriptMethod(VALIDATOR, "m");
		when(editing.getScriptMethod(inOther.getUUID().toString())).thenReturn(inOther);
		when(editing.getFormHierarchy(form)).thenReturn(List.of(form));

		assertSame(inOther, ModelUtils.getScriptMethod(form, null, null, inOther.getUUID().toString()));
	}

	@Test
	@DisplayName("the server proxies of a solution are made for the servers of its data sources, a server that cannot be read is skipped")
	void serverProxies() throws Exception
	{
		solution.createNewForm(VALIDATOR, null, "orders", "db:/srv/orders", true, new Dimension(100, 100));
		solution.createNewForm(VALIDATOR, null, "broken", "db:/broken/t", true, new Dimension(100, 100));
		IDeveloperRepository repository = mock(IDeveloperRepository.class);
		IServer server = mock(IServer.class);
		ITable table = mock(ITable.class);
		when(server.getTable("orders")).thenReturn(table);
		when(repository.getServer("srv")).thenReturn(server);
		when(repository.getServer("broken")).thenThrow(new com.servoy.j2db.persistence.RepositoryException("no server"));

		ModelUtils.updateSolutionServerProxies(solution, repository);

		assertEquals(Set.of("srv"), solution.getServerProxies().keySet());
		assertSame(table, solution.getServerProxies().get("srv").getTable("orders"));
	}

	@Test
	@DisplayName("the server proxies of all active modules are updated, a module without a loaded solution is skipped")
	void activeServerProxies() throws Exception
	{
		solution.createNewForm(VALIDATOR, null, "orders", "db:/srv/orders", true, new Dimension(100, 100));
		ServoyProject loaded = mock(ServoyProject.class);
		when(loaded.getSolution()).thenReturn(solution);
		ServoyProject notLoaded = mock(ServoyProject.class);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { loaded, notLoaded });
		IDeveloperRepository repository = mock(IDeveloperRepository.class);
		when(repository.getServer("srv")).thenReturn(mock(IServer.class));

		ModelUtils.updateActiveSolutionServerProxies(repository);

		assertTrue(solution.getServerProxies().containsKey("srv"));
	}

	private IConfigurationElement element(String uiDisabledAttribute, Object created) throws CoreException
	{
		IConfigurationElement element = mock(IConfigurationElement.class);
		when(element.getAttribute(ModelUtils.ONLY_WHEN_UI_DISABLED_ATTRIBUTE_NAME)).thenReturn(uiDisabledAttribute);
		when(element.createExecutableExtension("class")).thenReturn(created);
		return element;
	}

	private void extensions(String id, IConfigurationElement... elements)
	{
		IExtension extension = mock(IExtension.class);
		when(extension.getConfigurationElements()).thenReturn(elements);
		IExtensionPoint point = mock(IExtensionPoint.class);
		when(point.getExtensions()).thenReturn(new IExtension[] { extension });
		IExtensionRegistry registry = mock(IExtensionRegistry.class);
		when(registry.getExtensionPoint(id)).thenReturn(point);
		fixture.workspace().platform().when(Platform::getExtensionRegistry).thenReturn(registry);
	}

	@Test
	@DisplayName("the extensions of an extension point are created, those restricted to another ui state are left out, one that cannot be created is skipped")
	void extensionsOfAPoint() throws Exception
	{
		IConfigurationElement always = element(null, "always");
		IConfigurationElement uiOn = element("false", "uiOn");
		IConfigurationElement uiOff = element("true", "uiOff");
		IConfigurationElement broken = element(null, null);
		when(broken.createExecutableExtension("class")).thenThrow(new CoreException(Status.error("cannot create")));
		IConfigurationElement empty = element(null, null);

		extensions("my.point", always, uiOn, uiOff, broken, empty);
		{
			List<String> found = ModelUtils.getExtensions("my.point");

			assertEquals(List.of("always", "uiOn"), found);

			ModelUtils.setUIDisabled(true);
			try
			{
				assertEquals(List.of("always", "uiOff"), ModelUtils.getExtensions("my.point"));
			}
			finally
			{
				ModelUtils.setUIDisabled(false);
			}
		}
	}

	@Test
	@DisplayName("the unexpected situation handler is the one extension that is registered, anything else is an error")
	void unexpectedSituationHandler() throws Exception
	{
		IUnexpectedSituationHandler handler = mock(IUnexpectedSituationHandler.class);

		extensions(IUnexpectedSituationHandler.EXTENSION_ID, element(null, handler));
		{
			assertSame(handler, ModelUtils.getUnexpectedSituationHandler());
		}
		extensions(IUnexpectedSituationHandler.EXTENSION_ID);
		{
			RuntimeException e = assertThrows(RuntimeException.class, ModelUtils::getUnexpectedSituationHandler);
			assertTrue(e.getMessage().startsWith("Expected to find exactly one"), e.getMessage());
		}
	}

	@Test
	@DisplayName("the ui can be asserted as not disabled, and the assertion names the bundle when it is disabled")
	void assertUiNotDisabled()
	{
		ModelUtils.assertUINotDisabled("my.bundle");

		ModelUtils.setUIDisabled(true);
		try
		{
			assertTrue(assertThrows(RuntimeException.class, () -> ModelUtils.assertUINotDisabled("my.bundle")).getMessage().contains("'my.bundle'"));
			assertTrue(assertThrows(RuntimeException.class, () -> ModelUtils.assertUINotDisabled(null)).getMessage().startsWith("Assertion failed"));
		}
		finally
		{
			ModelUtils.setUIDisabled(false);
		}
	}

	@Test
	@DisplayName("an object is adapted through its own adapter, else through the adapter manager of the platform")
	void adapt()
	{
		IAdaptable adaptable = mock(IAdaptable.class);
		when(adaptable.getAdapter(Integer.class)).thenReturn(5);
		Object plain = new Object();
		IAdapterManager manager = mock(IAdapterManager.class);
		when(manager.getAdapter(plain, Integer.class)).thenReturn(7);

		{
			fixture.workspace().platform().when(Platform::getAdapterManager).thenReturn(manager);

			assertEquals(5, ModelUtils.getAdapter(adaptable, Integer.class));
			assertEquals(7, ModelUtils.getAdapter(plain, Integer.class));
			assertNull(ModelUtils.getAdapter(new Object(), String.class));
		}
	}
}
