package com.peluware.freddy.cruder;

import com.peluware.domain.Page;
import com.peluware.domain.Pagination;
import com.peluware.domain.Sort;
import com.peluware.freddy.cruder.utils.StringUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.peluware.freddy.cruder.utils.ReflectUtils;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Gatherers;
import java.util.stream.Stream;

/**
 * A high-level, framework-agnostic CRUD provider for entities that belong to a parent
 * (owner) resource, encapsulating the full lifecycle of owned entity persistence operations
 * while delegating the low-level storage logic to subclasses.
 *
 * <p>
 * This abstraction mirrors {@link EntityCrudProvider} in structure and philosophy, extending
 * it with an {@code OWNER_ID} context that is threaded through every operation. All
 * {@code internal*} methods receive the owner identifier so that subclasses can enforce
 * the ownership scope at the persistence layer (e.g. filtering by a foreign key, a tenant
 * column, or a composite key).
 * </p>
 *
 * <ul>
 *   <li>Standardized owned CRUD operations defined by {@link OwnedCrudProvider}</li>
 *   <li>Entity/DTO mapping hooks via {@link #mapInput(OWNER_ID, INPUT, ENTITY, boolean)} and {@link #mapOutput(OWNER_ID, ENTITY)}, and batch completion of the outputs via {@link #completeOutputs(OWNER_ID, List)}</li>
 *   <li>Automatic invocation of CRUD lifecycle event callbacks via {@link EntityCrudEvents}</li>
 *   <li>Pre- and post-operation hooks for cross-cutting concerns</li>
 *   <li>Optional transaction wrapping through {@link #withTransaction(Supplier)}</li>
 * </ul>
 *
 * <p>
 * Concrete implementations must supply the underlying persistence logic by implementing
 * the {@code internal*} methods such as {@link #internalFind(OWNER_ID, ID)},
 * {@link #internalCreate(OWNER_ID, ENTITY)}, and others.
 * </p>
 *
 * @param <ENTITY>   the domain entity type managed by this provider
 * @param <OWNER_ID> the identifier type of the owning (parent) resource
 * @param <ID>       the identifier type of the owned entity
 * @param <INPUT>    the input DTO type used for create/update operations
 * @param <OUTPUT>   the output representation (DTO, projection, view model, etc.)
 */
public abstract class OwnedEntityCrudProvider<ENTITY, OWNER_ID, ID, INPUT, OUTPUT> implements OwnedCrudProvider<OWNER_ID, ID, INPUT, OUTPUT>, OwnedListProvider<OWNER_ID, OUTPUT>, OwnedStreamProvider<OWNER_ID, OUTPUT> {

    protected final Class<ENTITY> entityClass;
    protected final EntityCrudEvents<ENTITY, ID, INPUT> events;

    /**
     * Creates a new owned CRUD provider for the given entity type.
     *
     * @param entityClass the entity class handled by this provider
     * @param events      the lifecycle events to trigger during CRUD operations
     */
    protected OwnedEntityCrudProvider(Class<ENTITY> entityClass, EntityCrudEvents<ENTITY, ID, INPUT> events) {
        this.entityClass = Objects.requireNonNull(entityClass, "Entity class must not be null");
        this.events = Objects.requireNonNull(events, "EntityCrudEvents must not be null");
    }

    protected OwnedEntityCrudProvider(Class<ENTITY> entityClass) {
        this(entityClass, EntityCrudEvents.getDefault());
    }

    /**
     * Creates a new owned CRUD provider by automatically resolving the managed entity type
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
     * class OrderCrud extends OwnedEntityCrudProvider<Order, Long, Long, OrderInput, OrderOutput> {
     * }
     * }</pre>
     *
     * <p>
     * In this case, the entity class ({@code Order.class}) is resolved automatically.
     * </p>
     *
     * @param events the CRUD lifecycle events handler
     */
    @SuppressWarnings("unchecked")
    protected OwnedEntityCrudProvider(EntityCrudEvents<ENTITY, ID, INPUT> events) {
        this.entityClass = (Class<ENTITY>) ReflectUtils.resolveGenericType(getClass(), OwnedEntityCrudProvider.class, 0);
        this.events = Objects.requireNonNull(events, "EntityCrudEvents must not be null");
    }

    /**
     * Creates a new owned CRUD provider using automatically resolved entity type
     * and default CRUD lifecycle events (no-op).
     */
    protected OwnedEntityCrudProvider() {
        this(EntityCrudEvents.getDefault());
    }

    // ------------------------------------------------------------
    // CRUD OPERATIONS (public API)
    // ------------------------------------------------------------

    /**
     * {@inheritDoc}
     *
     * <p>
     * Normalizes the search input, resolves the page within the owner's scope,
     * triggers lifecycle events, and maps entity results to output DTOs.
     * </p>
     */
    @Override
    public Page<OUTPUT> page(@NotNull OWNER_ID ownerId, @Nullable String search, @Nullable String query, Pagination pagination, Sort sort) throws NotFoundException {
        preProcess(CrudOperation.PAGE);

        var normalized = StringUtils.normalize(search);
        var page = internalPage(ownerId, normalized, query, pagination, sort);

        events.onPage(page);
        page.getContent().forEach(events::eachEntity);

        postProcess(CrudOperation.PAGE);

        var outputs = outputsOf(ownerId, page.getContent());
        return new Page<>(outputs, page.getPagination(), page.getSort(), page.getTotalElements());
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Normalizes the search input, retrieves every matching entity within the owner's scope,
     * triggers lifecycle events, and maps entity results to output DTOs.
     * </p>
     */
    @Override
    public List<OUTPUT> list(@NotNull OWNER_ID ownerId, @Nullable String search, @Nullable String query, Sort sort) {
        preProcess(CrudOperation.LIST);

        var normalized = StringUtils.normalize(search);
        var content = internalList(ownerId, normalized, query, sort);

        content.forEach(events::eachEntity);

        postProcess(CrudOperation.LIST);
        return outputsOf(ownerId, content);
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
     * and passed to {@link #completeOutputs(OWNER_ID, List)} as one batch.
     * </p>
     */
    @Override
    public Stream<OUTPUT> stream(@NotNull OWNER_ID ownerId, @Nullable String search, @Nullable String query, Sort sort) {
        preProcess(CrudOperation.STREAM);

        var normalized = StringUtils.normalize(search);
        return internalStream(ownerId, normalized, query, sort)
            .onClose(() -> postProcess(CrudOperation.STREAM))
            .peek(events::eachEntity)
            .gather(Gatherers.windowFixed(streamWindow()))
            .flatMap(window -> outputsOf(ownerId, window).stream());
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Retrieves the entity within the owner's scope, triggers lifecycle events,
     * and maps it to the output representation.
     * </p>
     */
    @Override
    public OUTPUT find(@NotNull OWNER_ID ownerId, @NotNull ID id) throws NotFoundException {
        preProcess(CrudOperation.FIND);

        var entity = internalFind(ownerId, id);

        events.onFind(entity);
        events.eachEntity(entity);

        postProcess(CrudOperation.FIND);
        return outputOf(ownerId, entity);
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Normalizes the search text, resolves the count within the owner's scope,
     * triggers events, and returns the total number of matching entities.
     * </p>
     */
    @Override
    public long count(@NotNull OWNER_ID ownerId, @Nullable String search, @Nullable String query) throws NotFoundException {
        preProcess(CrudOperation.COUNT);

        var normalized = StringUtils.normalize(search);
        var count = internalCount(ownerId, normalized, query);

        events.onCount(count);

        postProcess(CrudOperation.COUNT);
        return count;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Delegates to {@link #internalExists(OWNER_ID, ID)}, triggers lifecycle
     * events, and returns whether the entity exists within the owner's scope.
     * </p>
     */
    @Override
    public boolean exists(@NotNull OWNER_ID ownerId, @NotNull ID id) {
        preProcess(CrudOperation.EXISTS);

        var exists = internalExists(ownerId, id);

        events.onExists(exists, id);

        postProcess(CrudOperation.EXISTS);
        return exists;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Performs the full creation workflow within the owner's scope:
     * </p>
     * <ol>
     *   <li>Creates a new empty entity instance via {@link #newEntity()}</li>
     *   <li>Maps input DTO fields into the entity</li>
     *   <li>Applies "before create" lifecycle events</li>
     *   <li>Delegates persistence to {@link #internalCreate(OWNER_ID, ENTITY)}</li>
     *   <li>Runs the {@link #afterCreate(OWNER_ID, INPUT, ENTITY)} hook (dependent-entity persistence)</li>
     *   <li>Applies "after create" lifecycle events</li>
     *   <li>Maps entity to output DTO and completes it via {@link #completeOutputs(OWNER_ID, List)}</li>
     * </ol>
     */
    @Override
    public OUTPUT create(@NotNull OWNER_ID ownerId, @NotNull @Valid INPUT input) throws NotFoundException {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.CREATE);

        var result = withTransaction(() -> {
            var created = writeCreate(ownerId, input);
            return outputOf(ownerId, created);
        });

        postProcess(CrudOperation.CREATE);
        return result;
    }

    /**
     * The write half of {@link #create(Object, Object)}: the same workflow within the owner's
     * scope, with the same pre- and post-processing, hooks and events, returning the persisted
     * entity instead of mapping it to {@code OUTPUT}.
     *
     * <p>For subclass operations that keep working on the entity and build their response once, at
     * the end. Runs in the caller's transaction, or in its own if there is none.</p>
     *
     * @param ownerId the owner identifier
     * @param input   the input DTO
     * @return the persisted entity
     * @throws NotFoundException if the owner does not exist
     * @throws ReadOnlyException if the provider is read-only
     */
    protected ENTITY createEntity(OWNER_ID ownerId, INPUT input) throws NotFoundException {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.CREATE);

        var created = withTransaction(() -> writeCreate(ownerId, input));

        postProcess(CrudOperation.CREATE);
        return created;
    }

    private ENTITY writeCreate(OWNER_ID ownerId, INPUT input) {
        var entity = newEntity();

        mapInput(ownerId, input, entity, true);
        events.onBeforeCreate(input, entity);

        var created = internalCreate(ownerId, entity);
        afterCreate(ownerId, input, created);

        events.onAfterCreate(input, created);
        events.eachEntity(created);

        return created;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Performs the full update workflow within the owner's scope:
     * </p>
     * <ol>
     *   <li>Loads the existing entity scoped to the owner</li>
     *   <li>Maps updated DTO fields</li>
     *   <li>Triggers lifecycle events</li>
     *   <li>Delegates to {@link #internalUpdate(OWNER_ID, ENTITY)}</li>
     *   <li>Runs the {@link #afterUpdate(OWNER_ID, INPUT, ENTITY)} hook (dependent-entity reconciliation)</li>
     *   <li>Maps updated entity to output DTO and completes it via {@link #completeOutputs(OWNER_ID, List)}</li>
     * </ol>
     */
    @Override
    public OUTPUT update(@NotNull OWNER_ID ownerId, @NotNull ID id, @NotNull @Valid INPUT input) throws NotFoundException {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.UPDATE);

        var result = withTransaction(() -> {
            var updated = writeUpdate(ownerId, id, input);
            return outputOf(ownerId, updated);
        });

        postProcess(CrudOperation.UPDATE);
        return result;
    }

    /**
     * The write half of {@link #update(Object, Object, Object)}: the same workflow within the
     * owner's scope, with the same pre- and post-processing, hooks and events, returning the updated
     * entity instead of mapping it to {@code OUTPUT}. Runs in the caller's transaction, or in its
     * own if there is none.
     *
     * @param ownerId the owner identifier
     * @param id      the identifier of the entity to update
     * @param input   the input DTO
     * @return the updated entity
     * @throws NotFoundException if the owner or the entity does not exist
     * @throws ReadOnlyException if the provider is read-only
     */
    protected ENTITY updateEntity(OWNER_ID ownerId, ID id, INPUT input) throws NotFoundException {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.UPDATE);

        var updated = withTransaction(() -> writeUpdate(ownerId, id, input));

        postProcess(CrudOperation.UPDATE);
        return updated;
    }

    private ENTITY writeUpdate(OWNER_ID ownerId, ID id, INPUT input) {
        var entity = internalFind(ownerId, id);

        mapInput(ownerId, input, entity, false);
        events.onBeforeUpdate(input, entity);

        var updated = internalUpdate(ownerId, entity);
        afterUpdate(ownerId, input, updated);

        events.onAfterUpdate(input, updated);
        events.eachEntity(updated);

        return updated;
    }

    /**
     * {@inheritDoc}
     *
     * <p>
     * Performs deletion within the owner's scope:
     * </p>
     * <ol>
     *   <li>Finds the entity scoped to the owner</li>
     *   <li>Triggers "before delete" event</li>
     *   <li>Delegates deletion to {@link #internalDelete(OWNER_ID, ENTITY)}</li>
     *   <li>Triggers "after delete" event</li>
     * </ol>
     */
    @Override
    public void delete(@NotNull OWNER_ID ownerId, @NotNull ID id) throws NotFoundException {
        ReadOnlyProvider.rejectWrite(this);
        preProcess(CrudOperation.DELETE);

        withTransaction(() -> {
            var entity = internalFind(ownerId, id);

            events.onBeforeDelete(entity);

            internalDelete(ownerId, entity);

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
    protected abstract void mapInput(OWNER_ID ownerId, INPUT input, ENTITY entity, boolean isNew);

    /**
     * Converts an entity into its output DTO representation.
     *
     * @param entity the entity to convert
     * @return the mapped output DTO
     */
    protected abstract OUTPUT mapOutput(OWNER_ID ownerId, ENTITY entity);

    /**
     * Completes a batch of outputs already mapped by {@link #mapOutput(OWNER_ID, ENTITY)}, before
     * they are returned, given the owner they were read under. Every output passes through here —
     * the page, the list, the single output of {@code find}, {@code create} and {@code update}, and
     * each window of {@code stream}. Does nothing by default.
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
     * How many entities {@link #stream} reads before mapping them and passing them, as one batch,
     * to {@link #completeOutputs(OWNER_ID, List)}. Every entity of a window is read before any of
     * them is mapped.
     *
     * @return the window size, positive; 1 by default, which maps and completes each entity as it is read
     */
    protected int streamWindow() {
        return 1;
    }

    private List<OUTPUT> outputsOf(OWNER_ID ownerId, List<ENTITY> entities) {
        var outputs = entities.stream().map(entity -> mapOutput(ownerId, entity)).toList();
        completeOutputs(ownerId, outputs);
        return outputs;
    }

    private OUTPUT outputOf(OWNER_ID ownerId, ENTITY entity) {
        var output = mapOutput(ownerId, entity);
        completeOutputs(ownerId, List.of(output));
        return output;
    }

    // ------------------------------------------------------------
    // ABSTRACT PERSISTENCE CONTRACTS
    // ------------------------------------------------------------

    /**
     * Retrieves an entity by its identifier within the owner's scope.
     *
     * <p>
     * Implementations must filter by both {@code ownerId} and {@code id} to ensure
     * the entity actually belongs to the given owner.
     * </p>
     *
     * @param ownerId the identifier of the owning resource
     * @param id      the identifier of the entity
     * @return the found entity
     * @throws NotFoundException if no entity matches both identifiers
     */
    protected abstract ENTITY internalFind(OWNER_ID ownerId, ID id) throws NotFoundException;

    /**
     * Retrieves a page of entities belonging to the given owner.
     *
     * @param ownerId    the identifier of the owning resource
     * @param search     normalized search string
     * @param query      processed query expression
     * @param pagination pagination settings
     * @param sort       sorting configuration
     * @return a page of matching entities
     */
    protected abstract Page<ENTITY> internalPage(OWNER_ID ownerId, @Nullable String search, @Nullable String query, Pagination pagination, Sort sort);

    /**
     * Retrieves every entity belonging to the given owner.
     *
     * @param ownerId the identifier of the owning resource
     * @param search  normalized search string
     * @param query   processed query expression
     * @param sort    sorting configuration
     * @return every matching entity
     */
    protected abstract List<ENTITY> internalList(OWNER_ID ownerId, @Nullable String search, @Nullable String query, Sort sort);

    /**
     * Every entity belonging to the given owner, lazily.
     *
     * <p>A store that can read entities one at a time (a JPA cursor, a Mongo cursor) should do so
     * without collecting them into a {@link List} first; one that cannot may stream the result of
     * {@link #internalList}.</p>
     *
     * @param ownerId the identifier of the owning resource
     * @param search  normalized search string
     * @param query   processed query expression
     * @param sort    sorting configuration
     * @return every matching entity belonging to the owner, lazily
     */
    protected abstract Stream<ENTITY> internalStream(OWNER_ID ownerId, @Nullable String search, @Nullable String query, Sort sort);

    /**
     * Counts entities belonging to the given owner matching optional filters.
     *
     * @param ownerId the identifier of the owning resource
     * @param search  normalized search string
     * @param query   processed query expression
     * @return total count of matching entities
     */
    protected abstract long internalCount(OWNER_ID ownerId, @Nullable String search, @Nullable String query);

    /**
     * Checks whether an entity with the given identifier exists within the owner's scope.
     *
     * @param ownerId the identifier of the owning resource
     * @param id      the identifier of the entity
     * @return {@code true} if the entity exists and belongs to the owner
     */
    protected abstract boolean internalExists(OWNER_ID ownerId, ID id);

    /**
     * Persists a new entity under the given owner.
     *
     * @param ownerId the identifier of the owning resource
     * @param entity  the entity to persist
     * @return the persisted entity
     */
    protected abstract ENTITY internalCreate(OWNER_ID ownerId, ENTITY entity);

    /**
     * Persists changes to an existing entity within the owner's scope.
     *
     * @param ownerId the identifier of the owning resource
     * @param entity  the entity with updated state
     * @return the updated entity
     */
    protected abstract ENTITY internalUpdate(OWNER_ID ownerId, ENTITY entity);

    /**
     * Removes an entity within the owner's scope.
     *
     * @param ownerId the identifier of the owning resource
     * @param entity  the entity to remove
     */
    protected abstract void internalDelete(OWNER_ID ownerId, ENTITY entity);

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
     * Hook executed after {@link #internalCreate(OWNER_ID, ENTITY)}, inside the same transaction,
     * with the owner scope, the input DTO and the persisted entity (its generated identifier is
     * available).
     *
     * <p>
     * Override to persist dependent entities that need the parent's identifier — a graph the store
     * has no direct relationship for. This is provider business logic, distinct from the
     * cross-cutting {@link EntityCrudEvents#onAfterCreate}.
     * </p>
     *
     * @param ownerId the owner scope of the operation
     * @param input   the input DTO of the create operation
     * @param created the freshly persisted entity
     */
    protected void afterCreate(OWNER_ID ownerId, INPUT input, ENTITY created) {
        // Subclasses may override
    }

    /**
     * Hook executed after {@link #internalUpdate(OWNER_ID, ENTITY)}, inside the same transaction,
     * with the owner scope, the input DTO and the persisted entity.
     *
     * <p>
     * Override to reconcile dependent entities from the input DTO after the parent is updated.
     * This is provider business logic, distinct from the cross-cutting
     * {@link EntityCrudEvents#onAfterUpdate}.
     * </p>
     *
     * @param ownerId the owner scope of the operation
     * @param input   the input DTO of the update operation
     * @param updated the freshly persisted entity
     */
    protected void afterUpdate(OWNER_ID ownerId, INPUT input, ENTITY updated) {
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
    public abstract static class ReadOnly<ENTITY, OWNER_ID, ID, OUTPUT> extends OwnedEntityCrudProvider<ENTITY, OWNER_ID, ID, Void, OUTPUT> implements ReadOnlyProvider {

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
        protected final void mapInput(OWNER_ID ownerId, Void input, ENTITY entity, boolean isNew) {
            throw new ReadOnlyException(getClass());
        }
    }
}