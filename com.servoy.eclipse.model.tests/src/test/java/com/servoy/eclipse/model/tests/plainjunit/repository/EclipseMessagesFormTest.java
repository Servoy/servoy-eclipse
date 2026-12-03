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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.awt.Dimension;
import java.awt.Point;
import java.util.Properties;

import org.eclipse.core.resources.IProject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.ModelTestAccess;
import com.servoy.eclipse.model.extensions.IServoyModel;
import com.servoy.eclipse.model.nature.ServoyProject;
import com.servoy.eclipse.model.nature.ServoyResourcesProject;
import com.servoy.eclipse.model.repository.EclipseMessages;
import com.servoy.eclipse.model.tests.plainjunit.utils.RepositoryFixture;
import com.servoy.j2db.persistence.Form;
import com.servoy.j2db.persistence.GraphicalComponent;
import com.servoy.j2db.persistence.ScriptNameValidator;
import com.servoy.j2db.persistence.Solution;

/**
 * {@link EclipseMessages#saveFormI18NTexts}: the i18n keys that components of a form remembered ({@link EclipseMessages#addI18NKey}) are written
 * as default messages into the .properties file of the i18n table of the active solution, next to the keys that were already in the file.
 */
class EclipseMessagesFormTest
{
	private static final ScriptNameValidator VALIDATOR = new ScriptNameValidator();
	private static final String FILE = "/res/messages/srv.tbl.properties";

	private RepositoryFixture fixture;
	private Solution solution;
	private Form form;
	private GraphicalComponent label;
	private ServoyResourcesProject resources;

	@BeforeEach
	void setUp() throws Exception
	{
		fixture = new RepositoryFixture();
		fixture.workspace().filesExistOnlyWithContent();
		solution = fixture.newSolution("sol");
		solution.setI18nDataSource("db:/srv/tbl");
		form = solution.createNewForm(VALIDATOR, null, "f1", null, true, new Dimension(100, 100));
		label = form.createNewGraphicalComponent(new Point(10, 10));
		IServoyModel model = ModelTestAccess.installMockServoyModel();
		ServoyProject active = mock(ServoyProject.class);
		when(active.getSolution()).thenReturn(solution);
		when(model.getActiveProject()).thenReturn(active);
		IProject resourcesProject = fixture.workspace().project("res");
		resources = mock(ServoyResourcesProject.class);
		when(resources.getProject()).thenReturn(resourcesProject);
		when(model.getActiveResourcesProject()).thenReturn(resources);
	}

	@AfterEach
	void tearDown()
	{
		fixture.close();
	}

	private Properties saved() throws Exception
	{
		Properties properties = new Properties();
		properties.load(new java.io.StringReader(fixture.workspace().content(FILE)));
		return properties;
	}

	@Test
	@DisplayName("the keys of the components of the form are added to the messages file, the keys that were in it stay and an existing key keeps its value")
	void keysAreAdded() throws Exception
	{
		fixture.workspace().withFile(FILE, "old=Old\nkept=Original\n");
		EclipseMessages.addI18NKey(label, "kept", "Replacement");
		EclipseMessages.addI18NKey(label, "new", "New value");
		EclipseMessages.addI18NKey(label, "new", "New value");

		EclipseMessages.saveFormI18NTexts(form);

		Properties saved = saved();
		assertAll(() -> assertEquals("Old", saved.getProperty("old")), () -> assertEquals("Original", saved.getProperty("kept")),
			() -> assertEquals("New value", saved.getProperty("new")), () -> assertEquals(3, saved.size()));
	}

	@Test
	@DisplayName("a messages file that does not exist yet is created with the keys, and the keys are written only once")
	void fileIsCreated() throws Exception
	{
		EclipseMessages.addI18NKey(label, "first", "First");

		EclipseMessages.saveFormI18NTexts(form);
		String afterFirst = fixture.workspace().content(FILE);
		EclipseMessages.saveFormI18NTexts(form);

		assertAll(() -> assertTrue(afterFirst.contains("first=First"), afterFirst), () -> assertEquals(afterFirst, fixture.workspace().content(FILE)));
	}

	@Test
	@DisplayName("nothing is written when the active solution has no i18n table or there is no resources project")
	void nothingToWrite() throws Exception
	{
		EclipseMessages.addI18NKey(label, "first", "First");
		solution.setI18nDataSource(null);

		EclipseMessages.saveFormI18NTexts(form);
		assertNull(fixture.workspace().content(FILE));

		solution.setI18nDataSource("db:/srv/tbl");
		when(ModelTestAccess.currentModel().getActiveResourcesProject()).thenReturn(null);
		EclipseMessages.saveFormI18NTexts(form);
		assertNull(fixture.workspace().content(FILE));
	}
}
