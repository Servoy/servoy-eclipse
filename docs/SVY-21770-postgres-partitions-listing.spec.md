# Spec: SVY-21770 — Improve PostgreSQL partitions listings and .dbi requirements

## 1. Goal

On PostgreSQL, Servoy should treat a partitioned table as one main table with partitions that belong to it, not as many unrelated tables. By default partitions are decluttered:

- They are hidden in the developer (`hiddenInDeveloper`).
- In the Solution Explorer they are listed only as children of their partitioned table. A partition the user shows is also listed directly under the server.
- They need no `.dbi` file of their own. All partitions of a table use the parent's `.dbi`.

Partitions are still loaded and still part of the server's table lists (`getTableNames`, `getTableAndViewNames`), so forms, relations and `rawSql` datasources that name a partition keep resolving. The developer UI does the filtering. The scripting `getTableNames` results (`databaseManager`, `JSServer`, `datasources.db.<server>`) do not list partitions. The user can opt in to any partition (multi-select) and then use it in the developer. New API reports whether a table is partitioned and lists its partitions from the parent. Only PostgreSQL is affected.

## 2. Background

### 2.1 Current behaviour (after SVY-21002)

- SVY-21002 (closed) added `"PARTITIONED TABLE"` to the JDBC table types requested in `Server.loadTables(...)` and `Server.getTableNameCatalogAndSchema(...)` (`server` repo, `j2db_server/src/com/servoy/j2db/server/persistence/Server.java`, around lines 1703, 1707 and 3346). The parent became visible, but the partitions were never filtered. They are real tables and the PostgreSQL JDBC driver reports them as plain `TABLE`, so they all load as `ITable.TABLE`.
- `Server.getTableNames(boolean)` goes through `getDBObjectNames(ITable.TABLE, ...)` (around line 1592). It returns every loaded `TABLE`, partitions included. Callers:
  - `FoundSetManager.getTableNames` (`databaseManager.getTableNames`)
  - `JSServer.js_getTableNames`
  - `DBDataSourceServer.getTableNames`
  - the Solution Explorer: `SolutionExplorerListContentProvider.createTables` calls `server.getTableNames(true)`.
- `JSDatabaseManager` also calls `getTableNames(false)` at about lines 3119 and 3301. These must be checked, see section 4.1.
- `ITable` has only `TABLE`, `VIEW` and `ALIAS`. Nothing models "partitioned" or "partition of".
- Existing `hiddenInDeveloper` mechanism:
  - It is stored in the table's `.dbi` (`TableDef.HIDDEN_IN_DEVELOPER`, `TableDef.hiddenInDeveloper`).
  - It is loaded in `Server` through `IColumnInfoProvider.getTableMetainfo(...)`. The developer implementation is `DataModelManager.getTableMetainfo`, which reads the table's `.dbi`.
  - It is exposed as `Table.isMarkedAsHiddenInDeveloper`, `IServerInternal.isTableMarkedAsHiddenInDeveloper` and `getTableAndViewNames(hideTemp, hideHiddenInDeveloper)`.
  - It is toggled by `HideUnhideTablesAction`, which already iterates over a multi-selection of `TABLE` and `VIEW` nodes. It calls `IServerInternal.setTableMarkedAsHiddenInDeveloper` and then `DataModelManager.updateHiddenInDeveloperState(table)`, which writes the table's `.dbi`.
  - The following already skip hidden tables:
    - `ServoyBuilder` (around line 2698)
    - the form, relation and valuelist builders
    - `TypeCreator`
    - `LoadRelationsAction`
    - `SuggestForeignTypesWizard`
- `.dbi` handling is per table name in `DataModelManager`:
  - `getDBIFile(serverName, tableName)` returns `datasources/<server>/<table>.dbi`.
  - `loadAllColumnInfo(ITable)` reads that file, or adds a "missing .dbi" marker and creates column info.
  - `getTableMetainfo(...)` reads that file.
  - `updateHiddenInDeveloperState` and `serializeTable` write it.

### 2.2 Decisions from triage and human direction

This spec follows the triage report (`docs/SVY-21770-triage.md`, approach 3 built on approach 1). A human refined it, and that direction overrides the triage's "do not load partitions" idea:

- Keep loading partitions, so they stay resolvable by name.
- Identify PostgreSQL partitions at load time with a PostgreSQL-specific catalog query. JDBC metadata cannot distinguish them.
- Partitions are `hiddenInDeveloper` by default, unless the user opts in.
- In the Solution Explorer, hidden partitions show only nested under their parent. A partition that is not hidden is also listed directly under the server.
- All partitions of a table use the parent's `.dbi`.
- `Server.getTableNames` and `getTableAndViewNames` include partitions (decided during review, this overrides the first version of this spec, which excluded them from `getTableNames`). The scripting `getTableNames` results do not include them, see 3.5.
- Other databases are unchanged.

### 2.3 Repositories involved

| Repo | Role |
|------|------|
| `servoy-eclipse` (this checkout) | Main implementation target: developer `.dbi` handling, hide/unhide, Solution Explorer, builder. |
| `servoy-client` (sibling, `E:\GitHome_master\git\servoy-client`) | Companion, prerequisite: shared model and API (`ITable`, `Table`, `IServer`, `IServerInternal`, `ServerProxy`, `TableDef`, `DatabaseUtils`, scripting API). |
| `server` (sibling, `E:\GitHome_master\git\server`) | Companion, prerequisite: load-time detection and filtering in `Server.java`. |

The servoy-eclipse part cannot compile or be tested end to end until the servoy-client and server parts exist (section 4.1).

## 3. Design

### 3.1 Data model (servoy-client)

New metadata on `Table`, exposed through `ITable` as default methods. `MenuTable` and `AbstractMemTable` in servoy-eclipse implement `ITable` and must not need changes.

```java
// ITable
default boolean isPartitioned()      { return false; } // a partitioned (parent) table
default boolean isPartition()        { return false; } // a partition of some partitioned table
default String  getPartitionParentName() { return null; } // direct parent's table name, when isPartition()
```

- `Table` stores `partitioned` (boolean) and `partitionParentName` (String), with internal setters like `setMarkedAsHiddenInDeveloperInternal`. They are set by `Server` only.
- `ITable.TABLE` and the other type constants stay unchanged. A partition keeps `tableType == TABLE` (so existing type checks and `getDBObjectNames` still apply), and a partitioned parent is also `TABLE`. Partition-ness is separate metadata, not a new table type.
- Multi-level partitioning:
  - A partition can itself be partitioned.
  - `getPartitionParentName()` is the direct parent.
  - "Root partitioned table" means following parents until a table that is not a partition. It determines which `.dbi` is used (3.3).
  - No helper was added on `Table`. The root is resolved in servoy-eclipse (`DataModelManager.getRootPartitionedTableName`) by following `getPartitionParentName`, with a guard against cycles and missing parents.

`IServer` and `IServerInternal` get default methods. This keeps `ServerProxy`, `AbstractMemServer` and the test implementation `AbstractSolutionTest` in `servoy_ngclient.tests` compiling. `ServerProxy` overrides them to delegate.

```java
// IServer (remote-safe; throw RepositoryException, RemoteException like the neighbours)
default boolean isTablePartitioned(String tableName) throws RepositoryException, RemoteException { return false; }
default List<String> getPartitionNames(String tableName) throws RepositoryException, RemoteException { return Collections.emptyList(); } // direct partitions of the parent, sorted
default String getPartitionParentName(String tableName) throws RepositoryException, RemoteException { return null; }
```

- `IServerInternal` also gets `isTableMarkedAsPartition(String tableName)`, which does not init columns, like `isTableMarkedAsHiddenInDeveloper`.
- `getPartitionNames` returns the direct partitions only. With multi-level partitioning the caller recurses.

### 3.2 Load-time detection (server repo, PostgreSQL only)

In `Server.loadTables(...)`, after the `DatabaseMetaData.getTables` loop, and only when `!tmp` and the database is PostgreSQL:

- Use `dmd.getDatabaseProductName()`, which is already read in this method. Match case-insensitively on `PostgreSQL`.
- Run one catalog query over the connection already in use. It is database-wide (no schema filter), because a server with schema and catalog `<none>` loads the tables of all schemas, and `search_path` would be the wrong scope. As implemented (`Server.POSTGRESQL_PARTITIONS_QUERY`):

```sql
SELECT n.nspname, c.relname, pn.nspname, p.relname
FROM pg_class c
JOIN pg_namespace n ON n.oid = c.relnamespace
JOIN pg_inherits i ON i.inhrelid = c.oid
JOIN pg_class p ON p.oid = i.inhparent
JOIN pg_namespace pn ON pn.oid = p.relnamespace
WHERE c.relispartition
```

  `relispartition` is what separates a real partition from legacy inheritance children (`pg_inherits` without `relispartition`), which must stay normal tables.
  Verified against a local PostgreSQL 18 with driver 42.7: `getTables` reports a partitioned table, including a sub-partitioned partition, as `PARTITIONED TABLE`, and plain partitions, legacy inheritance children and normal tables as `TABLE`. The query returns exactly the real partitions at both levels and not the legacy child.
- For each row, find the loaded `Table` by schema plus SQL name (for the partition and for the parent):
  - Mark the partition with `partitionParentName`.
  - Mark the parent `partitioned = true`.
- Initial `hiddenInDeveloper` for a partition is `true`. Developer metadata (3.3) can override it.
- If the partition's parent is not among the loaded tables (for example it lives in another schema than the one configured for the server), leave the partition as a normal table. Do not hide something whose parent cannot be shown.
- If the query fails (permissions, older PostgreSQL version without `relispartition`, which was added in PostgreSQL 10), log a warning on the server log and continue without partition info. That is today's behaviour, so the feature degrades safely.
- Not applied for `tmp` (temporary tables), for views or synonyms, or for any other database product.
- The detection (`markPartitions`) runs inside `loadTables`, so `reloadTables()` and `lookForNewTables()` (which loads into a temporary map and merges the new tables) get it too. `lookForNewTables` only merges new tables, as before. A table that later becomes a partition, or is detached, is picked up by `reloadTables` or a flush, not by `lookForNewTables`.

#### 3.2.1 Load order (no re-entrancy)

`loadTables` no longer calls the column info provider. The callers do, after `tablesLoaded` is set:

- `loadTablesIfNecessary` and `reloadTables` call `loadTablesAndServerInfo`: `tablesLoaded = loadTables(...)`, then `reloadServerInfo(true)` when the load succeeded and the table map is not empty, all under `loadingLock`.
- Why: the developer provider (`DataModelManager.getTableMetainfo`) resolves the root partitioned table by calling back into the server (`isTableMarkedAsPartition`, `getTableUninitialized`, `getPartitionParentName`). Those go through `loadTablesIfNecessary`. With `tablesLoaded` already true they return at once, so the load cannot recurse. `IColumnInfoProvider` is unchanged.
- If the provider throws, `tablesLoaded` is reset to false and the exception propagates, as before this change. The first load is then caught by the existing `catch` in `loadTablesIfNecessary`, which flags the server invalid.
- `lookForNewTables` refreshes the hidden flags of known tables through the same call. After merging, when the server is loaded, it asks the provider for the hidden flag of each new partition. All new tables are put into the map first, so nested partitions resolve their root. The added event is fired even if one of those provider calls throws.
- `tablesLoaded` (volatile) turns true slightly before the initial hidden flags are applied. Callers through `loadTablesIfNecessary` wait on `loadingLock`. Lock-free readers (`isTableListLoaded()`) can briefly see "loaded" with default flags.

### 3.3 `.dbi` model: one `.dbi` per partitioned table (servoy-client + servoy-eclipse)

All partitions use the root partitioned table's `.dbi`. There is no `<partition>.dbi`.

- The parent's `.dbi` is the only file.
- Columns: a PostgreSQL partition has the same columns as its parent, so the parent's column info is applied to each partition by column name.
- The per-partition "show in developer" opt-in has to live in the parent's `.dbi`, because there is no file of its own. Add an optional array to the `.dbi` JSON:

```json
{
  "name": "orders",
  "hiddenInDeveloper": false,
  "visiblePartitions": ["orders_2025", "orders_2026"],
  "columns": [ ... ]
}
```

- A partition is shown in the developer if and only if its name is in `visiblePartitions` of its root partitioned table's `.dbi`. A partition that is not listed is hidden. This is the default.
- Only the opt-in is stored. Explicit `hiddenInDeveloper=true` equals the default and is not written. This keeps the `.dbi` small and avoids writing hundreds of entries, and it also removes the need to tell "unset" from "explicit false" for a partition.
- servoy-client changes:
  - `TableDef`: add `public List<String> visiblePartitions` and a `VISIBLE_PARTITIONS = "visiblePartitions"` constant.
  - `DatabaseUtils.deserializeTableInfo`: read it. Absent means empty.
- servoy-eclipse changes in `DataModelManager`:
  - `getDBIFile(serverName, tableName)` resolves a partition name to its root partitioned table's file (`getRootPartitionedTableName`, via `isTableMarkedAsPartition`/`getPartitionParentName`). Every existing caller then works unchanged, including `ServoyBuilder` (around line 2703), `loadAllColumnInfo`, `getTableMetainfo` and `updateHiddenInDeveloperState`. `getRawDBIFile` skips the resolution (the legacy `<partition>.dbi` check and the root's own file). The resolution never loads anything: it resolves only when the server's table list is already loaded (`isTableListLoaded()`), otherwise it returns the plain name, because `getDBIFile` has many callers (builder, resource change handlers, quick fixes, exporters) that may hold workspace locks and must not connect to a database. If the server is unavailable or the table is unknown, it falls back to the plain name. A cycle guard protects against bad data.
  - `getTableMetainfo(server, partitionName)`: read the root's `.dbi`, and return `hiddenInDeveloper = !visiblePartitions.contains(partitionName)` for a partition. The existing `tableName.equals(tableInfo.name)` guard must compare against the root's name.
  - `loadAllColumnInfo(ITable)` for a partition: use the root's `.dbi` and apply it to the partition's columns. Never add a "missing .dbi" marker, and never create new column info and a `.dbi` for a partition. Check that `deserializeTable(s, t, json)` does not require `tableInfo.name` to equal `t.getName()`.
  - Table-difference and missing-`.dbi` markers: only the root partitioned table is compared with its `.dbi`. Partitions are skipped.
  - `serializeTable` / `serializeTableInfo` for a partitioned root: write `visiblePartitions` from the current state of its partitions (those with `isMarkedAsHiddenInDeveloper() == false`). This is required so that a rewrite of the parent's `.dbi` (for example `updateAllColumnInfo`) does not drop the opt-ins.
  - `updateHiddenInDeveloperState(Table)` for a partition: do not write a `<partition>.dbi`. Update `visiblePartitions` in the root's `.dbi`. If the root `.dbi` does not exist, create it with `serializeTable(root)`.
- Legacy `<partition>.dbi` files already in a workspace from before this change (decided, open question 1):
  - Never read them and never write them. They were written for every partition by earlier versions, including `hiddenInDeveloper:false`. Honouring them would make every pre-existing partition visible again and defeat the default.
  - `ServoyBuilder` adds a **warning** problem marker for each partition (hidden or shown) for which a `datasources/<server>/<partition>.dbi` file still exists. The message says that the partitioned parent's `.dbi` is now used for all partitions and that this file is obsolete. The marker is attached to the legacy `.dbi` file.
  - The marker has a **quick fix** (marker resolution) that deletes the obsolete `<partition>.dbi` file. Support deleting several at once, as for other builder markers that offer the fix for all similar markers.
  - The builder reaches partitions by walking the server's table names for each partitioned table (`getPartitionNames`, recursively), because `getTableAndViewNames(true)` skips hidden ones.
- Developer startup order: the `Server` may initialise a partition's hidden flag before the developer metadata is available. The `getTableMetainfo` path in `Server` (around lines 1340-1370) already re-applies the flag from the column info provider on load. Make sure that for partitions it ends with the `visiblePartitions` result and not with `TableMetaInfo.DEFAULT` (`hiddenInDeveloper=false`). Non-developer providers (`TableBasedColumnInfoProvider`, `WarBasedColumnInfoProvider`) only matter at runtime, where `hiddenInDeveloper` has no effect.
- `DBITableLoader` (WAR and in-memory loading of tables from `.dbi` files) is out of scope. It does not touch a database, so partitions are not detected there.

### 3.4 Developer behaviour (servoy-eclipse)

- Solution Explorer, by default:
  - The server's table list shows the main tables and the partitions that are not hidden in developer. Hidden partitions are skipped there (`SolutionExplorerListContentProvider.createTables`). The server's `getTableNames` still returns all tables, the developer UI filters.
  - A table with `isTablePartitioned()` and a partition get a distinct decoration on the table icon (`partitioned_table_dec.svg`, `partition_table_dec.svg`), drawn by `ScalingDecorationOverlayIcon`, which scales an overlay down to fit the base icon.
  - Partitions show as children of the parent node, recursively for multi-level partitioning. They use `UserNodeType.PARTITION`. A partition that is shown also appears directly under the server (see open question 7.10 for the node type used there).
  - A partition that is hidden (the default) is shown grayed out, like other hidden tables, with the existing tooltip. A partition that is shown (`visiblePartitions`) is shown normally.
- Decoration icons are drawn with `ScalingDecorationOverlayIcon` (new, in `com.servoy.eclipse.ui.util`), which scales an overlay down to fit the base icon. `Activator`'s image cache is thread safe: a `ConcurrentHashMap`, images are created on the UI thread but never while holding a lock, `putIfAbsent` keeps one image per key and disposes the loser, and a cached image is never replaced or disposed before `stop()`. `layout_decorator.png` is now 8x8 (`@2x` 16x16) because it is drawn into a quadrant.
  - A hidden partition never appears as a top-level server child. A shown partition appears both there and under its parent.
- Hide and unhide:
  - `HideUnhideTablesAction` must accept `PARTITION` nodes, and a mixed multi-selection of tables, views and partitions. The existing loop already handles multi-select.
  - For a partition, "unhide" means add to `visiblePartitions` and "hide" means remove.
  - `Table.isMarkedAsHiddenInDeveloper` stays the single source of truth for the rest of the IDE. Once a partition is unhidden, form wizards, relation builder, `TypeCreator`, builders and so on treat it as an ordinary visible table.
- Solution Explorer actions on a partition node (decided, open question 5):
  - Open (table editor) and Open SQL Editor: enabled on all partitions, hidden or shown.
  - Hide/Unhide: enabled on all partitions.
  - New form: enabled only on partitions that are not hidden in developer.
  - Synchronize, Delete and Copy: never enabled on a partition.
- Builder: `ServoyBuilder` (around line 2698) loops over `getTableAndViewNames(true)` and skips tables marked hidden. Hidden partitions are skipped automatically. Visible partitions get a `.dbi` lookup that resolves to the root's file (3.3). The builder also adds the legacy `<partition>.dbi` warning with quick fix described in 3.3.
- Other IDE code that lists tables for the user must not list hidden partitions, and must still resolve them by name:
  - `getTableAndViewNames(..., hideHiddenInDeveloper=true)` and `getTableNames` callers (datasource pickers, table dialogs) should be reviewed in the implementation plan.
  - Table lookups by name (`getTable`, `getTableUninitialized`, `getTableDatasource`) must keep returning partitions so existing references keep working.
  - Compatibility: a form, relation or `rawSql` datasource that names a hidden partition keeps resolving at runtime. `ServoyFormBuilder`, `ServoyRelationBuilder` and `ServoyValuelistBuilder` report problems when they use a table that is hidden in developer. Decided (open question 3): partitions get **no special treatment**. A partition that has not been manually shown is a normally hidden table, so these problem markers appear for it. This can affect solutions that used a partition directly before this feature. The user clears the markers by showing that partition. The builders need no change.

### 3.5 Scripting and runtime API (servoy-client)

- `Server.getTableNames(...)` and `getTableAndViewNames(...)` include partitions (decided during review). `getTableAndViewNames(hideTemp, hideHiddenInDeveloper=true)` hides the hidden ones, which is what the IDE lists use.
- Decided (7.9): the ticket asks that `databaseManager.getTableNames` keeps returning only main tables. The scripting entry points filter partitions: `databaseManager.getTableNames`, `JSServer.getTableNames` and `datasources.db.<server>.getTableNames` call the new `IServer.getTableNames(hideTemp, skipSysTables, includePartitions)` with `includePartitions=false`. `Server` itself keeps the full list (the IDE needs it). `DBDataSourceServer.fill` keeps the partitions, so `datasources.db.<server>.<partition>` resolves.
- `IServer.getTableNames(boolean, boolean, boolean)` is a default method (delegates to `getTableNames(hideTemp)`, in-memory servers have no partitions), `ServerProxy` delegates, `Server` implements it. It is a three argument variant because the existing `(boolean hideTemp, boolean skipSysTables)` overload would clash with a two argument one.
- `JSDatabaseManager` ~3119 (foreign type update during `mergeRecords`) uses the new flag, so it no longer initialises every partition and emits one `UPDATE` per partition (updating the partitioned parent already reaches the partition rows).
- Other callers that skip partitions with `isTableMarkedAsPartition`/the flag, because per-partition work makes no sense (a partition has no own `.dbi`, sequences or columns): the import handler's sequence sync, `ConfigServlet` update sequences, the `ApplicationServer` startup loop that loads all columns, the `XMLExporter` "all tables of referenced servers" loop (a partition the solution uses is still added by the normal `addTable` paths), and in servoy-eclipse `SynchronizeTableDataAction`, `ConvertToNewFormatAction`, `FlagTenantColumnAction`, `UpdateServoySequencesAction`, `I18NConfigurationBlock`, `SynchronizeDBIWithDBWizard`, and hidden partitions in `ServoySearchDialog`.
- Partitions stay reachable by name: `databaseManager.getTable(...)`, `datasources.db.<server>.<partition>` and a `rawSql` datasource on the partition name still work in scripting.
  - Code completion for `datasources.db.<server>.<partition>` follows the hidden flag, like any table. A hidden partition is not offered, a shown one is. This is the existing `TypeCreator` behaviour for hidden tables. Verify that it still resolves the partition by name when typed manually (no error markers in the script editor for a hidden partition beyond what hidden tables already get).
- New scripting API. Names are proposals, see open question 4:
  - `databaseManager.isPartitionedTable(serverName, tableName)` returns boolean.
  - `databaseManager.getPartitionNames(serverName, tableName)` returns `String[]`, empty when the table is not partitioned.
  - The same two on `JSServer` (`isPartitionedTable(tableName)`, `getPartitionNames(tableName)`) and `DBDataSourceServer` if the equivalent `getTableNames` exists there.
  - Wire them in `JSDatabaseManager` and `FoundSetManager` like `js_getTableNames` / `FoundSetManager.getTableNames`.
  - Add JS documentation (javadoc-style `@sample`) like the neighbours.
  - Update the scripting type information in servoy-eclipse (`TypeCreator`) if the repo needs an explicit hook for new methods. It is expected to be picked up from the annotated classes, which has to be confirmed.

### 3.6 Git history

- `server` repo, `Server.java`: commits `1b5a36e8` and `a923dd86` (both 2026-04-06, "Fix for SVY-21002") added `"PARTITIONED TABLE"` to the types in `loadTables` and `getTableNameCatalogAndSchema`. The parent became visible, but partitions were never filtered. This case is the follow-up, not a regression.
- No existing code in `server`, `servoy-client` or `servoy-eclipse` models "partitioned" or "partition of" (triage grep).
- No prior spec for this issue exists in `docs/`.

## 4. Implementation plan

### 4.1 servoy-client repo (companion, prerequisite for servoy-eclipse)

1. `ITable`: add the `isPartitioned`, `isPartition`, `getPartitionParentName` default methods.
2. `Table`: add fields and internal setters. Add a root-resolution helper if needed.
3. `IServer`, `IServerInternal`, `ServerProxy`: add the default methods from 3.1. `ServerProxy` delegates. Check `AbstractSolutionTest` (`servoy_ngclient.tests`) and other in-repo implementers still compile.
4. `TableDef`: add `visiblePartitions` and the constant. `DatabaseUtils.deserializeTableInfo`: read it.
5. Scripting: add `isPartitionedTable` and `getPartitionNames` to `JSDatabaseManager`, `FoundSetManager`, `JSServer` and `DBDataSourceServer`.
6. Review the other `getTableNames(false)` calls in `JSDatabaseManager` (around lines 3119 and 3301). Decide whether each must include partitions (for example anything that must reach every real table).
7. Tests (plain JUnit in the servoy-client test setup): `DatabaseUtils` round trip of `visiblePartitions`, and `Table` flag defaults.

### 4.2 server repo (companion, prerequisite for servoy-eclipse)

1. `Server.java`: add the PostgreSQL partition detection helper (3.2) and call it from `loadTables`, and from every path that reloads tables.
2. Set `Table.partitioned`, `Table.partitionParentName` and the initial `hiddenInDeveloper=true` for partitions.
3. `Server.getDBObjectNames` / `getTableNames` / `getTableAndViewNames`: unchanged, partitions are included (decided during review). The `hideHiddenInDeveloper` filter of `getTableAndViewNames` hides the hidden ones.
4. Implement `isTablePartitioned`, `getPartitionNames`, `getPartitionParentName` and `isTableMarkedAsPartition` on `Server`.
5. In the `loadTableMetaInfo` path (around lines 1340-1370), make sure partitions end with the hidden state from the column info provider in developer, and `true` when no developer provider is installed.
6. Tests: the existing database tests (`j2db_test`) probably run against PostgreSQL only when available. Add a partition test there if a PostgreSQL test database exists, otherwise unit test the helper with a mocked `ResultSet`.

### 4.3 servoy-eclipse (this checkout, main target)

1. `com.servoy.eclipse.model` (`DataModelManager`):
   - Resolve partition names to the root's `.dbi` in `getDBIFile(String, String)`.
   - Implement the partition cases of `getTableMetainfo`, `loadAllColumnInfo`, `updateHiddenInDeveloperState`, and `serializeTable`/`serializeTableInfo` (write `visiblePartitions`).
   - Skip the missing-`.dbi` and table-difference markers for partitions.
   - Add a small helper such as `getRootPartitionedTableName(IServerInternal, String)` for reuse.
2. `com.servoy.eclipse.model` (`ServoyBuilder`, around lines 2698-2710): confirm no change is needed beyond the `getDBIFile` resolution. Skip partition tables when checking `.dbi` existence.
3. `com.servoy.eclipse.ui`:
   - `UserNodeType`: add the partition node type, or a flag on `TABLE` (decide after reviewing the existing registrations).
   - `SolutionExplorerListContentProvider.createTables` (around line 1262): list main tables and shown partitions (hidden partitions are skipped and appear only as children), and decorate partitioned tables and partitions with the new overlay icons. `determineFlags` is unchanged for hidden state.
   - `SolutionExplorerTreeContentProvider` (`UserNodeType.TABLE` children, around lines 1037, 1994, 2295), and the list provider (around line 750): create `PARTITION` child nodes under a partitioned table node, with grayed-out appearance when hidden.
   - `SimpleUserNodeAdapterFactory` (around lines 125 and 306), `SolutionExplorerView` action registrations (around lines 3469-3602), and `OpenTableAction`, `OpenSqlEditorAction`, `OpenNewFormWizardAction`, `CopyTableAction`, `DeleteTableAction`, `SynchronizeTableDataAction`, `SynchronizeTablesAction`: decide for each whether it applies to partition nodes. Decided: open and SQL editor on all partitions, hide/unhide on all, new form only on shown (not hidden) partitions, and delete, copy and synchronize never.
   - `HideUnhideTablesAction`: accept `PARTITION` nodes. For a partition, call `dmm.updateHiddenInDeveloperState` after `setTableMarkedAsHiddenInDeveloper`.
   - New icon resources and, where used, `Messages` strings (tooltip for a hidden partition and for a partitioned table).
4. `com.servoy.eclipse.ui` (`TableEditor`, `PropertiesComposite`): the "Hidden in developer" checkbox on a partition must update `visiblePartitions` through `updateHiddenInDeveloperState`, and never write a `<partition>.dbi`. Tables that are partitioned can show a read-only info line (for example "Partitioned table, N partitions").
5. `ServoyFormBuilder`, `ServoyRelationBuilder`, `ServoyValuelistBuilder`: no change (decision on open question 3). Only confirm by reading that nothing in them special-cases `.dbi` existence for a partition.
5b. `ServoyBuilder`: add the legacy `<partition>.dbi` warning marker (new marker type or an existing `.dbi` problem type, following `ServoyBuilder` conventions and `MarkerMessages`), and a marker resolution (quick fix) that deletes the file. Register the resolution in the plugin that owns the existing builder quick fixes (check `plugin.xml` `org.eclipse.ui.ide.markerResolution` in `com.servoy.eclipse.ui`).
6. Cypress and headless paths (`CypressFormTestRunner`, `EclipseDatabaseUtils`) call `setTableMarkedAsHiddenInDeveloper` from `.dbi` data. Check that a partition does not get its own `.dbi` entry there.
7. Tests in `com.servoy.eclipse.model.tests` (JUnit 6, package `plainjunit`, no OSGi or workspace):
   - Test the pure parts of the partition handling: the partition-to-root name resolution, and the `visiblePartitions` serialisation round trip through `serializeTableInfo` and `deserializeTableInfo`. Put the logic in a static or injectable helper so it can be tested without a workspace.
   - A PDE integration test (`integrationpde` package) is not planned because it needs a PostgreSQL server with partitions. See manual verification below.
   - Run with `eclipse-ide_runJUnitTests`, `junitVersion: "6"`.
8. After the changes: `getCompilationErrors`, `organizeImports` and `formatFile` on every touched file, as required by `AGENTS.md`. Edit through the `eclipse-coder` tools.

### 4.4 Manual verification and catalog query check

A local PostgreSQL server is available (embedded in `e:\ServoyInstalls\TargetInstall_master\application_server\`, driver `e:\ServoyInstalls\TargetInstall_master\application_server\drivers\postgresql.jar`). Server `example_data` (`jdbc:postgresql://localhost:5432/example`, user `DBA`, schema and catalog `<none>`) is defined in its `servoy.properties`. The credentials are in that file. Do not copy them into the repo, a spec, logs or commit messages.

- Use that server to verify, with a small throwaway Java or `jshell` program using that driver, what `DatabaseMetaData.getTables` returns for a parent (`PARTITIONED TABLE`?) and for a partition (`TABLE`?), and that the `pg_class`/`pg_inherits` query in 3.2 returns the right rows, including a sub-partitioned level and a legacy inheritance child. Create test tables in a dedicated scratch schema or with a unique prefix, and drop them afterwards. Do not touch existing tables of the `example` database. Delete the throwaway program afterwards.
- This resolves open question 7.

Full end to end check needs a PostgreSQL 10 or later database with a partitioned table and a few partitions (including one sub-partitioned level), plus an ordinary table with legacy inheritance children.

- Default: only the parent is a top-level table, with the partitioned decoration.
- Default: partitions appear grayed out under it, and no partition `.dbi` is created.
- Default: `Server.getTableNames` includes the partitions, `databaseManager.getTableNames` lists the parent and does not list partitions.
- Select several partitions and unhide them. They become normal, they also appear directly under the server, and `visiblePartitions` appears in the parent's `.dbi`.
- Re-save the parent's `.dbi` (for example by editing a column) and check `visiblePartitions` survives.
- A form on a partition name keeps resolving.
- Behaviour on MySQL, SQL Server, Oracle and H2 is unchanged.

## 5. Acceptance criteria

- [ ] On PostgreSQL, partitions of a partitioned table are loaded and flagged with their parent. The parent is flagged as partitioned.
- [ ] Legacy inheritance children (not `relispartition`) are not treated as partitions.
- [ ] If the catalog query fails, loading continues as today and a warning is logged.
- [ ] By default every partition is hidden in the developer, and no `.dbi` is created or required for it.
- [ ] All partitions use the root partitioned table's `.dbi`. The `.dbi` can carry `visiblePartitions`, and `updateAllColumnInfo` and other rewrites keep it.
- [ ] The user can select several partitions and show or hide them. Shown partitions behave like normal visible tables in the IDE, and the setting persists in the parent's `.dbi`.
- [ ] In the Solution Explorer hidden partitions appear only under their parent. Shown partitions also appear directly under the server. A distinct decoration marks the partitioned table and the partitions.
- [ ] Delete, Copy and Synchronize are never enabled on a partition, wherever the partition node is shown (7.10).
- [ ] `Server.getTableNames` and `getTableAndViewNames` include partitions. `databaseManager.getTableNames`, `JSServer.getTableNames` and `datasources.db.<server>.getTableNames` do not.
- [ ] A partition referenced by name from a form, relation, `rawSql` datasource, `databaseManager.getTable` or `datasources.db.<server>.<partition>` still resolves at runtime. Code completion offers it only when it is shown.
- [ ] A form, relation or valuelist that uses a partition that is not shown gets the normal "hidden table" problem marker. No special handling.
- [ ] A leftover `<partition>.dbi` produces a build warning that says the parent's `.dbi` is used, and a quick fix deletes the file.
- [ ] Solution Explorer partition actions: open and SQL editor on all partitions, hide/unhide on all, new form only on shown partitions, synchronize, delete and copy never.
- [ ] The API can tell whether a table is partitioned and can return its partitions from the parent.
- [ ] Servers on other databases behave exactly as before.
- [ ] The scripting `getTableNames` behaviour change (partitions not listed, use `getPartitionNames`) is mentioned in the release notes, and in the JS docs of `getTableNames`.
- [ ] New plain unit tests pass. The project builds with no compilation errors in all three repos.

## 6. Out of scope

- Partition-aware features such as partition pruning hints, creating or attaching partitions from the IDE, or editing partition bounds.
- Databases other than PostgreSQL.
- A per-server configuration switch to turn partition handling off.
- `DBITableLoader` (WAR and in-memory loading from `.dbi`) detecting partitions.
- Automatic migration or deletion of existing per-partition `.dbi` files.
- Temporary tables and views.

## 7. Open questions

| Question | Owner | Status |
|----------|-------|--------|
| 1. Opt-in only in the parent's `visiblePartitions`; legacy `<partition>.dbi` ignored. | Product / human | resolved: as recommended, plus a build warning marker with a delete quick fix for leftover `<partition>.dbi` files |
| 2. `visiblePartitions` list in the parent's `.dbi`. | Product / human | resolved: as recommended |
| 3. Relax the "uses a hidden table" builder problems for partitions? | Product / human | resolved: no. A partition not manually shown is a normally hidden table, even if it breaks pre-existing usages |
| 4. Names of the new scripting API (`isPartitionedTable`, `getPartitionNames`). | Product / human | resolved: ok |
| 5. Solution Explorer actions on partitions. | Product / human | resolved: open, SQL editor, hide/unhide on all partitions; new form only on shown ones; synchronize, delete, copy never |
| 6. Partition whose parent is in another schema stays a normal table. | Developer | resolved: ok |
| 7. Exact PostgreSQL catalog query and JDBC table types for parents and partitions. | Developer | resolved: verified against a local PostgreSQL 18 (see 3.2). The query is database-wide |
| 8. `getTableNames` behaviour change: release notes only, or also a server property? | Product / human | resolved: no property. Superseded by 7.9 |
| 9. Should the scripting `getTableNames` results exclude partitions, now that `Server.getTableNames` includes them? And the `JSDatabaseManager` ~3119 loop. | Product / human | resolved: yes, filtered at the three scripting entry points through the new `includePartitions` flag, and the loop uses it (see 3.5) |
| 10. A shown partition listed directly under the server was built as a `TABLE` node, so Delete, Copy, Synchronize and Synchronize table data were enabled on it. | Developer | resolved: `createTables` builds shown partitions as `UserNodeType.PARTITION` nodes. `UserNodeComparer` includes the parent name for PARTITION nodes, because the same partition is shown under the server and under its parent |
| 11. Export with the database unreachable: the partition-to-root mapping needs live partition info. | Product / human | resolved with a fallback: the export first tries to load the table list (explicit export path only, never from the `.dbi` resolution code). When the server is not reachable it reads the server's `.dbi` files once and maps a needed table without a `.dbi` of its own to the root that lists it in `visiblePartitions` (a solution that builds cleanly only references shown partitions). A solution that references a hidden partition (the builder already flags that) cannot be mapped offline and still fails with `FileNotFoundException` |
