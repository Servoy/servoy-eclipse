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
package com.servoy.eclipse.core.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.Path;
import org.eclipse.ui.part.FileEditorInput;
import org.junit.jupiter.api.Test;

import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.persistence.ServerSettings;
import com.servoy.j2db.util.UUID;

/**
 * The editor inputs of the table, i18n, server and persist editors: their names, equality and how they are created from a
 * workspace file.
 */
class EditorInputTest
{
	private static FileEditorInput fileInput(String projectRelativePath)
	{
		IFile file = mock(IFile.class);
		Path path = new Path(projectRelativePath);
		when(file.getProjectRelativePath()).thenReturn(path);
		when(file.getName()).thenReturn(path.lastSegment());
		return new FileEditorInput(file);
	}

	@Test
	void aTableInputIsNamedByItsDataSource()
	{
		TableEditorInput input = new TableEditorInput("db:/example_data/orders");

		assertEquals("db:/example_data/orders", input.getName());
		assertEquals("db:/example_data/orders", input.getDataSource());
		assertEquals("example_data.orders", input.getToolTipText());
		assertTrue(input.exists());
		assertEquals(TableEditorInput.class.getName() + "(example_data.orders)", input.toString());
		assertEquals("mem:x", new TableEditorInput("mem:x").getToolTipText());
	}

	@Test
	void tableInputsAreEqualForTheSameDataSource()
	{
		TableEditorInput input = new TableEditorInput("db:/example_data/orders");

		assertEquals(input, new TableEditorInput("db:/example_data/orders"));
		assertEquals(input.hashCode(), new TableEditorInput("db:/example_data/orders").hashCode());
		assertNotEquals(input, new TableEditorInput("db:/example_data/lines"));
		assertNotEquals(input, new TableEditorInput(null));
		assertEquals(new TableEditorInput(null), new TableEditorInput(null));
		assertFalse(input.equals(null));
		assertFalse(input.equals("db:/example_data/orders"));
	}

	@Test
	void aTableInputIsCreatedFromADbiFile()
	{
		TableEditorInput input = TableEditorInput.createFromFileEditorInput(fileInput("datasources/example_data/orders.dbi"));

		assertEquals("db:/example_data/orders", input.getDataSource());
		assertNull(TableEditorInput.createFromFileEditorInput(fileInput("forms/orders.frm")));
		assertNull(TableEditorInput.createFromFileEditorInput(null));
	}

	@Test
	void anI18nInputIsNamedByItsServerAndTable()
	{
		I18NEditorInput input = new I18NEditorInput("example_data", "messages");

		assertEquals("I18N example_data.messages", input.getName());
		assertEquals("I18N example_data.messages", input.getToolTipText());
		assertEquals("example_data", input.getServer());
		assertEquals("messages", input.getTable());
		assertTrue(input.exists());
		assertEquals(input, new I18NEditorInput("example_data", "messages"));
		assertEquals(input.hashCode(), new I18NEditorInput("example_data", "messages").hashCode());
		assertNotEquals(input, new I18NEditorInput("example_data", "other"));
		assertNotEquals(input, new I18NEditorInput("other", "messages"));
		assertNotEquals(new I18NEditorInput(null, "messages"), input);
		assertNotEquals(new I18NEditorInput("example_data", null), input);
		assertEquals(new I18NEditorInput(null, null), new I18NEditorInput(null, null));
		assertFalse(input.equals(null));
	}

	@Test
	void anI18nInputIsCreatedFromAMessagesFile()
	{
		I18NEditorInput input = I18NEditorInput.createFromFileEditorInput(fileInput("messages/example_data.messages.properties"));

		assertEquals("example_data", input.getServer());
		assertEquals("messages", input.getTable());
		assertNull(I18NEditorInput.createFromFileEditorInput(fileInput("messages/readme.txt")));
		assertNull(I18NEditorInput.createFromFileEditorInput(null));
	}

	private static ServerConfig server(String name)
	{
		return new ServerConfig.Builder().setServerName(name).setServerUrl("jdbc:postgresql://localhost/" + name).setDriver("org.postgresql.Driver")
			.build();
	}

	@Test
	void aServerInputIsNamedByItsServerAndKnowsIfItIsNew()
	{
		ServerConfig config = server("example_data");
		ServerEditorInput input = new ServerEditorInput(config, ServerSettings.DEFAULT);

		assertEquals("example_data", input.getName());
		assertEquals("example_data", input.getToolTipText());
		assertSame(config, input.getServerConfig());
		assertSame(config, input.getAdapter(ServerConfig.class));
		assertSame(input.getServerSettings(), input.getAdapter(ServerSettings.class));
		assertFalse(input.getIsNew());
		input.setIsNew(true);
		assertTrue(input.getIsNew());
		assertTrue(input.exists());
		assertEquals(input, new ServerEditorInput(server("example_data"), ServerSettings.DEFAULT));
		assertEquals(input.hashCode(), new ServerEditorInput(config, ServerSettings.DEFAULT).hashCode());
		assertNotEquals(input, new ServerEditorInput(server("crm"), ServerSettings.DEFAULT));
		assertFalse(input.equals(null));
		assertEquals(ServerEditorInput.class.getName() + "(example_data)", input.toString());
	}

	@Test
	void aPersistInputIsIdentifiedByItsUuid()
	{
		UUID uuid = UUID.randomUUID();
		PersistEditorInput input = new PersistEditorInput("orders", "crm", uuid);

		assertEquals("orders", input.getName());
		assertEquals("crm", input.getSolutionName());
		assertSame(uuid, input.getUuid());
		assertEquals("crm.orders", input.getToolTipText());
		assertEquals(PersistEditorInput.class.getName() + "(crm.orders)", input.toString());
		assertTrue(input.exists());
		assertFalse(input.isNew());
		assertSame(input, input.setNew(true));
		assertTrue(input.isNew());
		assertEquals(input, new PersistEditorInput("renamed", "other", uuid));
		assertEquals(input.hashCode(), new PersistEditorInput("renamed", "other", uuid).hashCode());
		assertNotEquals(input, new PersistEditorInput("orders", "crm", UUID.randomUUID()));
		assertNotEquals(new PersistEditorInput("orders", "crm", null), input);
		assertEquals(new PersistEditorInput("a", "b", null), new PersistEditorInput("c", "d", null));
		assertFalse(input.equals(null));
	}

	@Test
	void aPersistInputWithoutAFileHasNoDesignPageType()
	{
		PersistEditorInput input = new PersistEditorInput("orders", "crm", UUID.randomUUID());
		IFile file = mock(IFile.class);

		assertNull(input.getDesignPagetype());
		input.setDesignPagetype(null);
		input.setFile(file);
		assertSame(file, input.getFile());
	}
}
