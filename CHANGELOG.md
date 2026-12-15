# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

---

## [6.0.0] — 2026-12-15

Splits the search of the JPA and MongoDB providers into two contracts, one for the free-text search
and one for the RSQL query, joined by a default that applies `AND`. Adds search extensions that
improve the search of particular entities and order the results by relevance. Requires
`omni-search` 3.0.0.

### Why 6.0.0

- In `freddy-cruder-jpa`, `SearchPredicateBuilder` is now the free-text half only. The contract the
  providers receive, which took the search and the query, is `SearchQueryPredicateBuilder`.
- In `freddy-cruder-mongodb`, the same for `SearchFilterBuilder` and `SearchQueryFilterBuilder`.
- The constructors of every JPA and MongoDB provider take the combined contract, and their
  parameter is named `searchQueryPredicateBuilder` and `searchQueryFilterBuilder`.
- `OmniSearchPredicateAdapter` and `OmniSearchFilterAdapter` adapt only the search half of
  `omni-search`; the query half has its own adapter.
- `omni-search` 3.0.0 replaces the fused builders of 2.x with one contract per half.

### Added

#### `freddy-cruder-jpa`

- `SearchPredicateBuilder` — the free-text half: `build(from, cb, metamodel, search)` and
  `relevance(search)`, the order that puts the best matches first (none by default).
- `QueryPredicateBuilder` — the RSQL half: `build(from, cb, metamodel, query)`.
- `SearchQueryPredicateBuilder` — the combined contract, with `build(from, cb, metamodel, search,
  query)`, `bind(...)` and `relevance(search)`.
- `DefaultSearchQueryPredicateBuilder` — joins a `SearchPredicateBuilder` and a
  `QueryPredicateBuilder` with `AND`; a part whose string is absent restricts nothing.
  `omni()` and `omni(Set)` build it over `omni-search`, and `extendedWith(SearchExtension...)` adds
  extensions to its search.
- `OmniSearchPredicateAdapter` and `OmniQueryPredicateAdapter` — the `omni-search` search and query
  as `SearchPredicateBuilder` and `QueryPredicateBuilder`, with `ofDefault()`.
- `SearchExtension` — improves the search of one entity type, or of the subtypes of a class or
  interface: its own `predicate`, and a `relevance` order. Pure: it receives what it needs and no bean.
- `ExtensibleSearchPredicateBuilder` — decorates a `SearchPredicateBuilder` with extensions
  (`original OR extension.predicate`), also with a single extension. The extension of each entity
  class is resolved once, and the builder is safe for concurrent use. Two extensions for the same
  type are rejected; two unrelated ones that both apply to an entity are an error.
- `RelevanceOrders.startingWith` — ready-made relevance: starts with the text, then a word that
  starts with it, then the rest.
- The listings of every JPA provider order by relevance when there is a search and the caller did
  not sort; ties are broken by `id`. `EntityListQuery` and `ListQuery` accept a `JpaOrder` for
  orders a `Sort` cannot express.

#### `freddy-cruder-mongodb`

- `SearchFilterBuilder`, `QueryFilterBuilder`, `SearchQueryFilterBuilder`,
  `DefaultSearchQueryFilterBuilder`, `OmniSearchFilterAdapter` and `OmniQueryFilterAdapter`, with
  the same roles.

#### `freddy-cruder-spring-data-jpa` and `freddy-cruder-spring-data-mongodb`

- The autoconfigurations expose three beans: the search half, the query half and the combined one.
  Each is replaced by defining your own.

### Changed

- `omni-search` 3.0.0.

## [5.2.0] — 2026-12-03

Adds a hook that completes the outputs of every provider as a batch, and lets `stream` read in
windows. Nothing changes for existing callers.

### Added

#### `freddy-cruder-core`

- `EntityCrudProvider.completeOutputs(List)` — completes the outputs mapped by `mapOutput` before
  they are returned, the whole batch at once: the page, the list, each window of `stream`, and the
  single output of `find`, `create` and `update`. Each output is completed in place, and the
  list cannot be modified. Does nothing by default.
  `OwnedEntityCrudProvider` gets `completeOutputs(OWNER_ID, List)`. Every provider built on them
  (JPA, MongoDB, in-memory, Spring Data) inherits it.
- `EntityCrudProvider.streamWindow()` — how many entities `stream` reads before mapping them and
  passing them to `completeOutputs`. 1 by default, which maps and completes each entity as it is
  read, as before. Same in `OwnedEntityCrudProvider`.

#### `freddy-cruder-jpa`

- `completeOutputs` and `streamWindow()` in `JpaProjectedCrudProvider` and
  `JpaOwnedProjectedCrudProvider`, with the same contract. `create` and `update` go through
  `completeOutputs` because they build their response with `find`.

## [5.1.0] — 2026-12-01

Adds the write half of `create`/`update` to every provider, and lock, flush and hint settings on
`JpaResult`. Nothing changes for existing callers.

### Added

#### `freddy-cruder-core`

- `EntityCrudProvider.createEntity(INPUT)` and `updateEntity(ID, INPUT)` — the write half of
  `create`/`update`, with the same `preProcess`/`postProcess`, hooks and events, returning the entity
  instead of mapping it with `mapOutput`. `OwnedEntityCrudProvider` gets the owned counterparts.
  Every provider built on them (JPA, MongoDB, in-memory, Spring Data) inherits them; `create` and
  `update` behave exactly as before.

#### `freddy-cruder-jpa`

- `JpaResult.withLockMode(LockModeType)`, `withFlushMode(FlushModeType)` and `withHints(Map)` —
  configure the query before the result materializes it, and chain:
  `JpaResult.<Invoice>firstOrThrow(notFound).withLockMode(PESSIMISTIC_WRITE)` replaces
  `query -> JpaResult.<Invoice>firstOrThrow(notFound).result(query.setLockMode(PESSIMISTIC_WRITE))`.
  `withHints` wraps the result in `JpaResultHints`.
- `JpaProjectedCrudProvider.createEntity(INPUT)` and `updateEntity(ID, INPUT)` — the write half of
  `create`/`update`, with the same hooks and events, returning the managed entity without building
  a response. A subclass operation that creates and then registers, issues or posts no longer
  pays for a `find` it throws away. `JpaOwnedProjectedCrudProvider` gets the owned counterparts.
  `create` and `update` keep their contract and are now built on them.

## [5.0.0] — 2026-11-24

Reshapes how JPA queries take hints and how a transaction is run, and makes the filter of the
`Filterable*` providers mandatory. Also adds typed helpers for joins and predicates, a hints hook on
`find`, and updates the dependencies.

### Why 5.0.0

- `addHints` is removed from `JpaQuery` and `JpaResult`.
- `JpaUtils.requireTransaction`/`requireTransactionStream` are removed.
- `JpaTransactionRunners.current()` is now `installed()`.
- `predicateFilter()` (JPA) and `filterFilter(Bson)` (MongoDB) are now abstract in the `Filterable*`
  providers.
- `internalStream` is now abstract in `EntityCrudProvider` and `OwnedEntityCrudProvider`.
- `applyQueryPolicies` is removed from `EntityCrudProvider` and `OwnedEntityCrudProvider`.

### Added

#### `freddy-cruder-core`

- `ReadOnlyProvider` — a marker interface: a provider that implements it rejects `create`, `update`
  and `delete` with `ReadOnlyException` (an `UnsupportedOperationException`) instead of running them.
  It applies to `EntityCrudProvider`, `OwnedEntityCrudProvider`, `JpaProjectedCrudProvider` and
  `JpaOwnedProjectedCrudProvider`.
- A nested `ReadOnly` class in each provider (`EntityCrudProvider`, `OwnedEntityCrudProvider`, `JpaCrudProvider`, `FilterableJpaCrudProvider`,
  `FilterableOwnedJpaCrudProvider`, `JpaProjectedCrudProvider`, `JpaOwnedProjectedCrudProvider`,
  `MongoCrudProvider`, `FilterableMongoCrudProvider`, `FilterableOwnedMongoCrudProvider`,
  `MemoryCrudProvider`, `OwnedMemoryCrudProvider` and `SpringRepositoryCrudProvider`): a
  `ReadOnlyProvider` with `Void` as its input and `mapInput` already implemented, so a read-only
  service is just `extends FilterableJpaCrudProvider.ReadOnly<Product, Long, ProductOutput>`.
- `NotFoundEntityException.supplier(entityClass, id)` — a `Supplier` of the exception, for APIs that
  take one, such as `EntityFindQuery`.

#### `freddy-cruder-jpa`

- `JpaQueryHints` and `JpaResultHints` — wrap a `JpaQuery`/`JpaResult` and set the given hints before
  delegating: `new JpaQueryHints<>(query, JpaHints.fetchGraph(graph))`.
- `JpaCrudProvider.getQueryHints()` — hints applied to every read of the provider. `find` passes them
  as the properties of `EntityManager.find`, so a hint meant only for queries (such as a query
  timeout) is ignored there, and none apply when the entity is already in the persistence context.
- `JpaUtils.getOrCreateJoin` overloads for `SingularAttribute`, `ListAttribute`, `SetAttribute`,
  `CollectionAttribute` and `MapAttribute`, returning a join typed with the attribute. An existing
  join on the same attribute and join type is reused.
- `JpaPredicate.eq(SingularAttribute, value)` (a `null` value matches `IS NULL`),
  `JpaPredicate.in(SingularAttribute, Collection)` (an empty collection matches nothing) and
  `JpaPredicate.isTrue(SingularAttribute)`.
- `JpaOrder.by(Collection<Order>)`.

### Changed

- `JpaTransactionRunners.current()` is renamed `installed()`.
- `ResourceLocalJpaTransactionRunner` now holds the transaction logic. When an operation throws
  `IllegalStateException` itself, it is no longer run a second time outside the transaction.
- `FilterableJpaCrudProvider.predicateFilter()` and `FilterableOwnedJpaCrudProvider.predicateFilter()`
  are `abstract` (they returned `JpaPredicate.all()`). A provider with nothing to filter should extend
  `JpaCrudProvider`.
- `FilterableMongoCrudProvider.filterFilter(Bson)` and
  `FilterableOwnedMongoCrudProvider.filterFilter(Bson)` are `abstract` (they returned the filter
  unchanged). A provider with nothing to filter should extend `MongoCrudProvider`.
- `EntityCrudProvider.internalStream` and `OwnedEntityCrudProvider.internalStream` are `abstract`
  (they streamed the result of `internalList`). The JPA, MongoDB, memory and Spring Data providers
  of this library already implement it.
- `JpaCrudProvider.find` applies `getQueryHints()`.
- A page offset that overflows `int` throws `ArithmeticException` instead of wrapping around
  (`JpaResult`, `MongoQueryHelpers`).
- The `Unknown property` error of `JpaUtils` reads `Unknown property: <name> in entity <class>`.
- Build: versions of Spring Boot, jspecify and Testcontainers are properties of the parent
  `pom.xml`. Updated Spring Boot 4.2.0, Apache POI 6.0.0, `excel-streaming-reader` 6.0.0, JUnit 6.1.3,
  Testcontainers 2.0.5, MongoDB driver 5.15.0, PostgreSQL driver 42.7.15, Hibernate 7.4.17.Final (tests)
  and `omni-search` 2.6.0.

### Removed

- `EntityCrudProvider.applyQueryPolicies(String)` and
  `OwnedEntityCrudProvider.applyQueryPolicies(OWNER_ID, String)` — the query now reaches
  `internalPage`/`internalList`/`internalStream`/`internalCount` as given. To scope every query, use
  `predicateFilter`/`filterFilter` of the `Filterable*` providers.
- `JpaQuery.addHints(Map)` and `JpaResult.addHints(Map)` — use `JpaQueryHints` and `JpaResultHints`.
- `JpaUtils.requireTransaction(EntityManager, …)`, `requireTransaction(EntityTransaction, …)` and
  `requireTransactionStream(…)` — use `JpaTransactionRunners.installed()`.

### Migration

- Replace `query.addHints(hints)` with `new JpaQueryHints<>(query, hints)`, and `result.addHints(hints)`
  with `new JpaResultHints<>(result, hints)`.
- Replace `JpaTransactionRunners.current()` with `JpaTransactionRunners.installed()`, and a direct call
  to `JpaUtils.requireTransaction*` with `JpaTransactionRunners.installed().run(...)`/`runStream(...)`.
- A class extending `FilterableJpaCrudProvider` or `FilterableOwnedJpaCrudProvider` must implement
  `predicateFilter()`; one extending `FilterableMongoCrudProvider` or `FilterableOwnedMongoCrudProvider`
  must implement `filterFilter(Bson)`. If it has nothing to filter, extend `JpaCrudProvider` or
  `MongoCrudProvider` instead.
- A class extending `EntityCrudProvider` or `OwnedEntityCrudProvider` directly must implement
  `internalStream`; if the store cannot read lazily, return `internalList(...).stream()`.
- Remove any `applyQueryPolicies` override: move what it did to the query that reaches `internal*`,
  or to a `Filterable*` provider's filter.

---

## [4.3.0] — 2026-09-30

Closes a transaction gap in the streaming paths added in 4.2.0: a `JpaCrudProvider` operation
invoked from a deferred callback running on a different thread than the one that produced it (a
streamed export's writer, most notably) could hit Spring's shared `EntityManager` refusing
`getTransaction()` outright, since Spring reserves that call to `@Transactional`. Also adds row
deduplication to `ListQuery`/`EntityListQuery`, for a filter that joins a to-many relation.

### Added

#### `freddy-cruder-jpa`

- `JpaTransactionRunner` — how a `JpaCrudProvider` runs an operation that needs a transaction
  around an `EntityManager`. `JpaTransactionRunners` holds the single instance every provider in
  the JVM uses — install a different one with `JpaTransactionRunners.install(...)` instead of
  threading it through every provider's constructor. Defaults to
  `JpaTransactionRunner.resourceLocal()`, the same behavior as before (delegates to
  `JpaUtils.requireTransaction`/`requireTransactionStream`).
- `ListQuery`/`EntityListQuery` gained a `distinct` flag: a `boolean distinct` constructor
  parameter, and a `distinct()`/`distinct(boolean)` method returning a copy of the query with it
  set — composable with any existing constructor. Needed when a filter or source joins a to-many
  relation, which otherwise repeats a row once per match on the joined side; Hibernate 6 no longer
  deduplicates that implicitly.
- `JpaCrudProvider`, `FilterableJpaCrudProvider`, `FilterableOwnedJpaCrudProvider`,
  `JpaProjectedCrudProvider` and `JpaOwnedProjectedCrudProvider` now go through
  `JpaTransactionRunners.current()` instead of calling `JpaUtils.requireTransaction`/
  `requireTransactionStream` directly.

#### `freddy-cruder-spring-data-jpa`

- `SpringJpaTransactionRunner` — a `JpaTransactionRunner` backed by a Spring
  `PlatformTransactionManager`: honors an `EntityManager` already joined to a transaction, or opens
  a new Spring-managed one on the calling thread otherwise.
- Auto-configuration installs it once the application context is ready — nothing to configure.

### Fixed

- A `JpaCrudProvider`'s `stream()` — and, through it, a streaming export — invoked from a callback
  running on a thread with no active Spring transaction (the case for `StreamingResponseBody`'s
  deferred write) used to throw `IllegalStateException: Not allowed to create transaction on shared
  EntityManager`. Resolved automatically once `freddy-cruder-spring-data-jpa` is on the classpath.

### Migration

Nothing to migrate — both changes are additive and backward compatible. `distinct` defaults to
`false` everywhere it wasn't explicitly requested before.

---

## [4.2.0] — 2026-09-29

Adds two independent, additive features: an unpaginated `Stream`-based read, for a store-backed
cursor that shouldn't be collected into memory first, and export — turning a listing into a
downloadable file (CSV or Excel), with a selectable subset of fields. Nothing in 4.1.0 changes;
both are new capabilities layered on top of what already exists.

### Added

#### `freddy-cruder-core`

- `StreamProvider<OUTPUT>` and `OwnedStreamProvider<OWNER_ID, OUTPUT>` — same intent as
  `ListProvider`/`OwnedListProvider`, but a lazily-read `Stream` instead of a `List`, for a
  store-backed cursor that shouldn't be collected into memory first. The returned `Stream` must be
  consumed and closed before the call's transaction ends.
- `CrudOperation.STREAM`.
- `EntityCrudProvider` and `OwnedEntityCrudProvider` now implement `StreamProvider`/
  `OwnedStreamProvider`. Their `stream(...)` fires the same lifecycle events as `list(...)` and maps
  each entity to its output lazily, as the stream is consumed; `postProcess` runs on close, not on
  return. The default `internalStream` delegates to `internalList(...).stream()` — correct but not
  lazy — so nothing breaks for a store that hasn't opted in; override it for one that can read
  entities one at a time.

#### `freddy-cruder-jpa`

- `FilterableJpaCrudProvider`, `FilterableOwnedJpaCrudProvider`, `JpaCrudProvider`,
  `JpaProjectedCrudProvider` and `JpaOwnedProjectedCrudProvider` override `internalStream`/`stream`
  with a live JPA cursor (`TypedQuery#getResultStream()`) — nothing is loaded until the returned
  stream is consumed.
- `JpaUtils.requireTransactionStream(EntityManager, Supplier<Stream<T>>)` — same guarantee as
  `requireTransaction`, but commits (or rolls back) when the returned stream is closed instead of
  when the supplier returns, since the stream is still unread at that point.

#### `freddy-cruder-mongodb`

- `MongoQueryHelpers.stream(...)` and the matching `internalStream` overrides in
  `FilterableMongoCrudProvider`, `FilterableOwnedMongoCrudProvider` and `MongoCrudProvider` — reads
  the underlying cursor lazily instead of collecting it into a `List` first. The returned stream must
  be closed to release the cursor.

#### `freddy-cruder-export` (new)

- `ExportProvider`/`OwnedExportProvider` — the contract of an export: resolve a search, query, sort
  and field selection into an `Export` (`filename()`, `mediaType()`, `writeTo(OutputStream)`) upfront,
  without reading anything; the actual read happens whenever `writeTo` is called.
- `ExportField<OUTPUT>` — a named, selectable piece of a record (key, label, how to read it off a
  record), independent of the destination format. `ExportField.select(fields, requested)` narrows to
  the requested keys, or throws `UnknownExportFieldsException` for one that doesn't exist.
- `ListExportProvider`/`OwnedListExportProvider`, backed by a `ListProvider`/`OwnedListProvider`, and
  `StreamExportProvider`/`OwnedStreamExportProvider`, backed by a `StreamProvider`/
  `OwnedStreamProvider` for an export that shouldn't hold every record in memory at once.

#### `freddy-cruder-export-csv` (new)

- `CsvExportProvider`/`OwnedCsvExportProvider` (list-backed) and their streaming counterparts, on
  Apache Commons CSV, with `charset()` and `format()` to adapt the file.

#### `freddy-cruder-export-excel` (new)

- `ExcelExportProvider`/`OwnedExcelExportProvider`, building the workbook in memory with
  `XSSFWorkbook`, and `StreamingExcelExportProvider`/`OwnedStreamingExcelExportProvider`, using
  `SXSSFWorkbook` to flush rows to a temporary file as they're written, for a large export.
  `writeWorkbook` is fully overridable — sheet name, columns, styles, merges, starting position — the
  default writes a single unstyled sheet with a header row of field labels. `CellStyler` applies a
  style to a cell right after it's written, with no opinion from freddy-cruder on fonts, colors or
  borders.

#### `freddy-cruder-spring-web-export` (new)

- `ExportController`/`OwnedExportController` expose a provider as `GET /export`, wrapped in
  `CrudContext` with the request's `SpringCrudOptions`, writing straight to the response through a
  `StreamingResponseBody`.

#### `freddy-cruder-bom` (new)

- POM-only artifact with the version-managed list of every Freddy Cruder module and the third-party
  dependencies they need — import it instead of declaring each module's version by hand.

### Migration

Nothing to migrate. To stream instead of list, call `stream(...)` where you'd call `list(...)`; to
export, add `freddy-cruder-export-csv` or `freddy-cruder-export-excel`, and
`freddy-cruder-spring-web-export` to expose it over REST.

---

## [4.1.0] — 2026-09-25

Adds bulk import: loading records from a file — Excel or CSV — through a `CreateProvider`, with a
preview of what the file would do before doing it, a downloadable template, and REST controllers
that expose all three. Nothing in 4.0.0 changes: the release is additive, and the only edit to an
existing module is new `EntityCrudEvents` composition helpers.

### Added

#### `freddy-cruder-bulk-import` (new)

- `BulkImportProvider<INPUT, PREVIEW, PREVIEW_META, OUTPUT>` and its owner-scoped counterpart
  `OwnedBulkImportProvider` — the contract of an import: `execute(InputStream)`,
  `preview(InputStream)` and `template()`. Source-agnostic: it knows nothing about Excel, CSV or HTTP.
  Records are created through a `CreateProvider`, so validation, mapping and lifecycle events run
  exactly as they do for a single `create`.
- `ImportConversion<INPUT>` — what a source says about one record: `converted(input)`,
  `unconvertible(problems)` or `skipped(reason)`. `ImportConversion.attempt(Supplier)` turns a
  conversion that throws into `unconvertible`. A skipped record is not an error: it is reported and
  the import carries on.
- `ImportBinder` — collects the problems of a record instead of stopping at the first, so the user
  gets every mistake of a row at once.
- `BulkImportPreview` with `ImportRecordPreview` (`Created`, `Skipped`, `Rejected`), `BulkImportResult`
  (`created`, `skipped`), `ImportProblem` (message and optional field), `ImportTemplate` and
  `BulkImportRecordException` (carries the position and the problems of the record that failed).
- Hooks `created(output)` and `createFailed(position, failure)`, to react to each created record and
  to translate persistence failures into something a user can act on.

#### `freddy-cruder-bulk-import-excel` (new)

- `ExcelBulkImportProvider` — loads the whole workbook; reads `.xls` and `.xlsx` and evaluates formulas.
- `StreamingExcelBulkImportProvider` — reads `.xlsx` row by row with `excel-streaming-reader`, an
  **optional** dependency you add yourself. Formulas are read as their saved value. Memory stays flat
  regardless of the file: in our measurements the classic reader needs roughly 150 times the file size
  in heap, while the streaming one ran in a fixed 32 MB.
- Owned variants: `OwnedExcelBulkImportProvider` and `OwnedStreamingExcelBulkImportProvider`.
- `ExcelRow`, `ExcelCell` (`text`, `textOrNull`, `textAs`, `flag`, `integer`, `date`, `enumeration`, …),
  `ExcelRowBinder`, `ExcelLayout` (header row, first data row, first column) and `ExcelMetadata`
  (the headers, for the preview).
- `ExcelSheetMissingException` when the file has no sheet with the expected name.

#### `freddy-cruder-bulk-import-csv` (new)

- `CsvBulkImportProvider` and `OwnedCsvBulkImportProvider`, on Apache Commons CSV, with `charset()`,
  `format()`, `header()` and `firstColumn()` to adapt them to the file.
- `CsvRow`, `CsvCell`, `CsvRowBinder` and `CsvMetadata`, mirroring the Excel ones.

#### `freddy-cruder-spring-web-bulk-import` (new)

- `BulkImportController<PREVIEW, PREVIEW_META>` and `OwnedBulkImportController` expose a provider as
  `POST /import`, `POST /import/preview` and `GET /import/template`, each wrapped in `CrudContext`
  with the request's `SpringCrudOptions`. The template is written straight to the response through a
  `StreamingResponseBody`, without buffering it in memory.
- The controllers declare `getBulkImportService()` rather than `getService()`, so one controller can
  also implement `CrudController`.
- Errors are not mapped: `BulkImportRecordException` and, for Excel, `ExcelSheetMissingException`
  reach your exception handler, which decides how to answer.
- The module is Spring MVC only — hence `web` in its name — and lives apart from
  `freddy-cruder-spring-data`, where REST is optional, because everything in it is a controller.

#### `freddy-cruder-memory` (new)

- `MemoryCrudProvider` and `OwnedMemoryCrudProvider` — in-memory `EntityCrudProvider`s for tests and
  prototypes. Create, update and delete run in a simulated transaction that is rolled back on failure.
  `MemoryStore` and `MemoryIds` are the storage and the identifier strategy.

#### `freddy-cruder-core`

- `EntityCrudEvents.of(...)` (varargs or `Iterable`) and `andAll(Iterable)` compose several event
  handlers into one, dispatching in order and stopping at the first that throws. `DEFAULT` handlers
  are dropped and nested compositions flattened.

### Changed

- Build: JUnit 6.1.3 and Maven Surefire 3.6.0 are managed in the parent `pom.xml`.

### Migration

Nothing to migrate. To use bulk import, add the source module you need
(`freddy-cruder-bulk-import-excel` or `freddy-cruder-bulk-import-csv`) and, to expose it over REST,
`freddy-cruder-spring-web-bulk-import`. To read `.xlsx` files in streaming, also add
`com.github.pjfanning:excel-streaming-reader`.

---

## [4.0.0] — 2026-09-10

Adds an unpaginated listing operation alongside `page`, for process-internal consumers — exports,
reports, batch jobs — that today build a `Page` just to discard it via `Pagination.unpaginated()`.

### Why 4.0.0

`EntityCrudProvider` and `OwnedEntityCrudProvider` gain a new required `internalList` persistence
contract, the same way `internalPage` already is. Any class extending either of them
directly — outside the JPA, MongoDB, and Spring Data modules, which already implement it — needs to
add that method to keep compiling.

### Added

#### `freddy-cruder-core`

- `ListProvider<OUTPUT>` and `OwnedListProvider<OWNER_ID, OUTPUT>` — unpaginated counterparts of
  `PageProvider`/`OwnedPageProvider`. Deliberately **not** composed into `ReadProvider`/
  `OwnedReadProvider`, and not exposed by any controller: pagination support doesn't imply listing an
  entire resource is sensible.
- `EntityCrudProvider`/`OwnedEntityCrudProvider` implement `ListProvider`/`OwnedListProvider`,
  following the same path as `page` — same projection, mapping, and lifecycle events.
- `CrudOperation.LIST`.

#### `freddy-cruder-jpa`

- `internalList` in `JpaCrudProvider`, `FilterableJpaCrudProvider`, and
  `FilterableOwnedJpaCrudProvider`, reusing the existing unpaginated `EntityListQuery` constructor.
- `JpaProjectedCrudProvider`/`JpaOwnedProjectedCrudProvider` implement `ListProvider`/
  `OwnedListProvider` directly — no new abstract method needed, since `list` reuses the same
  `selection()`/`groupBy()`/`searchPredicate()` hooks `page` already does.

#### `freddy-cruder-mongodb`

- `internalList` in `MongoCrudProvider`, `FilterableMongoCrudProvider`, and
  `FilterableOwnedMongoCrudProvider`.
- `MongoQueryHelpers.find(MongoCollection, Bson, Sort)` — unpaginated overload.

#### `freddy-cruder-spring-data`

- `SearchEngine`/`SearchRepository` gain a native, unpaginated `findAllBySearch(..., Sort)` returning
  `List<T>` directly — no `Pageable`/`Page` involved. A custom `SearchEngine` implementation must add
  it too. `internalList` in `SpringRepositoryCrudProvider` calls it directly.

#### `freddy-cruder-spring-data-jpa`

- `JpaSearchEngine.findAllBySearch(..., Sort)` implements the native overload by reusing
  `EntityListQuery` with `Pageable.unpaged(sort)` — an internal detail; the fragment method itself
  takes and returns no `Pageable`/`Page`.

#### `freddy-cruder-spring-data-mongodb`

- `MongoSearchEngine.findAllBySearch(..., Sort)` implements the native overload via `Query.with(Sort)`
  — no `Pageable` at all, not even internally.

### Fixed

#### `freddy-cruder-spring-data`

- `PeluwareToSpringAdapters.toPageable` silently dropped the requested `Sort` whenever `Pagination`
  was unpaginated, since it returned `Pageable.unpaged()` instead of `Pageable.unpaged(sort)`. Any
  call to `page(search, query, Pagination.unpaginated(), sort)` on a `SpringRepositoryCrudProvider`
  — the exact pattern this release's `list()` replaces — returned results in an unspecified order,
  ignoring `sort` entirely.

### Migration

If you extend `EntityCrudProvider` or `OwnedEntityCrudProvider` directly (not through
`FilterableJpaCrudProvider`, `MongoCrudProvider`, or `SpringRepositoryCrudProvider`), implement the
new `internalList` method:

```java
// EntityCrudProvider
protected List<ENTITY> internalList(@Nullable String search, @Nullable String query, Sort sort) {
    // return every entity matching search/query, sorted
}
```

---

## [3.2.1] — 2026-09-09

### Changed

#### `freddy-cruder-jpa`

- `searchPredicate` is no longer `final` in `JpaCrudProvider`, `FilterableJpaCrudProvider`,
  `FilterableOwnedJpaCrudProvider`, `JpaProjectedCrudProvider`, and `JpaOwnedProjectedCrudProvider`.
  It was the only customization point left non-overridable while `predicateFilter`,
  `buildIdPredicate`, `buildOwnerPredicate`, and `getQueryHints()` already were; this removes that
  inconsistency.

#### `freddy-cruder-spring-data-jpa`

- `JpaSearchEngine`'s `searchPredicate` and `count` are now `protected` instead of `private`, so a
  subclass can reuse them.

This is purely a visibility relaxation — nothing was overridable before that now behaves differently
by default; existing code is unaffected either way.

---

## [3.2.0] — 2026-08-29

### Fixed

#### `freddy-cruder-jpa`

- `JpaUtils.findPath` no longer forces a join just to read the id of a single-valued association
  (e.g. `"customer.id"`). When the path's last segment is the target's own id, it now navigates the
  path directly (`from.get("customer").get("id")`), which most JPA providers resolve to the local
  foreign-key column without touching the associated table. This also fixes `isNull`/`isNotNull`
  checks on such a path, which previously could never match: an `INNER` join was silently dropping
  rows with a null association before the predicate was ever evaluated.

  This shortcut only skips the join for the **owning** side of the association (`@ManyToOne`, or an
  owning `@OneToOne` with `@JoinColumn`) — where the id is already the local foreign-key column, so
  the requested `joinType` (`INNER`/`LEFT`) is irrelevant either way. For the **inverse** side of a
  `@OneToOne` (`mappedBy`), a join is still required and still happens; the only known gap is that the
  implicit path navigation used to reach it defaults to `INNER` per JPQL, regardless of the `joinType`
  originally requested — so ordering/filtering by the id of a nullable inverse `@OneToOne` could drop
  rows that a requested `LEFT` join would have kept. Inverse-side single-valued associations are rare
  in a well-modeled domain; this edge case is left as a known limitation for now, not a silent-data-loss
  risk — the join always happens, only its type can differ from what was requested.
- `SearchPredicateBuilder.build` (and `OmniSearchPredicateAdapter`'s implementation) is now annotated
  `@Nullable` on its return type, matching the "`null` means no restriction" contract the rest of the
  query model (`JpaPredicate`) already followed. No behavior change — this corrects a stale javadoc
  that said the return "must not be null".

---

## [3.1.0] — 2026-08-22

Bumps the optional `omni-search` integration to 2.5.0. No Java API of `freddy-cruder` changes — this is a transitive dependency bump — but it changes RSQL search **behavior**, so read the note below before upgrading if your project searches on nullable fields.

### ⚠️ Behavior change — `field==null` in RSQL queries

`omni-search` 2.5.0 introduces dedicated, value-less null operators and stops treating the literal text `"null"` as a magic value:

| Query            | 2.4.0 and earlier | 2.5.0+                        |
|------------------|-------------------|-------------------------------|
| `field==null`    | `IS NULL` check   | literal string `"null"` match |
| `field=null=`    | *(not supported)* | `IS NULL` check               |
| `field=notnull=` | *(not supported)* | `IS NOT NULL` check           |

If any RSQL query your application sends — from a saved filter, a frontend, or a script — uses
`field==null` to mean "is null", **it will silently stop matching those rows** after upgrading, since it now matches the literal word "null" instead. Search `field==null` in your codebase and replace it with `field=null=`, and treat `field==''` as the empty string from here on — it is no longer coerced to `null`.

This only affects `freddy-cruder-jpa`/`freddy-cruder-mongodb` consumers using `OmniSearchPredicateAdapter`/
`OmniSearchFilterAdapter` (the default `SearchPredicateBuilder`/`SearchFilterBuilder`) with RSQL query strings that filter on nullability. A custom `SearchPredicateBuilder`/`SearchFilterBuilder` is unaffected.

### Changed

- The optional `omni-search-jpa`/`omni-search-mongodb` dependency moved to 2.5.0, which forks the RSQL parser to a maintained fork (`io.github.nstdio:rsql-parser`, same `cz.jirutka.rsql.parser.*`
  packages — no source changes needed). If your project also declares
  `cz.jirutka.rsql:rsql-parser` directly, remove it to avoid two jars providing the same packages.

---

## [3.0.1] — 2026-07-25

### Added

#### `freddy-cruder-jpa`

- `JpaGroupBy` — new axis for the query model, building the `GROUP BY` clause. `JpaGroupBy.self()`
  groups by the query source as a whole, letting a projection select any of its columns freely alongside an aggregate over a joined plural association; `JpaGroupBy.none()` (the default) applies no grouping.
- `ListQuery`/`FindQuery` gained a `groupBy` parameter (optional — existing constructors without it still work), and `JpaProjectedCrudProvider`/`JpaOwnedProjectedCrudProvider` gained a `groupBy()`
  hook applied to `page`/`find`, defaulting to no grouping.

This is purely additive — every new parameter has a matching overload/default, so existing code keeps compiling and behaving the same.

---

## [3.0.0] — 2026-07-21

This release adds MongoDB as a first-class store alongside JPA, and replaces the old ad-hoc Criteria API helpers with a small, composable query model. Several APIs were renamed or reshaped along the way, which is why this is a major version.

### Why 3.0.0

`freddy-cruder-jpa` grew organically around a handful of static helpers (`JpaQueryHelpers`,
`JpaCriteriaExecutor`, `JpaCriteriaCallback`). They worked, but every new query shape meant more overloads. This release replaces them with a small set of composable pieces — a source, a selection, a filter, an ordering, and a result — that combine into reusable, named query objects (`CountQuery`, `ExistsQuery`, `ListQuery`, `FindQuery`, and their `Entity*` shorthands for the common
"whole entity" case). The same shape now also powers MongoDB, so both stores read the same way.

### Added

#### `freddy-cruder-mongodb` *(new module)*

- `MongoCrudProvider` / `FilterableMongoCrudProvider` / `FilterableOwnedMongoCrudProvider` — the MongoDB counterparts of the JPA providers, built on the MongoDB sync driver.
- `SearchFilterBuilder` — pluggable full-text/RSQL filtering strategy, with `omni-search-mongodb` as the optional default via `OmniSearchFilterAdapter`.

#### `freddy-cruder-spring-data-mongodb` *(new module)*

- `MongoSearchRepository` / `DefaultMongoSearchRepository` / `MongoSearchEngine` — the search fragment for Spring Data MongoDB repositories, autoconfigured the same way as the JPA one.

#### `freddy-cruder-jpa`

- A composable query model in the new `com.peluware.freddy.cruder.jpa.query` package: build a query from small independent pieces (source, selection, filter, ordering, result, hints) and run it with
  `JpaQueryExecutor`, or chain `query.exec(entityManager)` directly.
- Reusable query objects — `CountQuery`, `ExistsQuery`, `ListQuery`, `FindQuery` — plus `Entity*`
  variants for the common case of a whole entity rooted at its class.
- `JpaHints` — named constants and factories for standard Jakarta Persistence query hints (fetch/load graph, timeouts, cache mode), instead of hand-typed hint strings.
- `JpaProjectedCrudProvider` / `JpaOwnedProjectedCrudProvider` — read entities through a lean projection (e.g. a `cb.construct(...)` DTO) instead of loading the full entity, while writes still operate on the real entity.

#### `freddy-cruder-core`

- `afterCreate(INPUT, ENTITY)` / `afterUpdate(INPUT, ENTITY)` hooks on `EntityCrudProvider` and
  `OwnedEntityCrudProvider` (owner-scoped variants), run right after persistence with the input DTO and the now-persisted entity available. Useful for persisting dependent entities that need the parent's generated identifier and don't have a direct relationship at the store level.

### Changed

#### `freddy-cruder-spring-data`

- `SearchRepositoryEngine` renamed to `SearchEngine`.

#### `freddy-cruder-spring-data-jpa`

- `JpaSearchRepositoryEngine` renamed to `JpaSearchEngine`.

#### `freddy-cruder-jpa`

- `buildIdPredicate` and `buildOwnerPredicate` now build a reusable `JpaPredicate` instead of a raw Criteria `Predicate`, and take just the id/owner value — the entity source is supplied by the query that uses them, not passed in by the caller.

### Removed

#### `freddy-cruder-jpa`

- `JpaQueryHelpers`, `JpaCriteriaExecutor`, `JpaCriteriaCallback` — replaced by the query model above.
- The `runQuery` hook on `FilterableOwnedJpaCrudProvider` — no longer needed with the new query model.

### Migration

**Renamed engines:**

| Before                      | After             |
|-----------------------------|-------------------|
| `SearchRepositoryEngine`    | `SearchEngine`    |
| `JpaSearchRepositoryEngine` | `JpaSearchEngine` |

**Custom predicate overrides**, if you overrode `buildIdPredicate` or `buildOwnerPredicate`:

```java
// Before
protected Predicate buildIdPredicate(Root<ENTITY> root, CriteriaBuilder cb, ID id) {
    return cb.equal(root.get("id"), id);
}

// After
protected JpaPredicate<ENTITY> buildIdPredicate(ID id) {
    return (from, cb) -> cb.equal(from.get("id"), id);
}
```

**Custom Criteria queries**, if you used `JpaQueryHelpers`/`JpaCriteriaExecutor` directly:

```java
// Before
JpaQueryHelpers.query(entityManager, Product.class, Product.class, filter, JpaCriteriaExecutor.list(sort, pagination));

// After
new EntityListQuery<>(Product.class, filter, sort, pagination).exec(entityManager);
```

---

## [2.1.0] — 2026-06-26

### Added

#### `freddy-cruder-spring-data-jpa` *(new module)*

- `JpaSearchRepository<T>` — fragment interface for JPA-backed repositories. Extend it alongside `JpaRepository` and the search fragment is wired automatically via `spring.factories`.
- `DefaultJpaSearchRepository<T>` — fragment implementation backed by `JpaSearchRepositoryEngine`. Implements `RepositoryMetadataAccess` so `RepositoryMethodContext` is available during execution.
- `JpaSearchRepositoryEngine` — `SearchRepositoryEngine` implementation using JPA Criteria API. Delegates predicate construction to `SearchPredicateBuilder`.
- `FreddyCruderJpaSearchAutoConfiguration` — autoconfigures `JpaSearchRepositoryEngine` and, when `omni-search-jpa` is on the classpath, `JpaOmniSearchPredicateBuilder`, `JpaOmniSearch`, and `OmniSearchPredicateAdapter` as a `SearchPredicateBuilder`.

#### `freddy-cruder-spring-data`

- `SpringRepositoryCrudProvider` now exposes intersection-type constructors `<R extends CrudRepository<E,ID> & SearchRepository<E>>`. Pass a single repository that satisfies both contracts without needing a named wrapper interface.
- `SpringPage<T>` — internal bridge type that extends Peluware `Page<T>` while retaining the original Spring `Page<T>`. Eliminates the `SpringPage → PeluwarePage → SpringPage` round trip when `PageController` and `SpringRepositoryCrudProvider` are used together.

### Removed

#### `freddy-cruder-spring-data`

- **`CrudSearchRepository<ENTITY, ID>`** — removed. Spring Data's fragment mechanism only scans direct, non-`@NoRepositoryBean` interfaces of a concrete repository; this interface was never reachable by that scan and therefore never functional as a fragment enabler. Use `extends JpaRepository<E,ID>, JpaSearchRepository<E>` instead.
- **`JpaCrudSearchRepository<ENTITY, ID>`** — removed for the same reason.

### Changed

#### `freddy-cruder-spring-data`

- `SearchRepository` no longer depends on `peluware-domain` types. The overload `findBySearch(String, String, Pagination, Sort)` — which returned `com.peluware.domain.Page<T>` — has been removed. The interface now only declares methods that use Spring Data types (`Pageable`, Spring `Page<T>`). The mutual delegation pattern between the two overloads, which could produce a `StackOverflowError` if neither was overridden, is gone entirely.
- `SearchRepository.findBySearch` renamed to `findAllBySearch`. The previous name matched Spring Data's `findBy*` query derivation pattern, which caused `QueryCreationException` at startup. The new name avoids that collision.
- `SearchRepository.findAllBySearch` and `countBySearch` are now `default` methods (throw `UnsupportedOperationException`) instead of abstract. This prevents Spring Data from attempting query derivation for methods that match its naming conventions; the fragment implementation overrides them before they are ever called.
- `SpringToPeluwareAdapters.toPage()` now returns a `SpringPage` instead of a plain `Page`, enabling the short-circuit in `PeluwareToSpringAdapters`.
- `PeluwareToSpringAdapters.toPage()` unwraps `SpringPage` directly instead of re-wrapping into `PageImpl`.

### Migration

**Repository definition:**

```java
// Before (never worked)
interface ProductRepository extends CrudSearchRepository<Product, Long> {
}

// After
interface ProductRepository extends JpaRepository<Product, Long>, JpaSearchRepository<Product> {
}
```

**Service constructor:**

```java
// Before
public ProductService(ProductRepository repo) {
    super(repo, repo, Product.class); // had to pass twice
}

// After — intersection type accepts a single argument
public ProductService(ProductRepository repo) {
    super(repo, Product.class);
}
```

---

## [2.0.0] — 2026-06-26

This release consolidates several structural changes that were building up since 1.x: an ISP-aligned provider model, a complete Criteria API layer for JPA, and — most importantly — the decoupling of `freddy-cruder-jpa` and `freddy-cruder-spring-data` from `omni-search`.

### Why 2.0.0

The core motivation is making `omni-search` optional. In 1.x, every JPA provider required a `JpaOmniSearchPredicateBuilder` in its constructor, which meant you couldn't use `freddy-cruder-jpa` without pulling in the entire `omni-search` dependency tree — even if you didn't need full-text search or RSQL filtering.

Starting from 2.0.0, `omni-search` is an optional integration. The new `SearchPredicateBuilder` interface abstracts predicate construction, and `OmniSearchPredicateAdapter` bridges the existing implementation for those who still use it. If you don't, you can provide your own strategy — or just return `cb.conjunction()` to skip filtering entirely.

The same philosophy applies to `freddy-cruder-spring-data`: `SearchRepository` defines the search contract without tying you to any library; `OmniSearchRepository` is now just one possible implementation of it.

### Breaking Changes

#### `freddy-cruder-core`

- **`CrudProvider` and `OwnedCrudProvider` are now thin composite interfaces.** All operations are defined in atomic `@FunctionalInterface` providers. Code depending on the monolithic interface shape must migrate to the atomic or composed variants.

#### `freddy-cruder-jpa`

- **All provider constructors that accepted `JpaOmniSearchPredicateBuilder` now accept `SearchPredicateBuilder`.** Replace with `OmniSearchPredicateAdapter.ofDefault()` to preserve existing behavior, or provide a custom implementation.
- **`JpaCrudProvider`, `FilterableJpaCrudProvider`, `FilterableOwnedJpaCrudProvider`** — constructor signatures updated accordingly.

#### `freddy-cruder-spring-data`

- **`SpringCrudProvider` and `SpringOwnedCrudProvider` deleted.** These interfaces exposed a default `page(Pageable)` method that called `SpringDataAdapters.page(this, ...)` internally. In practice this pattern was frequently misused: calling `this.page(...)` from within a concrete provider subclass bypasses the Spring proxy, so any AOP advice (`@Transactional`, `@Cacheable`, etc.) would silently not apply. Pagination is now handled at the controller level via
  `PeluwareToSpringAdapters.page(provider, ...)`, where the call goes through the proxy correctly.
- **`SpringEntityCrudProvider` and `SpringOwnedEntityCrudProvider` deleted.** Extend `EntityCrudProvider` / `OwnedEntityCrudProvider` directly.
- **`SpringDataAdapters` deleted.** Replaced by `SpringToPeluwareAdapters` and `PeluwareToSpringAdapters`.

### Added

#### `freddy-cruder-core`

- 14 atomic `@FunctionalInterface` providers: `PageProvider`, `FindProvider`, `CountProvider`, `ExistsProvider`, `CreateProvider`, `UpdateProvider`, `DeleteProvider` — and their `Owned*` counterparts.
- 4 composed interfaces: `ReadProvider`, `WriteProvider`, `OwnedReadProvider`, `OwnedWriteProvider`.
- `OwnedId<OWNER_ID, ID>` record — composite identifier for owned sub-resources with `toString()` = `"ownerId/id"`.

#### `freddy-cruder-jpa`

- `FilterableOwnedJpaCrudProvider` — JPA implementation of `OwnedEntityCrudProvider` via Criteria API, with `buildOwnerPredicate`, `predicateFilter`, `buildSearchPredicate`, `buildIdPredicate`, `getQueryHints()`, and `runQuery` hooks.
- `SearchPredicateBuilder` — `@FunctionalInterface` decoupling JPA providers from any search library.
- `OmniSearchPredicateAdapter` — bridges `JpaOmniSearchPredicateBuilder` to `SearchPredicateBuilder`. Default behavior unchanged via `ofDefault()`.
- `JpaQueryHelpers` — utility class eliminating Criteria API boilerplate (list, single-result, count, exists).
- `JpaCriteriaCallback` — `@FunctionalInterface` for predicate construction: `(Root<E>, CriteriaBuilder) → Predicate`.
- `JpaUtils.requireTransaction(EntityManager, Supplier)` — new overload with JTA compatibility.

#### `freddy-cruder-spring-data`

- `SpringToPeluwareAdapters` — Spring → peluware type conversions: `toPagination`, `toSort`, `toOrders`, `toPage`, `applyAsPage`.
- `PeluwareToSpringAdapters` — peluware → Spring conversions and execution helpers: `toSort`, `toPageable`, `toPage`, `apply`, `applyAsPage`, `page`.
- `SearchRepository` — search abstraction with bidirectional default delegation between `findBySearch(Pagination, Sort)` and `findBySearch(Pageable)`.
- `OmniSearchRepository` — `SearchRepository` implementation backed by `omni-search`.

### Migration Guide

**JPA providers:**

```java
// Before
new MyProvider(entityManager, jpaOmniSearchPredicateBuilder);

// After — same behavior out of the box
new MyProvider(entityManager, OmniSearchPredicateAdapter.ofDefault());

// Or, without omni-search
new MyProvider(entityManager, (root, cb, metamodel, search, query) -> cb.conjunction());
```

**`SpringDataAdapters`:**

| Before                                         | After                                          |
|------------------------------------------------|------------------------------------------------|
| `SpringDataAdapters.toPeluwarePagination(p)`   | `SpringToPeluwareAdapters.toPagination(p)`     |
| `SpringDataAdapters.toPeluwareSort(s)`         | `SpringToPeluwareAdapters.toSort(s)`           |
| `SpringDataAdapters.toPeluwareOrders(s)`       | `SpringToPeluwareAdapters.toOrders(s)`         |
| `SpringDataAdapters.toSpringSort(s)`           | `PeluwareToSpringAdapters.toSort(s)`           |
| `SpringDataAdapters.toSpringPageable(p, s)`    | `PeluwareToSpringAdapters.toPageable(p, s)`    |
| `SpringDataAdapters.withSpringPageable(p, fn)` | `PeluwareToSpringAdapters.apply(p, fn)`        |
| `SpringDataAdapters.page(provider, ...)`       | `PeluwareToSpringAdapters.page(provider, ...)` |

**Deleted Spring provider classes:**

| Before                                       | After                                                                      |
|----------------------------------------------|----------------------------------------------------------------------------|
| `extends SpringEntityCrudProvider<...>`      | `extends EntityCrudProvider<...>`                                          |
| `extends SpringOwnedEntityCrudProvider<...>` | `extends OwnedEntityCrudProvider<...>`                                     |
| `implements SpringCrudProvider<...>`         | `PeluwareToSpringAdapters.page(provider, ...)` in your controller          |
| `implements SpringOwnedCrudProvider<...>`    | `PeluwareToSpringAdapters.page(provider, ownerId, ...)` in your controller |

---

## [1.x]

See [git history](https://github.com/PeluWare/freddy-cruder/commits/main) for changes prior to 2.0.0.
