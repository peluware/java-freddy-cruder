package com.peluware.freddy.cruder.mongodb;

import com.mongodb.client.model.Filters;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * A {@link SearchQueryFilterBuilder} made of a {@link SearchFilterBuilder} and a {@link QueryFilterBuilder}:
 * the documents must match the search and satisfy the query. A part whose string is absent restricts nothing.
 *
 * <pre>{@code
 * SearchQueryFilterBuilder builder = new DefaultSearchQueryFilterBuilder(
 *     OmniSearchFilterAdapter.ofDefault(),
 *     OmniQueryFilterAdapter.ofDefault());
 * }</pre>
 */
public final class DefaultSearchQueryFilterBuilder implements SearchQueryFilterBuilder {

    private final SearchFilterBuilder searchBuilder;
    private final QueryFilterBuilder queryBuilder;

    /**
     * @param searchBuilder the builder of the free-text search
     * @param queryBuilder  the builder of the RSQL query
     */
    public DefaultSearchQueryFilterBuilder(SearchFilterBuilder searchBuilder, QueryFilterBuilder queryBuilder) {
        this.searchBuilder = searchBuilder;
        this.queryBuilder = queryBuilder;
    }

    /**
     * The builder backed by {@code omni-search-mongodb}, with no join propagations.
     *
     * @return a search-and-query filter builder with the omni-search search and query parts
     */
    public static DefaultSearchQueryFilterBuilder omni() {
        return new DefaultSearchQueryFilterBuilder(OmniSearchFilterAdapter.ofDefault(), OmniQueryFilterAdapter.ofDefault());
    }

    /**
     * The builder backed by {@code omni-search-mongodb}, whose search reaches the given nested properties.
     *
     * @param propagations nested properties to include in every search
     * @return a search-and-query filter builder with the omni-search search and query parts
     */
    public static DefaultSearchQueryFilterBuilder omni(Set<String> propagations) {
        return new DefaultSearchQueryFilterBuilder(OmniSearchFilterAdapter.ofDefault(propagations), OmniQueryFilterAdapter.ofDefault());
    }

    @Override
    public <E> Bson build(Class<E> documentClass, @Nullable String search, @Nullable String query) {
        if (search == null && query == null) {
            return new Document();
        }
        if (query == null) {
            return searchBuilder.build(documentClass, search);
        }
        if (search == null) {
            return queryBuilder.build(documentClass, query);
        }
        return Filters.and(searchBuilder.build(documentClass, search), queryBuilder.build(documentClass, query));
    }
}
