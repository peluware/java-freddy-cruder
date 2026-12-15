package com.peluware.freddy.cruder.jpa;

import com.peluware.omnisearch.jpa.DefaultJpaQueryPredicateBuilder;
import com.peluware.omnisearch.jpa.JpaQueryPredicateBuilder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.metamodel.Metamodel;

/**
 * Adapter that bridges {@link JpaQueryPredicateBuilder} (from {@code omni-search-jpa})
 * to the {@link QueryPredicateBuilder} interface defined in {@code freddy-cruder-jpa}.
 *
 * @see QueryPredicateBuilder
 * @see JpaQueryPredicateBuilder
 */
public final class OmniQueryPredicateAdapter implements QueryPredicateBuilder {

    private final JpaQueryPredicateBuilder delegate;

    /**
     * Creates an adapter wrapping the given {@link JpaQueryPredicateBuilder}.
     *
     * @param delegate the predicate builder to delegate to
     */
    public OmniQueryPredicateAdapter(JpaQueryPredicateBuilder delegate) {
        this.delegate = delegate;
    }

    /**
     * Returns an adapter wrapping a {@link DefaultJpaQueryPredicateBuilder}.
     *
     * @return a {@link QueryPredicateBuilder} backed by {@code omni-search-jpa}
     */
    public static OmniQueryPredicateAdapter ofDefault() {
        return new OmniQueryPredicateAdapter(new DefaultJpaQueryPredicateBuilder());
    }

    @Override
    public <E> Predicate build(From<?, E> from, CriteriaBuilder cb, Metamodel metamodel, String query) {
        return delegate.buildQueryPredicate(from, query, cb, metamodel);
    }
}
