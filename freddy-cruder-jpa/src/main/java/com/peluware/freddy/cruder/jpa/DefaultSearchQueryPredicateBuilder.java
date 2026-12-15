package com.peluware.freddy.cruder.jpa;

import com.peluware.freddy.cruder.jpa.query.JpaOrder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.metamodel.Metamodel;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * A {@link SearchQueryPredicateBuilder} made of a {@link SearchPredicateBuilder} and a
 * {@link QueryPredicateBuilder}: the rows must match the search and satisfy the query. A part
 * whose string is absent restricts nothing.
 *
 * <pre>{@code
 * SearchQueryPredicateBuilder builder = DefaultSearchQueryPredicateBuilder.omni()
 *     .extendedWith(new ProductSearch());
 * }</pre>
 */
public final class DefaultSearchQueryPredicateBuilder implements SearchQueryPredicateBuilder {

    private final SearchPredicateBuilder searchBuilder;
    private final QueryPredicateBuilder queryBuilder;

    /**
     * @param searchBuilder the builder of the free-text search
     * @param queryBuilder  the builder of the RSQL query
     */
    public DefaultSearchQueryPredicateBuilder(SearchPredicateBuilder searchBuilder, QueryPredicateBuilder queryBuilder) {
        this.searchBuilder = searchBuilder;
        this.queryBuilder = queryBuilder;
    }

    /**
     * The builder backed by {@code omni-search-jpa}, with no join propagations.
     *
     * @return a search-and-query predicate builder with the omni-search search and query parts
     */
    public static DefaultSearchQueryPredicateBuilder omni() {
        return new DefaultSearchQueryPredicateBuilder(OmniSearchPredicateAdapter.ofDefault(), OmniQueryPredicateAdapter.ofDefault());
    }

    /**
     * The builder backed by {@code omni-search-jpa}, whose search reaches the given associations.
     *
     * @param propagations join associations to include in every search
     * @return a search-and-query predicate builder with the omni-search search and query parts
     */
    public static DefaultSearchQueryPredicateBuilder omni(Set<String> propagations) {
        return new DefaultSearchQueryPredicateBuilder(OmniSearchPredicateAdapter.ofDefault(propagations), OmniQueryPredicateAdapter.ofDefault());
    }

    /**
     * This builder with its search improved by the given extensions.
     *
     * @param extensions the extensions, at most one per {@link SearchExtension#entityType()}
     * @return a search-and-query predicate builder whose search is an {@link ExtensibleSearchPredicateBuilder}
     * @throws IllegalArgumentException if two extensions declare the same type
     */
    public DefaultSearchQueryPredicateBuilder extendedWith(SearchExtension<?>... extensions) {
        return new DefaultSearchQueryPredicateBuilder(
            new ExtensibleSearchPredicateBuilder(searchBuilder, List.of(extensions)),
            queryBuilder
        );
    }

    @Override
    public <E> @Nullable Predicate build(From<?, E> from, CriteriaBuilder cb, Metamodel metamodel, @Nullable String search, @Nullable String query) {
        var searchPredicate = search == null ? null : searchBuilder.build(from, cb, metamodel, search);
        var queryPredicate = query == null ? null : queryBuilder.build(from, cb, metamodel, query);

        if (searchPredicate == null) {
            return queryPredicate;
        }
        return queryPredicate == null ? searchPredicate : cb.and(searchPredicate, queryPredicate);
    }

    @Override
    public <E> JpaOrder<E> relevance(String search) {
        return searchBuilder.relevance(search);
    }
}
