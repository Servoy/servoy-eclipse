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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Path;
import org.eclipse.core.runtime.Platform;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.IPreferencesService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.builder.BuilderDependencies;
import com.servoy.eclipse.model.builder.MarkerMessages;
import com.servoy.eclipse.model.builder.ServoyBuilderUtils;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.eclipse.model.tests.plainjunit.utils.TestFlattenedSolution;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link ServoyBuilderUtils#checkIncrementalBuild}: the changed resources of an incremental build are routed to the check of the form, the scope or
 * the datasource they belong to, and the forms that depend on it are checked again. The solution is a real one; the resources of the delta are mocks.
 * A form with an element that has an invalid name shows which forms were checked.
 */
class ServoyBuilderIncrementalTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	private RepositoryFixture fixture;
	private Solution solution;
	private IProject project;
	private ServoyProject servoyProject;
	private IServoyModel model;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		solution = fixture.newSolution("sol");
		model = ModelTestAccess.installMockServoyModel();
		// the project preferences of a project (ProjectScope) answer the default
		IEclipsePreferences node = mock(IEclipsePreferences.class);
		when(node.get(anyString(), any())).thenAnswer(invocation -> invocation.getArgument(1));
		when(node.node(anyString())).thenReturn(node);
		IPreferencesService preferences = mock(IPreferencesService.class);
		when(preferences.getRootNode()).thenReturn(node);
		fixture.workspace().platform().when(Platform::getPreferencesService).thenReturn(preferences);
		project = fixture.workspace().project("sol");
		servoyProject = mock(ServoyProject.class);
		when(servoyProject.getProject()).thenReturn(project);
		when(servoyProject.getSolution()).thenReturn(solution);
		when(model.getActiveProject()).thenReturn(servoyProject);
		when(model.getServoyProject("sol")).thenReturn(servoyProject);
		when(model.isSolutionActive("sol")).thenReturn(Boolean.TRUE);
		when(model.getModulesOfActiveProject()).thenReturn(new ServoyProject[] { servoyProject });
		BuilderDependencies.getInstance().clear();
	}

	@AfterEach
	void tearDown()
	{
		BuilderDependencies.getInstance().clear();
		fixture.close();
	}

	private void reload() throws Exception
	{
		TestFlattenedSolution flattened = new TestFlattenedSolution(solution);
		when(servoyProject.getEditingFlattenedSolution()).thenReturn(flattened);
		when(model.getFlattenedSolution()).thenReturn(flattened);
	}

	/**
	 * @param marker when not null the form gets a label with an invalid name ("bad " + marker), so that the builder reports it
	 */
	private Form form(String name, String marker) throws Exception
	{
		Form form = solution.createNewForm(VALIDATOR, null, name, null, true, new Dimension(100, 100));
		if (marker != null) form.createNewGraphicalComponent(new Point(10, 10)).setName("bad " + marker);
		return form;
	}

	private static IFolder folder(String name)
	{
		IFolder folder = mock(IFolder.class);
		when(folder.getName()).thenReturn(name);
		return folder;
	}

	private static IFile file(String name, String extension, String projectRelativePath)
	{
		IFile file = mock(IFile.class);
		when(file.getName()).thenReturn(name);
		when(file.getFileExtension()).thenReturn(extension);
		when(file.getProjectRelativePath()).thenReturn(new Path(projectRelativePath));
		IProject owner = mock(IProject.class);
		when(file.getProject()).thenReturn(owner);
		return file;
	}

	private boolean check(IResource... resources) throws Exception
	{
		reload();
		return ServoyBuilderUtils.checkIncrementalBuild(List.of(resources));
	}

	private List<String> messages()
	{
		return fixture.workspace().messages();
	}

	@Test
	@DisplayName("a changed form file has its form checked again, and a form that is not in the solution is not handled")
	void formFile() throws Exception
	{
		form("f1", "nostyle");

		boolean handled = check(project, folder("forms"), file("f1.frm", "frm", "forms/f1.frm"));
		List<String> afterKnown = List.copyOf(messages());
		boolean unknown = check(project, folder("forms"), file("missing.frm", "frm", "forms/missing.frm"));

		assertAll(() -> assertTrue(handled), () -> assertEquals(List.of(MarkerMessages.ElementNameInvalidIdentifier.fill("bad nostyle").getText()), afterKnown),
			() -> assertFalse(unknown));
	}

	@Test
	@DisplayName("a changed form script file clears its deserialize problem and checks the form, the forms that extend it and the forms that depend on it")
	void formScriptFile() throws Exception
	{
		Form changed = form("f1", null);
		Form child = form("child", "childstyle");
		child.setExtendsID(changed.getUUID().toString());
		// the form that is extended is a runtime field, set when the forms are linked
		child.setExtendsForm(changed);
		Form dependent = form("dependent", "dependentstyle");
		BuilderDependencies.getInstance().addDependency(dependent, changed);

		boolean handled = check(project, folder("forms"), file("f1.js", "js", "forms/f1.js"));

		List<String> messages = messages();
		assertAll(() -> assertTrue(handled), () -> assertTrue(messages.contains(MarkerMessages.ElementNameInvalidIdentifier.fill("bad childstyle").getText()), messages.toString()),
			() -> assertTrue(messages.contains(MarkerMessages.ElementNameInvalidIdentifier.fill("bad dependentstyle").getText()), messages.toString()));
	}

	@Test
	@DisplayName("a file of a solution that is not active is not handled")
	void inactiveSolution() throws Exception
	{
		form("f1", "nostyle");
		when(model.isSolutionActive("sol")).thenReturn(Boolean.FALSE);

		assertAll(() -> assertFalse(check(project, folder("forms"), file("f1.frm", "frm", "forms/f1.frm"))), () -> assertEquals(List.of(), messages()));
	}

	@Test
	@DisplayName("a changed scope file checks the forms that use the scope and forgets what depended on it")
	void scopeFile() throws Exception
	{
		Form user = form("user", "userstyle");
		BuilderDependencies.getInstance().addDependency("globals", user);
		IProject owner = fixture.workspace().project("sol");
		IFile scope = file("globals.js", "js", "globals.js");
		when(scope.getProject()).thenReturn(owner);

		boolean handled = check(owner, scope);

		assertAll(() -> assertTrue(handled), () -> assertTrue(messages().contains(MarkerMessages.ElementNameInvalidIdentifier.fill("bad userstyle").getText()), messages().toString()),
			() -> assertNull(BuilderDependencies.getInstance().getScopeDependency("globals")));
	}

	@Test
	@DisplayName("a changed file of a table checks the forms that use that datasource and forgets what depended on it")
	void datasourceFile() throws Exception
	{
		Form user = form("user", "userstyle");
		BuilderDependencies.getInstance().addDatasourceDependency("db:/srv/orders", user);

		boolean handled = check(project, folder("datasources"), folder("srv"), file("orders.tbl", "tbl", "datasources/srv/orders.tbl"));

		assertAll(() -> assertTrue(handled), () -> assertTrue(messages().contains(MarkerMessages.ElementNameInvalidIdentifier.fill("bad userstyle").getText()), messages().toString()),
			() -> assertNull(BuilderDependencies.getInstance().getDatasourceDependency("db:/srv/orders")));
	}

	@Test
	@DisplayName("a file in the datasources folder that is not a table file is not handled")
	void datasourceFileOfNoTable() throws Exception
	{
		assertFalse(check(project, folder("datasources"), folder("srv"), file("readme.txt", "txt", "datasources/srv/readme.txt")));
	}
}
