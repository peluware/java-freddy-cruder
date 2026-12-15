package com.peluware.freddy.cruder.jpa;

import com.peluware.omnisearch.jpa.DefaultJpaSearchPredicateBuilder;
import com.peluware.omnisearch.jpa.JpaSearchPredicateBuilder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.metamodel.Metamodel;

import java.util.Set;

/**
 * Adapter that bridges {@link JpaSearchPredicateBuilder} (from {@code omni-search-jpa})
 * to the {@link SearchPredicateBuilder} interface defined in {@code freddy-cruder-jpa}.
 *
 * <p>
 * To include join propagations in every search, pass them at construction time:
 * </p>
 *
 * <pre>{@code
 * SearchPredicateBuilder builder = OmniSearchPredicateAdapter.ofDefault(Set.of("tags", "category"));
 * }</pre>
 *
 * @see SearchPredicateBuilder
 * @see JpaSearchPredicateBuilder
 */
public final class OmniSearchPredicateAdapter implements SearchPredicateBuilder {

    private final JpaSearchPredicateBuilder delegate;
    private final Set<String> propagations;

    /**
     * Creates an adapter wrapping the given {@link JpaSearchPredicateBuilder}
     * with the specified join propagations applied to every search.
     *
     * @param delegate     the predicate builder to delegate to
     * @param propagations join associations to include in every search
     */
    public OmniSearchPredicateAdapter(JpaSearchPredicateBuilder delegate, Set<String> propagations) {
        this.delegate = delegate;
        this.propagations = propagations;
    }

    /**
     * Creates an adapter wrapping the given {@link JpaSearchPredicateBuilder} with no join propagations.
     *
     * @param delegate the predicate builder to delegate to
     */
    public OmniSearchPredicateAdapter(JpaSearchPredicateBuilder delegate) {
        this(delegate, Set.of());
    }

    /**
     * Returns an adapter wrapping a {@link DefaultJpaSearchPredicateBuilder}
     * with the specified join propagations applied to every search.
     *
     * @param propagations join associations to include in every search
     * @return a {@link SearchPredicateBuilder} backed by {@code omni-search-jpa}
     */
    public static OmniSearchPredicateAdapter ofDefault(Set<String> propagations) {
        return new OmniSearchPredicateAdapter(new DefaultJpaSearchPredicateBuilder(), propagations);
    }

    /**
     * Returns an adapter wrapping a {@link DefaultJpaSearchPredicateBuilder} with no join propagations.
     *
     * @return a {@link SearchPredicateBuilder} backed by {@code omni-search-jpa}
     */
    public static OmniSearchPredicateAdapter ofDefault() {
        return new OmniSearchPredicateAdapter(new DefaultJpaSearchPredicateBuilder());
    }

    @Override
    public <E> Predicate build(From<?, E> from, CriteriaBuilder cb, Metamodel metamodel, String search) {
        return delegate.buildSearchPredicate(from, search, propagations, cb, metamodel);
    }
}
