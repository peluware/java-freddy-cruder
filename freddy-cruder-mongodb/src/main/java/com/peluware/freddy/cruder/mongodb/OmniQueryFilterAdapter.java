package com.peluware.freddy.cruder.mongodb;

import com.peluware.omnisearch.mongodb.DefaultMongoQueryFilterBuilder;
import com.peluware.omnisearch.mongodb.MongoQueryFilterBuilder;
import org.bson.conversions.Bson;

/**
 * Adapter that bridges {@link MongoQueryFilterBuilder} (from {@code omni-search-mongodb})
 * to the {@link QueryFilterBuilder} interface defined in {@code freddy-cruder-mongodb}.
 *
 * @see QueryFilterBuilder
 * @see MongoQueryFilterBuilder
 */
public final class OmniQueryFilterAdapter implements QueryFilterBuilder {

    private final MongoQueryFilterBuilder delegate;

    /**
     * @param delegate the filter builder to delegate to
     */
    public OmniQueryFilterAdapter(MongoQueryFilterBuilder delegate) {
        this.delegate = delegate;
    }

    /**
     * @return a {@link QueryFilterBuilder} backed by {@code omni-search-mongodb}
     */
    public static OmniQueryFilterAdapter ofDefault() {
        return new OmniQueryFilterAdapter(new DefaultMongoQueryFilterBuilder());
    }

    @Override
    public <E> Bson build(Class<E> documentClass, String query) {
        return delegate.buildQueryFilter(documentClass, query);
    }
}
