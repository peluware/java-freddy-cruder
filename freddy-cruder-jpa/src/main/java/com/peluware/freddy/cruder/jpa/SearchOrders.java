package com.peluware.freddy.cruder.jpa;

import com.peluware.domain.Sort;
import com.peluware.freddy.cruder.jpa.query.JpaOrder;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;

/**
 * Chooses the order of a search: the caller's {@link Sort} when there is one, otherwise the
 * relevance order of the {@link SearchQueryPredicateBuilder}.
 */
final class SearchOrders {

    private SearchOrders() {
    }

    /**
     * The order to apply. A relevance order is always followed by the id, so that rows with the same
     * relevance keep a stable position between pages.
     */
    static <E> JpaOrder<E> of(SearchQueryPredicateBuilder builder, @Nullable String search, Sort sort) {
        if (search == null || sort.isSorted()) {
            return JpaOrder.by(sort);
        }

        JpaOrder<E> relevance = builder.relevance(search);

        return (from, cb, metamodel) -> {
            var orders = relevance.orders(from, cb, metamodel);
            if (orders.isEmpty()) {
                return orders;
            }
            var stable = new ArrayList<>(orders);
            stable.add(cb.asc(from.get(JpaUtils.getIdFieldName(metamodel, from.getJavaType()))));
            return stable;
        };
    }
}
