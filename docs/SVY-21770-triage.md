# Triage Report — SVY-21770

**Verdict:** PROCEED

> Note (added after implementation): this report is the investigation as it was done before the spec. The final design differs in three places, see `docs/SVY-21770-postgres-partitions-listing.spec.md`: (1) partitions ARE still loaded (so they stay resolvable by name), flagged as partitions and hidden in developer by default, with the opt-in stored in the `visiblePartitions` of the root's `.dbi`; (2) `Server.getTableNames` still includes partitions and the scripting `getTableNames` results filter them (instead of the server list), and the Solution Explorer nests hidden partitions under their parent and also lists shown ones directly under the server; (3) the PostgreSQL detection is a database-wide `pg_class`/`pg_inherits` query, verified against PostgreSQL 18 with driver 42.7.

## Reported problem
Title: "Improve PostgreSQL partitions listings and .dbi requirements".

On a PostgreSQL server with partitioned tables, Servoy treats every partition as a regular table:
- Each partition is listed as a separate table under the server in the IDE.
- Each partition gets (or is asked for) its own `.dbi` file.
- `databaseManager.getTableNames('<server>')` returns the partitions together with the real tables.

pgAdmin shows only the parent as a top-level table (with a "partitioned table" icon) and nests the partitions under it. A parent can have hundreds of partitions, which clutters the IDE and the API result, and the `.dbi` files add noise.

Proposed solution (from the ticket, a request rather than a prescription):
- By default expose only the main (parent) table. Partitions are not listed in the IDE, not returned by `getTableNames`, and need no `.dbi`.
- It must still be possible to tell that a table is partitioned, and to reach its partitions from the parent.
- Ideally the IDE nests partitions under the parent with a single `.dbi` for the main table and a different icon or type for partitions.
- The API can report whether a table is partitioned and return its partitions. `getTableNames` keeps its current behaviour of returning only main tables.

The ticket has no comments and no attachments. It is linked ("relates to") to SVY-21002.

## Root-cause assessment
This is a real gap, and it is a follow-up to SVY-21002 rather than a regression.

- SVY-21002 ("Implement support for Postgres partition tables", Closed, fixed in 2024.3.10 LTS, 2025.3.5 LTS and 2026.3.1) reported that Servoy could not handle the parent of a partitioned table at all. It only showed the partitions, which are real tables.
- The SVY-21002 fix is in the `server` repo, `j2db_server/src/com/servoy/j2db/server/persistence/Server.java`:
  - `loadTables(...)` (around lines 1700-1711) now requests the JDBC table types `{"TABLE", "PARTITIONED TABLE", "VIEW", "SYNONYM"}`. The temporary-table variant also includes `"PARTITIONED TABLE"`.
  - `getTableNameCatalogAndSchema(...)` (around line 3346) now requests `{"TABLE", "PARTITIONED TABLE"}`.
- After that fix the parent is loaded in addition to the partitions. The partitions were never filtered out, so SVY-21770 describes the resulting noise.
- Why partitions look like ordinary tables (from the loader code and my knowledge of the PostgreSQL JDBC driver, not tested here):
  - `loadTables` builds a `Table` for every row of `DatabaseMetaData.getTables`. It only distinguishes `VIEW`/`SYNONYM` (→ `ITable.VIEW`) and `ALIAS`. Everything else becomes `ITable.TABLE` (lines 1721-1730).
  - `ITable` only has `TABLE = 0`, `VIEW = 1` and `ALIAS = 2` (`servoy-client/servoy_shared/.../persistence/ITable.java`). There is no notion of "partitioned" or "partition of".
  - As far as I know, the PostgreSQL JDBC driver reports a partition (relkind `r` with `relispartition`) as plain `TABLE` and the parent (relkind `p`) as `PARTITIONED TABLE`. So `getTables` metadata cannot tell a partition from a normal table. Telling them apart needs a PostgreSQL-specific query on `pg_class.relispartition` or `pg_inherits` (not verified here).
- Where each symptom comes from:
  - IDE listing: `IServerInternal.getTableAndViewNames(hideTemp, hideHiddenInDeveloper)` and the solution explorer, built on `Server.getTableNames`/`getTableAndViewNames`.
  - `databaseManager.getTableNames`: `JSDatabaseManager.js_getTableNames` → `FoundSetManager.getTableNames` → `IServer.getTableNames(false)`.
  - `.dbi` files: the IDE `DataModelManager`/`ServoyBuilder` create or require a `.dbi` for each loaded table. For example `ServoyBuilder` around line 2698 checks loaded tables that are not hidden-in-developer.
- A partial existing mechanism: `hiddenInDeveloper` (`Table.isMarkedAsHiddenInDeveloper`, `IServerInternal.isTableMarkedAsHiddenInDeveloper`, `getTableAndViewNames(..., hideHiddenInDeveloper)`). It is stored in the `.dbi` (`TableDef.HIDDEN_IN_DEVELOPER`) and is applied to the IDE listing. It could be reused for the "hide in IDE" part, but it does not remove the `.dbi` requirement. It also does not affect `getTableNames`, because `hideHiddenInDeveloper` is not passed there.

## Ticket premise check
- The problem is real and sits in this product's code. It is not user misconfiguration or a PostgreSQL/driver defect.
- The ticket's behaviour is reasonable but bundles several separable pieces of different cost and risk:
  1. Hide partitions from the IDE listing and from `.dbi` creation by default. This is cheap once partitions can be identified.
  2. Keep `getTableNames` returning only main tables. This is a compatibility-preserving filter, but it is a behaviour change compared with today's post-SVY-21002 result. After SVY-21002 the result includes partitions. It should be called out as a behaviour change.
  3. Model the parent/partition relationship (a "partitioned" flag and a way to get the partitions) in `ITable`/`IServer` and the scripting API. This is a new public API surface.
  4. Nest partitions under the parent in the solution explorer with a distinct icon. This is a pure UI feature and is marked "ideally" in the ticket.
- Two things the ticket leaves open and a developer must decide:
  - Whether partitions must stay reachable or loadable by name. A form, relation or `rawSql` datasource could reference a partition directly. If partitions are no longer loaded, `getTable('partition_name')` and datasources pointing at a partition would stop resolving. That is a possible backward-compatibility break.
  - Whether the filtering is PostgreSQL-only (it must be: other databases have different partition semantics and metadata) and whether it should be configurable per server.
- The ticket does not say how a partition is to be recognised. That needs a PostgreSQL-specific query, because plain JDBC metadata does not distinguish partitions.

## Approaches considered
1. **Filter partitions at load time (server side), flag partitioned parents.**
   - How: in `Server.loadTables`, for PostgreSQL run a catalog query (`pg_class.relispartition` / `pg_inherits`), skip partitions (or load them into a separate map), and mark the parent. Add a `partitioned` flag and the child list to `Table`/`ITable`/`IServer`.
   - Pros:
     - One central change.
     - Fixes the IDE listing, the `.dbi` requirement and `getTableNames` at once.
     - Matches the ticket's "by default" behaviour.
   - Cons:
     - Touches the `server` and `servoy-client` repos, and also `servoy-eclipse`, so it spans three repos.
     - Adds API to `ITable`/`IServer` (including `ServerProxy` and the in-memory servers).
     - Breaks direct references to partition names unless partitions can still be loaded on demand.
2. **Keep loading partitions, hide them with the existing `hiddenInDeveloper` mechanism.**
   - Pros:
     - Small change.
     - Partitions stay resolvable by name.
   - Cons:
     - Still creates a `.dbi` per partition, which the ticket wants to stop.
     - Does not change `getTableNames`.
     - Writes hidden flags for hundreds of tables.
     - Not recommended as the full fix.
3. **Phased delivery.**
   - Phase 1: approach 1 for hiding, `getTableNames` filtering, a partitioned flag and API (`isPartitioned`, `getPartitions`).
   - Phase 2: solution explorer nesting and icons.
   - Pros: delivers the main value early and isolates the UI work.
   - Cons: two rounds of work.
4. **No code change needed.**
   - Pros: SVY-21002 already makes partitioned tables usable, and `hiddenInDeveloper` can hide individual partitions manually.
   - Cons: does not address the reported noise. Hundreds of `.dbi` files are created, `getTableNames` is cluttered, and the manual workaround does not scale. Not acceptable as the resolution.

## Recommendation
PROCEED with approach 3 (phased), built on approach 1.

- Phase 1: identify partitions at load time for PostgreSQL only through a catalog query. Do not load partitions as regular tables by default. Expose a partitioned flag and a way to get the partitions from the parent, and add the matching scripting API. `databaseManager.getTableNames` returns only main tables.
- Phase 2 (can be a separate case): nest partitions under the parent in the solution explorer with a distinct icon, with one `.dbi` for the main table.
- Before implementing, decide the resolvability point from "Ticket premise check": does a partition referenced by name still have to resolve (lazily)? I recommend yes, for backward compatibility.
- Alternatives (approach 2 and "no code change") are weaker because they leave the `.dbi` noise and the `getTableNames` clutter.

Not verified in this triage: the exact table types the bundled PostgreSQL JDBC driver returns for parents and partitions, and which `.dbi` code paths create files for loaded tables. Both should be confirmed against a real PostgreSQL server with partitions.

## Git history findings
- `server` repo, `Server.java`, commits `1b5a36e8` and `a923dd86`, both dated 2026-04-06 ("Fix for SVY-21002"). They contain the same change: add `"PARTITIONED TABLE"` to the table types in `loadTables` (normal and temporary variants) and in `getTableNameCatalogAndSchema`. They are probably the same fix on two branches, with different hashes and the same diff.
- Before that, the types were `{"TABLE","VIEW","SYNONYM"}` / `{"TABLE","GLOBAL TEMPORARY","LOCAL TEMPORARY","SYNONYM"}` and `{"TABLE"}`. So the parent was invisible and only the partitions were shown. This ticket's "partitions listed as tables" behaviour predates SVY-21002 (the partitions were always shown). SVY-21002 added the parent.
- No existing code in `server`, `servoy-client` or `servoy-eclipse` models "partitioned" or "partition of" (grep for "partition" shows only unrelated hits such as Hibernate stubs and text-document partitioners).
- No prior spec for SVY-21770 was found in `docs/`.
- No dependency or target-platform bump is involved. This is not a regression between versions.
