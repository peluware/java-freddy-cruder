package com.peluware.freddy.cruder.jpa;

import com.peluware.domain.Page;
import com.peluware.domain.Pagination;
import com.peluware.domain.Sort;
import com.peluware.freddy.cruder.EntityCrudEvents;
import com.peluware.freddy.cruder.NotFoundEntityException;
import com.peluware.freddy.cruder.NotFoundException;
import com.peluware.freddy.cruder.OwnedCrudProvider;
import com.peluware.freddy.cruder.OwnedId;
import com.peluware.freddy.cruder.OwnedListProvider;
import com.peluware.freddy.cruder.OwnedStreamProvider;
import com.peluware.freddy.cruder.ReadOnlyException;
import com.peluware.freddy.cruder.ReadOnlyProvider;
import com.peluware.freddy.cruder.jpa.query.EntityCountQuery;
import com.peluware.freddy.cruder.jpa.query.EntityExistsQuery;
import com.peluware.freddy.cruder.jpa.query.EntityFindQuery;
import com.peluware.freddy.cruder.jpa.query.FindQuery;
import com.peluware.freddy.cruder.jpa.query.JpaCriteria;
import com.peluware.freddy.cruder.jpa.query.JpaGroupBy;
import com.peluware.freddy.cruder.jpa.query.JpaPredicate;
import com.peluware.freddy.cruder.jpa.query.JpaQueryExecutor;
import com.peluware.freddy.cruder.jpa.query.JpaQueryHints;
import com.peluware.freddy.cruder.jpa.query.JpaResult;
import com.peluware.freddy.cruder.jpa.query.JpaResultHints;
import com.peluware.freddy.cruder.jpa.query.JpaSelection;
import com.peluware.freddy.cruder.jpa.query.JpaSource;
import com.peluware.freddy.cruder.jpa.query.ListQuery;
import com.peluware.freddy.cruder.utils.ReflectUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Gatherers;
import java.util.stream.Stream;

/**
 * Owned-resource counterpart of {@link JpaProjectedCrudProvider}: a {@link OwnedCrudProvider} scoped
 * to an owner via {@link #buildOwnerPredicate}, that reads through a three-stage pipeline —
 * {@code page}/{@code find}/{@code list}/{@code stream} select {@code PROJECTION} through
 * {@link #selection()}, {@link #mapOutput(Object, Object)} turns each row into {@code OUTPUT}, and
 * {@link #completeOutputs(Object, List)} completes the outputs as a batch — while {@code count}/
 * {@code exists} operate on the entity source directly, and writes operate on the real, managed
 * {@code ENTITY}. Same trade-off as the non-owned version — after a write, the response is built by
 * re-querying via {@link #find(Object, Object)} rather than mapping the in-memory entity directly:
 * one extra query per write, one {@link #mapOutput(Object, Object)} used everywhere.
 *
 * <p>Search and RSQL predicates come from a {@link SearchQueryPredicateBuilder} — by default
 * {@code omni-search-jpa} via {@link DefaultSearchQueryPredicateBuilder}; supply your own to change the
 * strategy without depending on {@code omni-search}.</p>
 *
 * @param <ENTITY>     the JPA entity type
 * @param <OWNER_ID>   the identifier type of the owning (parent) resource
 * @param <ID>         the entity identifier type
 * @param <PROJECTION> the row type produced by {@link #selection()} — the entity itself, or a lean projection
 * @param <INPUT>      the input DTO type for create/update operations
 * @param <OUTPUT>     the output type returned to the consumer
 */
public abstract class JpaOwnedProjectedCrudProvider<ENTITY, OWNER_ID, ID, PROJECTION, INPUT, OUTPUT> implements OwnedCrudProvider<OWNER_ID, ID, INPUT, OUTPUT>, OwnedListProvider<OWNER_ID, OUTPUT>, OwnedStreamProvider<OWNER_ID, OUTPUT> {

    protected final EntityManager entityManager;
    protected final SearchQueryPredicateBuilder searchQueryPredicateBuilder;
    protected final Class<ENTITY> entityClass;
    protected final Class<PROJECTION> projectionClass;
    protected final EntityCrudEvents<ENTITY, ID, INPUT> events;

    // ------------------------------------------------------------
    // CONSTRUCTORS — explicit entityClass/projectionClass
    // ------------------------------------------------------------

    /**
     * Creates a provider with explicit entity and projection classes, a custom search predicate
     * builder, and lifecycle events.
     *
     * @param entityManager          the JPA entity manager
     * @param searchQueryPredicateBuilder the predicate builder used for search and RSQL filtering
     * @param entityClass            the entity class this provider reads from and writes to
     * @param projectionClass        the row class produced by {@link #selection()}
     * @param events                 the CRUD lifecycle events handler
     */
    public JpaOwnedProjectedCrudProvider(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder, Class<ENTITY> entityClass, Class<PROJECTION> projectionClass, EntityCrudEvents<ENTITY, ID, INPUT> events) {
        this.entityManager = entityManager;
        this.searchQueryPredicateBuilder = searchQueryPredicateBuilder;
        this.entityClass = entityClass;
        this.projectionClass = projectionClass;
        this.events = events;
    }

    /**
     * Creates a provider with explicit entity and projection classes and a custom search predicate
     * builder, using default lifecycle events (no-op).
     *
     * @param entityManager          the JPA entity manager
     * @param searchQueryPredicateBuilder the predicate builder used for search and RSQL filtering
     * @param entityClass            the entity class this provider reads from and writes to
     * @param projectionClass        the row class produced by {@link #selection()}
     */
    public JpaOwnedProjectedCrudProvider(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder, Class<ENTITY> entityClass, Class<PROJECTION> projectionClass) {
        this(entityManager, searchQueryPredicateBuilder, entityClass, projectionClass, EntityCrudEvents.getDefault());
    }

    /**
     * Creates a provider with explicit entity and projection classes, using the default
     * {@link DefaultSearchQueryPredicateBuilder} and default lifecycle events (no-op).
     *
     * @param entityManager   the JPA entity manager
     * @param entityClass     the entity class this provider reads from and writes to
     * @param projectionClass the row class produced by {@link #selection()}
     */
    public JpaOwnedProjectedCrudProvider(EntityManager entityManager, Class<ENTITY> entityClass, Class<PROJECTION> projectionClass) {
        this(entityManager, DefaultSearchQueryPredicateBuilder.omni(), entityClass, projectionClass);
    }

    // ------------------------------------------------------------
    // CONSTRUCTORS — reflection-based entityClass/projectionClass
    // ------------------------------------------------------------

    /**
     * Creates a provider by resolving the entity and projection classes automatically from the
     * generic type hierarchy via reflection, using a custom search predicate builder and lifecycle events.
     *
     * @param entityManager          the JPA entity manager
     * @param searchQueryPredicateBuilder the predicate builder used for search and RSQL filtering
     * @param events                 the CRUD lifecycle events handler
     */
    @SuppressWarnings("unchecked")
    public JpaOwnedProjectedCrudProvider(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder, EntityCrudEvents<ENTITY, ID, INPUT> events) {
        this.entityManager = entityManager;
        this.searchQueryPredicateBuilder = searchQueryPredicateBuilder;
        this.entityClass = (Class<ENTITY>) ReflectUtils.resolveGenericType(getClass(), JpaOwnedProjectedCrudProvider.class, 0);
        this.projectionClass = (Class<PROJECTION>) ReflectUtils.resolveGenericType(getClass(), JpaOwnedProjectedCrudProvider.class, 3);
        this.events = events;
    }

    /**
     * Creates a provider by resolving the entity and projection classes automatically from the
     * generic type hierarchy via reflection, using a custom search predicate builder and default
     * lifecycle events (no-op).
     *
     * @param entityManager          the JPA entity manager
     * @param searchQueryPredicateBuilder the predicate builder used for search and RSQL filtering
     */
    public JpaOwnedProjectedCrudProvider(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder) {
        this(entityManager, searchQueryPredicateBuilder, EntityCrudEvents.getDefault());
    }

    /**
     * Creates a provider by resolving the entity and projection classes automatically from the
     * generic type hierarchy via reflection, using the default {@link DefaultSearchQueryPredicateBuilder}
     * and default lifecycle events (no-op).
     *
     * @param entityManager the JPA entity manager
     */
    public JpaOwnedProjectedCrudProvider(EntityManager entityManager) {
        this(entityManager, DefaultSearchQueryPredicateBuilder.omni());
    }

    // ------------------------------------------------------------
    // READ OPERATIONS
    // ------------------------------------------------------------

    @Override
    public Page<OUTPUT> page(@NotNull OWNER_ID ownerId, @Nullable String search, @Nullable String query, Pagination pagination, Sort sort) {
        var content = JpaQueryExecutor.exec(
            entityManager,
            new JpaQueryHints<>(
                new ListQuery<>(
                    projectionClass,
                    JpaSource.root(entityClass),
                    selection(),
                    filtered(ownerPredicate(ownerId).and(searchPredicate(search, query))),
                    groupBy(),
                    SearchOrders.of(searchQueryPredicateBuilder, search, sort),
                    pagination
                ),
                getQueryHints()
            )
        );
        return Page.deferred(outputsOf(ownerId, content), pagination, sort, () -> count(ownerId, search, query));
    }

    @Override
    public List<OUTPUT> list(@NotNull OWNER_ID ownerId, @Nullable String search, @Nullable String query, Sort sort) {
        var content = JpaQueryExecutor.exec(
            entityManager,
            new JpaQueryHints<>(
                new ListQuery<>(
                    projectionClass,
                    JpaSource.root(entityClass),
                    selection(),
                    filtered(ownerPredicate(ownerId).and(searchPredicate(search, query))),
                    groupBy(),
                    SearchOrders.of(searchQueryPredicateBuilder, search, sort),
                    Pagination.unpaginated()
                ),
                getQueryHints()
            )
        );
        return outputsOf(ownerId, content);
    }

    /**
     * Every matching row belonging to the given owner, lazily, through a live JPA cursor
     * ({@link jakarta.persistence.TypedQuery#getResultStream()}) — same selection, filter and
     * grouping as {@link #list}, just not collected; nothing is loaded until the returned stream
     * is consumed.
     *
     * <p>Rows are read {@link #streamWindow()} at a time: each window is read whole, then mapped
     * and passed to {@link #completeOutputs(Object, List)} as one batch.</p>
     */
    @Override
    public Stream<OUTPUT> stream(@NotNull OWNER_ID ownerId, @Nullable String search, @Nullable String query, Sort sort) {
        return JpaTransactionRunners.installed().runStream(entityManager, () -> JpaQueryExecutor.exec(
                entityManager,
                JpaCriteria.of(projectionClass),
                JpaSource.root(entityClass),
                selection(),
                filtered(ownerPredicate(ownerId).and(searchPredicate(search, query))),
                groupBy(),
                SearchOrders.of(searchQueryPredicateBuilder, search, sort),
                new JpaResultHints<>(JpaResult.stream(), getQueryHints())
            ))
            .gather(Gatherers.windowFixed(streamWindow()))
            .flatMap(window -> outputsOf(ownerId, window).stream());
    }

    @Override
    public OUTPUT find(@NotNull OWNER_ID ownerId, @NotNull ID id) throws NotFoundEntityException {
        var projection = JpaQueryExecutor.exec(
            entityManager,
            new JpaQueryHints<>(
                new FindQuery<>(
                    projectionClass,
                    JpaSource.root(entityClass),
                    selection(),
                    filtered(ownerPredicate(ownerId).and(buildIdPredicate(id))),
                    groupBy(),
                    NotFoundEntityException.supplier(entityClass, new OwnedId<>(ownerId, id))
                ),
                getQueryHints()
            )
        );
        var output = mapOutput(ownerId, projection);
        completeOutputs(ownerId, List.of(output));
        return output;
    }

    @Override
    public long count(@NotNull OWNER_ID ownerId, @Nullable String search, @Nullable String query) {
        return JpaQueryExecutor.exec(
            entityManager,
            new JpaQueryHints<>(
                new EntityCountQuery<>(
                    entityClass,
                    filtered(ownerPredicate(ownerId).and(searchPredicate(search, query)))
                ),
                getQueryHints()
            )
        );
    }

    @Override
    public boolean exists(@NotNull OWNER_ID ownerId, @NotNull ID id) {
        return JpaQueryExecutor.exec(
            entityManager,
            new JpaQueryHints<>(
                new EntityExistsQuery<>(
                    entityClass,
                    filtered(ownerPredicate(ownerId).and(buildIdPredicate(id)))
                ),
                getQueryHints()
            )
        );
    }

    // ------------------------------------------------------------
    // WRITE OPERATIONS
    // ------------------------------------------------------------

    /**
     * {@inheritDoc}
     *
     * <p>Persists a new entity mapped from {@code input} via {@link #createEntity(Object, Object)},
     * then builds the response by calling {@link #find(Object, Object)} on the owner and the
     * entity's generated identifier — the same projection query and
     * {@link #mapOutput(Object, Object)} used by every read.</p>
     */
    @Override
    public OUTPUT create(@NotNull OWNER_ID ownerId, @NotNull @Valid INPUT input) throws NotFoundException {
        return withTransaction(() -> {
            var created = createEntity(ownerId, input);
            return find(ownerId, idOf(created));
        });
    }

    /**
     * {@inheritDoc}
     *
     * <p>Applies {@code input} via {@link #updateEntity(Object, Object, Object)}, then builds the
     * response via {@link #find(Object, Object)} rather than mapping the in-memory entity.</p>
     */
    @Override
    public OUTPUT update(@NotNull OWNER_ID ownerId, @NotNull ID id, @NotNull @Valid INPUT input) throws NotFoundException {
        return withTransaction(() -> {
            updateEntity(ownerId, id, input);
            return find(ownerId, id);
        });
    }

    /**
     * The write half of {@link #create(Object, Object)}: maps {@code input} into a new entity of
     * the owner and persists it, with the same hooks and events, and builds no response.
     *
     * <p>For subclass operations that keep working on the managed entity and build their response
     * once, at the end. Runs in the caller's transaction, or in its own if there is none.</p>
     *
     * @param ownerId the owner identifier
     * @param input   the input DTO
     * @return the persisted, managed entity
     * @throws ReadOnlyException if the provider is read-only
     */
    protected ENTITY createEntity(OWNER_ID ownerId, INPUT input) {
        ReadOnlyProvider.rejectWrite(this);
        return withTransaction(() -> {
            var entity = newEntity();

            mapInput(ownerId, input, entity, true);
            events.onBeforeCreate(input, entity);

            var created = internalCreate(ownerId, entity);
            afterCreate(ownerId, input, created);

            events.onAfterCreate(input, created);
            events.eachEntity(created);

            return created;
        });
    }

    /**
     * The write half of {@link #update(Object, Object, Object)}: loads the entity via
     * {@link #loadForMutation(Object, Object)} and applies {@code input}, with the same hooks and
     * events, and builds no response. Runs in the caller's transaction, or in its own if there is
     * none.
     *
     * @param ownerId the owner identifier
     * @param id      the identifier of the entity to update
     * @param input   the input DTO
     * @return the updated, managed entity
     * @throws NotFoundEntityException if no entity of the owner matches the given identifier
     * @throws ReadOnlyException       if the provider is read-only
     */
    protected ENTITY updateEntity(OWNER_ID ownerId, ID id, INPUT input) throws NotFoundEntityException {
        ReadOnlyProvider.rejectWrite(this);
        return withTransaction(() -> {
            var entity = loadForMutation(ownerId, id);

            mapInput(ownerId, input, entity, false);
            events.onBeforeUpdate(input, entity);

            var updated = internalUpdate(ownerId, entity);
            afterUpdate(ownerId, input, updated);

            events.onAfterUpdate(input, updated);
            events.eachEntity(updated);

            return updated;
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(@NotNull OWNER_ID ownerId, @NotNull ID id) throws NotFoundException {
        ReadOnlyProvider.rejectWrite(this);
        withTransaction(() -> {
            var entity = loadForMutation(ownerId, id);

            events.onBeforeDelete(entity);
            internalDelete(ownerId, entity);
            events.onAfterDelete(entity);

            return Void.class;
        });
    }

    // ------------------------------------------------------------
    // PROJECTION / MAPPING CONTRACT
    // ------------------------------------------------------------

    /**
     * Builds the {@code SELECT} clause producing {@code PROJECTION} from the entity source —
     * either a lean {@code cb.construct(...)}, or {@link JpaSelection#self()} to select the whole
     * entity when {@link #mapOutput(Object, Object)} needs real Java-side mapping:
     *
     * <pre>{@code
     * protected JpaSelection<CatalogThreat, CatalogThreatRef> selection() {
     *     return (from, cb) -> cb.construct(CatalogThreatRef.class, from.get("id"), from.get("threat").get("name"));
     * }
     * }</pre>
     *
     * @return the projection selection used by {@code page} and {@code find}
     */
    protected abstract JpaSelection<ENTITY, PROJECTION> selection();

    /**
     * Maps a {@code PROJECTION} row to the {@code OUTPUT} returned to the consumer, given the
     * owner it was read under. If {@code PROJECTION} already equals {@code OUTPUT} (the
     * lean-projection case), this ignores {@code ownerId} and returns {@code projection} as-is.
     *
     * @param ownerId    the identifier of the owning resource the row was read under
     * @param projection the row produced by {@link #selection()}
     * @return the mapped output
     */
    protected abstract OUTPUT mapOutput(OWNER_ID ownerId, PROJECTION projection);

    /**
     * Completes a batch of outputs already mapped by {@link #mapOutput(Object, Object)}, before they
     * are returned, given the owner they were read under. Every read passes through here — the
     * page, the list, the single output of {@code find} and each window of {@code stream} — and so
     * do {@code create} and {@code update}, which build their response through {@code find}.
     * Does nothing by default.
     *
     * <p>Override it to fill in, on each output, what one query can serve for the whole batch, such
     * as a balance per row read from another table. The list cannot be modified: outputs are
     * completed in place.</p>
     *
     * @param ownerId the identifier of the owning resource the outputs were read under
     * @param outputs the mapped outputs, in the order they were read
     */
    protected void completeOutputs(OWNER_ID ownerId, List<OUTPUT> outputs) {
    }

    /**
     * How many rows {@link #stream} reads before mapping them and passing them, as one batch, to
     * {@link #completeOutputs(Object, List)}. Every row of a window is read before any of them is
     * mapped.
     *
     * @return the window size, positive; 1 by default, which maps and completes each row as it is read
     */
    protected int streamWindow() {
        return 1;
    }

    private List<OUTPUT> outputsOf(OWNER_ID ownerId, List<PROJECTION> rows) {
        var outputs = rows.stream().map(projection -> mapOutput(ownerId, projection)).toList();
        completeOutputs(ownerId, outputs);
        return outputs;
    }

    /**
     * Maps the contents of the input DTO into the given entity instance.
     *
     * @param ownerId the owner scope of the operation
     * @param input   the input DTO
     * @param entity  the entity to populate
     * @param isNew   whether this is a creation (true) or update (false)
     */
    protected abstract void mapInput(OWNER_ID ownerId, INPUT input, ENTITY entity, boolean isNew);

    // ------------------------------------------------------------
    // QUERY INFRASTRUCTURE
    // ------------------------------------------------------------

    /**
     * Conjoins {@code predicate} with {@link #predicateFilter}. Use it when building custom queries
     * so they honor the same global filter.
     *
     * @param predicate the operation predicate (already including the owner constraint)
     * @return {@code predicate} AND {@link #predicateFilter}
     */
    protected final JpaPredicate<ENTITY> filtered(JpaPredicate<ENTITY> predicate) {
        return predicate.and(predicateFilter());
    }

    /**
     * A cross-cutting filter applied to every query, independent of the owner scope enforced by
     * {@link #buildOwnerPredicate}. Override to scope every query further — for soft-delete or
     * row-level security:
     *
     * <pre>{@code (from, cb) -> cb.isFalse(from.get("deleted"))}</pre>
     *
     * @return the cross-cutting filter, or {@link JpaPredicate#all()} for none (the default)
     */
    protected JpaPredicate<ENTITY> predicateFilter() {
        return JpaPredicate.all();
    }

    /**
     * The {@code GROUP BY} clause applied to {@code page}/{@code find}, for projections that
     * aggregate over a plural association (e.g. summing a child collection's field) alongside the
     * entity's own columns. Override with {@link JpaGroupBy#self()} to group by the entity root —
     * grouping by the whole entity, not just its id, lets the projection select any of its other
     * columns freely:
     *
     * <pre>{@code JpaGroupBy.self()}</pre>
     *
     * @return the grouping expressions, or {@link JpaGroupBy#none()} for none (the default)
     */
    protected JpaGroupBy<ENTITY> groupBy() {
        return JpaGroupBy.none();
    }

    /**
     * Builds a predicate that restricts queries to entities belonging to the given owner.
     *
     * <p>
     * This method is called for every operation and must enforce the ownership
     * boundary at the database level. Common implementations:
     * </p>
     *
     * <ul>
     *   <li>Foreign key: {@code cb.equal(from.get("catalog").get("id"), ownerId)}</li>
     *   <li>Tenant column: {@code cb.equal(from.get("tenantId"), ownerId)}</li>
     *   <li>Composite key join: {@code cb.equal(from.get("order").get("id"), ownerId)}</li>
     * </ul>
     *
     * @param from    the query source (root or join)
     * @param cb      the criteria builder
     * @param ownerId the identifier of the owning resource
     * @return a predicate that scopes the query to the given owner
     */
    protected abstract Predicate buildOwnerPredicate(From<?, ENTITY> from, CriteriaBuilder cb, OWNER_ID ownerId);

    /**
     * The owner-scoping predicate as a {@link JpaPredicate}, for composing with other predicates
     * (via {@link JpaPredicate#and}) when building custom owned queries.
     *
     * @param ownerId the identifier of the owning resource
     * @return {@link #buildOwnerPredicate} as a predicate
     */
    protected final JpaPredicate<ENTITY> ownerPredicate(OWNER_ID ownerId) {
        return (from, cb) -> buildOwnerPredicate(from, cb, ownerId);
    }

    /**
     * The predicate matching an entity by its identifier. Override for custom id-matching logic.
     *
     * @param id the identifier value to match
     * @return a predicate matching the identifier
     */
    protected JpaPredicate<ENTITY> buildIdPredicate(ID id) {
        return JpaPredicate.byId(entityManager.getMetamodel(), id);
    }

    /**
     * The full-text search and RSQL predicate from the configured {@link SearchQueryPredicateBuilder}.
     * Customize search behaviour by supplying a different builder to the constructor, not by
     * overriding; subclasses may call this to reuse it in custom queries.
     *
     * @param search normalized full-text search string, or {@code null}
     * @param query  RSQL query expression, or {@code null}
     * @return the search predicate
     */
    protected JpaPredicate<ENTITY> searchPredicate(@Nullable String search, @Nullable String query) {
        return searchQueryPredicateBuilder.bind(entityManager.getMetamodel(), search, query);
    }

    /**
     * Returns JPA query hints to apply to every query executed by this provider.
     *
     * <p>
     * The default implementation returns an empty map. Subclasses may override
     * to add hints such as cache control, fetch size, or query timeouts.
     * </p>
     *
     * @return a map of JPA query hints
     */
    protected Map<String, Object> getQueryHints() {
        return Map.of();
    }

    // ------------------------------------------------------------
    // PERSISTENCE / MUTATION-LOAD
    // ------------------------------------------------------------

    /**
     * Loads the real, managed entity to mutate for {@code update}/{@code delete}, scoped to the
     * owner — deliberately distinct from {@link #selection()}, which is only for {@code page}/
     * {@code find}. Honors the same {@link #predicateFilter()} and {@link #getQueryHints()} as reads.
     *
     * @param ownerId the identifier of the owning resource
     * @param id      the identifier of the entity to load
     * @return the managed entity
     * @throws NotFoundEntityException if no entity matches both identifiers
     */
    protected ENTITY loadForMutation(OWNER_ID ownerId, ID id) throws NotFoundEntityException {
        return JpaQueryExecutor.exec(
            entityManager,
            new JpaQueryHints<>(
                new EntityFindQuery<>(
                    entityClass,
                    filtered(ownerPredicate(ownerId).and(buildIdPredicate(id))),
                    NotFoundEntityException.supplier(entityClass, new OwnedId<>(ownerId, id))
                ),
                getQueryHints()
            )
        );
    }

    /**
     * Creates a new instance of the managed entity type using its default constructor.
     *
     * <p>Subclasses may override when entities require factory methods instead of reflection.</p>
     *
     * @return a new entity instance
     */
    protected ENTITY newEntity() {
        try {
            return entityClass.getConstructor().newInstance();
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate entity: " + entityClass.getName(), e);
        }
    }

    /**
     * Resolves the identifier of a just-persisted entity, via the persistence provider's own
     * metadata — no {@code getId()} contract required on {@code ENTITY}.
     *
     * @param entity the freshly persisted entity
     * @return the entity's identifier
     */
    @SuppressWarnings("unchecked")
    protected ID idOf(ENTITY entity) {
        return (ID) entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(entity);
    }

    /**
     * Persists a new entity via {@link EntityManager#persist}.
     *
     * @param ownerId the owner scope of the operation
     * @param entity  the entity to persist
     */
    protected ENTITY internalCreate(OWNER_ID ownerId, ENTITY entity) {
        entityManager.persist(entity);
        return entity;
    }

    /**
     * Merges an existing entity via {@link EntityManager#merge}.
     *
     * @param ownerId the owner scope of the operation
     * @param entity  the entity to merge
     */
    protected ENTITY internalUpdate(OWNER_ID ownerId, ENTITY entity) {
        return entityManager.merge(entity);
    }

    /**
     * Removes an entity via {@link EntityManager#remove}.
     *
     * @param ownerId the owner scope of the operation
     * @param entity  the entity to remove
     */
    protected void internalDelete(OWNER_ID ownerId, ENTITY entity) {
        entityManager.remove(entity);
    }

    /**
     * Executes the given function within a JPA transaction managed by the entity manager.
     */
    protected <T> T withTransaction(Supplier<T> function) {
        return JpaTransactionRunners.installed().run(entityManager, function);
    }

    // ------------------------------------------------------------
    // EXTENSION HOOKS
    // ------------------------------------------------------------

    /**
     * Hook executed after {@link #internalCreate(OWNER_ID, ENTITY)}, inside the same transaction, with the
     * owner scope, the input DTO and the persisted entity (its generated identifier is available).
     *
     * <p>Override to persist dependent entities that need the parent's identifier. This is provider
     * business logic, distinct from the cross-cutting {@link EntityCrudEvents#onAfterCreate}.</p>
     *
     * @param ownerId the owner scope of the operation
     * @param input   the input DTO of the create operation
     * @param created the freshly persisted entity
     */
    protected void afterCreate(OWNER_ID ownerId, INPUT input, ENTITY created) {
        // Subclasses may override
    }

    /**
     * Hook executed after {@link #internalUpdate(OWNER_ID, ENTITY)}, inside the same transaction, with the
     * owner scope, the input DTO and the persisted entity.
     *
     * <p>Override to reconcile dependent entities from the input DTO after the parent is updated.
     * This is provider business logic, distinct from the cross-cutting
     * {@link EntityCrudEvents#onAfterUpdate}.</p>
     *
     * @param ownerId the owner scope of the operation
     * @param input   the input DTO of the update operation
     * @param updated the freshly persisted entity
     */
    protected void afterUpdate(OWNER_ID ownerId, INPUT input, ENTITY updated) {
        // Subclasses may override
    }

    /**
     * Read-only variant: {@code create}, {@code update} and {@code delete} throw
     * {@link ReadOnlyException}, and there is no input to map.
     */
    public abstract static class ReadOnly<ENTITY, OWNER_ID, ID, PROJECTION, OUTPUT> extends JpaOwnedProjectedCrudProvider<ENTITY, OWNER_ID, ID, PROJECTION, Void, OUTPUT> implements ReadOnlyProvider {

        public ReadOnly(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder, Class<ENTITY> entityClass, Class<PROJECTION> projectionClass, EntityCrudEvents<ENTITY, ID, Void> events) {
            super(entityManager, searchQueryPredicateBuilder, entityClass, projectionClass, events);
        }

        public ReadOnly(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder, Class<ENTITY> entityClass, Class<PROJECTION> projectionClass) {
            super(entityManager, searchQueryPredicateBuilder, entityClass, projectionClass);
        }

        public ReadOnly(EntityManager entityManager, Class<ENTITY> entityClass, Class<PROJECTION> projectionClass) {
            super(entityManager, entityClass, projectionClass);
        }

        public ReadOnly(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder, EntityCrudEvents<ENTITY, ID, Void> events) {
            super(entityManager, searchQueryPredicateBuilder, events);
        }

        public ReadOnly(EntityManager entityManager, SearchQueryPredicateBuilder searchQueryPredicateBuilder) {
            super(entityManager, searchQueryPredicateBuilder);
        }

        public ReadOnly(EntityManager entityManager) {
            super(entityManager);
        }

        @Override
        protected final void mapInput(OWNER_ID ownerId, Void input, ENTITY entity, boolean isNew) {
            throw new ReadOnlyException(getClass());
        }
    }
}
