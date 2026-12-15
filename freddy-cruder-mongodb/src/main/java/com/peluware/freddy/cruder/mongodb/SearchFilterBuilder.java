package com.peluware.freddy.cruder.mongodb;

import org.bson.conversions.Bson;

/**
 * Builds the MongoDB {@link Bson} filter of a free-text search: the documents that match the text.
 *
 * <p>
 * Its counterpart for RSQL filters is {@link QueryFilterBuilder}; {@link DefaultSearchQueryFilterBuilder}
 * joins both with an {@code AND}.
 * </p>
 *
 * @see OmniSearchFilterAdapter
 */
@FunctionalInterface
public interface SearchFilterBuilder {

    /**
     * Builds the filter that matches the documents containing {@code search}.
     *
     * @param documentClass the document class being queried
     * @param search        normalized full-text search string, not blank
     * @param <E>           the document type
     * @return a filter to apply to the collection query; must not be {@code null}
     */
    <E> Bson build(Class<E> documentClass, String search);
}
