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

package com.servoy.eclipse.model.tests.plainjunit.repository;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.IExtension;
import org.eclipse.core.runtime.IExtensionPoint;
import org.eclipse.core.runtime.IExtensionRegistry;
import org.eclipse.core.runtime.Platform;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.extensions.IUnexpectedSituationHandler;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.j2db.persistence.RootObjectMetaData;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.ScriptMethod;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link com.servoy.eclipse.model.repository.EclipseRepository}: the files that follow a persist that is renamed or whose script is deleted,
 * the list of files of a persist, and the repository wide properties.
 */
class EclipseRepositoryFilesTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();

	/** the scripts the repository wants written over an existing script file, as the registered unexpected situation handler gets them */
	private static List<String> installScriptHandler(RepositoryFixture fixture) throws Exception
	{
		List<String> written = new ArrayList<>();
		IUnexpectedSituationHandler handler = mock(IUnexpectedSituationHandler.class);
		doAnswer(invocation -> {
			written.add(invocation.getArgument(1));
			return null;
		}).when(handler).writeOverExistingScriptFile(any(), anyString());
		IConfigurationElement element = mock(IConfigurationElement.class);
		doReturn(handler).when(element).createExecutableExtension("class");
		IExtension extension = mock(IExtension.class);
		when(extension.getConfigurationElements()).thenReturn(new IConfigurationElement[] { element });
		IExtensionPoint point = mock(IExtensionPoint.class);
		when(point.getExtensions()).thenReturn(new IExtension[] { extension });
		IExtensionRegistry registry = mock(IExtensionRegistry.class);
		when(registry.getExtensionPoint(IUnexpectedSituationHandler.EXTENSION_ID)).thenReturn(point);
		fixture.workspace().platform().when(Platform::getExtensionRegistry).thenReturn(registry);
		return written;
	}

	@Test
	@DisplayName("a renamed form moves its form file and its script file to the new name on the next save")
	void renamedForm() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			fixture.workspace().filesExistOnlyWithContent();
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			form.createNewScriptMethod(VALIDATOR, "doIt");
			fixture.repository().updateNode(solution, true);
			assertNotNull(fixture.workspace().content("sol/forms/f1.js"));

			form.setName("f2");
			fixture.repository().updateNode(solution, true);

			assertAll(() -> assertNull(fixture.workspace().content("sol/forms/f1.frm")), () -> assertNull(fixture.workspace().content("sol/forms/f1.js")),
				() -> assertTrue(fixture.workspace().content("sol/forms/f2.frm").contains("f2")),
				() -> assertTrue(fixture.workspace().content("sol/forms/f2.js").contains("function doIt")));
		}
	}

	@Test
	@DisplayName("a deleted method is removed from the script file, the other methods stay")
	void deletedMethod() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			List<String> regenerated = installScriptHandler(fixture);
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			form.createNewScriptMethod(VALIDATOR, "keep");
			ScriptMethod gone = form.createNewScriptMethod(VALIDATOR, "gone");
			fixture.repository().updateNode(solution, true);
			assertTrue(fixture.workspace().content("sol/forms/f1.js").contains("function gone"));

			fixture.repository().deleteObject(gone);
			fixture.repository().updateNode(solution, true);

			assertEquals(1, regenerated.size());
			assertAll(() -> assertTrue(regenerated.get(0).contains("function keep")), () -> assertFalse(regenerated.get(0).contains("function gone")));
		}
	}

	@Test
	@DisplayName("a changed method that is saved on its own rewrites the script file of its form")
	void changedMethod() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			List<String> regenerated = installScriptHandler(fixture);
			Solution solution = fixture.newSolution("sol");
			Form form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			ScriptMethod method = form.createNewScriptMethod(VALIDATOR, "doIt");
			method.setMethodCode("return 42;");
			fixture.repository().updateNode(solution, true);

			method.setMethodCode("return 43;");
			fixture.repository().updateNode(method, false);

			assertAll(() -> assertEquals(1, regenerated.size()), () -> assertTrue(regenerated.get(0).contains("return 43;")));
		}
	}

	@Test
	@DisplayName("the files of a persist are the files that exist for it: the form file, its script file and its less file")
	void allFilesForPersists() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			fixture.workspace().filesExistOnlyWithContent();
			Solution solution = fixture.newSolution("sol");
			Form withScript = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			withScript.createNewScriptMethod(VALIDATOR, "doIt");
			Form plain = solution.createNewForm(VALIDATOR, null, "f2", null, true, new Dimension(100, 100));
			Form unsaved = solution.createNewForm(VALIDATOR, null, "f3", null, true, new Dimension(100, 100));
			fixture.repository().updateNode(withScript, true);
			fixture.repository().updateNode(plain, true);

			fixture.workspace().withFile("sol/forms/f1.less", ".a { color: red; }");

			Map<Form, List<String>> files = fixture.repository().getAllFilesForPersists(List.of(withScript, plain, unsaved));

			assertAll(() -> assertEquals(List.of("sol/forms/f1.frm", "sol/forms/f1.js", "sol/forms/f1.less"), files.get(withScript).stream().sorted().toList()),
				() -> assertEquals(List.of("sol/forms/f2.frm"), files.get(plain)),
				() -> assertEquals(List.of(), files.get(unsaved)));
		}
	}

	@Test
	@DisplayName("the system user properties are the settings of the repository, other users have their own empty properties")
	void userProperties() throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Properties settings = fixture.repository().getUserProperties(IRepository.SYSTEM_USER_ID);
			Map<String, String> added = new HashMap<>();
			added.put("a", "b");

			fixture.repository().setUserProperties(IRepository.SYSTEM_USER_ID, added);
			fixture.repository().setUserProperties(7, Map.of("x", "y"));

			assertAll(() -> assertEquals("b", settings.getProperty("a")), () -> assertNull(settings.getProperty("x")),
				() -> assertTrue(fixture.repository().getUserProperties(7).isEmpty()), () -> assertNull(fixture.repository().getMediaBlob(1)));
		}
	}

	@Test
	@DisplayName("a solution is registered from its project directory and then loaded from it, and the activity monitors are told about the load")
	void loadsRegisteredSolution(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception
	{
		try (RepositoryFixture fixture = new RepositoryFixture())
		{
			Solution original = fixture.newSolution("sol");
			original.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
			fixture.roundTrip(original, dir);
			fixture.workspace().projectLocatedAt("sol", dir.resolve("sol").toFile());
			List<String> loading = new ArrayList<>();
			EclipseRepository.ActivityMonitor monitor = romd -> loading.add(romd.getName());
			EclipseRepository repository = fixture.repository();

			RootObjectMetaData registered = repository.registerSolutionMetaData("sol");
			repository.addActivityMonitor(monitor);
			repository.addActivityMonitor(monitor);
			Solution loaded = (Solution)repository.getRootObject("sol", IRepository.SOLUTIONS, 0);
			repository.removeActivityMonitor(monitor);

			assertAll(() -> assertNotNull(registered), () -> assertTrue(repository.isSolutionMetaDataLoaded("sol")), () -> assertNotNull(loaded.getForm("f1")),
				() -> assertEquals(List.of("sol"), loading), () -> assertNull(repository.registerSolutionMetaData("unknown")));
		}
	}
}
