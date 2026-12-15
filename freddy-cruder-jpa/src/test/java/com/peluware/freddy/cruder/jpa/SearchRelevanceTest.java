package com.peluware.freddy.cruder.jpa;

import com.peluware.domain.Order;
import com.peluware.domain.Pagination;
import com.peluware.domain.Sort;
import com.peluware.freddy.cruder.jpa.fixtures.Category;
import com.peluware.freddy.cruder.jpa.fixtures.LegacyCode;
import com.peluware.freddy.cruder.jpa.fixtures.Product;
import com.peluware.freddy.cruder.jpa.fixtures.Region;
import com.peluware.freddy.cruder.jpa.fixtures.Tag;
import com.peluware.freddy.cruder.jpa.query.JpaSelection;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.metamodel.SingularAttribute;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Orden por relevancia de una búsqueda y extensiones de búsqueda por tipo, contra Postgres. */
@Testcontainers
class SearchRelevanceTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:15");

    static SessionFactory sessionFactory;

    @BeforeAll
    static void bootstrap() {
        sessionFactory = new Configuration()
            .addAnnotatedClass(Product.class)
            .addAnnotatedClass(Category.class)
            .addAnnotatedClass(Tag.class)
            .addAnnotatedClass(LegacyCode.class)
            .addAnnotatedClass(Region.class)
            .addAnnotatedClass(Base.class)
            .addAnnotatedClass(Item.class)
            .setProperty("jakarta.persistence.jdbc.url", POSTGRES.getJdbcUrl())
            .setProperty("jakarta.persistence.jdbc.user", POSTGRES.getUsername())
            .setProperty("jakarta.persistence.jdbc.password", POSTGRES.getPassword())
            .setProperty("hibernate.hbm2ddl.auto", "create-drop")
            .buildSessionFactory();

        sessionFactory.inTransaction(session -> {
            var names = List.of("TAPA VASO 10", "VASO 7", "NOVOVASOS", "VASO 5", "PLATO", "VASO 7", "FRASCO");
            for (var i = 0; i < names.size(); i++) {
                var product = new Product();
                product.id = i + 1L;
                product.name = names.get(i);
                product.active = product.id != 4L;
                session.persist(product);
            }
            var item = new Item();
            item.id = 1L;
            item.name = "VASO";
            session.persist(item);
        });
    }

    @AfterAll
    static void shutdown() {
        if (sessionFactory != null) {
            sessionFactory.close();
        }
    }

    @Test
    @DisplayName("sin orden pedido salen primero los que empiezan con el término, con el id como desempate")
    void ranksByRelevanceWhenNoSortIsAsked() {
        try (var entityManager = sessionFactory.createEntityManager()) {
            var page = products(entityManager).page("vaso", null, Pagination.of(0, 10), Sort.unsorted());

            assertEquals(List.of(4L, 2L, 6L, 1L, 3L), page.getContent());
            assertEquals(5, page.getTotalElements());
        }
    }

    @Test
    @DisplayName("las páginas no repiten ni saltan filas")
    void pagesKeepTheRelevanceOrder() {
        try (var entityManager = sessionFactory.createEntityManager()) {
            var products = products(entityManager);
            var ids = new ArrayList<Long>();
            for (var page = 0; page < 3; page++) {
                ids.addAll(products.page("vaso", null, Pagination.of(page, 2), Sort.unsorted()).getContent());
            }

            assertEquals(List.of(4L, 2L, 6L, 1L, 3L), ids);
        }
    }

    @Test
    @DisplayName("list, stream y el provider proyectado usan el mismo orden")
    void everyReadUsesTheSameOrder() {
        try (var entityManager = sessionFactory.createEntityManager()) {
            var expected = List.of(4L, 2L, 6L, 1L, 3L);

            assertEquals(expected, products(entityManager).list("vaso", null, Sort.unsorted()));
            try (var stream = products(entityManager).stream("vaso", null, Sort.unsorted())) {
                assertEquals(expected, stream.toList());
            }
            var projected = new Projected(entityManager, builder(new ProductSearch(name())));
            assertEquals(expected, projected.page("vaso", null, Pagination.of(0, 10), Sort.unsorted()).getContent());
        }
    }

    @Test
    @DisplayName("el orden del usuario manda sobre la relevancia")
    void theAskedSortWins() {
        try (var entityManager = sessionFactory.createEntityManager()) {
            var ids = products(entityManager).list("vaso", null, Sort.by("id", Order.Direction.DESC));

            assertEquals(List.of(6L, 4L, 3L, 2L, 1L), ids);
        }
    }

    @Test
    @DisplayName("una extensión agrega resultados sin saltarse el filtro RSQL")
    void anExtensionWidensTheSearchButNotTheFilter() {
        var withFlasks = new ProductSearch(name()) {
            @Override
            public Predicate predicate(From<?, Product> from, CriteriaBuilder cb, String search) {
                return cb.equal(from.get("name"), "FRASCO");
            }
        };

        try (var entityManager = sessionFactory.createEntityManager()) {
            var ids = new Ids(entityManager, builder(withFlasks)).list("vaso", "active==true", Sort.unsorted());

            assertEquals(List.of(2L, 6L, 1L, 7L, 3L), ids);
        }
    }

    @Test
    @DisplayName("sin extensión que aplique queda la búsqueda base")
    void entitiesWithoutExtensionUseTheBaseSearch() {
        try (var entityManager = sessionFactory.createEntityManager()) {
            var ids = new Ids(entityManager, builder()).list("vaso", null, Sort.by("id", Order.Direction.ASC));

            assertEquals(List.of(1L, 2L, 3L, 4L, 6L), ids);
        }
    }

    @Test
    @DisplayName("gana la extensión del tipo más específico, heredada de superclases e interfaces")
    void theMostSpecificExtensionApplies() {
        assertEquals("Marked", appliedToItem(Marked.class));
        assertEquals("Base", appliedToItem(Marked.class, Base.class));
        assertEquals("Item", appliedToItem(Marked.class, Base.class, Item.class));
        assertEquals("Item", appliedToItem(Ranked.class, Item.class));
    }

    @Test
    @DisplayName("dos tipos sin relación entre sí son ambiguos")
    void unrelatedTypesAreAmbiguous() {
        assertThrows(IllegalStateException.class, () -> appliedToItem(Marked.class, Ranked.class));
        assertThrows(IllegalStateException.class, () -> appliedToItem(Base.class, Ranked.class));
    }

    @Test
    @DisplayName("la ambigüedad no queda guardada: falla en cada búsqueda")
    void ambiguityIsNotCached() {
        var builder = searchBuilder(List.of(probe(Marked.class, new ArrayList<>()), probe(Ranked.class, new ArrayList<>())));

        try (var entityManager = sessionFactory.createEntityManager()) {
            for (var attempt = 0; attempt < 2; attempt++) {
                assertThrows(IllegalStateException.class, () -> new Items(entityManager, builder).list("vaso", null, Sort.unsorted()));
            }
        }
    }

    @Test
    @DisplayName("varios hilos comparten la misma resolución de la extensión")
    void concurrentSearchesResolveTheSameExtension() throws Exception {
        var applied = Collections.synchronizedList(new ArrayList<String>());
        var builder = searchBuilder(List.of(probe(Marked.class, applied), probe(Base.class, applied)));

        var threads = 8;
        var searches = 10;
        var failures = new AtomicInteger();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(threads)) {
            for (var thread = 0; thread < threads; thread++) {
                executor.submit(() -> {
                    try (var entityManager = sessionFactory.createEntityManager()) {
                        start.await();
                        for (var search = 0; search < searches; search++) {
                            new Items(entityManager, builder).list("vaso", null, Sort.unsorted());
                        }
                    } catch (Exception e) {
                        failures.incrementAndGet();
                    }
                });
            }
            start.countDown();
        }

        assertEquals(0, failures.get());
        assertEquals(threads * searches, applied.size());
        assertEquals(List.of("Base"), applied.stream().distinct().toList());
    }

    @Test
    @DisplayName("dos extensiones para el mismo tipo fallan al construir")
    void twoExtensionsForOneTypeAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> builder(new ProductSearch(name()), new ProductSearch(name())));
    }

    private static String appliedToItem(Class<?>... types) {
        var applied = new ArrayList<String>();
        var extensions = new ArrayList<SearchExtension<?>>();
        for (var type : types) {
            extensions.add(probe(type, applied));
        }
        var builder = searchBuilder(extensions);

        try (var entityManager = sessionFactory.createEntityManager()) {
            new Items(entityManager, builder).list("vaso", null, Sort.unsorted());
        }
        return applied.getLast();
    }

    private static <E> SearchExtension<E> probe(Class<E> type, List<String> applied) {
        return new SearchExtension<>() {
            @Override
            public Class<E> entityType() {
                return type;
            }

            @Override
            public @Nullable Predicate predicate(From<?, E> from, CriteriaBuilder cb, String search) {
                return null;
            }

            @Override
            public List<jakarta.persistence.criteria.Order> relevance(From<?, E> from, CriteriaBuilder cb, String search) {
                applied.add(type.getSimpleName());
                return List.of(cb.asc(from.get("name")));
            }
        };
    }

    private static SingularAttribute<? super Product, String> name() {
        return sessionFactory.getMetamodel().entity(Product.class).getSingularAttribute("name", String.class);
    }

    private static SearchQueryPredicateBuilder builder(SearchExtension<?>... extensions) {
        return searchBuilder(List.of(extensions));
    }

    private static SearchQueryPredicateBuilder searchBuilder(List<SearchExtension<?>> extensions) {
        return new DefaultSearchQueryPredicateBuilder(
            new ExtensibleSearchPredicateBuilder(OmniSearchPredicateAdapter.ofDefault(), extensions),
            OmniQueryPredicateAdapter.ofDefault()
        );
    }

    private static Ids products(EntityManager entityManager) {
        return new Ids(entityManager, builder(new ProductSearch(name())));
    }

    static class ProductSearch implements SearchExtension<Product> {

        private final SingularAttribute<? super Product, String> name;

        ProductSearch(SingularAttribute<? super Product, String> name) {
            this.name = name;
        }

        @Override
        public Class<Product> entityType() {
            return Product.class;
        }

        @Override
        public @Nullable Predicate predicate(From<?, Product> from, CriteriaBuilder cb, String search) {
            return null;
        }

        @Override
        public List<jakarta.persistence.criteria.Order> relevance(From<?, Product> from, CriteriaBuilder cb, String search) {
            return RelevanceOrders.startingWith(from, cb, search, name);
        }
    }

    static class Ids extends JpaCrudProvider.ReadOnly<Product, Long, Long> {

        Ids(EntityManager entityManager, SearchQueryPredicateBuilder builder) {
            super(entityManager, builder, Product.class);
        }

        @Override
        protected Long mapOutput(Product product) {
            return product.id;
        }
    }

    static class Projected extends JpaProjectedCrudProvider.ReadOnly<Product, Long, Product, Long> {

        Projected(EntityManager entityManager, SearchQueryPredicateBuilder builder) {
            super(entityManager, builder, Product.class, Product.class);
        }

        @Override
        protected JpaSelection<Product, Product> selection() {
            return JpaSelection.self();
        }

        @Override
        protected Long mapOutput(Product product) {
            return product.id;
        }
    }

    static class Items extends JpaCrudProvider.ReadOnly<Item, Long, Long> {

        Items(EntityManager entityManager, SearchQueryPredicateBuilder builder) {
            super(entityManager, builder, Item.class);
        }

        @Override
        protected Long mapOutput(Item item) {
            return item.id;
        }
    }

    interface Marked {
    }

    interface Ranked {
    }

    @MappedSuperclass
    static class Base implements Marked {

        @Id
        Long id;

        String name;
    }

    @Entity(name = "Item")
    static class Item extends Base implements Ranked {
    }
}
