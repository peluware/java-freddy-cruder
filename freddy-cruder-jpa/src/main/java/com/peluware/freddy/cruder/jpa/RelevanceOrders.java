package com.peluware.freddy.cruder.jpa;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.metamodel.SingularAttribute;

import java.util.List;
import java.util.Locale;

/**
 * Ready-made relevance orders for {@link SearchExtension#relevance}.
 */
public final class RelevanceOrders {

    private static final char ESCAPE = '\\';

    private RelevanceOrders() {
    }

    /**
     * Rows whose {@code attribute} starts with {@code search} come first, then rows where a later word
     * starts with it, then the rest. Case is ignored; each group is ordered by the attribute.
     */
    public static <E> List<Order> startingWith(From<?, E> from, CriteriaBuilder cb, String search, SingularAttribute<? super E, String> attribute) {
        var value = cb.lower(from.get(attribute));
        var term = escape(search.toLowerCase(Locale.ROOT));

        var rank = cb.<Integer>selectCase()
            .when(cb.like(value, term + "%", ESCAPE), 0)
            .when(cb.like(value, "% " + term + "%", ESCAPE), 1)
            .otherwise(2);

        return List.of(cb.asc(rank), cb.asc(value));
    }

    private static String escape(String term) {
        return term
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_");
    }
}
