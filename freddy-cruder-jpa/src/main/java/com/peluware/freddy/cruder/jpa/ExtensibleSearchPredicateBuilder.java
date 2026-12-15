package com.peluware.freddy.cruder.jpa;

import com.peluware.freddy.cruder.jpa.query.JpaOrder;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.metamodel.Metamodel;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * An original {@link SearchPredicateBuilder} that {@link SearchExtension}s improve for particular
 * types. Entities no extension applies to are searched by the original builder alone.
 *
 * <p>
 * Extensions are inherited, and only the most specific one applies: the one for the entity class
 * itself, otherwise the one for its closest superclass or interface. Two that are not subtypes of
 * each other, such as those of two unrelated interfaces, are an error.
 * </p>
 *
 * <p>
 * The extension of each entity class is resolved once and reused; the builder is safe for concurrent use.
 * </p>
 *
 * <pre>{@code
 * SearchPredicateBuilder builder = new ExtensibleSearchPredicateBuilder(
 *     OmniSearchPredicateAdapter.ofDefault(),
 *     new ProductSearch());
 * }</pre>
 */
public final class ExtensibleSearchPredicateBuilder implements SearchPredicateBuilder {

    private final SearchPredicateBuilder original;
    private final Map<Class<?>, SearchExtension<?>> extensions;
    private final ClassValue<Optional<SearchExtension<?>>> resolved = new ClassValue<>() {
        @Override
        protected Optional<SearchExtension<?>> computeValue(Class<?> entityClass) {
            return Optional.ofNullable(resolve(entityClass));
        }
    };

    /**
     * @param original  the builder that provides the search predicate
     * @param extension the only extension
     */
    public ExtensibleSearchPredicateBuilder(SearchPredicateBuilder original, SearchExtension<?> extension) {
        this(original, List.of(extension));
    }

    /**
     * @param original   the builder that provides the search predicate
     * @param extensions the extensions, at most one per {@link SearchExtension#entityType()}
     * @throws IllegalArgumentException if two extensions declare the same type
     */
    public ExtensibleSearchPredicateBuilder(SearchPredicateBuilder original, Collection<? extends SearchExtension<?>> extensions) {
        var byType = new HashMap<Class<?>, SearchExtension<?>>();
        for (var extension : extensions) {
            if (byType.put(extension.entityType(), extension) != null) {
                throw new IllegalArgumentException("More than one SearchExtension for " + extension.entityType().getName());
            }
        }
        this.original = original;
        this.extensions = Map.copyOf(byType);
    }

    @Override
    public <E> @Nullable Predicate build(From<?, E> from, CriteriaBuilder cb, Metamodel metamodel, String search) {
        SearchExtension<E> extension = extensionFor(from.getJavaType());
        var matches = original.build(from, cb, metamodel, search);
        if (extension == null) {
            return matches;
        }

        var extended = extension.predicate(from, cb, search);
        if (extended == null) {
            return matches;
        }
        return matches == null ? extended : cb.or(matches, extended);
    }

    @Override
    public <E> JpaOrder<E> relevance(String search) {
        return (from, cb, metamodel) -> {
            SearchExtension<E> extension = extensionFor(from.getJavaType());
            return extension == null
                ? original.<E>relevance(search).orders(from, cb, metamodel)
                : extension.relevance(from, cb, search);
        };
    }

    @SuppressWarnings("unchecked")
    private <E> @Nullable SearchExtension<E> extensionFor(Class<?> entityClass) {
        return (SearchExtension<E>) resolved.get(entityClass).orElse(null);
    }

    private @Nullable SearchExtension<?> resolve(Class<?> entityClass) {
        var applicable = extensions.keySet().stream()
            .filter(type -> type.isAssignableFrom(entityClass))
            .toList();
        var mostSpecific = applicable.stream()
            .filter(type -> applicable.stream().noneMatch(other -> other != type && type.isAssignableFrom(other)))
            .toList();

        if (mostSpecific.size() > 1) {
            throw new IllegalStateException("Ambiguous SearchExtension for " + entityClass.getName() + ": " + mostSpecific);
        }
        return mostSpecific.isEmpty() ? null : extensions.get(mostSpecific.getFirst());
    }
}
