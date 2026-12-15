package com.peluware.freddy.cruder.jpa;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.metamodel.Metamodel;
import org.jspecify.annotations.Nullable;

/**
 * Builds the JPA {@link Predicate} of an RSQL query: the rows that satisfy its filter expression.
 *
 * <p>
 * Its counterpart for free-text searches is {@link SearchPredicateBuilder}; {@link DefaultSearchQueryPredicateBuilder}
 * joins both with an {@code AND}.
 * </p>
 *
 * @see OmniQueryPredicateAdapter
 */
@FunctionalInterface
public interface QueryPredicateBuilder {

    /**
     * Builds the predicate that matches the rows satisfying {@code query}.
     *
     * @param from      the query from of the entity being queried
     * @param cb        the criteria builder
     * @param metamodel the JPA metamodel, used to resolve entity attributes
     * @param query     RSQL filter expression
     * @param <E>       the entity type of the query from
     * @return a predicate to apply to the query, or {@code null} to leave it unrestricted
     */
    <E> @Nullable Predicate build(From<?, E> from, CriteriaBuilder cb, Metamodel metamodel, String query);
}
