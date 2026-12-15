# Registro de cambios

Todos los cambios notables de este proyecto se documentan en este archivo.

El formato está basado en [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

---

## [6.0.0] — 2026-12-15

Divide la búsqueda de los providers JPA y MongoDB en dos contratos, uno para el texto libre y otro
para la consulta RSQL, unidos por uno por defecto que aplica `AND`. Suma extensiones de búsqueda que
mejoran la búsqueda de entidades concretas y ordenan los resultados por relevancia. Requiere
`omni-search` 3.0.0.

### Por qué 6.0.0

- En `freddy-cruder-jpa`, `SearchPredicateBuilder` es ahora solo la mitad del texto libre. El contrato
  que reciben los providers, que tomaba la búsqueda y la consulta, es `SearchQueryPredicateBuilder`.
- En `freddy-cruder-mongodb`, lo mismo con `SearchFilterBuilder` y `SearchQueryFilterBuilder`.
- Los constructores de todos los providers JPA y MongoDB reciben el contrato combinado, y su
  parámetro se llama `searchQueryPredicateBuilder` y `searchQueryFilterBuilder`.
- `OmniSearchPredicateAdapter` y `OmniSearchFilterAdapter` adaptan solo la mitad de búsqueda de
  `omni-search`; la mitad de consulta tiene su propio adaptador.
- `omni-search` 3.0.0 reemplaza los builders fusionados de la 2.x por un contrato por mitad.

### Añadido

#### `freddy-cruder-jpa`

- `SearchPredicateBuilder` — la mitad del texto libre: `build(from, cb, metamodel, search)` y
  `relevance(search)`, el orden que pone primero las mejores coincidencias (ninguno por defecto).
- `QueryPredicateBuilder` — la mitad RSQL: `build(from, cb, metamodel, query)`.
- `SearchQueryPredicateBuilder` — el contrato combinado, con `build(from, cb, metamodel, search,
  query)`, `bind(...)` y `relevance(search)`.
- `DefaultSearchQueryPredicateBuilder` — une un `SearchPredicateBuilder` y un
  `QueryPredicateBuilder` con `AND`; la parte cuyo texto falta no restringe nada.
  `omni()` y `omni(Set)` lo construyen sobre `omni-search`, y `extendedWith(SearchExtension...)`
  agrega extensiones a su búsqueda.
- `OmniSearchPredicateAdapter` y `OmniQueryPredicateAdapter` — la búsqueda y la consulta de
  `omni-search` como `SearchPredicateBuilder` y `QueryPredicateBuilder`, con `ofDefault()`.
- `SearchExtension` — mejora la búsqueda de un tipo de entidad, o de los subtipos de una clase o
  interfaz: su propio `predicate` y un orden de `relevance`. Pura: recibe lo que necesita y ningún bean.
- `ExtensibleSearchPredicateBuilder` — decora un `SearchPredicateBuilder` con extensiones
  (`original OR extension.predicate`), también con una sola extensión. La extensión de cada clase de
  entidad se resuelve una vez, y el builder es seguro entre hilos. Dos extensiones para el mismo
  tipo se rechazan; dos sin relación que apliquen ambas a una entidad son un error.
- `RelevanceOrders.startingWith` — relevancia ya hecha: empieza con el texto, luego una palabra que
  empieza con él, luego el resto.
- Los listados de todos los providers JPA ordenan por relevancia cuando hay búsqueda y quien llama
  no ordenó; los empates se resuelven por `id`. `EntityListQuery` y `ListQuery` aceptan un
  `JpaOrder` para los órdenes que un `Sort` no puede expresar.

#### `freddy-cruder-mongodb`

- `SearchFilterBuilder`, `QueryFilterBuilder`, `SearchQueryFilterBuilder`,
  `DefaultSearchQueryFilterBuilder`, `OmniSearchFilterAdapter` y `OmniQueryFilterAdapter`, con los
  mismos papeles.

#### `freddy-cruder-spring-data-jpa` y `freddy-cruder-spring-data-mongodb`

- Las autoconfiguraciones exponen tres beans: la mitad de búsqueda, la de consulta y la combinada.
  Cada uno se reemplaza definiendo el propio.

### Cambiado

- `omni-search` 3.0.0.

## [5.2.0] — 2026-12-03

Suma un gancho que completa por lotes las salidas de todos los providers, y permite que `stream`
lea por ventanas. Nada cambia para quien ya los usa.

### Añadido

#### `freddy-cruder-core`

- `EntityCrudProvider.completeOutputs(List)` — completa las salidas que mapeó `mapOutput` antes de
  devolverlas, el lote entero de una vez: la página, la lista, cada ventana de `stream` y la única
  salida de `find`, `create` y `update`. Cada salida se completa en su sitio, y la lista no
  se puede modificar. Por defecto no hace nada.
  `OwnedEntityCrudProvider` recibe `completeOutputs(OWNER_ID, List)`. Todos los providers construidos
  sobre ellos (JPA, MongoDB, en memoria, Spring Data) lo heredan.
- `EntityCrudProvider.streamWindow()` — cuántas entidades lee `stream` antes de mapearlas y pasarlas
  a `completeOutputs`. 1 por defecto, que mapea y completa cada entidad según se lee, como antes.
  Igual en `OwnedEntityCrudProvider`.

#### `freddy-cruder-jpa`

- `completeOutputs` y `streamWindow()` en `JpaProjectedCrudProvider` y
  `JpaOwnedProjectedCrudProvider`, con el mismo contrato. `create` y `update` pasan por
  `completeOutputs` porque arman su respuesta con `find`.

## [5.1.0] — 2026-12-01

Suma la mitad que escribe de `create`/`update` a todos los providers, y los ajustes de bloqueo,
flush y hints a `JpaResult`. Nada cambia para quien ya los usa.

### Añadido

#### `freddy-cruder-core`

- `EntityCrudProvider.createEntity(INPUT)` y `updateEntity(ID, INPUT)`: la mitad que escribe de
  `create`/`update`, con los mismos `preProcess`/`postProcess`, hooks y eventos, que devuelve la
  entidad en lugar de mapearla con `mapOutput`. `OwnedEntityCrudProvider` recibe sus equivalentes con
  dueño. Los heredan todos los providers que se apoyan en ellos (JPA, MongoDB, en memoria, Spring
  Data); `create` y `update` se comportan igual que antes.

#### `freddy-cruder-jpa`

- `JpaResult.withLockMode(LockModeType)`, `withFlushMode(FlushModeType)` y `withHints(Map)`:
  configuran la consulta antes de que el resultado la materialice, y se encadenan:
  `JpaResult.<Invoice>firstOrThrow(notFound).withLockMode(PESSIMISTIC_WRITE)` reemplaza a
  `query -> JpaResult.<Invoice>firstOrThrow(notFound).result(query.setLockMode(PESSIMISTIC_WRITE))`.
  `withHints` envuelve el resultado en `JpaResultHints`.
- `JpaProjectedCrudProvider.createEntity(INPUT)` y `updateEntity(ID, INPUT)`: la mitad que escribe de
  `create`/`update`, con los mismos hooks y eventos, que devuelve la entidad gestionada sin armar
  respuesta. Una operación de la subclase que crea y luego registra, emite o contabiliza ya no paga
  un `find` que descarta. `JpaOwnedProjectedCrudProvider` recibe sus equivalentes con dueño.
  `create` y `update` conservan su contrato y ahora se apoyan en ellos.

## [5.0.0] — 2026-11-24

Rehace cómo las consultas JPA reciben hints y cómo se ejecuta una transacción, y vuelve obligatorio
el filtro de los providers `Filterable*`. Suma además ayudas tipadas para joins y predicados, un
gancho de hints en `find`, y actualiza las dependencias.

### Por qué 5.0.0

- `addHints` se elimina de `JpaQuery` y `JpaResult`.
- `JpaUtils.requireTransaction`/`requireTransactionStream` se eliminan.
- `JpaTransactionRunners.current()` pasa a ser `installed()`.
- `predicateFilter()` (JPA) y `filterFilter(Bson)` (MongoDB) pasan a ser abstractos en los providers
  `Filterable*`.
- `internalStream` pasa a ser abstracto en `EntityCrudProvider` y `OwnedEntityCrudProvider`.
- `applyQueryPolicies` se elimina de `EntityCrudProvider` y `OwnedEntityCrudProvider`.

### Añadido

#### `freddy-cruder-core`

- `ReadOnlyProvider` — una interfaz marcadora: un provider que la implementa rechaza `create`,
  `update` y `delete` con `ReadOnlyException` (una `UnsupportedOperationException`) en lugar de
  ejecutarlos. Aplica a `EntityCrudProvider`, `OwnedEntityCrudProvider`, `JpaProjectedCrudProvider` y
  `JpaOwnedProjectedCrudProvider`.
- Una clase anidada `ReadOnly` en cada provider (`EntityCrudProvider`, `OwnedEntityCrudProvider`, `JpaCrudProvider`, `FilterableJpaCrudProvider`,
  `FilterableOwnedJpaCrudProvider`, `JpaProjectedCrudProvider`, `JpaOwnedProjectedCrudProvider`,
  `MongoCrudProvider`, `FilterableMongoCrudProvider`, `FilterableOwnedMongoCrudProvider`,
  `MemoryCrudProvider`, `OwnedMemoryCrudProvider` y `SpringRepositoryCrudProvider`): un
  `ReadOnlyProvider` con `Void` como input y `mapInput` ya implementado, de modo que un servicio de
  solo lectura es simplemente `extends FilterableJpaCrudProvider.ReadOnly<Product, Long, ProductOutput>`.
- `NotFoundEntityException.supplier(entityClass, id)` — un `Supplier` de la excepción, para las APIs
  que reciben uno, como `EntityFindQuery`.

#### `freddy-cruder-jpa`

- `JpaQueryHints` y `JpaResultHints` — envuelven un `JpaQuery`/`JpaResult` y fijan los hints dados
  antes de delegar: `new JpaQueryHints<>(query, JpaHints.fetchGraph(graph))`.
- `JpaCrudProvider.getQueryHints()` — hints que se aplican a toda lectura del provider. `find` los
  pasa como propiedades de `EntityManager.find`, por lo que un hint pensado solo para consultas (como
  un timeout de consulta) se ignora ahí, y ninguno se aplica si la entidad ya está en el contexto de
  persistencia.
- Sobrecargas de `JpaUtils.getOrCreateJoin` para `SingularAttribute`, `ListAttribute`, `SetAttribute`,
  `CollectionAttribute` y `MapAttribute`, que devuelven un join tipado con el atributo. Se reutiliza
  un join existente sobre el mismo atributo y tipo de join.
- `JpaPredicate.eq(SingularAttribute, valor)` (un valor `null` coincide con `IS NULL`),
  `JpaPredicate.in(SingularAttribute, Collection)` (una colección vacía no coincide con nada) y
  `JpaPredicate.isTrue(SingularAttribute)`.
- `JpaOrder.by(Collection<Order>)`.

### Cambiado

- `JpaTransactionRunners.current()` se renombra `installed()`.
- `ResourceLocalJpaTransactionRunner` ahora contiene la lógica de transacción. Cuando una operación
  lanza ella misma `IllegalStateException`, ya no se ejecuta una segunda vez fuera de la transacción.
- `FilterableJpaCrudProvider.predicateFilter()` y `FilterableOwnedJpaCrudProvider.predicateFilter()`
  son `abstract` (devolvían `JpaPredicate.all()`). Un provider sin nada que filtrar debe extender
  `JpaCrudProvider`.
- `FilterableMongoCrudProvider.filterFilter(Bson)` y
  `FilterableOwnedMongoCrudProvider.filterFilter(Bson)` son `abstract` (devolvían el filtro sin
  cambios). Un provider sin nada que filtrar debe extender `MongoCrudProvider`.
- `EntityCrudProvider.internalStream` y `OwnedEntityCrudProvider.internalStream` son `abstract`
  (devolvían el resultado de `internalList` como stream). Los providers JPA, MongoDB, de memoria y de
  Spring Data de esta librería ya lo implementan.
- `JpaCrudProvider.find` aplica `getQueryHints()`.
- Un desplazamiento de página que desborda `int` lanza `ArithmeticException` en vez de dar la vuelta
  (`JpaResult`, `MongoQueryHelpers`).
- El error `Unknown property` de `JpaUtils` dice `Unknown property: <nombre> in entity <clase>`.
- Build: las versiones de Spring Boot, jspecify y Testcontainers son propiedades del `pom.xml` padre.
  Actualizados Spring Boot 4.2.0, Apache POI 6.0.0, `excel-streaming-reader` 6.0.0, JUnit 6.1.3,
  Testcontainers 2.0.5, driver de MongoDB 5.15.0, driver de PostgreSQL 42.7.15, Hibernate
  7.4.17.Final (tests) y `omni-search` 2.6.0.

### Eliminado

- `EntityCrudProvider.applyQueryPolicies(String)` y
  `OwnedEntityCrudProvider.applyQueryPolicies(OWNER_ID, String)` — la consulta ahora llega tal cual a
  `internalPage`/`internalList`/`internalStream`/`internalCount`. Para acotar toda consulta, usa
  `predicateFilter`/`filterFilter` de los providers `Filterable*`.
- `JpaQuery.addHints(Map)` y `JpaResult.addHints(Map)` — usa `JpaQueryHints` y `JpaResultHints`.
- `JpaUtils.requireTransaction(EntityManager, …)`, `requireTransaction(EntityTransaction, …)` y
  `requireTransactionStream(…)` — usa `JpaTransactionRunners.installed()`.

### Migración

- Reemplaza `query.addHints(hints)` por `new JpaQueryHints<>(query, hints)`, y `result.addHints(hints)`
  por `new JpaResultHints<>(result, hints)`.
- Reemplaza `JpaTransactionRunners.current()` por `JpaTransactionRunners.installed()`, y toda llamada
  directa a `JpaUtils.requireTransaction*` por `JpaTransactionRunners.installed().run(...)`/
  `runStream(...)`.
- Una clase que extienda `FilterableJpaCrudProvider` o `FilterableOwnedJpaCrudProvider` debe
  implementar `predicateFilter()`; una que extienda `FilterableMongoCrudProvider` o
  `FilterableOwnedMongoCrudProvider` debe implementar `filterFilter(Bson)`. Si no tiene nada que
  filtrar, que extienda `JpaCrudProvider` o `MongoCrudProvider`.
- Una clase que extienda `EntityCrudProvider` u `OwnedEntityCrudProvider` directamente debe
  implementar `internalStream`; si el almacén no puede leer de forma perezosa, que devuelva
  `internalList(...).stream()`.
- Elimina cualquier override de `applyQueryPolicies`: traslada lo que hacía a la consulta que llega a
  `internal*`, o al filtro de un provider `Filterable*`.

---

## [4.3.0] — 2026-09-30

Cierra un hueco de transacción en las rutas de streaming añadidas en 4.2.0: una operación de
`JpaCrudProvider` invocada desde un callback diferido que corre en un hilo distinto del que lo produjo
(sobre todo el escritor de un export en streaming) podía topar con que el `EntityManager` compartido
de Spring rechaza `getTransaction()` de plano, ya que Spring reserva esa llamada para `@Transactional`.
También añade deduplicación de filas a `ListQuery`/`EntityListQuery`, para un filtro que une una
relación a muchos.

### Añadido

#### `freddy-cruder-jpa`

- `JpaTransactionRunner` — cómo un `JpaCrudProvider` ejecuta una operación que necesita una
  transacción alrededor de un `EntityManager`. `JpaTransactionRunners` guarda la única instancia que
  usan todos los providers de la JVM — instala otra con `JpaTransactionRunners.install(...)` en vez de
  pasarla por el constructor de cada provider. Por defecto es `JpaTransactionRunner.resourceLocal()`,
  el mismo comportamiento de antes (delega en `JpaUtils.requireTransaction`/`requireTransactionStream`).
- `ListQuery`/`EntityListQuery` ganaron una bandera `distinct`: un parámetro de constructor
  `boolean distinct`, y un método `distinct()`/`distinct(boolean)` que devuelve una copia de la consulta
  con ella activada — componible con cualquier constructor existente. Hace falta cuando un filtro o
  una fuente une una relación a muchos, que de otro modo repite una fila por cada coincidencia del lado
  unido; Hibernate 6 ya no deduplica eso de forma implícita.
- `JpaCrudProvider`, `FilterableJpaCrudProvider`, `FilterableOwnedJpaCrudProvider`,
  `JpaProjectedCrudProvider` y `JpaOwnedProjectedCrudProvider` ahora pasan por
  `JpaTransactionRunners.current()` en vez de llamar directamente a `JpaUtils.requireTransaction`/
  `requireTransactionStream`.

#### `freddy-cruder-spring-data-jpa`

- `SpringJpaTransactionRunner` — un `JpaTransactionRunner` respaldado por un
  `PlatformTransactionManager` de Spring: respeta un `EntityManager` ya unido a una transacción, o abre
  una nueva gestionada por Spring en el hilo que llama si no.
- La autoconfiguración lo instala cuando el contexto de la aplicación está listo — nada que configurar.

### Corregido

- El `stream()` de un `JpaCrudProvider` — y, a través de él, un export en streaming — invocado desde un
  callback que corre en un hilo sin transacción de Spring activa (el caso de la escritura diferida de
  `StreamingResponseBody`) lanzaba `IllegalStateException: Not allowed to create transaction on shared
  EntityManager`. Se resuelve solo en cuanto `freddy-cruder-spring-data-jpa` está en el classpath.

### Migración

Nada que migrar — ambos cambios son aditivos y retrocompatibles. `distinct` es `false` por defecto en
todo lo que antes no lo pedía explícitamente.

---

## [4.2.0] — 2026-09-29

Suma dos funcionalidades independientes y aditivas: una lectura sin paginar basada en `Stream`, para
un cursor del almacén que no debería juntarse en memoria antes, y export — convertir un listado en un
archivo descargable (CSV o Excel), con un subconjunto seleccionable de campos. Nada de 4.1.0 cambia;
ambas son capacidades nuevas sobre lo que ya existe.

### Añadido

#### `freddy-cruder-core`

- `StreamProvider<OUTPUT>` y `OwnedStreamProvider<OWNER_ID, OUTPUT>` — mismo propósito que
  `ListProvider`/`OwnedListProvider`, pero un `Stream` de lectura perezosa en vez de un `List`, para un
  cursor del almacén que no debería juntarse en memoria antes. El `Stream` devuelto debe consumirse y
  cerrarse antes de que termine la transacción de la llamada.
- `CrudOperation.STREAM`.
- `EntityCrudProvider` y `OwnedEntityCrudProvider` ahora implementan `StreamProvider`/
  `OwnedStreamProvider`. Su `stream(...)` dispara los mismos eventos de ciclo de vida que `list(...)` y
  mapea cada entidad a su salida de forma perezosa, a medida que se consume el stream; `postProcess`
  corre al cerrarlo, no al retornar. El `internalStream` por defecto delega en
  `internalList(...).stream()` — correcto pero no perezoso — así que nada se rompe para un almacén que
  no se sumó a esto; sobrescríbelo para uno que pueda leer entidades una a la vez.

#### `freddy-cruder-jpa`

- `FilterableJpaCrudProvider`, `FilterableOwnedJpaCrudProvider`, `JpaCrudProvider`,
  `JpaProjectedCrudProvider` y `JpaOwnedProjectedCrudProvider` sobrescriben `internalStream`/`stream`
  con un cursor JPA vivo (`TypedQuery#getResultStream()`) — nada se carga hasta que se consume el
  stream devuelto.
- `JpaUtils.requireTransactionStream(EntityManager, Supplier<Stream<T>>)` — misma garantía que
  `requireTransaction`, pero confirma (o revierte) cuando el stream devuelto se cierra en vez de
  cuando el supplier retorna, porque en ese momento el stream todavía no se ha leído.

#### `freddy-cruder-mongodb`

- `MongoQueryHelpers.stream(...)` y los `internalStream` correspondientes en
  `FilterableMongoCrudProvider`, `FilterableOwnedMongoCrudProvider` y `MongoCrudProvider` — lee el
  cursor subyacente de forma perezosa en vez de juntarlo primero en un `List`. El stream devuelto debe
  cerrarse para liberar el cursor.

#### `freddy-cruder-export` (nuevo)

- `ExportProvider`/`OwnedExportProvider` — el contrato de un export: resolver una búsqueda, query,
  orden y selección de campos en un `Export` (`filename()`, `mediaType()`, `writeTo(OutputStream)`)
  de una vez, sin leer nada — la lectura real ocurre cuando se llama a `writeTo`.
- `ExportField<OUTPUT>` — una pieza nombrada y seleccionable de un registro (clave, etiqueta, cómo
  leerla del registro), independiente del formato de destino. `ExportField.select(fields, requested)`
  reduce a las claves pedidas, o lanza `UnknownExportFieldsException` si alguna no existe.
- `ListExportProvider`/`OwnedListExportProvider`, sobre un `ListProvider`/`OwnedListProvider`, y
  `StreamExportProvider`/`OwnedStreamExportProvider`, sobre un `StreamProvider`/`OwnedStreamProvider`
  para un export que no debería juntar todos los registros en memoria a la vez.

#### `freddy-cruder-export-csv` (nuevo)

- `CsvExportProvider`/`OwnedCsvExportProvider` (sobre listado) y sus contrapartes en streaming, sobre
  Apache Commons CSV, con `charset()` y `format()` para adaptarlos al archivo.

#### `freddy-cruder-export-excel` (nuevo)

- `ExcelExportProvider`/`OwnedExcelExportProvider`, que arman el libro en memoria con `XSSFWorkbook`,
  y `StreamingExcelExportProvider`/`OwnedStreamingExcelExportProvider`, que usan `SXSSFWorkbook` para
  volcar filas a un archivo temporal a medida que se escriben, pensado para un export grande.
  `writeWorkbook` es completamente sobrescribible — nombre de hoja, columnas, estilos, combinaciones,
  posición inicial — el valor por defecto escribe una sola hoja sin estilo con una fila de cabecera de
  etiquetas. `CellStyler` aplica un estilo a una celda justo después de escribirla, sin opinión de
  freddy-cruder sobre fuentes, colores o bordes.

#### `freddy-cruder-spring-web-export` (nuevo)

- `ExportController`/`OwnedExportController` exponen un provider como `GET /export`, envuelto en
  `CrudContext` con los `SpringCrudOptions` de la petición, escribiendo directo a la respuesta
  mediante un `StreamingResponseBody`.

#### `freddy-cruder-bom` (nuevo)

- Artefacto solo-POM con la lista de versiones gestionadas de cada módulo de Freddy Cruder y las
  dependencias de terceros que necesitan — impórtalo en vez de declarar la versión de cada módulo a
  mano.

### Migración

No hay nada que migrar. Para hacer streaming en vez de listar, llama a `stream(...)` donde llamarías
a `list(...)`; para exportar, agrega `freddy-cruder-export-csv` o `freddy-cruder-export-excel`, y
`freddy-cruder-spring-web-export` para exponerlo por REST.

---

## [4.1.0] — 2026-09-25

Suma la carga masiva: cargar registros desde un archivo — Excel o CSV — a través de un
`CreateProvider`, con una vista previa de lo que el archivo haría antes de hacerlo, una plantilla
descargable y controllers REST que exponen las tres cosas. Nada de 4.0.0 cambia: la versión es
aditiva, y lo único que se toca de un módulo existente son nuevos helpers de composición para
`EntityCrudEvents`.

### Añadido

#### `freddy-cruder-bulk-import` (nuevo)

- `BulkImportProvider<INPUT, PREVIEW, PREVIEW_META, OUTPUT>` y su contraparte con dueño
  `OwnedBulkImportProvider` — el contrato de una carga: `execute(InputStream)`,
  `preview(InputStream)` y `template()`. Agnóstico de la fuente: no sabe nada de Excel, CSV ni HTTP.
  Los registros se crean a través de un `CreateProvider`, así que la validación, el mapeo y los eventos
  de ciclo de vida corren igual que en un `create` individual.
- `ImportConversion<INPUT>` — lo que una fuente dice de un registro: `converted(input)`,
  `unconvertible(problems)` o `skipped(reason)`. `ImportConversion.attempt(Supplier)` convierte en
  `unconvertible` una conversión que lanza una excepción. Un registro omitido no es un error: se
  informa y la carga sigue.
- `ImportBinder` — junta los problemas de un registro en vez de detenerse en el primero, para que el
  usuario reciba todos los errores de una fila de una vez.
- `BulkImportPreview` con `ImportRecordPreview` (`Created`, `Skipped`, `Rejected`), `BulkImportResult`
  (`created`, `skipped`), `ImportProblem` (mensaje y campo opcional), `ImportTemplate` y
  `BulkImportRecordException` (lleva la posición y los problemas del registro que falló).
- Ganchos `created(output)` y `createFailed(position, failure)`, para reaccionar a cada registro creado
  y para traducir los fallos de persistencia a algo que el usuario pueda corregir.

#### `freddy-cruder-bulk-import-excel` (nuevo)

- `ExcelBulkImportProvider` — carga el libro completo; lee `.xls` y `.xlsx` y evalúa fórmulas.
- `StreamingExcelBulkImportProvider` — lee `.xlsx` fila a fila con `excel-streaming-reader`, una
  dependencia **opcional** que agregas tú. Las fórmulas se leen como su valor guardado. La memoria se
  mantiene plana sin importar el archivo: en nuestras mediciones el lector clásico necesita cerca de 150
  veces el tamaño del archivo en heap, mientras que el de streaming corrió con 32 MB fijos.
- Variantes con dueño: `OwnedExcelBulkImportProvider` y `OwnedStreamingExcelBulkImportProvider`.
- `ExcelRow`, `ExcelCell` (`text`, `textOrNull`, `textAs`, `flag`, `integer`, `date`, `enumeration`, …),
  `ExcelRowBinder`, `ExcelLayout` (fila de cabecera, primera fila de datos, primera columna) y
  `ExcelMetadata` (las cabeceras, para la vista previa).
- `ExcelSheetMissingException` cuando el archivo no tiene la hoja con el nombre esperado.

#### `freddy-cruder-bulk-import-csv` (nuevo)

- `CsvBulkImportProvider` y `OwnedCsvBulkImportProvider`, sobre Apache Commons CSV, con `charset()`,
  `format()`, `header()` y `firstColumn()` para adaptarlos al archivo.
- `CsvRow`, `CsvCell`, `CsvRowBinder` y `CsvMetadata`, espejo de los de Excel.

#### `freddy-cruder-spring-web-bulk-import` (nuevo)

- `BulkImportController<PREVIEW, PREVIEW_META>` y `OwnedBulkImportController` exponen un provider como
  `POST /import`, `POST /import/preview` y `GET /import/template`, cada uno envuelto en `CrudContext`
  con los `SpringCrudOptions` de la petición. La plantilla se escribe directo a la respuesta mediante un
  `StreamingResponseBody`, sin almacenarla en memoria.
- Los controllers declaran `getBulkImportService()` en lugar de `getService()`, para que un mismo
  controller pueda implementar también `CrudController`.
- Los errores no se mapean: `BulkImportRecordException` y, en Excel, `ExcelSheetMissingException` llegan
  a tu manejador de excepciones, que decide cómo responder.
- El módulo es solo Spring MVC — de ahí el `web` en su nombre — y vive aparte de
  `freddy-cruder-spring-data`, donde REST es opcional, porque todo lo que contiene es un controller.

#### `freddy-cruder-memory` (nuevo)

- `MemoryCrudProvider` y `OwnedMemoryCrudProvider` — `EntityCrudProvider`s en memoria para pruebas y
  prototipos. Crear, actualizar y eliminar corren en una transacción simulada que se revierte si falla.
  `MemoryStore` y `MemoryIds` son el almacén y la estrategia de identificadores.

#### `freddy-cruder-core`

- `EntityCrudEvents.of(...)` (varargs o `Iterable`) y `andAll(Iterable)` componen varios manejadores de
  eventos en uno, despachando en orden y deteniéndose en el primero que lance una excepción. Los
  manejadores `DEFAULT` se descartan y las composiciones anidadas se aplanan.

### Cambiado

- Build: JUnit 6.1.3 y Maven Surefire 3.6.0 quedan gestionados en el `pom.xml` padre.

### Migración

No hay nada que migrar. Para usar la carga masiva, agrega el módulo de la fuente que necesites
(`freddy-cruder-bulk-import-excel` o `freddy-cruder-bulk-import-csv`) y, para exponerla por REST,
`freddy-cruder-spring-web-bulk-import`. Para leer `.xlsx` en streaming, agrega además
`com.github.pjfanning:excel-streaming-reader`.

---

## [4.0.0] — 2026-09-10

Suma una operación de listado sin paginar junto a `page`, para consumidores de proceso — exports,
reportes, procesos masivos — que hoy arman un `Page` solo para descartarlo via
`Pagination.unpaginated()`.

### Por qué 4.0.0

`EntityCrudProvider` y `OwnedEntityCrudProvider` ganan un nuevo contrato de persistencia requerido,
`internalList`, igual que ya lo es `internalPage`. Cualquier clase que extienda alguna de las dos
directamente — fuera de los módulos JPA, MongoDB y Spring Data, que ya lo implementan — necesita
agregar ese método para seguir compilando.

### Añadido

#### `freddy-cruder-core`

- `ListProvider<OUTPUT>` y `OwnedListProvider<OWNER_ID, OUTPUT>` — contrapartes sin paginar de
  `PageProvider`/`OwnedPageProvider`. Deliberadamente **no** están compuestas en `ReadProvider`/
  `OwnedReadProvider`, ni expuestas por ningún controller: poder paginar no implica que listar todo
  un recurso sea sensato.
- `EntityCrudProvider`/`OwnedEntityCrudProvider` implementan `ListProvider`/`OwnedListProvider`,
  siguiendo el mismo camino que `page` — misma proyección, mismo mapeo y mismos eventos de ciclo de vida.
- `CrudOperation.LIST`.

#### `freddy-cruder-jpa`

- `internalList` en `JpaCrudProvider`, `FilterableJpaCrudProvider` y `FilterableOwnedJpaCrudProvider`,
  reutilizando el constructor sin paginar que ya tenía `EntityListQuery`.
- `JpaProjectedCrudProvider`/`JpaOwnedProjectedCrudProvider` implementan `ListProvider`/
  `OwnedListProvider` directamente — sin método abstracto nuevo, ya que `list` reutiliza los mismos
  hooks `selection()`/`groupBy()`/`searchPredicate()` que ya usa `page`.

#### `freddy-cruder-mongodb`

- `internalList` en `MongoCrudProvider`, `FilterableMongoCrudProvider` y
  `FilterableOwnedMongoCrudProvider`.
- `MongoQueryHelpers.find(MongoCollection, Bson, Sort)` — sobrecarga sin paginar.

#### `freddy-cruder-spring-data`

- `SearchEngine`/`SearchRepository` ganan un `findAllBySearch(..., Sort)` nativo y sin paginar que
  retorna `List<T>` directamente — sin `Pageable`/`Page` de por medio. Una implementación propia de
  `SearchEngine` también debe agregarlo. `internalList` en `SpringRepositoryCrudProvider` lo llama
  directamente.

#### `freddy-cruder-spring-data-jpa`

- `JpaSearchEngine.findAllBySearch(..., Sort)` implementa la sobrecarga nativa reutilizando
  `EntityListQuery` con `Pageable.unpaged(sort)` — un detalle interno; el método del fragmento en sí
  no recibe ni retorna `Pageable`/`Page`.

#### `freddy-cruder-spring-data-mongodb`

- `MongoSearchEngine.findAllBySearch(..., Sort)` implementa la sobrecarga nativa via
  `Query.with(Sort)` — sin `Pageable` en absoluto, ni siquiera internamente.

### Arreglado

#### `freddy-cruder-spring-data`

- `PeluwareToSpringAdapters.toPageable` descartaba en silencio el `Sort` pedido cuando `Pagination`
  no estaba paginado, porque retornaba `Pageable.unpaged()` en lugar de `Pageable.unpaged(sort)`.
  Cualquier llamada a `page(search, query, Pagination.unpaginated(), sort)` sobre un
  `SpringRepositoryCrudProvider` — el mismo patrón que `list()` reemplaza en esta versión — devolvía
  resultados en un orden no especificado, ignorando `sort` por completo.

### Guía de migración

Si extendés `EntityCrudProvider` u `OwnedEntityCrudProvider` directamente (no via
`FilterableJpaCrudProvider`, `MongoCrudProvider`, o `SpringRepositoryCrudProvider`), implementá el
nuevo método `internalList`:

```java
// EntityCrudProvider
protected List<ENTITY> internalList(@Nullable String search, @Nullable String query, Sort sort) {
    // retorna cada entidad que coincida con search/query, ordenada
}
```

---

## [3.2.1] — 2026-09-09

### Cambiado

#### `freddy-cruder-jpa`

- `searchPredicate` ya no es `final` en `JpaCrudProvider`, `FilterableJpaCrudProvider`,
  `FilterableOwnedJpaCrudProvider`, `JpaProjectedCrudProvider` y `JpaOwnedProjectedCrudProvider`. Era
  el único punto de personalización que había quedado no-overridable mientras `predicateFilter`,
  `buildIdPredicate`, `buildOwnerPredicate` y `getQueryHints()` ya lo eran; esto elimina esa
  inconsistencia.

#### `freddy-cruder-spring-data-jpa`

- `searchPredicate` y `count` de `JpaSearchEngine` ahora son `protected` en lugar de `private`, para
  que una subclase pueda reutilizarlos.

Esto es puramente una relajación de visibilidad — nada que fuera overridable antes cambia de
comportamiento por defecto ahora; el código existente no se ve afectado de ninguna forma.

---

## [3.2.0] — 2026-08-29

### Arreglado

#### `freddy-cruder-jpa`

- `JpaUtils.findPath` ya no fuerza un join solo para leer el id de una asociación de un solo valor
  (p. ej. `"customer.id"`). Cuando el último segmento del path es el propio id del target, ahora
  navega el path directamente (`from.get("customer").get("id")`), que la mayoría de proveedores JPA
  resuelven contra la columna FK local sin tocar la tabla asociada. Esto también arregla los checks
  `isNull`/`isNotNull` sobre ese tipo de path, que antes nunca podían matchear: un join `INNER`
  descartaba en silencio las filas con la asociación en null antes de que el predicado se evaluara.

  Este atajo solo evita el join en el lado **dueño** de la asociación (`@ManyToOne`, o un `@OneToOne`
  dueño con `@JoinColumn`) — ahí el id ya es la columna FK local, así que el `joinType` pedido
  (`INNER`/`LEFT`) no importa de todas formas. Para el lado **inverso** de un `@OneToOne` (`mappedBy`),
  igual se necesita un join y sigue ocurriendo; la única brecha conocida es que la navegación implícita
  de path usada para llegar a él por defecto es `INNER` según JPQL, sin importar el `joinType`
  originalmente pedido — así que ordenar/filtrar por el id de un `@OneToOne` inverso nullable podría
  descartar filas que un `LEFT` pedido explícitamente hubiera conservado. Las asociaciones inversas de
  un solo valor son raras en un dominio bien modelado; este caso borde queda como limitación conocida
  por ahora, no como riesgo de pérdida silenciosa de datos — el join siempre ocurre, solo puede diferir
  su tipo del que se pidió.
- `SearchPredicateBuilder.build` (y la implementación de `OmniSearchPredicateAdapter`) ahora anota su
  tipo de retorno como `@Nullable`, coincidiendo con el contrato "`null` significa sin restricción"
  que el resto del modelo de queries (`JpaPredicate`) ya seguía. Sin cambio de comportamiento — esto
  corrige un javadoc desactualizado que decía que el retorno "no debe ser null".

---

## [3.1.0] — 2026-08-22

Sube la integración opcional con `omni-search` a 2.5.0. Ninguna API Java de `freddy-cruder` cambia — es un bump de dependencia transitiva — pero cambia el **comportamiento** de la búsqueda RSQL, así que leé la nota de abajo antes de actualizar si tu proyecto busca sobre campos nulables.

### ⚠️ Cambio de comportamiento — `field==null` en queries RSQL

`omni-search` 2.5.0 introduce operadores de nulidad dedicados y sin valor, y deja de tratar el texto literal `"null"` como un valor mágico:

| Query            | 2.4.0 y anteriores | 2.5.0+                                        |
|------------------|--------------------|-----------------------------------------------|
| `field==null`    | chequeo `IS NULL`  | comparación literal contra el string `"null"` |
| `field=null=`    | *(no soportado)*   | chequeo `IS NULL`                             |
| `field=notnull=` | *(no soportado)*   | chequeo `IS NOT NULL`                         |

Si alguna query RSQL que tu aplicación envía — desde un filtro guardado, un frontend, o un script — usa `field==null` para decir "es nulo", **dejará de matchear esas filas en silencio** tras actualizar, porque ahora matchea la palabra literal "null" en su lugar. Buscá `field==null` en tu código y reemplazalo por `field=null=`, y tratá `field==''` como el string vacío de ahora en más — ya no se coerciona a `null`.

Esto solo afecta a quienes consumen `freddy-cruder-jpa`/`freddy-cruder-mongodb` usando
`OmniSearchPredicateAdapter`/`OmniSearchFilterAdapter` (el `SearchPredicateBuilder`/`SearchFilterBuilder`
por defecto) con queries RSQL que filtran por nulidad. Un `SearchPredicateBuilder`/`SearchFilterBuilder`
propio no se ve afectado.

### Cambiado

- La dependencia opcional `omni-search-jpa`/`omni-search-mongodb` pasa a 2.5.0, que bifurca el parser RSQL a un fork mantenido (`io.github.nstdio:rsql-parser`, mismos paquetes `cz.jirutka.rsql.parser.*`
  — no hace falta cambiar código fuente). Si tu proyecto también declara
  `cz.jirutka.rsql:rsql-parser` directamente, quítala para evitar dos jars proveyendo los mismos paquetes.

---

## [3.0.1] — 2026-07-25

### Añadido

#### `freddy-cruder-jpa`

- `JpaGroupBy` — nuevo eje del modelo de queries, que construye la cláusula `GROUP BY`.
  `JpaGroupBy.self()` agrupa por el source de la query como un todo, permitiendo que una proyección seleccione libremente cualquiera de sus columnas junto con un agregado sobre una asociación plural unida; `JpaGroupBy.none()` (el default) no aplica agrupamiento.
- `ListQuery`/`FindQuery` ganaron un parámetro `groupBy` (opcional — los constructores existentes sin él siguen funcionando), y `JpaProjectedCrudProvider`/`JpaOwnedProjectedCrudProvider` ganaron un hook
  `groupBy()` aplicado a `page`/`find`, con default de ningún agrupamiento.

Esto es puramente aditivo — cada parámetro nuevo tiene una sobrecarga/default que lo cubre, así que el código existente sigue compilando y comportándose igual.

---

## [3.0.0] — 2026-07-21

Esta versión suma MongoDB como store de primera clase junto a JPA, y reemplaza los antiguos helpers ad-hoc de la Criteria API por un modelo de queries pequeño y componible. Varias APIs se renombraron o cambiaron de forma en el camino, por eso es una versión mayor.

### Por qué 3.0.0

`freddy-cruder-jpa` había crecido de forma orgánica alrededor de un puñado de helpers estáticos (`JpaQueryHelpers`, `JpaCriteriaExecutor`, `JpaCriteriaCallback`). Funcionaban, pero cada nueva forma de query implicaba más sobrecargas. Esta versión los reemplaza por un pequeño conjunto de piezas componibles — un source, una selección, un filtro, un ordenamiento y un resultado — que se combinan en objetos de query reutilizables y con nombre (`CountQuery`, `ExistsQuery`, `ListQuery`, `FindQuery`, y
sus atajos `Entity*` para el caso común de "la entidad completa"). La misma forma ahora también impulsa MongoDB, así que ambos stores se leen igual.

### Añadido

#### `freddy-cruder-mongodb` *(módulo nuevo)*

- `MongoCrudProvider` / `FilterableMongoCrudProvider` / `FilterableOwnedMongoCrudProvider` — las contrapartes en MongoDB de los providers JPA, construidas sobre el driver síncrono de MongoDB.
- `SearchFilterBuilder` — estrategia de filtrado full-text/RSQL conectable, con `omni-search-mongodb`
  como opción por defecto via `OmniSearchFilterAdapter`.

#### `freddy-cruder-spring-data-mongodb` *(módulo nuevo)*

- `MongoSearchRepository` / `DefaultMongoSearchRepository` / `MongoSearchEngine` — el fragmento de búsqueda para repositorios Spring Data MongoDB, autoconfigurado igual que el de JPA.

#### `freddy-cruder-jpa`

- Un modelo de queries componible en el nuevo paquete `com.peluware.freddy.cruder.jpa.query`: arma una query a partir de piezas independientes (source, selección, filtro, ordenamiento, resultado, hints) y ejecútala con `JpaQueryExecutor`, o encadena `query.exec(entityManager)` directamente.
- Objetos de query reutilizables — `CountQuery`, `ExistsQuery`, `ListQuery`, `FindQuery` — más las variantes `Entity*` para el caso común de una entidad completa a partir de su clase.
- `JpaHints` — constantes con nombre y factories para los hints estándar de Jakarta Persistence (fetch/load graph, timeouts, modo de caché), en lugar de strings de hint escritos a mano.
- `JpaProjectedCrudProvider` / `JpaOwnedProjectedCrudProvider` — leen entidades a través de una proyección liviana (p. ej. un DTO con `cb.construct(...)`) en lugar de cargar la entidad completa, mientras que las escrituras siguen operando sobre la entidad real.

#### `freddy-cruder-core`

- Hooks `afterCreate(INPUT, ENTITY)` / `afterUpdate(INPUT, ENTITY)` en `EntityCrudProvider` y
  `OwnedEntityCrudProvider` (variantes con dueño), ejecutados justo después de persistir, con el DTO de entrada y la entidad ya persistida disponibles. Útiles para persistir entidades dependientes que necesitan el identificador generado del padre y no tienen una relación directa a nivel de store.

### Cambiado

#### `freddy-cruder-spring-data`

- `SearchRepositoryEngine` renombrado a `SearchEngine`.

#### `freddy-cruder-spring-data-jpa`

- `JpaSearchRepositoryEngine` renombrado a `JpaSearchEngine`.

#### `freddy-cruder-jpa`

- `buildIdPredicate` y `buildOwnerPredicate` ahora construyen un `JpaPredicate` reutilizable en lugar de un `Predicate` de Criteria crudo, y reciben solo el valor del id/owner — el source de la entidad lo aporta la query que los usa, no quien los llama.

### Eliminado

#### `freddy-cruder-jpa`

- `JpaQueryHelpers`, `JpaCriteriaExecutor`, `JpaCriteriaCallback` — reemplazados por el modelo de queries de arriba.
- El hook `runQuery` de `FilterableOwnedJpaCrudProvider` — ya no hace falta con el nuevo modelo de queries.

### Guía de migración

**Motores renombrados:**

| Antes                       | Después           |
|-----------------------------|-------------------|
| `SearchRepositoryEngine`    | `SearchEngine`    |
| `JpaSearchRepositoryEngine` | `JpaSearchEngine` |

**Overrides de predicados personalizados**, si sobreescribiste `buildIdPredicate` o `buildOwnerPredicate`:

```java
// Antes
protected Predicate buildIdPredicate(Root<ENTITY> root, CriteriaBuilder cb, ID id) {
    return cb.equal(root.get("id"), id);
}

// Después
protected JpaPredicate<ENTITY> buildIdPredicate(ID id) {
    return (from, cb) -> cb.equal(from.get("id"), id);
}
```

**Queries Criteria personalizadas**, si usabas `JpaQueryHelpers`/`JpaCriteriaExecutor` directamente:

```java
// Antes
JpaQueryHelpers.query(entityManager, Product.class, Product.class, filter, JpaCriteriaExecutor.list(sort, pagination));

// Después
new EntityListQuery<>(Product.class, filter, sort, pagination).exec(entityManager);
```

---

## [2.1.0] — 2026-06-26

### Añadido

#### `freddy-cruder-spring-data-jpa` *(módulo nuevo)*

- `JpaSearchRepository<T>` — interfaz de fragmento para repositorios JPA. Extiéndela junto a `JpaRepository` y el fragmento de búsqueda se cablea automáticamente via `spring.factories`.
- `DefaultJpaSearchRepository<T>` — implementación del fragmento respaldada por `JpaSearchRepositoryEngine`. Implementa `RepositoryMetadataAccess` para que `RepositoryMethodContext` esté disponible durante la ejecución.
- `JpaSearchRepositoryEngine` — implementación de `SearchRepositoryEngine` usando JPA Criteria API. Delega la construcción de predicados a `SearchPredicateBuilder`.
- `FreddyCruderJpaSearchAutoConfiguration` — autoconfigura `JpaSearchRepositoryEngine` y, cuando `omni-search-jpa` está en el classpath, `JpaOmniSearchPredicateBuilder`, `JpaOmniSearch` y `OmniSearchPredicateAdapter` como `SearchPredicateBuilder`.

#### `freddy-cruder-spring-data`

- `SpringRepositoryCrudProvider` ahora expone constructores de tipo intersección `<R extends CrudRepository<E,ID> & SearchRepository<E>>`. Pasa un único repositorio que satisfaga ambos contratos sin necesitar una interfaz nominada intermedia.
- `SpringPage<T>` — tipo puente interno que extiende `Page<T>` de peluware conservando el `Page<T>` original de Spring. Elimina el round trip `SpringPage → PeluwarePage → SpringPage` cuando se usan `PageController` y `SpringRepositoryCrudProvider` juntos.

### Eliminado

#### `freddy-cruder-spring-data`

- **`CrudSearchRepository<ENTITY, ID>`** — eliminado. El mecanismo de fragmentos de Spring Data solo escanea las interfaces directas y no `@NoRepositoryBean` de un repositorio concreto; esta interfaz nunca era alcanzable por ese scan y por tanto nunca funcionó como habilitador de fragmentos. Usa `extends JpaRepository<E,ID>, JpaSearchRepository<E>` en su lugar.
- **`JpaCrudSearchRepository<ENTITY, ID>`** — eliminado por la misma razón.

### Cambiado

#### `freddy-cruder-spring-data`

- `SearchRepository` ya no depende de tipos de `peluware-domain`. La sobrecarga `findBySearch(String, String, Pagination, Sort)` — que retornaba `com.peluware.domain.Page<T>` — ha sido eliminada. La interfaz ahora solo declara métodos con tipos de Spring Data (`Pageable`, Spring `Page<T>`). El patrón de delegación mutua entre las dos sobrecargas, que podía producir `StackOverflowError` si ninguna era sobreescrita, desaparece completamente.
- `SearchRepository.findBySearch` renombrado a `findAllBySearch`. El nombre anterior coincidía con el patrón de derivación de queries `findBy*` de Spring Data, lo que causaba `QueryCreationException` al arrancar. El nuevo nombre evita esa colisión.
- `SearchRepository.findAllBySearch` y `countBySearch` son ahora métodos `default` (lanzan `UnsupportedOperationException`) en lugar de abstractos. Esto impide que Spring Data intente derivar queries para métodos que coinciden con sus convenciones de nomenclatura; la implementación del fragmento los sobreescribe antes de que sean invocados.
- `SpringToPeluwareAdapters.toPage()` ahora devuelve `SpringPage` en lugar de `Page` plano, habilitando el cortocircuito en `PeluwareToSpringAdapters`.
- `PeluwareToSpringAdapters.toPage()` desenvuelve `SpringPage` directamente en lugar de re-envolver en `PageImpl`.

### Guía de migración

**Definición del repositorio:**

```java
// Antes (nunca funcionó)
interface ProductoRepository extends CrudSearchRepository<Producto, Long> {
}

// Después
interface ProductoRepository extends JpaRepository<Producto, Long>, JpaSearchRepository<Producto> {
}
```

**Constructor del servicio:**

```java
// Antes
public ProductoService(ProductoRepository repo) {
    super(repo, repo, Producto.class); // había que pasar dos veces
}

// Después — el tipo intersección acepta un único argumento
public ProductoService(ProductoRepository repo) {
    super(repo, Producto.class);
}
```

---

## [2.0.0] — 2026-06-26

Esta versión consolida varios cambios estructurales que venían acumulándose desde 1.x: un modelo de providers alineado con ISP, una capa completa de Criteria API para JPA y — lo más relevante — el desacoplamiento de `freddy-cruder-jpa` y `freddy-cruder-spring-data` de `omni-search`.

### Por qué 2.0.0

La motivación principal es hacer `omni-search` opcional. En 1.x, todos los providers JPA requerían un `JpaOmniSearchPredicateBuilder` en su constructor, lo que significaba que no podías usar `freddy-cruder-jpa` sin arrastrar toda la dependencia de `omni-search`, aunque no necesitaras búsqueda full-text ni filtrado RSQL.

Desde 2.0.0, `omni-search` es una integración opcional. La nueva interfaz `SearchPredicateBuilder` abstrae la construcción de predicados, y `OmniSearchPredicateAdapter` conecta la implementación existente para quienes la siguen usando. Si no la usas, puedes implementar tu propia estrategia, delegar a otra librería, o simplemente retornar `cb.conjunction()` para omitir el filtrado. Sin adaptador obligatorio, sin dependencia transitiva.

La misma filosofía aplica en `freddy-cruder-spring-data`: `SearchRepository` define el contrato de búsqueda sin atarte a ninguna librería; `OmniSearchRepository` es ahora solo una implementación posible de él.

### Cambios que rompen compatibilidad

#### `freddy-cruder-core`

- **`CrudProvider` y `OwnedCrudProvider` son ahora interfaces compuestas vacías.** Todas las operaciones se definen en providers atómicos `@FunctionalInterface`. Código que dependía de la forma monolítica debe migrar a los providers atómicos o a las variantes compuestas.

#### `freddy-cruder-jpa`

- **Todos los constructores de providers que aceptaban `JpaOmniSearchPredicateBuilder` ahora aceptan `SearchPredicateBuilder`.** Reemplaza con `OmniSearchPredicateAdapter.ofDefault()` para mantener el comportamiento, o provee tu propia implementación.
- **`JpaCrudProvider`, `FilterableJpaCrudProvider`, `FilterableOwnedJpaCrudProvider`** — firmas de constructores actualizadas.

#### `freddy-cruder-spring-data`

- **`SpringCrudProvider` y `SpringOwnedCrudProvider` eliminados.** Estas interfaces exponían un método default `page(Pageable)` que llamaba a `SpringDataAdapters.page(this, ...)` internamente. En la práctica este patrón era frecuentemente problemático: llamar a `this.page(...)` desde dentro de una subclase concreta del provider saltaba el proxy de Spring, por lo que cualquier advice AOP (`@Transactional`, `@Cacheable`, etc.) no aplicaba silenciosamente. La paginación ahora se maneja a nivel de
  controller mediante `PeluwareToSpringAdapters.page(provider, ...)`, donde la llamada pasa por el proxy correctamente.
- **`SpringEntityCrudProvider` y `SpringOwnedEntityCrudProvider` eliminados.** Extiende `EntityCrudProvider` / `OwnedEntityCrudProvider` directamente.
- **`SpringDataAdapters` eliminado.** Reemplazado por `SpringToPeluwareAdapters` y `PeluwareToSpringAdapters`.

### Añadido

#### `freddy-cruder-core`

- 14 providers atómicos `@FunctionalInterface`: `PageProvider`, `FindProvider`, `CountProvider`, `ExistsProvider`, `CreateProvider`, `UpdateProvider`, `DeleteProvider` — y sus contrapartes `Owned*`.
- 4 interfaces compuestas: `ReadProvider`, `WriteProvider`, `OwnedReadProvider`, `OwnedWriteProvider`.
- Record `OwnedId<OWNER_ID, ID>` — identificador compuesto para subrecursos con dueño, con `toString()` = `"ownerId/id"`.

#### `freddy-cruder-jpa`

- `FilterableOwnedJpaCrudProvider` — implementación JPA de `OwnedEntityCrudProvider` via Criteria API, con hooks `buildOwnerPredicate`, `predicateFilter`, `buildSearchPredicate`, `buildIdPredicate`, `getQueryHints()` y `runQuery`.
- `SearchPredicateBuilder` — `@FunctionalInterface` que desacopla los providers JPA de cualquier librería de búsqueda.
- `OmniSearchPredicateAdapter` — conecta `JpaOmniSearchPredicateBuilder` con `SearchPredicateBuilder`. Comportamiento existente preservado via `ofDefault()`.
- `JpaQueryHelpers` — clase utilitaria que elimina el boilerplate de Criteria API (lista, resultado único, conteo, existencia).
- `JpaCriteriaCallback` — `@FunctionalInterface` para construcción de predicados: `(Root<E>, CriteriaBuilder) → Predicate`.
- `JpaUtils.requireTransaction(EntityManager, Supplier)` — nueva sobrecarga con compatibilidad JTA.

#### `freddy-cruder-spring-data`

- `SpringToPeluwareAdapters` — conversiones Spring → peluware: `toPagination`, `toSort`, `toOrders`, `toPage`, `applyAsPage`.
- `PeluwareToSpringAdapters` — conversiones peluware → Spring y helpers de ejecución: `toSort`, `toPageable`, `toPage`, `apply`, `applyAsPage`, `page`.
- `SearchRepository` — abstracción de búsqueda con delegación mutua entre `findBySearch(Pagination, Sort)` y `findBySearch(Pageable)`.
- `OmniSearchRepository` — implementación de `SearchRepository` respaldada por `omni-search`.

### Guía de migración

**Providers JPA:**

```java
// Antes
new MyProvider(entityManager, jpaOmniSearchPredicateBuilder);

// Después — mismo comportamiento sin cambios
new MyProvider(entityManager, OmniSearchPredicateAdapter.ofDefault());

// O sin omni-search
new MyProvider(entityManager, (root, cb, metamodel, search, query) -> cb.conjunction());
```

**`SpringDataAdapters`:**

| Antes                                          | Después                                        |
|------------------------------------------------|------------------------------------------------|
| `SpringDataAdapters.toPeluwarePagination(p)`   | `SpringToPeluwareAdapters.toPagination(p)`     |
| `SpringDataAdapters.toPeluwareSort(s)`         | `SpringToPeluwareAdapters.toSort(s)`           |
| `SpringDataAdapters.toPeluwareOrders(s)`       | `SpringToPeluwareAdapters.toOrders(s)`         |
| `SpringDataAdapters.toSpringSort(s)`           | `PeluwareToSpringAdapters.toSort(s)`           |
| `SpringDataAdapters.toSpringPageable(p, s)`    | `PeluwareToSpringAdapters.toPageable(p, s)`    |
| `SpringDataAdapters.withSpringPageable(p, fn)` | `PeluwareToSpringAdapters.apply(p, fn)`        |
| `SpringDataAdapters.page(provider, ...)`       | `PeluwareToSpringAdapters.page(provider, ...)` |

**Clases Spring eliminadas:**

| Antes                                        | Después                                                                  |
|----------------------------------------------|--------------------------------------------------------------------------|
| `extends SpringEntityCrudProvider<...>`      | `extends EntityCrudProvider<...>`                                        |
| `extends SpringOwnedEntityCrudProvider<...>` | `extends OwnedEntityCrudProvider<...>`                                   |
| `implements SpringCrudProvider<...>`         | `PeluwareToSpringAdapters.page(provider, ...)` en el controller          |
| `implements SpringOwnedCrudProvider<...>`    | `PeluwareToSpringAdapters.page(provider, ownerId, ...)` en el controller |

---

## [1.x]

Ver el [historial de commits](https://github.com/PeluWare/freddy-cruder/commits/main) para cambios anteriores a 2.0.0.
