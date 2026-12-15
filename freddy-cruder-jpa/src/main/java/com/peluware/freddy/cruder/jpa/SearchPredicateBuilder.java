package com.peluware.freddy.cruder.jpa;

import com.peluware.freddy.cruder.jpa.query.JpaOrder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.metamodel.Metamodel;
import org.jspecify.annotations.Nullable;

/**
 * Builds the JPA {@link Predicate} of a free-text search: the rows that match the text, and the order
 * that puts the best matches first.
 *
 * <p>
 * Its counterpart for RSQL filters is {@link QueryPredicateBuilder}; {@link DefaultSearchQueryPredicateBuilder}
 * joins both with an {@code AND}.
 * </p>
 *
 * @see OmniSearchPredicateAdapter
 * @see ExtensibleSearchPredicateBuilder
 */
@FunctionalInterface
public interface SearchPredicateBuilder {

    /**
     * Builds the predicate that matches the rows containing {@code search}.
     *
     * @param from      the query from of the entity being queried
     * @param cb        the criteria builder
     * @param metamodel the JPA metamodel, used to resolve entity attributes
     * @param search    normalized full-text search string, not blank
     * @param <E>       the entity type of the query from
     * @return a predicate to apply to the query, or {@code null} to leave it unrestricted
     */
    <E> @Nullable Predicate build(From<?, E> from, CriteriaBuilder cb, Metamodel metamodel, String search);

    /**
     * The order that puts the best matches of {@code search} first. Providers apply it only when the
     * caller asked for no sort of its own.
     *
     * <p>The default has no opinion, leaving results in store order.</p>
     *
     * @param search normalized full-text search string
     * @param <E>    the entity type of the query root
     * @return the relevance order, unsorted when there is none
     */
    default <E> JpaOrder<E> relevance(String search) {
        return JpaOrder.unsorted();
    }
}
