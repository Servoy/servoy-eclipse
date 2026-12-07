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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import com.servoy.eclipse.model.Activator;
import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ServerConfig;
import com.servoy.j2db.persistence.Table;
import com.servoy.j2db.persistence.TableMetaInfo;
import com.servoy.j2db.util.DatabaseUtils;
import com.servoy.j2db.util.xmlxport.TableDef;

/**
 * SVY-21770 - partition handling of the {@link DataModelManager}: all
 * partitions of a PostgreSQL partitioned table use the .dbi file of the root
 * partitioned table; a partition is shown in developer only when it is listed
 * in the 'visiblePartitions' of that .dbi file. Everything is driven through
 * mocks of the project, the files and the server: no workspace is needed.
 */
class DataModelManagerPartitionTest {
	private static final String SERVER = "srv";

	/**
	 * the file names (relative to the server folder) that were asked from the
	 * resource project
	 */
	private final List<String> requestedFiles = new ArrayList<>();
	private final Map<String, IFile> files = new HashMap<>();
	private IProject project;
	private IServerManagerInternal serverManager;
	private DataModelManager dmm;

	@BeforeEach
	void setUp() {
		project = mock(IProject.class);
		when(project.getFile(any(IPath.class))).thenAnswer(inv -> {
			String fileName = ((IPath) inv.getArgument(0)).lastSegment();
			requestedFiles.add(fileName);
			return files.get(fileName);
		});
		serverManager = mock(IServerManagerInternal.class);
		when(serverManager.getServerNames(anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
				.thenReturn(new String[0]);
		dmm = new DataModelManager(project, serverManager);
	}

	/**
	 * creates a server that knows the given partition -> direct parent relations;
	 * and registers it in the server manager
	 */
	private IServerInternal server(Map<String, String> partitionToParent) throws Exception {
		IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		ServerConfig config = mock(ServerConfig.class);
		when(config.isEnabled()).thenReturn(true);
		when(server.getConfig()).thenReturn(config);
		when(server.isValid()).thenReturn(true);
		when(server.isTableListLoaded()).thenReturn(true);
		when(server.getName()).thenReturn(SERVER);
		for (Map.Entry<String, String> entry : partitionToParent.entrySet()) {
			when(server.isTableMarkedAsPartition(entry.getKey())).thenReturn(Boolean.TRUE);
			when(((IServer) server).getPartitionParentName(entry.getKey())).thenReturn(entry.getValue());
		}
		when(serverManager.getServer(SERVER)).thenReturn((IServer) server);
		return server;
	}

	private static Map<String, String> parents(String... childParentPairs) {
		Map<String, String> result = new LinkedHashMap<>();
		for (int i = 0; i < childParentPairs.length; i += 2) {
			result.put(childParentPairs[i], childParentPairs[i + 1]);
		}
		return result;
	}

	private static String dbi(String tableName, boolean hidden, boolean metaData, String... visiblePartitions) {
		StringBuilder sb = new StringBuilder("{\"name\":\"").append(tableName).append("\",\"tableType\":")
				.append(ITable.TABLE);
		if (hidden)
			sb.append(",\"hiddenInDeveloper\":true");
		if (metaData)
			sb.append(",\"isMetaData\":true");
		if (visiblePartitions.length > 0) {
			sb.append(",\"visiblePartitions\":[");
			for (int i = 0; i < visiblePartitions.length; i++) {
				if (i > 0)
					sb.append(',');
				sb.append('"').append(visiblePartitions[i]).append('"');
			}
			sb.append(']');
		}
		return sb.append(",\"columns\":[]}").toString();
	}

	private IFile file(boolean exists, String content) throws Exception {
		IFile file = mock(IFile.class);
		when(file.exists()).thenReturn(exists);
		if (content != null) {
			when(file.getContents(true))
					.thenAnswer(inv -> new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
		}
		return file;
	}

	@Nested
	class ResolveRootPartitionedTableName {
		@Test
		@DisplayName("a table that is not a partition resolves to itself")
		void plainTable() {
			assertEquals("orders", DataModelManager.resolveRootPartitionedTableName("orders", parents()::get));
		}

		@Test
		@DisplayName("a partition resolves to its parent")
		void directPartition() {
			assertEquals("orders", DataModelManager.resolveRootPartitionedTableName("orders_2025",
					parents("orders_2025", "orders")::get));
		}

		@Test
		@DisplayName("a multi level partition resolves to the top most table")
		void multiLevel() {
			Map<String, String> parents = parents("orders_2025_q1", "orders_2025", "orders_2025", "orders");
			assertEquals("orders", DataModelManager.resolveRootPartitionedTableName("orders_2025_q1", parents::get));
			assertEquals("orders", DataModelManager.resolveRootPartitionedTableName("orders_2025", parents::get));
		}

		@Test
		@DisplayName("a cycle in the parent chain is treated as a normal table")
		void cycle() {
			Map<String, String> parents = parents("a", "b", "b", "c", "c", "a");
			assertEquals("a", DataModelManager.resolveRootPartitionedTableName("a", parents::get));
			assertEquals("b", DataModelManager.resolveRootPartitionedTableName("b", parents::get));
		}

		@Test
		@DisplayName("a table that is its own parent is treated as a normal table")
		void selfParent() {
			assertEquals("a", DataModelManager.resolveRootPartitionedTableName("a", parents("a", "a")::get));
		}

		@Test
		@DisplayName("a parent that is not a partition itself ends the chain, also when it is not further known")
		void unknownParentEndsChain() {
			assertEquals("ghost", DataModelManager.resolveRootPartitionedTableName("p", parents("p", "ghost")::get));
		}

		@Test
		@DisplayName("a null table name resolves to null without asking for parents")
		void nullName() {
			assertNull(DataModelManager.resolveRootPartitionedTableName(null, name -> {
				throw new AssertionError("must not be called");
			}));
		}
	}

	@Nested
	class RootPartitionedTableNameOfServer {
		@Test
		@DisplayName("partition of a server resolves to the root, including multi level")
		void resolvesThroughServer() throws Exception {
			IServerInternal server = server(parents("leaf", "mid", "mid", "orders"));
			assertEquals("orders", DataModelManager.getRootPartitionedTableName(server, "leaf"));
			assertEquals("orders", DataModelManager.getRootPartitionedTableName(server, "mid"));
			assertEquals("orders", DataModelManager.getRootPartitionedTableName(server, "orders"));
			assertEquals("other", DataModelManager.getRootPartitionedTableName(server, "other"));
		}

		@Test
		@DisplayName("a table that the server does not flag as partition is never asked for a parent")
		void notAskedForNormalTables() throws Exception {
			IServerInternal server = server(parents());
			assertEquals("orders", DataModelManager.getRootPartitionedTableName(server, "orders"));
			verify((IServer) server, never()).getPartitionParentName(any());
		}

		@Test
		@DisplayName("a server whose table list is not loaded is never asked for partition info: the plain name is returned")
		void notLoadedGivesPlainName() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders", "leaf", "orders_2025"));
			when(server.isTableListLoaded()).thenReturn(false);

			assertEquals("orders_2025", DataModelManager.getRootPartitionedTableName(server, "orders_2025"));
			assertEquals("leaf", DataModelManager.getRootPartitionedTableName(server, "leaf"));
			assertEquals("leaf", dmm.getRootPartitionedTableName(SERVER, "leaf"));
			verify(server, never()).isTableMarkedAsPartition(any());
			verify((IServer) server, never()).getPartitionParentName(any());
			verify(server, never()).getTableUninitialized(any());
			verify(server, never()).getTable(any());
		}

		@Test
		@DisplayName("a server whose table list is not loaded gives the .dbi file named after the table, without loading anything")
		void notLoadedDbiFileOfPlainName() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			when(server.isTableListLoaded()).thenReturn(false);
			IFile ownFile = file(false, null);
			files.put("orders_2025.dbi", ownFile);

			assertEquals(ownFile, dmm.getDBIFile(SERVER, "orders_2025"));
			verify(server, never()).isTableMarkedAsPartition(any());
		}

		@Test
		@DisplayName("a loaded table list resolves partitions, also when it was not loaded just before")
		void loadedResolves() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			when(server.isTableListLoaded()).thenReturn(false, true);

			assertEquals("orders_2025", DataModelManager.getRootPartitionedTableName(server, "orders_2025"));
			assertEquals("orders", DataModelManager.getRootPartitionedTableName(server, "orders_2025"));
		}

		@Test
		@DisplayName("a cycle in the parents reported by a loaded server gives the plain name and terminates")
		void cycleThroughServer() throws Exception {
			IServerInternal server = server(parents("a", "b", "b", "c", "c", "a"));

			assertEquals("a", DataModelManager.getRootPartitionedTableName(server, "a"));
			assertEquals("b", DataModelManager.getRootPartitionedTableName(server, "b"));
		}

		@Test
		@DisplayName("a server that is not an IServerInternal gives the plain name")
		void notInternalServer() throws Exception {
			IServer plain = mock(IServer.class);
			when(plain.getPartitionParentName("orders_2025")).thenReturn("orders");

			assertEquals("orders_2025", DataModelManager.getRootPartitionedTableName(plain, "orders_2025"));
			verify(plain, never()).getPartitionParentName(any());
		}

		@Test
		@DisplayName("unknown server or null table name gives back the plain name")
		void unknownServerOrNull() throws Exception {
			assertEquals("orders", DataModelManager.getRootPartitionedTableName((IServer) null, "orders"));
			assertEquals("orders", DataModelManager.getRootPartitionedTableName((IServerInternal) null, "orders"));
			assertNull(DataModelManager.getRootPartitionedTableName(server(parents()), null));
			assertEquals("orders", dmm.getRootPartitionedTableName("unknown_server", "orders"));
			assertEquals("orders", dmm.getRootPartitionedTableName((String) null, "orders"));
			assertNull(dmm.getRootPartitionedTableName(SERVER, null));
		}

		@Test
		@DisplayName("instance helper resolves a partition of a registered server")
		void instanceHelper() throws Exception {
			server(parents("orders_2025", "orders"));
			assertEquals("orders", dmm.getRootPartitionedTableName(SERVER, "orders_2025"));
		}

		@Test
		@DisplayName("a partition has no .dbi file of its own, its .dbi file is the one of the root")
		void dbiFileOfPartition() throws Exception {
			server(parents("leaf", "mid", "mid", "orders"));
			IFile rootFile = file(false, null);
			files.put("orders.dbi", rootFile);

			assertEquals(rootFile, dmm.getDBIFile(SERVER, "leaf"));
			assertEquals(rootFile, dmm.getDBIFile(SERVER, "mid"));
			assertEquals(rootFile, dmm.getDBIFile(SERVER, "orders"));
			assertFalse(requestedFiles.contains("leaf.dbi") || requestedFiles.contains("mid.dbi"),
					"requested: " + requestedFiles);
		}

		@Test
		@DisplayName("the raw .dbi file of a partition is not resolved to the root (used for the obsolete file check)")
		void rawDbiFileOfPartition() throws Exception {
			server(parents("orders_2025", "orders"));
			IFile legacy = file(true, null);
			files.put("orders_2025.dbi", legacy);

			assertEquals(legacy, dmm.getRawDBIFile(SERVER, "orders_2025"));
		}
	}

	@Nested
	class CollectVisiblePartitions {
		private final Map<String, List<String>> partitions = new HashMap<>();
		private final java.util.Set<String> hidden = new java.util.HashSet<>();

		private List<String> collect(String table) {
			return DataModelManager.collectVisiblePartitions(table, partitions::get, hidden::contains);
		}

		@Test
		@DisplayName("only the partitions that are not hidden are collected, sorted by name")
		void visibleOnlySorted() {
			partitions.put("orders", Arrays.asList("orders_c", "orders_a", "orders_b"));
			hidden.add("orders_b");

			assertEquals(Arrays.asList("orders_a", "orders_c"), collect("orders"));
		}

		@Test
		@DisplayName("everything hidden gives an empty (not null) list")
		void allHidden() {
			partitions.put("orders", Arrays.asList("orders_a", "orders_b"));
			hidden.addAll(Arrays.asList("orders_a", "orders_b"));

			assertEquals(Collections.emptyList(), collect("orders"));
		}

		@Test
		@DisplayName("a table without partitions gives an empty list")
		void noPartitions() {
			assertEquals(Collections.emptyList(), collect("orders"));
		}

		@Test
		@DisplayName("nested partitions are collected, also below a hidden partition")
		void nested() {
			partitions.put("orders", Arrays.asList("orders_2025", "orders_2026"));
			partitions.put("orders_2025", Arrays.asList("orders_2025_q1", "orders_2025_q2"));
			hidden.addAll(Arrays.asList("orders_2025", "orders_2025_q2", "orders_2026"));

			assertEquals(Arrays.asList("orders_2025_q1"), collect("orders"));
		}

		@Test
		@DisplayName("cycles in the partition tree do not loop and the starting table is never listed")
		void cycle() {
			partitions.put("a", Arrays.asList("b"));
			partitions.put("b", Arrays.asList("a", "c"));

			assertEquals(Arrays.asList("b", "c"), collect("a"));
		}
	}

	@Nested
	class VisiblePartitionsSerialization {
		private TableDef tableDef(String name, String... visiblePartitions) {
			TableDef tableDef = new TableDef();
			tableDef.name = name;
			tableDef.tableType = ITable.TABLE;
			tableDef.visiblePartitions = new ArrayList<>(Arrays.asList(visiblePartitions));
			return tableDef;
		}

		@Test
		@DisplayName("visiblePartitions survive a serialize / deserialize round trip, in order")
		void roundTrip() throws Exception {
			String json = dmm.serializeTableInfo(tableDef("orders", "orders_2025", "orders_2026", "orders_archive"));

			TableDef result = DatabaseUtils.deserializeTableInfo(json);
			assertEquals("orders", result.name);
			assertEquals(Arrays.asList("orders_2025", "orders_2026", "orders_archive"), result.visiblePartitions);
		}

		@Test
		@DisplayName("no visible partitions: nothing is written and it reads back as an empty list")
		void emptyIsNotWritten() throws Exception {
			String json = dmm.serializeTableInfo(tableDef("orders"));

			assertFalse(json.contains("visiblePartitions"), json);
			TableDef result = DatabaseUtils.deserializeTableInfo(json);
			assertNotNull(result.visiblePartitions);
			assertTrue(result.visiblePartitions.isEmpty());
		}

		@Test
		@DisplayName("a null list is not written")
		void nullIsNotWritten() throws Exception {
			TableDef tableDef = tableDef("orders");
			tableDef.visiblePartitions = null;

			assertFalse(dmm.serializeTableInfo(tableDef).contains("visiblePartitions"));
		}

		@Test
		@DisplayName("the hidden flag of the partitioned table itself is independent of its visible partitions")
		void hiddenFlagIndependent() throws Exception {
			TableDef tableDef = tableDef("orders", "orders_2025");
			tableDef.hiddenInDeveloper = true;

			TableDef result = DatabaseUtils.deserializeTableInfo(dmm.serializeTableInfo(tableDef));
			assertTrue(result.hiddenInDeveloper);
			assertEquals(Arrays.asList("orders_2025"), result.visiblePartitions);
		}
	}

	@Nested
	class GetTableMetainfo {
		@Test
		@DisplayName("a partition that is listed in the visiblePartitions of the root is shown")
		void listedPartitionShown() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders", "orders_2026", "orders"));
			files.put("orders.dbi", file(true, dbi("orders", false, false, "orders_2025")));

			TableMetaInfo info = dmm.getTableMetainfo(server, "orders_2025");

			assertFalse(info.hiddenInDeveloper);
		}

		@Test
		@DisplayName("a partition that is not listed in the visiblePartitions of the root is hidden")
		void unlistedPartitionHidden() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders", "orders_2026", "orders"));
			files.put("orders.dbi", file(true, dbi("orders", false, false, "orders_2025")));

			assertTrue(dmm.getTableMetainfo(server, "orders_2026").hiddenInDeveloper);
		}

		@Test
		@DisplayName("a partition is hidden when the root has no visiblePartitions at all")
		void noVisiblePartitionsHidden() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			files.put("orders.dbi", file(true, dbi("orders", false, false)));

			assertTrue(dmm.getTableMetainfo(server, "orders_2025").hiddenInDeveloper);
		}

		@Test
		@DisplayName("a partition is hidden when the root has no .dbi file")
		void missingRootDbiHidden() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			files.put("orders.dbi", file(false, null));

			TableMetaInfo info = dmm.getTableMetainfo(server, "orders_2025");

			assertTrue(info.hiddenInDeveloper);
			assertFalse(info.isMetaData);
		}

		@Test
		@DisplayName("a partition is hidden when the root .dbi file belongs to another table")
		void rootDbiNameMismatchHidden() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			files.put("orders.dbi", file(true, dbi("something_else", false, false, "orders_2025")));

			assertTrue(dmm.getTableMetainfo(server, "orders_2025").hiddenInDeveloper);
		}

		@Test
		@DisplayName("a partition is never meta data, even when its root is")
		void partitionIsNotMetaData() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			files.put("orders.dbi", file(true, dbi("orders", false, true, "orders_2025")));

			TableMetaInfo partition = dmm.getTableMetainfo(server, "orders_2025");
			TableMetaInfo root = dmm.getTableMetainfo(server, "orders");

			assertFalse(partition.isMetaData);
			assertTrue(root.isMetaData);
		}

		@Test
		@DisplayName("the hidden flag of the root does not decide about its partitions")
		void rootHiddenFlagIgnoredForPartition() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			files.put("orders.dbi", file(true, dbi("orders", true, false, "orders_2025")));

			assertFalse(dmm.getTableMetainfo(server, "orders_2025").hiddenInDeveloper);
			assertTrue(dmm.getTableMetainfo(server, "orders").hiddenInDeveloper);
		}

		@Test
		@DisplayName("a nested partition uses the visiblePartitions of the top most table")
		void nestedPartition() throws Exception {
			IServerInternal server = server(parents("leaf_a", "mid", "leaf_b", "mid", "mid", "orders"));
			files.put("orders.dbi", file(true, dbi("orders", false, false, "leaf_a")));

			assertFalse(dmm.getTableMetainfo(server, "leaf_a").hiddenInDeveloper);
			assertTrue(dmm.getTableMetainfo(server, "leaf_b").hiddenInDeveloper);
			assertTrue(dmm.getTableMetainfo(server, "mid").hiddenInDeveloper);
		}

		@Test
		@DisplayName("a leftover .dbi file of a partition is never read, even when it says the partition is shown")
		void legacyPartitionDbiIgnored() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			files.put("orders.dbi", file(true, dbi("orders", false, false)));
			IFile legacy = file(true, dbi("orders_2025", false, false));
			files.put("orders_2025.dbi", legacy);

			TableMetaInfo info = dmm.getTableMetainfo(server, "orders_2025");

			assertTrue(info.hiddenInDeveloper);
			assertFalse(requestedFiles.contains("orders_2025.dbi"), "requested: " + requestedFiles);
			verify(legacy, never()).getContents(anyBoolean());
		}

		@Test
		@DisplayName("a normal table keeps using its own .dbi file")
		void normalTableUnchanged() throws Exception {
			IServerInternal server = server(parents("orders_2025", "orders"));
			files.put("customers.dbi", file(true, dbi("customers", true, true)));

			TableMetaInfo info = dmm.getTableMetainfo(server, "customers");

			assertTrue(info.hiddenInDeveloper);
			assertTrue(info.isMetaData);
		}

		@Test
		@DisplayName("a normal table without .dbi file gets the default meta info (visible)")
		void normalTableWithoutDbiDefault() throws Exception {
			IServerInternal server = server(parents());
			files.put("customers.dbi", file(false, null));

			assertFalse(dmm.getTableMetainfo(server, "customers").hiddenInDeveloper);
		}
	}

	@Nested
	class UpdateHiddenInDeveloperStateForPartitions {
		private ITable table(String name, boolean partition, boolean partitioned) {
			Table table = new Table(SERVER, name, true, ITable.TABLE, null, null);
			table.setPartitionedInternal(partitioned);
			table.setPartitionParentNameInternal(partition ? "some_parent" : null);
			return table;
		}

		/** reads what was written into the given file */
		private TableDef written(IFile file) throws Exception {
			ArgumentCaptor<InputStream> content = ArgumentCaptor.forClass(InputStream.class);
			verify(file).setContents(content.capture(), eq(true), eq(true), isNull());
			return DatabaseUtils
					.deserializeTableInfo(new String(content.getValue().readAllBytes(), StandardCharsets.UTF_8));
		}

		private IServerInternal serverWithOrders(String... shownPartitions) throws Exception {
			IServerInternal server = server(
					parents("orders_2025", "orders", "orders_2026", "orders", "orders_2027", "orders"));
			ITable ordersTable = table("orders", false, true);
			when(server.getTableUninitialized("orders")).thenReturn(ordersTable);
			when(((IServer) server).getPartitionNames("orders"))
					.thenReturn(Arrays.asList("orders_2025", "orders_2026", "orders_2027"));
			List<String> shown = Arrays.asList(shownPartitions);
			for (String partition : Arrays.asList("orders_2025", "orders_2026", "orders_2027")) {
				when(server.isTableMarkedAsHiddenInDeveloper(partition)).thenReturn(!shown.contains(partition));
			}
			return server;
		}

		@Test
		@DisplayName("showing partitions writes them in the visiblePartitions of the root .dbi, once for all of them")
		void writesVisiblePartitionsOfRoot() throws Exception {
			serverWithOrders("orders_2025", "orders_2027");
			IFile rootFile = file(true, dbi("orders", false, false));
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperStateForPartitions(
					Arrays.asList(table("orders_2025", true, false), table("orders_2027", true, false)));

			TableDef result = written(rootFile);
			assertEquals("orders", result.name);
			assertEquals(Arrays.asList("orders_2025", "orders_2027"), result.visiblePartitions);
		}

		@Test
		@DisplayName("hiding the last shown partition removes the visiblePartitions from the root .dbi")
		void hidingLastRemovesEntry() throws Exception {
			serverWithOrders();
			IFile rootFile = file(true, dbi("orders", false, false, "orders_2025"));
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperStateForPartitions(Collections.singletonList(table("orders_2025", true, false)));

			assertTrue(written(rootFile).visiblePartitions.isEmpty());
		}

		@Test
		@DisplayName("the other settings of the root .dbi are kept when its visiblePartitions are updated")
		void keepsOtherRootSettings() throws Exception {
			serverWithOrders("orders_2026");
			IFile rootFile = file(true, dbi("orders", true, true, "orders_2025"));
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperStateForPartitions(Collections.singletonList(table("orders_2026", true, false)));

			TableDef result = written(rootFile);
			assertTrue(result.hiddenInDeveloper);
			assertTrue(Boolean.TRUE.equals(result.isMetaData));
			assertEquals(Arrays.asList("orders_2026"), result.visiblePartitions);
		}

		@Test
		@DisplayName("no .dbi file is created for a partition and a missing root .dbi stays missing when nothing is shown")
		void noFileForPartition() throws Exception {
			serverWithOrders();
			IFile rootFile = file(false, null);
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperStateForPartitions(Collections.singletonList(table("orders_2025", true, false)));

			verify(rootFile, never()).create(any(InputStream.class), anyBoolean(), any());
			verify(rootFile, never()).setContents(any(InputStream.class), anyBoolean(), anyBoolean(), any());
			assertFalse(requestedFiles.contains("orders_2025.dbi"), "requested: " + requestedFiles);
		}

		@Test
		@DisplayName("tables that are not partitions are ignored")
		void ignoresNonPartitions() throws Exception {
			serverWithOrders("orders_2025");
			IFile rootFile = file(true, dbi("orders", false, false));
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperStateForPartitions(Arrays.asList(table("orders", false, true), null));

			verify(rootFile, never()).setContents(any(InputStream.class), anyBoolean(), anyBoolean(), any());
		}

		@Test
		@DisplayName("a nested partition updates the .dbi of the top most table")
		void nestedPartitionUpdatesTopMostDbi() throws Exception {
			IServerInternal server = server(parents("mid", "orders", "leaf", "mid"));
			ITable ordersTable = table("orders", false, true);
			when(server.getTableUninitialized("orders")).thenReturn(ordersTable);
			when(((IServer) server).getPartitionNames("orders")).thenReturn(Arrays.asList("mid"));
			when(((IServer) server).getPartitionNames("mid")).thenReturn(Arrays.asList("leaf"));
			when(server.isTableMarkedAsHiddenInDeveloper("mid")).thenReturn(Boolean.TRUE);
			when(server.isTableMarkedAsHiddenInDeveloper("leaf")).thenReturn(Boolean.FALSE);
			IFile rootFile = file(true, dbi("orders", false, false));
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperStateForPartitions(Collections.singletonList(table("leaf", true, false)));

			assertEquals(Arrays.asList("leaf"), written(rootFile).visiblePartitions);
			assertFalse(requestedFiles.contains("leaf.dbi") || requestedFiles.contains("mid.dbi"),
					"requested: " + requestedFiles);
		}
	}

	/**
	 * The paths that rewrite a .dbi from the in-memory table state must keep the
	 * partitions the user chose to show in developer (AC5): the root partitioned
	 * table writes the partitions that are currently shown, a table that is not
	 * flagged as partitioned (detection failed once) keeps what is stored on disk.
	 */
	@Nested
	class VisiblePartitionsPreservedOnRewrite {
		private MockedStatic<Activator> activator;

		@BeforeEach
		void mockDbiPreferences() {
			// serializeTable creates a DbiPreferences that reads the eclipse preferences of
			// the model Activator
			IEclipsePreferences preferences = mock(IEclipsePreferences.class);
			when(preferences.get(any(), any())).thenAnswer(inv -> inv.getArgument(1));
			Activator modelActivator = mock(Activator.class);
			when(modelActivator.getEclipsePreferences()).thenReturn(preferences);
			activator = mockStatic(Activator.class);
			activator.when(Activator::getDefault).thenReturn(modelActivator);
		}

		@AfterEach
		void releaseActivator() {
			activator.close();
		}

		private Table ordersTable(boolean partitioned, boolean hidden) {
			Table table = new Table(SERVER, "orders", true, ITable.TABLE, null, null);
			table.setPartitionedInternal(partitioned);
			table.setMarkedAsHiddenInDeveloperInternal(hidden);
			return table;
		}

		/**
		 * a server with the orders partitions, of which only the given ones are shown
		 */
		private void serverWithOrdersShowing(String... shownPartitions) throws Exception {
			IServerInternal server = server(
					parents("orders_2025", "orders", "orders_2026", "orders", "orders_2027", "orders"));
			when(((IServer) server).getPartitionNames("orders"))
					.thenReturn(Arrays.asList("orders_2025", "orders_2026", "orders_2027"));
			List<String> shown = Arrays.asList(shownPartitions);
			for (String partition : Arrays.asList("orders_2025", "orders_2026", "orders_2027")) {
				when(server.isTableMarkedAsHiddenInDeveloper(partition)).thenReturn(!shown.contains(partition));
			}
		}

		private TableDef written(IFile file) throws Exception {
			ArgumentCaptor<InputStream> content = ArgumentCaptor.forClass(InputStream.class);
			verify(file).setContents(content.capture(), eq(true), eq(true), isNull());
			return DatabaseUtils
					.deserializeTableInfo(new String(content.getValue().readAllBytes(), StandardCharsets.UTF_8));
		}

		@Test
		@DisplayName("updateHiddenInDeveloperState of the root writes the partitions that are currently shown and its hidden flag")
		void updateHiddenStateOfRootWritesShownPartitions() throws Exception {
			serverWithOrdersShowing("orders_2025", "orders_2027");
			IFile rootFile = file(true, dbi("orders", false, false, "orders_2026"));
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperState(ordersTable(true, true));

			TableDef result = written(rootFile);
			assertEquals("orders", result.name);
			assertTrue(result.hiddenInDeveloper);
			assertEquals(Arrays.asList("orders_2025", "orders_2027"), result.visiblePartitions);
		}

		@Test
		@DisplayName("updateHiddenInDeveloperState of the root with no partition shown empties the stored visiblePartitions")
		void updateHiddenStateOfRootWithoutShownPartitions() throws Exception {
			serverWithOrdersShowing();
			IFile rootFile = file(true, dbi("orders", true, false, "orders_2025"));
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperState(ordersTable(true, false));

			TableDef result = written(rootFile);
			assertFalse(result.hiddenInDeveloper);
			assertTrue(result.visiblePartitions.isEmpty());
		}

		@Test
		@DisplayName("updateHiddenInDeveloperState of a table not flagged as partitioned keeps the stored visiblePartitions")
		void updateHiddenStateOfUnflaggedTableKeepsStoredPartitions() throws Exception {
			serverWithOrdersShowing();
			IFile rootFile = file(true, dbi("orders", false, false, "orders_2025", "orders_2027"));
			files.put("orders.dbi", rootFile);

			dmm.updateHiddenInDeveloperState(ordersTable(false, true));

			TableDef result = written(rootFile);
			assertTrue(result.hiddenInDeveloper);
			assertEquals(Arrays.asList("orders_2025", "orders_2027"), result.visiblePartitions);
		}

		@Test
		@DisplayName("serializeTable of a partitioned table contains the partitions that are currently shown, not the stored ones")
		void serializeTableOfRootContainsShownPartitions() throws Exception {
			serverWithOrdersShowing("orders_2025", "orders_2027");
			files.put("orders.dbi", file(true, dbi("orders", false, false, "orders_2026")));

			TableDef result = DatabaseUtils.deserializeTableInfo(dmm.serializeTable(ordersTable(true, true)));

			assertEquals("orders", result.name);
			assertTrue(result.hiddenInDeveloper);
			assertEquals(Arrays.asList("orders_2025", "orders_2027"), result.visiblePartitions);
		}

		@Test
		@DisplayName("serializeTable of a partitioned table with no partition shown writes no visiblePartitions")
		void serializeTableOfRootWithoutShownPartitions() throws Exception {
			serverWithOrdersShowing();
			files.put("orders.dbi", file(true, dbi("orders", false, false, "orders_2025")));

			String json = dmm.serializeTable(ordersTable(true, false));

			assertFalse(json.contains("visiblePartitions"), json);
		}

		@Test
		@DisplayName("serializeTable of a table not flagged as partitioned keeps the visiblePartitions stored in its .dbi")
		void serializeTableOfUnflaggedTableKeepsStoredPartitions() throws Exception {
			serverWithOrdersShowing();
			files.put("orders.dbi", file(true, dbi("orders", false, false, "orders_2025", "orders_2027")));

			TableDef result = DatabaseUtils.deserializeTableInfo(dmm.serializeTable(ordersTable(false, false)));

			assertEquals(Arrays.asList("orders_2025", "orders_2027"), result.visiblePartitions);
		}

		@Test
		@DisplayName("serializeTable of a table not flagged as partitioned without .dbi file writes no visiblePartitions")
		void serializeTableWithoutDbiFile() throws Exception {
			serverWithOrdersShowing();
			files.put("orders.dbi", file(false, null));

			String json = dmm.serializeTable(ordersTable(false, false));

			assertFalse(json.contains("visiblePartitions"), json);
		}

		@Test
		@DisplayName("serializeTable of a table not flagged as partitioned with a malformed .dbi file does not fail and writes no visiblePartitions")
		void serializeTableWithMalformedDbiFile() throws Exception {
			serverWithOrdersShowing();
			files.put("orders.dbi", file(true, "{ this is not json"));

			String json = dmm.serializeTable(ordersTable(false, false));

			assertFalse(json.contains("visiblePartitions"), json);
			assertEquals("orders", DatabaseUtils.deserializeTableInfo(json).name);
		}

		@Test
		@DisplayName("serializeTable of a table not flagged as partitioned with an unreadable .dbi file does not fail and writes no visiblePartitions")
		void serializeTableWithUnreadableDbiFile() throws Exception {
			serverWithOrdersShowing();
			IFile unreadable = file(true, null);
			when(unreadable.getContents(true))
					.thenThrow(new org.eclipse.core.runtime.CoreException(new org.eclipse.core.runtime.Status(
							org.eclipse.core.runtime.IStatus.ERROR, "test", "cannot read")));
			files.put("orders.dbi", unreadable);

			String json = dmm.serializeTable(ordersTable(false, false));

			assertFalse(json.contains("visiblePartitions"), json);
		}
	}
}
