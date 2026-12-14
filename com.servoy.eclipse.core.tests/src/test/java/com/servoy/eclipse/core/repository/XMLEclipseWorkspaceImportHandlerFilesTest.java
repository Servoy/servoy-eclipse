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
package com.servoy.eclipse.core.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.IProgressMonitor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.servoy.eclipse.core.IDeveloperServoyModel;
import com.servoy.eclipse.core.IOFileAccess;
import com.servoy.eclipse.core.ServoyModelManager;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.repository.EclipseMessages;
import com.servoy.eclipse.model.repository.EclipseRepository;
import com.servoy.eclipse.model.repository.WorkspaceUserManager;
import com.servoy.eclipse.model.util.IFileAccess;
import com.servoy.j2db.dataprocessing.IDataServer;
import com.servoy.j2db.dataprocessing.IDataSet;
import com.servoy.j2db.dataprocessing.MetaDataUtils;
import com.servoy.j2db.persistence.I18NUtil.MessageEntry;
import com.servoy.j2db.persistence.IRepository;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.RepositoryException;
import com.servoy.j2db.persistence.Table;
import com.servoy.j2db.query.QuerySelect;
import com.servoy.j2db.server.shared.ApplicationServerRegistry;
import com.servoy.j2db.server.shared.IApplicationServerSingleton;
import com.servoy.j2db.util.ILogLevel;
import com.servoy.j2db.util.xmlxport.DBIDefinition;
import com.servoy.j2db.util.xmlxport.IXMLImportHandlerVersions11AndHigher;
import com.servoy.j2db.util.xmlxport.IXMLImportUserChannel;
import com.servoy.j2db.util.xmlxport.ImportInfo;
import com.servoy.j2db.util.xmlxport.MetadataDef;

/**
 * The parts of a solution import that write files into the workspace: the .dbi files of the imported data sources, the meta data of the
 * meta data tables and the i18n messages. The files are written to a temporary folder; the servers, the data model manager and the user
 * channel are mocks.
 */
class XMLEclipseWorkspaceImportHandlerFilesTest
{
	private static final String CLIENT = "developer";

	@TempDir
	Path workspace;

	private final IXMLImportHandlerVersions11AndHigher x11handler = mock(IXMLImportHandlerVersions11AndHigher.class);
	private final IXMLImportUserChannel channel = mock(IXMLImportUserChannel.class);
	private final IDeveloperServoyModel model = mock(IDeveloperServoyModel.class);
	private final DataModelManager dmm = mock(DataModelManager.class);
	private final IServerManagerInternal serverManager = mock(IServerManagerInternal.class);
	private final IDataServer dataServer = mock(IDataServer.class);
	private final ImportInfo importInfo = new ImportInfo();
	private XMLEclipseWorkspaceImportHandlerVersions11AndHigher handler;

	@BeforeEach
	void setUp()
	{
		when(x11handler.getUserChannel()).thenReturn(channel);
		IApplicationServerSingleton appServer = mock(IApplicationServerSingleton.class);
		when(appServer.getClientId()).thenReturn(CLIENT);
		when(appServer.getServerManager()).thenReturn(serverManager);
		when(appServer.getDataServer()).thenReturn(dataServer);
		ApplicationServerRegistry.destroy();
		ApplicationServerRegistry.setApplicationServerSingleton(appServer);
		ServoyModelManager.setModelForTests(model);
		when(model.getDataModelManager()).thenReturn(dmm);
		handler = new XMLEclipseWorkspaceImportHandlerVersions11AndHigher(x11handler, mock(EclipseRepository.class), null,
			mock(WorkspaceUserManager.class), mock(IProgressMonitor.class), new ArrayList<>(), false)
		{
			@Override
			protected IFileAccess createFileAccess()
			{
				return new IOFileAccess(workspace.toFile());
			}
		};
	}

	@AfterEach
	void tearDown()
	{
		ServoyModelManager.setModelForTests(null);
		ApplicationServerRegistry.destroy();
	}

	private static IFile file(String fullPath)
	{
		IFile file = mock(IFile.class);
		when(file.getFullPath()).thenReturn(org.eclipse.core.runtime.Path.fromPortableString(fullPath));
		return file;
	}

	private String read(String fullPath) throws Exception
	{
		return Files.readString(workspace.resolve(fullPath.substring(1)), StandardCharsets.UTF_8);
	}

	private boolean exists(String fullPath)
	{
		return Files.exists(workspace.resolve(fullPath.substring(1)));
	}

	private static DBIDefinition dbi(String contents)
	{
		return () -> contents;
	}

	@Test
	void theDbiFilesOfTheDataSourcesAreWrittenButNotThoseOfPartitions() throws Exception
	{
		Map<String, DBIDefinition> datasources = new LinkedHashMap<>();
		datasources.put("db:/crm/orders", dbi("{\"name\":\"orders\"}"));
		datasources.put("db:/crm/orders_2026", dbi("{\"name\":\"orders_2026\"}"));
		datasources.put("db:/crm/customers", dbi(null));
		importInfo.datasourcesMap = datasources;
		when(dmm.getRootPartitionedTableName("crm", "orders")).thenReturn("orders");
		when(dmm.getRootPartitionedTableName("crm", "orders_2026")).thenReturn("orders");
		when(dmm.getRootPartitionedTableName("crm", "customers")).thenReturn("customers");
		IFile orders = file("/resources/datasources/crm/orders.dbi");
		IFile customers = file("/resources/datasources/crm/customers.dbi");
		when(dmm.getDBIFile("crm", "orders")).thenReturn(orders);
		when(dmm.getDBIFile("crm", "customers")).thenReturn(customers);
		when(Integer.valueOf(channel.askImportDatasources())).thenReturn(Integer.valueOf(IXMLImportUserChannel.OK_ACTION));

		handler.importDatasources(importInfo);

		assertEquals("{\"name\":\"orders\"}", read("/resources/datasources/crm/orders.dbi"));
		verify(dmm, never()).getDBIFile("crm", "orders_2026");
		assertFalse(exists("/resources/datasources/crm/customers.dbi"), "no contents, nothing written");
	}

	@Test
	void theServerDbiFileOfADataSourceWithoutATableIsWritten() throws Exception
	{
		// a server data source ends with the slash, without a table name
		importInfo.datasourcesMap = Map.of("db:/crm/", dbi("{\"sortIgnorecase\":true}"));
		IFile server = file("/resources/datasources/crm.dbi");
		when(dmm.getServerDBIFile("crm")).thenReturn(server);

		handler.importDatasources(importInfo);

		assertEquals("{\"sortIgnorecase\":true}", read("/resources/datasources/crm.dbi"));
		verify(channel).info("Skipping data sources import", ILogLevel.INFO);
	}

	@Test
	void withoutDataSourcesOrADataModelManagerNothingIsImported() throws Exception
	{
		handler.importDatasources(importInfo);
		importInfo.datasourcesMap = Map.of();
		handler.importDatasources(importInfo);
		verify(channel, never()).askImportDatasources();

		importInfo.datasourcesMap = Map.of("db:/crm/orders", dbi("{}"));
		when(model.getDataModelManager()).thenReturn(null);
		RepositoryException e = assertThrows(RepositoryException.class, () -> handler.importDatasources(importInfo));
		assertEquals("Error importing data sources, Cannot find internal data model manager.", e.getMessage());
	}

	private Table metaDataTable(String serverName, String tableName) throws Exception
	{
		IServer server = mock(IServer.class);
		when(server.getName()).thenReturn(serverName);
		Table table = mock(Table.class);
		when(table.getName()).thenReturn(tableName);
		when(table.getServerName()).thenReturn(serverName);
		when(server.getTable(tableName)).thenReturn(table);
		when(serverManager.getServer(serverName)).thenReturn(server);
		return table;
	}

	private void metaData(String dataSource, String content)
	{
		Set<MetadataDef> defs = new LinkedHashSet<>();
		defs.add(new MetadataDef(dataSource, content));
		importInfo.metadataMap = new LinkedHashMap<>(Map.of("crm", defs));
	}

	@Test
	void aMetaDataTableIsMarkedItsMetaDataWrittenAndNotLoadedInATableThatHasRows() throws Exception
	{
		Table table = metaDataTable("crm", "countries");
		metaData("db:/crm/countries", "{\"rows\":[]}");
		when(Integer.valueOf(channel.askImportMetaData())).thenReturn(Integer.valueOf(IXMLImportUserChannel.OK_ACTION));
		IFile file1 = file("/resources/datasources/crm/countries.dbi");
		when(dmm.getDBIFile("db:/crm/countries")).thenReturn(file1);
		IFile file2 = file("/resources/datasources/crm/countries.data");
		when(dmm.getMetaDataFile("db:/crm/countries")).thenReturn(file2);
		when(dmm.serializeTable(table)).thenReturn("{\"name\":\"countries\",\"metadata\":true}");
		IDataSet rows = mock(IDataSet.class);
		when(Integer.valueOf(rows.getRowCount())).thenReturn(Integer.valueOf(3));
		when(dataServer.performQuery(eq(CLIENT), eq("crm"), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt(), anyInt(), any()))
			.thenReturn(rows);

		try (MockedStatic<MetaDataUtils> utils = mockStatic(MetaDataUtils.class))
		{
			utils.when(() -> MetaDataUtils.canBeMarkedAsMetaData(table)).thenReturn(Boolean.TRUE);
			utils.when(() -> MetaDataUtils.createTableMetadataQuery(table, null)).thenReturn(mock(QuerySelect.class));

			handler.importMetaData(importInfo);

			utils.verify(() -> MetaDataUtils.loadMetadataInTable(any(ITable.class), anyString()), never());
		}

		verify(table).setMarkedAsMetaData(true);
		assertEquals("{\"name\":\"countries\",\"metadata\":true}", read("/resources/datasources/crm/countries.dbi"));
		assertEquals("{\"rows\":[]}", read("/resources/datasources/crm/countries.data"));
		verify(channel).info("Saved meta data for datasource 'db:/crm/countries' in workspace.", ILogLevel.INFO);
		verify(channel).info("Meta data for table 'countries' in server 'crm' was not loaded (table not empty), please update table meta data",
			ILogLevel.INFO);
	}

	@Test
	void theMetaDataIsLoadedInAnEmptyTableOfTheSubstitutedServer() throws Exception
	{
		Table table = metaDataTable("crm_local", "countries");
		when(Boolean.valueOf(table.isMarkedAsMetaData())).thenReturn(Boolean.TRUE);
		metaData("db:/crm/countries", "{\"rows\":[]}");
		importInfo.substitutionMap.put(Integer.valueOf(IRepository.SERVERS), Map.of("crm", "crm_local"));
		when(Integer.valueOf(channel.askImportMetaData())).thenReturn(Integer.valueOf(IXMLImportUserChannel.OK_ACTION));
		IFile file3 = file("/resources/datasources/crm_local/countries.data");
		when(dmm.getMetaDataFile("db:/crm_local/countries")).thenReturn(file3);
		IDataSet empty = mock(IDataSet.class);
		when(dataServer.performQuery(eq(CLIENT), eq("crm_local"), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt(), anyInt(), any()))
			.thenReturn(empty);

		try (MockedStatic<MetaDataUtils> utils = mockStatic(MetaDataUtils.class))
		{
			utils.when(() -> MetaDataUtils.createTableMetadataQuery(table, null)).thenReturn(mock(QuerySelect.class));

			handler.importMetaData(importInfo);

			utils.verify(() -> MetaDataUtils.loadMetadataInTable(table, "{\"rows\":[]}"));
		}

		verify(table, never()).setMarkedAsMetaData(anyBoolean());
		assertEquals("{\"rows\":[]}", read("/resources/datasources/crm_local/countries.data"));
		verify(channel).info("Loaded meta data for datasource 'db:/crm_local/countries' in database.", ILogLevel.INFO);
	}

	@Test
	void withoutTheUsersOkTheTableIsOnlyMarkedAsMetaData() throws Exception
	{
		Table table = metaDataTable("crm", "countries");
		metaData("db:/crm/countries", "{\"rows\":[]}");
		when(Integer.valueOf(channel.askImportMetaData())).thenReturn(Integer.valueOf(IXMLImportUserChannel.CANCEL_ACTION));
		IFile file4 = file("/resources/datasources/crm/countries.dbi");
		when(dmm.getDBIFile("db:/crm/countries")).thenReturn(file4);
		when(dmm.serializeTable(table)).thenReturn("{\"metadata\":true}");

		try (MockedStatic<MetaDataUtils> utils = mockStatic(MetaDataUtils.class))
		{
			utils.when(() -> MetaDataUtils.canBeMarkedAsMetaData(table)).thenReturn(Boolean.TRUE);
			handler.importMetaData(importInfo);
		}

		verify(table).setMarkedAsMetaData(true);
		assertTrue(exists("/resources/datasources/crm/countries.dbi"));
		verify(dmm, never()).getMetaDataFile(anyString());
		verify(channel).info("Skipping meta data import", ILogLevel.INFO);
	}

	@Test
	void aPartitionGetsNoMetaData() throws Exception
	{
		Table partition = metaDataTable("crm", "orders_2026");
		when(Boolean.valueOf(partition.isPartition())).thenReturn(Boolean.TRUE);
		metaData("db:/crm/orders_2026", "{}");
		when(Integer.valueOf(channel.askImportMetaData())).thenReturn(Integer.valueOf(IXMLImportUserChannel.OK_ACTION));

		handler.importMetaData(importInfo);

		verify(partition, never()).setMarkedAsMetaData(anyBoolean());
		verify(dmm, never()).getMetaDataFile(anyString());
		verify(channel).info(
			"Skipping meta data import for partition 'orders_2026' of server 'crm', meta data is only supported on the partitioned table itself",
			ILogLevel.INFO);
	}

	@Test
	void aMissingServerOrTableFailsTheImportOnlyWhenTheUserWantsTheMetaData() throws Exception
	{
		metaData("db:/crm/countries", "{}");
		when(Integer.valueOf(channel.askImportMetaData())).thenReturn(Integer.valueOf(IXMLImportUserChannel.OK_ACTION));
		RepositoryException noServer = assertThrows(RepositoryException.class, () -> handler.importMetaData(importInfo));
		assertEquals("Error importing meta data table, Cannot find server 'crm'.", noServer.getMessage());

		IServer server = mock(IServer.class);
		when(serverManager.getServer("crm")).thenReturn(server);
		RepositoryException noTable = assertThrows(RepositoryException.class, () -> handler.importMetaData(importInfo));
		assertEquals("Error importing meta data table, Cannot find table 'db:/crm/countries'.", noTable.getMessage());

		when(Integer.valueOf(channel.askImportMetaData())).thenReturn(Integer.valueOf(IXMLImportUserChannel.CANCEL_ACTION));
		handler.importMetaData(importInfo);
		verify(dmm, never()).getMetaDataFile(anyString());
	}

	@Test
	void theImportedMessagesAreAddedToTheExistingOnes() throws Exception
	{
		TreeMap<String, MessageEntry> current = new TreeMap<>();
		current.put("en.label.ok", new MessageEntry("en", "label.ok", "OK"));
		current.put("en.label.name", new MessageEntry("en", "label.name", "Name"));
		TreeMap<String, MessageEntry> imported = new TreeMap<>();
		imported.put("en.label.name", new MessageEntry("en", "label.name", "Full name"));
		imported.put("en.label.save", new MessageEntry("en", "label.save", "Save"));

		try (MockedStatic<EclipseMessages> messages = mockStatic(EclipseMessages.class))
		{
			messages.when(() -> EclipseMessages.readMessages(eq("crm"), eq("messages"), any(IFileAccess.class))).thenReturn(current);

			handler.handleI18NImport(importInfo, "crm", "messages", imported);

			ArgumentCaptor<TreeMap<String, MessageEntry>> written = ArgumentCaptor.forClass(TreeMap.class);
			messages.verify(() -> EclipseMessages.writeMessages(eq("crm"), eq("messages"), written.capture(), any(IFileAccess.class)));
			assertEquals("Full name", written.getValue().get("en.label.name").getValue(), "an imported key replaces the existing one");
			assertEquals("OK", written.getValue().get("en.label.ok").getValue());
			assertEquals("Save", written.getValue().get("en.label.save").getValue());
		}
	}

	@Test
	void onlyNewKeysAreAddedWhenTheUserAsksForIt() throws Exception
	{
		TreeMap<String, MessageEntry> current = new TreeMap<>();
		current.put("en.label.name", new MessageEntry("en", "label.name", "Name"));
		TreeMap<String, MessageEntry> imported = new TreeMap<>();
		imported.put("en.label.name", new MessageEntry("en", "label.name", "Full name"));
		imported.put("en.label.save", new MessageEntry("en", "label.save", "Save"));
		when(Boolean.valueOf(channel.getInsertNewI18NKeysOnly())).thenReturn(Boolean.TRUE);

		try (MockedStatic<EclipseMessages> messages = mockStatic(EclipseMessages.class))
		{
			messages.when(() -> EclipseMessages.readMessages(eq("crm"), eq("messages"), any(IFileAccess.class))).thenReturn(current);

			handler.handleI18NImport(importInfo, "crm", "messages", imported);

			assertEquals("Name", current.get("en.label.name").getValue());
			assertEquals("Save", current.get("en.label.save").getValue());
		}
	}
}
