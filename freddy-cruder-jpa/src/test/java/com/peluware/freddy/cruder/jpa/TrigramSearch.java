package com.peluware.freddy.cruder.jpa;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.metamodel.SingularAttribute;

import java.util.List;

/**
 * Búsqueda por parecido de letras sobre un atributo de texto, sin distinguir tildes ni mayúsculas.
 *
 * <p>
 * Agrega las filas cuya {@code word_similarity} con el término es de al menos {@value #MIN_SIMILARITY}.
 * Ordena primero las que empiezan con el término, después las que tienen una palabra que empieza con él
 * y al final el resto; dentro de cada grupo, de la más parecida a la menos. Necesita las extensiones
 * {@code pg_trgm} y {@code unaccent} de PostgreSQL.
 * </p>
 *
 * @param <E> el tipo de entidad
 */
class TrigramSearch<E> implements SearchExtension<E> {

    private static final double MIN_SIMILARITY = 0.5;

    private static final char ESCAPE = '\\';

    private final Class<E> entityType;
    private final SingularAttribute<? super E, String> attribute;

    TrigramSearch(Class<E> entityType, SingularAttribute<? super E, String> attribute) {
        this.entityType = entityType;
        this.attribute = attribute;
    }

    @Override
    public Class<E> entityType() {
        return entityType;
    }

    @Override
    public Predicate predicate(From<?, E> from, CriteriaBuilder cb, String search) {
        return cb.greaterThanOrEqualTo(similarity(from, cb, search), MIN_SIMILARITY);
    }

    @Override
    public List<Order> relevance(From<?, E> from, CriteriaBuilder cb, String search) {
        var text = plain(cb, from.get(attribute));
        var term = escape(search);

        var rank = cb.<Integer>selectCase()
            .when(cb.like(text, plain(cb, cb.literal(term + "%")), ESCAPE), 0)
            .when(cb.like(text, plain(cb, cb.literal("% " + term + "%")), ESCAPE), 1)
            .otherwise(2);

        return List.of(cb.asc(rank), cb.desc(similarity(from, cb, search)), cb.asc(text));
    }

    private Expression<Double> similarity(From<?, E> from, CriteriaBuilder cb, String search) {
        return cb.function("word_similarity", Double.class, plain(cb, cb.literal(search)), plain(cb, from.get(attribute)));
    }

    /** El texto en minúsculas y sin tildes. */
    private static Expression<String> plain(CriteriaBuilder cb, Expression<String> text) {
        return cb.function("unaccent", String.class, cb.lower(text));
    }

    private static String escape(String term) {
        return term
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_");
    }
}
