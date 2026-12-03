package com.peluware.freddy.cruder.jpa;

import com.peluware.domain.Order;
import com.peluware.domain.Sort;
import com.peluware.freddy.cruder.jpa.fixtures.Category;
import com.peluware.freddy.cruder.jpa.fixtures.LegacyCode;
import com.peluware.freddy.cruder.jpa.fixtures.Product;
import com.peluware.freddy.cruder.jpa.fixtures.Region;
import com.peluware.freddy.cruder.jpa.fixtures.Tag;
import com.peluware.freddy.cruder.jpa.query.JpaSelection;
import jakarta.persistence.EntityManager;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifica qué lotes recibe {@link JpaProjectedCrudProvider#completeOutputs} en cada lectura. */
@Testcontainers
class JpaProjectedCrudProviderCompleteOutputsTest {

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
            .setProperty("jakarta.persistence.jdbc.url", POSTGRES.getJdbcUrl())
            .setProperty("jakarta.persistence.jdbc.user", POSTGRES.getUsername())
            .setProperty("jakarta.persistence.jdbc.password", POSTGRES.getPassword())
            .setProperty("hibernate.hbm2ddl.auto", "create-drop")
            .buildSessionFactory();

        sessionFactory.inTransaction(session -> {
            var names = List.of("a", "b", "c", "d", "e");
            for (var i = 0; i < names.size(); i++) {
                var product = new Product();
                product.id = i + 1L;
                product.name = names.get(i);
                session.persist(product);
            }
        });
    }

    @AfterAll
    static void shutdown() {
        if (sessionFactory != null) {
            sessionFactory.close();
        }
    }

    @Test
    @DisplayName("stream completa ventana por ventana, sin perder ni reordenar filas")
    void streamCompletesEachWindow() {
        try (var entityManager = sessionFactory.createEntityManager()) {
            var provider = new Names(entityManager);

            try (var stream = provider.stream(null, null, Sort.by("id", Order.Direction.ASC))) {
                assertEquals(List.of("a", "b", "c", "d", "e"), stream.toList());
            }
            assertEquals(List.of(List.of("a", "b"), List.of("c", "d"), List.of("e")), provider.batches);
        }
    }

    @Test
    @DisplayName("find completa su única salida")
    void findCompletesItsOutput() {
        try (var entityManager = sessionFactory.createEntityManager()) {
            var provider = new Names(entityManager);

            provider.find(3L);
            assertEquals(List.of(List.of("c")), provider.batches);
        }
    }

    /** Lee el nombre de cada producto y anota cada lote que recibe al completar. */
    static class Names extends JpaProjectedCrudProvider.ReadOnly<Product, Long, Product, String> {

        final List<List<String>> batches = new ArrayList<>();

        Names(EntityManager entityManager) {
            super(entityManager, Product.class, Product.class);
        }

        @Override
        protected JpaSelection<Product, Product> selection() {
            return JpaSelection.self();
        }

        @Override
        protected String mapOutput(Product product) {
            return product.name;
        }

        @Override
        protected void completeOutputs(List<String> outputs) {
            batches.add(outputs);
        }

        @Override
        protected int streamWindow() {
            return 2;
        }
    }
}
