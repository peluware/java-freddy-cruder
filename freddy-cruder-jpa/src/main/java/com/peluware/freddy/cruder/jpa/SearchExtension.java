package com.peluware.freddy.cruder.jpa;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Improves the free-text search of a type of entity. Registered in an
 * {@link ExtensibleSearchPredicateBuilder}.
 *
 * <p>
 * {@link #predicate} and {@link #relevance} are called only when there is a search string. An
 * extension can add matches and order them; the RSQL query is built apart and restricts them all.
 * </p>
 *
 * @param <E> the entity class, superclass or interface this applies to
 */
public interface SearchExtension<E> {

    /**
     * @return the type this applies to, including its subtypes and implementations
     */
    Class<E> entityType();

    /**
     * The rows this extension matches for {@code search}. They are added to the ones the original
     * builder matches.
     *
     * @param from   the query root
     * @param cb     the criteria builder
     * @param search normalized full-text search string
     * @return the extension's own predicate, or {@code null} if it matches no rows of its own
     */
    @Nullable Predicate predicate(From<?, E> from, CriteriaBuilder cb, String search);

    /**
     * The order that puts the best matches first, used when the caller asked for no sort.
     *
     * @param from   the query root
     * @param cb     the criteria builder
     * @param search normalized full-text search string
     * @return the relevance order, empty to leave results in store order
     */
    default List<Order> relevance(From<?, E> from, CriteriaBuilder cb, String search) {
        return List.of();
    }
}
