package com.peluware.freddy.cruder;

import com.peluware.domain.Page;
import com.peluware.domain.Pagination;
import com.peluware.domain.Sort;
import com.peluware.freddy.cruder.utils.ReflectUtils;
import com.peluware.freddy.cruder.utils.StringUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Gatherers;
import java.util.stream.Stream;

/**
 * A high-level, framework-agnostic CRUD provider that encapsulates the full lifecycle of
 * entity persistence operations (create, read, update, delete) while delegating the
 * low-level storage logic to subclasses.
 *
 * <p>
 * This abstraction provides a unified workflow with:
 * </p>
 *
 * <ul>
 *   <li>Standardized CRUD operations defined by {@link CrudProvider}</li>
 *   <li>Entity/DTO mapping hooks via {@link #mapInput(INPUT, ENTITY, boolean)} and {@link #mapOutput(ENTITY)}, and batch completion of the outputs via {@link #completeOutputs(List)}</li>
 *   <li>Automatic invocation of CRUD lifecycle event callbacks via {@link EntityCrudEvents}</li>
 *   <li>Pre- and post-operation hooks for cross-cutting concerns</li>
 *   <li>Optional transaction wrapping through {@link #withTransaction(Supplier)}</li>
 * </ul>
 *
 * <p>
 * Concrete implementations must supply the underlying persistence logic (e.g., JPA, JDBC,
 * MongoDB, in-memory storage) by implementing the {@code internal*} methods such as
 * {@link #internalFind(ID)}, {@link #internalCreate(ENTITY)}, and others.
 * </p>
 *
 * <p>
 * This class is not tied to any specific storage technology and can be used in
 * hexagonal/clean architectures, domain-driven designs, or layered architectures.
 * </p>
 *
 * @param <ENTITY> the domain entity type managed by this provider
 * @param <ID>     the identifier type of the entity
 * @param <INPUT>  the input DTO type used for create/update operations
 * @param <OUTPUT> the output representation (DTO, projection, view model, etc.)
 */
public abstract class EntityCrudProvider<ENTITY, ID, INPUT, OUTPUT> implements CrudProvider<ID, INPUT, OUTPUT>, ListProvider<OUTPUT>, StreamProvider<OUTPUT> {

    protected final Class<ENTITY> entityClass;
    protected final EntityCrudEvents<ENTITY, ID, INPUT> events;

    /**
     * Creates a new CRUD provider for the given entity type using custom CRUD lifecycle events.
     *
     * @param entityClass the entity class handled by this provider
     * @param events      the CRUD lifecycle events handler
     */
    protected EntityCrudProvider(Class<ENTITY> entityClass, EntityCrudEvents<ENTITY, ID, INPUT> events) {
        this.entityClass = Objects.requireNonNull(entityClass, "Entity class must not be null");
        this.events = Objects.requireNonNull(events, "Event class must not be null");
    }


    /**
     * Creates a new CRUD provider for the given entity type using default CRUD lifecycle events (no-op).
     *
     * @param entityClass the entity class handled by this provider
     */
    protected EntityCrudProvider(Class<ENTITY> entityClass) {
        this(entityClass, EntityCrudEvents.getDefault());
    }


    /**
     * Creates a new CRUD provider by automatically resolving the managed entity type
     * from the generic type hierarchy using reflection.
     *
     * <p>
     * This constructor supports indirect inheritance and generic type propagation,
     * allowing subclasses to omit explicitly passing the entity class.
     * </p>
     *
     * <p>
     * Example:
     * </p>
     *
     * <pre>{@code
     * class UserCrud extends EntityCrudProvider<User, Long, UserInput, UserOutput> {
     * }
     * }</pre>
     *
     * <p>
     * In this case, the entity class ({@code User.class}) is resolved automatically.
     * </p>
     *
     * @param events the CRUD lifecycle events handler
     */
    @SuppressWarnings("unchecked")
    protected EntityCrudProvider(EntityCrudEvents<ENTITY, ID, INPUT> events) {
        this.entityClass = (Class<ENTITY>) ReflectUtils.resolveGenericType(getClass(), EntityCrudProvider.class, 0);
        this.events = Objects.requireNonNull(events, "Event class must not be null");
    }

    /**
     * Creates a new CRUD provider using automatically resolved entity type
     * and default CRUD lifecycle events (no-op).
     */
    protected EntityCrudProvider() {
        this(EntityCrudEvents.getDefault());
    }

    // ------------------------------------------------------------
    // CRUD OPERATIONS (public API)
    // ------------------------------------------------------------

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation normalizes search input, resolves the correct page retrieval strategy
     * (simple paging or search mode), triggers lifecycle events, and maps entity results to
     * output DTOs.
     * </p>
     */
    @Override
    public Page<OUTPUT> page(@Nullable String search, @Nullable String query, Pagination pagination, Sort sort) {
        preProcess(CrudOperation.PAGE);

        var normalized = StringUtils.normalize(search);
        var page = internalPage(normalized, query, pagination, sort);

        events.onPage(page);
        page.getContent().forEach(events::eachEntity);

        postProcess(CrudOperation.PAGE);

        var outputs = outputsOf(page.getContent());
        return new Page<>(outputs, page.getPagination(), page.getSort(), page.getTotalElements());
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation normalizes search input, retrieves every matching entity, triggers
     * lifecycle events, and maps entity results to output DTOs.
     * </p>
     */
    @Override
    public List<OUTPUT> list(@Nullable String search, @Nullable String query, Sort sort) {
        preProcess(CrudOperation.LIST);

        var normalized = StringUtils.normalize(search);
        var content = internalList(normalized, query, sort);

        content.forEach(events::eachEntity);

        postProcess(CrudOperation.LIST);
        return outputsOf(content);
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation normalizes search input and delegates to {@link #internalStream},
     * firing lifecycle events and mapping each entity to its output DTO lazily, as the returned
     * stream is consumed. {@link #postProcess} runs when the returned stream is closed, not when
     * this method returns — close it before whatever transaction guards this call ends.
     * </p>
     *
     * <p>
     * Entities are read {@link #streamWindow()} at a time: each window is read whole, then mapped
     * and passed to {@link #completeOutputs(List)} as one batch.
     * </p>
     */
    @Override
    public Stream<OUTPUT> stream(@Nullable String search, @Nullable String query, Sort sort) {
        preProcess(CrudOperation.STREAM);

        var normalized = StringUtils.normalize(search);
        return internalStream(normalized, query, sort)
            .onClose(() -> postProcess(CrudOperation.STREAM))
            .peek(events::eachEntity)
            .gather(Gatherers.windowFixed(streamWindow()))
            .flatMap(window -> outputsOf(window).stream());
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation retrieves the entity, triggers lifecycle events, and maps it
     * to the output representation.
     * </p>
     */
    @Override
    public OUTPUT find(@NotNull ID id) throws NotFoundEntityException {
        preProcess(CrudOperation.FIND);

        var entity = internalFind(id);

        events.onFind(entity);
        events.eachEntity(entity);

        postProcess(CrudOperation.FIND);
        return outputOf(entity);
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation normalizes the search text, resolves the appropriate count strategy,
     * triggers events, and returns the total number of matching entities.
     * </p>
     */
    @Override
    public long count(@Nullable String search, @Nullable String query) {
        preProcess(CrudOperation.COUNT);

        var normalized = StringUtils.normalize(search);
        var count = internalCount(normalized, query);

        events.onCount(count);

        postProcess(CrudOperation.COUNT);
        return count;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation delegates to {@link #internalExists(ID)}, triggers lifecycle
     * events, and returns whether the entity exists.
     * </p>
     */
    @Override
    public boolean exists(@NotNull ID id) {
        preProcess(CrudOperation.EXISTS);

        var exists = internalExists(id);

        events.onExists(exists, id);

        postProcess(CrudOperation.EXISTS);
        return exists;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation performs the full creation workflow:
     * </p>
     * <ol>
     *   <li>Creates a new empty entity instance via {@link #newEntity()}</li>
     *   <li>Maps input DTO fields into the entity</li>
     *   <li>Applies "before create" lifecycle events</li>
     *   <li>Delegates persistence to {@link #internalCreate(ENTITY)}</li>
     *   <li>Runs the {@link #afterCreate(INPUT, ENTITY)} hook (dependent-entity persistence)</li>
     *   <li>Applies "after create" lifecycle events</li>
     *   <li>Maps entity to output DTO and completes it via {@link #completeOutputs(List)}</li>
     * </ol>
     */
    @Override
    public OUTPUT create(@NotNull @Valid INPUT input) {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.CREATE);

        var result = withTransaction(() -> {
            var created = writeCreate(input);
            return outputOf(created);
        });

        postProcess(CrudOperation.CREATE);
        return result;
    }

    /**
     * The write half of {@link #create(Object)}: the same workflow, with the same pre- and
     * post-processing, hooks and events, returning the persisted entity instead of mapping it to
     * {@code OUTPUT}.
     *
     * <p>For subclass operations that keep working on the entity — create and then register, issue
     * or post it — and build their response once, at the end. Runs in the caller's transaction, or
     * in its own if there is none.</p>
     *
     * @param input the input DTO
     * @return the persisted entity
     * @throws ReadOnlyException if the provider is read-only
     */
    protected ENTITY createEntity(INPUT input) {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.CREATE);

        var created = withTransaction(() -> writeCreate(input));

        postProcess(CrudOperation.CREATE);
        return created;
    }

    private ENTITY writeCreate(INPUT input) {
        var entity = newEntity();

        mapInput(input, entity, true);
        events.onBeforeCreate(input, entity);

        var created = internalCreate(entity);
        afterCreate(input, created);

        events.onAfterCreate(input, created);
        events.eachEntity(created);

        return created;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation performs the full update workflow:
     * </p>
     * <ol>
     *   <li>Loads the existing entity</li>
     *   <li>Maps updated DTO fields</li>
     *   <li>Triggers lifecycle events</li>
     *   <li>Delegates to {@link #internalUpdate(ENTITY)}</li>
     *   <li>Runs the {@link #afterUpdate(INPUT, ENTITY)} hook (dependent-entity reconciliation)</li>
     *   <li>Maps updated entity to output DTO and completes it via {@link #completeOutputs(List)}</li>
     * </ol>
     */
    @Override
    public OUTPUT update(@NotNull ID id, @NotNull @Valid INPUT input) throws NotFoundEntityException {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.UPDATE);

        var result = withTransaction(() -> {
            var updated = writeUpdate(id, input);
            return outputOf(updated);
        });

        postProcess(CrudOperation.UPDATE);
        return result;
    }

    /**
     * The write half of {@link #update(Object, Object)}: the same workflow, with the same pre- and
     * post-processing, hooks and events, returning the updated entity instead of mapping it to
     * {@code OUTPUT}. Runs in the caller's transaction, or in its own if there is none.
     *
     * @param id    the identifier of the entity to update
     * @param input the input DTO
     * @return the updated entity
     * @throws NotFoundEntityException if no entity matches the given identifier
     * @throws ReadOnlyException       if the provider is read-only
     */
    protected ENTITY updateEntity(ID id, INPUT input) throws NotFoundEntityException {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.UPDATE);

        var updated = withTransaction(() -> writeUpdate(id, input));

        postProcess(CrudOperation.UPDATE);
        return updated;
    }

    private ENTITY writeUpdate(ID id, INPUT input) {
        var entity = internalFind(id);

        mapInput(input, entity, false);
        events.onBeforeUpdate(input, entity);

        var updated = internalUpdate(entity);
        afterUpdate(input, updated);

        events.onAfterUpdate(input, updated);
        events.eachEntity(updated);

        return updated;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * This implementation:
     * </p>
     * <ol>
     *   <li>Finds the entity</li>
     *   <li>Triggers "before delete" event</li>
     *   <li>Delegates deletion to {@link #internalDelete(ENTITY)}</li>
     *   <li>Triggers "after delete" event</li>
     * </ol>
     */
    @Override
    public void delete(@NotNull ID id) throws NotFoundEntityException {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.DELETE);

        withTransaction(() -> {
            var entity = internalFind(id);

            events.onBeforeDelete(entity);

            internalDelete(entity);

            events.onAfterDelete(entity);
            return Void.class;
        });

        postProcess(CrudOperation.DELETE);
    }

// ------------------------------------------------------------
// ABSTRACT MAPPING CONTRACTS
// ------------------------------------------------------------

    /**
     * Maps the contents of the input DTO into the given entity instance.
     *
     * @param input  the input DTO
     * @param entity the entity to populate
     * @param isNew  whether this is a creation (true) or update (false)
     */
    protected abstract void mapInput(INPUT input, ENTITY entity, boolean isNew);

    /**
     * Converts an entity into its output DTO representation.
     *
     * @param entity the entity to convert
     * @return the mapped output DTO
     */
    protected abstract OUTPUT mapOutput(ENTITY entity);

    /**
     * Completes a batch of outputs already mapped by {@link #mapOutput(ENTITY)}, before they are
     * returned. Every output passes through here — the page, the list, the single output of
     * {@code find}, {@code create} and {@code update}, and each window of {@code stream}. Does nothing by default.
     *
     * <p>Override it to fill in, on each output, what one query can serve for the whole batch, such
     * as a balance per row read from another table. The list cannot be modified: outputs are
     * completed in place.</p>
     *
     * @param outputs the mapped outputs, in the order they were read
     */
    protected void completeOutputs(List<OUTPUT> outputs) {
    }

    /**
     * How many entities {@link #stream} reads before mapping them and passing them, as one batch,
     * to {@link #completeOutputs(List)}. Every entity of a window is read before any of them is
     * mapped.
     *
     * @return the window size, positive; 1 by default, which maps and completes each entity as it is read
     */
    protected int streamWindow() {
        return 1;
    }

    private List<OUTPUT> outputsOf(List<ENTITY> entities) {
        var outputs = entities.stream().map(this::mapOutput).toList();
        completeOutputs(outputs);
        return outputs;
    }

    private OUTPUT outputOf(ENTITY entity) {
        var output = mapOutput(entity);
        completeOutputs(List.of(output));
        return output;
    }

// ------------------------------------------------------------
// ABSTRACT PERSISTENCE CONTRACTS
// ------------------------------------------------------------

    protected abstract ENTITY internalFind(ID id) throws NotFoundEntityException;

    protected abstract Page<ENTITY> internalPage(@Nullable String search, @Nullable String query, Pagination pagination, Sort sort);

    protected abstract List<ENTITY> internalList(@Nullable String search, @Nullable String query, Sort sort);

    /**
     * Every matching entity, lazily.
     *
     * <p>A store that can read entities one at a time (a JPA cursor, a Mongo cursor) should do so
     * without collecting them into a {@link List} first; one that cannot may stream the result of
     * {@link #internalList}.</p>
     *
     * @param search normalized search string
     * @param query  processed query expression
     * @param sort   sorting configuration
     * @return every matching entity, lazily
     */
    protected abstract Stream<ENTITY> internalStream(@Nullable String search, @Nullable String query, Sort sort);

    protected abstract long internalCount(@Nullable String search, @Nullable String query);

    protected abstract boolean internalExists(ID id);

    protected abstract ENTITY internalCreate(ENTITY entity);

    protected abstract ENTITY internalUpdate(ENTITY entity);

    protected abstract void internalDelete(ENTITY entity);

// ------------------------------------------------------------
// EXTENSION HOOKS
// ------------------------------------------------------------

    /**
     * Hook executed before a CRUD operation begins.
     *
     * <p>
     * Subclasses may override to add validation, logging, permission checks,
     * or other cross-cutting concerns.
     * </p>
     *
     * @param operation the operation being executed
     */
    protected void preProcess(CrudOperation operation) {
        // Subclasses may override
    }

    /**
     * Hook executed after a CRUD operation completes.
     *
     * @param operation the completed CRUD operation
     */
    protected void postProcess(CrudOperation operation) {
        // Subclasses may override
    }

    /**
     * Hook executed after {@link #internalCreate(ENTITY)}, inside the same transaction, with the
     * input DTO and the persisted entity (its generated identifier is available).
     *
     * <p>
     * Override to persist dependent entities that need the parent's identifier — a graph the store
     * has no direct relationship for. This is provider business logic, distinct from the
     * cross-cutting {@link EntityCrudEvents#onAfterCreate}.
     * </p>
     *
     * @param input   the input DTO of the create operation
     * @param created the freshly persisted entity
     */
    protected void afterCreate(INPUT input, ENTITY created) {
        // Subclasses may override
    }

    /**
     * Hook executed after {@link #internalUpdate(ENTITY)}, inside the same transaction, with the
     * input DTO and the persisted entity.
     *
     * <p>
     * Override to reconcile dependent entities from the input DTO after the parent is updated.
     * This is provider business logic, distinct from the cross-cutting
     * {@link EntityCrudEvents#onAfterUpdate}.
     * </p>
     *
     * @param input   the input DTO of the update operation
     * @param updated the freshly persisted entity
     */
    protected void afterUpdate(INPUT input, ENTITY updated) {
        // Subclasses may override
    }

// ------------------------------------------------------------
// UTILITIES
// ------------------------------------------------------------

    /**
     * Creates a new instance of the managed entity type using its default constructor.
     *
     * <p>
     * Subclasses may override when entities require factory methods instead of reflection.
     * </p>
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
     * Wraps a function in a transaction context.
     *
     * <p>
     * Default implementation executes the function directly, but subclasses may
     * override to begin/commit/rollback an actual transactional boundary (e.g., JPA,
     * Spring, Hibernate, Quarkus, JDBC).
     * </p>
     *
     * @param function the function to execute
     * @param <T>      the return type
     * @return the function result
     */
    protected <T> T withTransaction(Supplier<T> function) {
        return function.get();
    }

    /**
     * Read-only variant: {@code create}, {@code update} and {@code delete} throw
     * {@link ReadOnlyException}, and there is no input to map.
     */
    public abstract static class ReadOnly<ENTITY, ID, OUTPUT> extends EntityCrudProvider<ENTITY, ID, Void, OUTPUT> implements ReadOnlyProvider {

        protected ReadOnly(Class<ENTITY> entityClass, EntityCrudEvents<ENTITY, ID, Void> events) {
            super(entityClass, events);
        }

        protected ReadOnly(Class<ENTITY> entityClass) {
            super(entityClass);
        }

        protected ReadOnly(EntityCrudEvents<ENTITY, ID, Void> events) {
            super(events);
        }

        protected ReadOnly() {
            super();
        }

        @Override
        protected final void mapInput(Void input, ENTITY entity, boolean isNew) {
            throw new ReadOnlyException(getClass());
        }
    }
}
