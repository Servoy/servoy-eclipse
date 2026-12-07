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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.servoy.eclipse.model.repository.DataModelManager;
import com.servoy.eclipse.model.util.TableDefinitionUtils;
import com.servoy.j2db.persistence.IServer;
import com.servoy.j2db.persistence.IServerInternal;
import com.servoy.j2db.persistence.IServerManagerInternal;
import com.servoy.j2db.persistence.ITable;
import com.servoy.j2db.persistence.ServerConfig;

/**
 * SVY-21770 - partitions do not have a .dbi file of their own: the table names
 * that are used to look up (export) .dbi files are mapped to the names of the
 * root partitioned tables. With live partition info that is used; without it
 * (database down) the 'visiblePartitions' of the .dbi files in the workspace
 * are.
 */
class TableDefinitionUtilsPartitionTest {
	private static final String SERVER = "srv";

	private IProject project;
	private IServerManagerInternal serverManager;
	private DataModelManager dmm;

	@BeforeEach
	void setUp() throws Exception {
		project = mock(IProject.class);
		serverManager = mock(IServerManagerInternal.class);
		when(serverManager.getServerNames(anyBoolean(), anyBoolean(), anyBoolean(), anyBoolean()))
				.thenReturn(new String[0]);
		dmm = new DataModelManager(project, serverManager);
	}

	/**
	 * registers a server with the orders partitions; loaded means that it has live
	 * partition info
	 */
	private IServerInternal registerServer(boolean loaded) throws Exception {
		IServerInternal server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
		ServerConfig config = mock(ServerConfig.class);
		when(config.isEnabled()).thenReturn(true);
		when(server.getConfig()).thenReturn(config);
		when(server.isValid()).thenReturn(true);
		when(server.isTableListLoaded()).thenReturn(loaded);
		when(server.isTableMarkedAsPartition("orders_2025")).thenReturn(Boolean.TRUE);
		when(server.isTableMarkedAsPartition("orders_2026")).thenReturn(Boolean.TRUE);
		when(server.isTableMarkedAsPartition("orders_2026_q1")).thenReturn(Boolean.TRUE);
		when(((IServer) server).getPartitionParentName("orders_2025")).thenReturn("orders");
		when(((IServer) server).getPartitionParentName("orders_2026")).thenReturn("orders");
		when(((IServer) server).getPartitionParentName("orders_2026_q1")).thenReturn("orders_2026");
		when(serverManager.getServer(SERVER)).thenReturn((IServer) server);
		return server;
	}

	private List<String> map(String... tableNames) {
		return TableDefinitionUtils.mapToRootPartitionedTables(dmm, SERVER, Arrays.asList(tableNames));
	}

	private static String dbi(String tableName, String... visiblePartitions) {
		StringBuilder sb = new StringBuilder("{\"name\":\"").append(tableName).append("\",\"tableType\":")
				.append(ITable.TABLE);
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

	private IFile dbiFile(String name, String content) throws Exception {
		IFile file = mock(IFile.class);
		when(file.getName()).thenReturn(name);
		when(file.getFileExtension()).thenReturn(name.substring(name.lastIndexOf('.') + 1));
		when(file.exists()).thenReturn(true);
		when(file.getContents(true))
				.thenAnswer(inv -> new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)));
		return file;
	}

	/** the members of the datasources/srv folder of the resources project */
	private IFolder serverFolder(IResource... members) throws Exception {
		IFolder folder = mock(IFolder.class);
		when(folder.exists()).thenReturn(true);
		when(folder.members()).thenReturn(members);
		when(project.getFolder(any(IPath.class))).thenReturn(folder);
		return folder;
	}

	@Nested
	class WithLivePartitionInfo {
		@BeforeEach
		void register() throws Exception {
			registerServer(true);
		}

		@Test
		@DisplayName("partitions are replaced by their root partitioned table")
		void partitionsMapToRoot() {
			assertEquals(Arrays.asList("orders"), map("orders_2025"));
		}

		@Test
		@DisplayName("a partition and its root, and several partitions of the same root, give the root once at the position of its first occurrence")
		void deDuplicatedKeepingOrder() {
			assertEquals(Arrays.asList("customers", "orders", "invoices"),
					map("customers", "orders_2025", "orders", "orders_2026", "invoices", "orders_2026_q1"));
		}

		@Test
		@DisplayName("a multi level partition maps to the top most table")
		void multiLevel() {
			assertEquals(Arrays.asList("orders"), map("orders_2026_q1"));
		}

		@Test
		@DisplayName("tables that are not partitions are unchanged and keep their order")
		void nonPartitionsUnchanged() {
			assertEquals(Arrays.asList("zebra", "apple", "mango"), map("zebra", "apple", "mango"));
		}

		@Test
		@DisplayName("the live info wins: the .dbi files of the workspace are not read")
		void liveInfoWinsOverDbiFiles() throws Exception {
			IFolder folder = serverFolder(dbiFile("customers.dbi", dbi("customers", "orders_2025")));

			// per the live info orders_2025 is a partition of orders, not of customers
			assertEquals(Arrays.asList("orders"), map("orders_2025"));
			verify(folder, never()).members();
		}

		@Test
		@DisplayName("the table list is not loaded again when it is already loaded")
		void noLoadWhenLoaded() throws Exception {
			IServerInternal server = registerServer(true);

			map("orders_2025");

			verify(server, never()).getTableAndViewNames(anyBoolean());
		}
	}

	@Nested
	class WithoutLivePartitionInfo {
		private IServerInternal server;

		@BeforeEach
		void register() throws Exception {
			// the server is not loaded and stays that way (database down): loading it does
			// not help
			server = registerServer(false);
		}

		@Test
		@DisplayName("a partition that is listed in the visiblePartitions of a root .dbi is mapped to that root")
		void visiblePartitionMapsToRoot() throws Exception {
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025", "orders_2026")),
					dbiFile("customers.dbi", dbi("customers")));

			assertEquals(Arrays.asList("orders"), map("orders_2025"));
			assertEquals(Arrays.asList("orders"), map("orders_2026"));
		}

		@Test
		@DisplayName("the loading of the table list was tried first, and its failure does not stop the fallback")
		void loadWasTried() throws Exception {
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025")));

			assertEquals(Arrays.asList("orders"), map("orders_2025"));
			verify(server, atLeastOnce()).getTableAndViewNames(true);
		}

		@Test
		@DisplayName("a table that is loaded by that try is resolved with the live info and the .dbi files are not read")
		void liveInfoAfterLoad() throws Exception {
			IFolder folder = serverFolder(dbiFile("customers.dbi", dbi("customers", "orders_2025")));
			when(server.isTableListLoaded()).thenReturn(false, true);

			assertEquals(Arrays.asList("orders"), map("orders_2025"));
			verify(folder, never()).members();
		}

		@Test
		@DisplayName("partitions and roots are de-duplicated, order is kept")
		void deDuplicatedKeepingOrder() throws Exception {
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025", "orders_2026", "orders_2026_q1")),
					dbiFile("customers.dbi", dbi("customers")));

			assertEquals(Arrays.asList("customers", "orders", "invoices"),
					map("customers", "orders_2025", "orders", "orders_2026", "invoices", "orders_2026_q1"));
		}

		@Test
		@DisplayName("a nested partition that is shown is found as well, the root lists all shown partitions")
		void nestedShownPartition() throws Exception {
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2026_q1")));

			assertEquals(Arrays.asList("orders"), map("orders_2026_q1"));
		}

		@Test
		@DisplayName("a partition that is not listed anywhere (hidden) cannot be mapped and is left unchanged")
		void hiddenPartitionNotMapped() throws Exception {
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025")));

			assertEquals(Arrays.asList("orders_2026"), map("orders_2026"));
		}

		@Test
		@DisplayName("normal tables are unchanged")
		void normalTablesUnchanged() throws Exception {
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025")),
					dbiFile("customers.dbi", dbi("customers")));

			assertEquals(Arrays.asList("customers", "orders"), map("customers", "orders"));
		}

		@Test
		@DisplayName("the .dbi files are read once for all the needed tables")
		void lookupBuiltOnce() throws Exception {
			IFolder folder = serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025", "orders_2026")));

			map("orders_2025", "orders_2026", "customers", "orders_2026_q1");

			verify(folder, times(1)).members();
		}

		@Test
		@DisplayName("an empty list gives an empty list without the server being touched and without the .dbi files being read")
		void emptyList() throws Exception {
			IFolder folder = serverFolder();

			assertEquals(Collections.emptyList(),
					TableDefinitionUtils.mapToRootPartitionedTables(dmm, SERVER, new ArrayList<String>()));
			verify(folder, never()).members();
			verifyNoInteractions(server);
			verify(server, never()).getTableAndViewNames(anyBoolean());
		}

		@Test
		@DisplayName("a leftover legacy .dbi file of a partition does not win over the visiblePartitions of the root")
		void legacyPartitionDbiIgnored() throws Exception {
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025")),
					dbiFile("orders_2025.dbi", dbi("orders_2025")));

			assertEquals(Arrays.asList("orders"), map("orders_2025"));
		}

		@Test
		@DisplayName("unreadable, malformed or nameless .dbi files are skipped, the others are still used")
		void brokenDbiFilesSkipped() throws Exception {
			IFile unreadable = dbiFile("a.dbi", "{}");
			when(unreadable.getContents(true))
					.thenThrow(new CoreException(new Status(IStatus.ERROR, "test", "cannot read")));
			serverFolder(unreadable, dbiFile("b.dbi", "{ this is not json"),
					dbiFile("c.dbi", "{\"visiblePartitions\":[\"orders_2026\"]}"),
					dbiFile("orders.dbi", dbi("orders", "orders_2025")));

			assertEquals(Arrays.asList("orders"), map("orders_2025"));
			assertEquals(Arrays.asList("orders_2026"), map("orders_2026"));
		}

		@Test
		@DisplayName("files that are not .dbi files and the .dbi file of the server are not used")
		void otherFilesIgnored() throws Exception {
			IFile data = dbiFile("orders.data", dbi("orders", "orders_2025"));
			serverFolder(data);

			assertEquals(Arrays.asList("orders_2025"), map("orders_2025"));
		}
	}

	/**
	 * a server whose table list is loaded from the .dbi files (headless DBI-only
	 * export): it is loaded, but never flags partitions
	 */
	@Nested
	class TableListLoadedFromDbiFiles {
		private IServerInternal server;

		@BeforeEach
		void register() throws Exception {
			server = mock(IServerInternal.class, withSettings().extraInterfaces(IServer.class));
			ServerConfig config = mock(ServerConfig.class);
			when(config.isEnabled()).thenReturn(true);
			when(server.getConfig()).thenReturn(config);
			when(server.isValid()).thenReturn(true);
			when(server.isTableListLoaded()).thenReturn(true);
			when(server.isTableMarkedAsPartition(any())).thenReturn(Boolean.FALSE);
			when(serverManager.getServer(SERVER)).thenReturn((IServer) server);
		}

		/**
		 * makes the workspace report .dbi files of their own for exactly the given
		 * tables
		 */
		private void ownDbiFilesFor(String... tableNames) {
			Set<String> existing = Set.of(tableNames);
			when(project.getFile(any(IPath.class))).thenAnswer(inv -> {
				String fileName = ((IPath) inv.getArgument(0)).lastSegment();
				return mock(IFile.class,
						call -> call.getMethod().getName().equals("exists")
								? Boolean.valueOf(existing.stream().anyMatch(t -> fileName.equals(t + ".dbi")))
								: RETURNS_DEFAULTS.answer(call));
			});
		}

		@Test
		@DisplayName("a shown partition without a .dbi file of its own is mapped to the root that lists it, although the loaded table list does not flag partitions")
		void shownPartitionMapsToRoot() throws Exception {
			ownDbiFilesFor("orders", "customers");
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025", "orders_2026")),
					dbiFile("customers.dbi", dbi("customers")));

			assertEquals(Arrays.asList("customers", "orders"),
					map("customers", "orders_2025", "orders_2026", "orders"));
			verify(server, never()).getTableAndViewNames(anyBoolean());
		}

		@Test
		@DisplayName("tables with a .dbi file of their own are unchanged and the .dbi files are not read")
		void tablesWithOwnDbiFileDoNotScan() throws Exception {
			ownDbiFilesFor("orders", "customers");
			IFolder folder = serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025")));

			assertEquals(Arrays.asList("customers", "orders"), map("customers", "orders"));
			verify(folder, never()).members();
		}

		@Test
		@DisplayName("a table with a .dbi file of its own that is also listed by another table keeps its own name")
		void ownDbiFileWinsOverListing() throws Exception {
			ownDbiFilesFor("orders", "orders_2025");
			IFolder folder = serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025")));

			assertEquals(Arrays.asList("orders_2025"), map("orders_2025"));
			verify(folder, never()).members();
		}

		@Test
		@DisplayName("the .dbi files are read once for all the shown partitions")
		void lookupBuiltOnce() throws Exception {
			ownDbiFilesFor("orders");
			IFolder folder = serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025", "orders_2026")));

			assertEquals(Arrays.asList("orders"), map("orders_2025", "orders_2026", "orders"));
			verify(folder, times(1)).members();
		}

		@Test
		@DisplayName("a name without a .dbi file that is not listed anywhere is left unchanged")
		void unknownNameUnchanged() throws Exception {
			ownDbiFilesFor("orders");
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025")));

			assertEquals(Arrays.asList("orders_2027"), map("orders_2027"));
		}
	}

	@Nested
	class VisiblePartitionRootsLookup {
		@Test
		@DisplayName("an unknown server, a missing folder or a null name gives an empty map")
		void emptyWhenNothingThere() throws Exception {
			assertTrue(dmm.getVisiblePartitionRoots("unknown").isEmpty());
			assertTrue(dmm.getVisiblePartitionRoots(null).isEmpty());
			IFolder folder = mock(IFolder.class);
			when(folder.exists()).thenReturn(false);
			when(project.getFolder(any(IPath.class))).thenReturn(folder);
			assertTrue(dmm.getVisiblePartitionRoots(SERVER).isEmpty());
		}

		@Test
		@DisplayName("every visible partition points to the table of the .dbi file that lists it")
		void mapsPartitionsToRoots() throws Exception {
			serverFolder(dbiFile("orders.dbi", dbi("orders", "orders_2025")),
					dbiFile("invoices.dbi", dbi("invoices", "invoices_q1", "invoices_q2")));

			Map<String, String> result = dmm.getVisiblePartitionRoots(SERVER);

			assertEquals(3, result.size());
			assertEquals("orders", result.get("orders_2025"));
			assertEquals("invoices", result.get("invoices_q1"));
			assertEquals("invoices", result.get("invoices_q2"));
			assertNull(result.get("orders"));
		}
	}

	@Nested
	class NullSafety {
		@Test
		@DisplayName("an empty list does not touch the server")
		void emptyListNoServerInteraction() throws Exception {
			IServerInternal server = registerServer(false);

			assertEquals(Collections.emptyList(),
					TableDefinitionUtils.mapToRootPartitionedTables(dmm, SERVER, new ArrayList<String>()));
			verifyNoInteractions(server);
			verify(serverManager, never()).getServer(any(String.class));
		}

		@Test
		@DisplayName("a null list or a null data model manager gives the input back")
		void nullSafety() throws Exception {
			registerServer(true);
			assertNull(TableDefinitionUtils.mapToRootPartitionedTables(dmm, SERVER, null));
			List<String> names = Arrays.asList("orders_2025");
			assertSame(names, TableDefinitionUtils.mapToRootPartitionedTables(null, SERVER, names));
		}

		@Test
		@DisplayName("an unknown server leaves the names unchanged")
		void unknownServer() {
			assertEquals(Arrays.asList("orders_2025", "orders"), TableDefinitionUtils.mapToRootPartitionedTables(dmm,
					"other_server", Arrays.asList("orders_2025", "orders")));
		}

		@Test
		@DisplayName("the given list is not modified")
		void inputNotModified() throws Exception {
			registerServer(true);
			List<String> names = new ArrayList<>(Arrays.asList("orders_2025", "orders_2026"));

			TableDefinitionUtils.mapToRootPartitionedTables(dmm, SERVER, names);

			assertEquals(Arrays.asList("orders_2025", "orders_2026"), names);
			assertFalse(names.isEmpty());
		}
	}
}
