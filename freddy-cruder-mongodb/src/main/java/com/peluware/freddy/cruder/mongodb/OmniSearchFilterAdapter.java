package com.peluware.freddy.cruder.mongodb;

import com.peluware.omnisearch.mongodb.DefaultMongoSearchFilterBuilder;
import com.peluware.omnisearch.mongodb.MongoSearchFilterBuilder;
import org.bson.conversions.Bson;

import java.util.Set;

/**
 * Adapter that bridges {@link MongoSearchFilterBuilder} (from {@code omni-search-mongodb})
 * to the {@link SearchFilterBuilder} interface defined in {@code freddy-cruder-mongodb}.
 *
 * <p>To include join propagations in every search, pass them at construction time:</p>
 *
 * <pre>{@code
 * SearchFilterBuilder builder = OmniSearchFilterAdapter.ofDefault(Set.of("tags"));
 * }</pre>
 *
 * @see SearchFilterBuilder
 * @see MongoSearchFilterBuilder
 */
public final class OmniSearchFilterAdapter implements SearchFilterBuilder {

    private final MongoSearchFilterBuilder delegate;
    private final Set<String> propagations;

    /**
     * @param delegate     the filter builder to delegate to
     * @param propagations nested properties to include in every search
     */
    public OmniSearchFilterAdapter(MongoSearchFilterBuilder delegate, Set<String> propagations) {
        this.delegate = delegate;
        this.propagations = propagations;
    }

    /**
     * @param delegate the filter builder to delegate to
     */
    public OmniSearchFilterAdapter(MongoSearchFilterBuilder delegate) {
        this(delegate, Set.of());
    }

    /**
     * @param propagations nested properties to include in every search
     * @return a {@link SearchFilterBuilder} backed by {@code omni-search-mongodb}
     */
    public static OmniSearchFilterAdapter ofDefault(Set<String> propagations) {
        return new OmniSearchFilterAdapter(new DefaultMongoSearchFilterBuilder(), propagations);
    }

    /**
     * @return a {@link SearchFilterBuilder} backed by {@code omni-search-mongodb}, with no propagations
     */
    public static OmniSearchFilterAdapter ofDefault() {
        return new OmniSearchFilterAdapter(new DefaultMongoSearchFilterBuilder());
    }

    @Override
    public <E> Bson build(Class<E> documentClass, String search) {
        return delegate.buildSearchFilter(documentClass, search, propagations);
    }
}
