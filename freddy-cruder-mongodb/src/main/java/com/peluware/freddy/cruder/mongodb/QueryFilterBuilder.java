package com.peluware.freddy.cruder.mongodb;

import org.bson.conversions.Bson;

/**
 * Builds the MongoDB {@link Bson} filter of an RSQL query: the documents that satisfy its filter expression.
 *
 * <p>
 * Its counterpart for free-text searches is {@link SearchFilterBuilder}; {@link DefaultSearchQueryFilterBuilder}
 * joins both with an {@code AND}.
 * </p>
 *
 * @see OmniQueryFilterAdapter
 */
@FunctionalInterface
public interface QueryFilterBuilder {

    /**
     * Builds the filter that matches the documents satisfying {@code query}.
     *
     * @param documentClass the document class being queried
     * @param query         RSQL filter expression
     * @param <E>           the document type
     * @return a filter to apply to the collection query; must not be {@code null}
     */
    <E> Bson build(Class<E> documentClass, String query);
}
