package com.peluware.freddy.cruder.jpa;

import com.peluware.domain.Sort;
import com.peluware.freddy.cruder.jpa.fixtures.Category;
import com.peluware.freddy.cruder.jpa.fixtures.LegacyCode;
import com.peluware.freddy.cruder.jpa.fixtures.Product;
import com.peluware.freddy.cruder.jpa.fixtures.Region;
import com.peluware.freddy.cruder.jpa.fixtures.Tag;
import jakarta.persistence.EntityManager;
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

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Búsqueda por parecido de letras (pg_trgm y unaccent) sobre nombres de producto, contra Postgres. */
@Testcontainers
class TrigramSearchTest {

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
            session.createNativeMutationQuery("CREATE EXTENSION IF NOT EXISTS pg_trgm").executeUpdate();
            session.createNativeMutationQuery("CREATE EXTENSION IF NOT EXISTS unaccent").executeUpdate();

            var names = List.of(
                "TAPA VASO",
                "NOVOVASOS",
                "VASOS PLASTICOS",
                "VASO DESECHABLE 10",
                "PASO DE CEBRA",
                "CARRO DE CARGA",
                "TARRO DE MIEL",
                "ARROZ SUPER EXTRA",
                "ARROZ INTEGRAL",
                "CAFÉ MOLIDO",
                "CAFE SOLUBLE",
                "GASEOSA 50% DESCUENTO",
                "O'BRIEN SODA",
                "PLATO HONDO"
            );
            for (var i = 0; i < names.size(); i++) {
                var product = new Product();
                product.id = i + 1L;
                product.name = names.get(i);
                product.active = !product.name.equals("ARROZ INTEGRAL");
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
    @DisplayName("empiezan con el término primero, luego una palabra que empieza con él, y al final el resto")
    void ranksByPrefixThenWordThenContains() {
        assertEquals(
            List.of("VASO DESECHABLE 10", "VASOS PLASTICOS", "TAPA VASO", "NOVOVASOS"),
            search("vaso", null)
        );
    }

    @Test
    @DisplayName("escribiendo solo 'ar', arroz sale antes que carro y tarro, que apenas lo contienen")
    void aPartialPrefixPutsTheWordThatStartsWithItFirst() {
        assertEquals(
            List.of("ARROZ INTEGRAL", "ARROZ SUPER EXTRA", "CARRO DE CARGA", "TARRO DE MIEL"),
            search("ar", null)
        );
    }

    @Test
    @DisplayName("no trae palabras que solo se parecen de lejos")
    void leavesOutFarMatches() {
        var found = search("vaso", null);

        assertFalse(found.contains("PASO DE CEBRA"));
        assertFalse(found.contains("CARRO DE CARGA"));
    }

    @Test
    @DisplayName("tolera una errata de una letra")
    void toleratesOneLetterTypos() {
        assertTrue(search("vasso", null).contains("VASO DESECHABLE 10"));
        assertEquals(Set.of("ARROZ SUPER EXTRA", "ARROZ INTEGRAL"), Set.copyOf(search("aroz", null)));
    }

    @Test
    @DisplayName("no distingue tildes en ninguno de los dos sentidos")
    void ignoresAccents() {
        assertEquals(Set.of("CAFÉ MOLIDO", "CAFE SOLUBLE"), Set.copyOf(search("cafe", null)));
        assertEquals(Set.of("CAFÉ MOLIDO", "CAFE SOLUBLE"), Set.copyOf(search("café", null)));
    }

    @Test
    @DisplayName("el filtro RSQL sigue restringiendo lo que la extensión agrega")
    void theQueryStillRestricts() {
        assertEquals(List.of("ARROZ SUPER EXTRA"), search("aroz", "active==true"));
    }

    @Test
    @DisplayName("un porcentaje o un apóstrofo en el término no rompen la consulta")
    void specialCharactersAreLiteral() {
        assertEquals(List.of("GASEOSA 50% DESCUENTO"), search("50%", null));
        assertEquals(List.of("O'BRIEN SODA"), search("o'brien", null));
    }

    @Test
    @DisplayName("límite conocido: tres letras con una omitida no alcanzan el parecido")
    void aSkippedLetterInAShortWordIsNotEnough() {
        assertFalse(search("vso", null).contains("VASO DESECHABLE 10"));
    }

    private static List<String> search(String search,  @Nullable String query) {
        try (var entityManager = sessionFactory.createEntityManager()) {
            return new Names(entityManager).list(search, query, Sort.unsorted());
        }
    }

    private static SearchQueryPredicateBuilder builder() {
        var name = sessionFactory.getMetamodel().entity(Product.class).getSingularAttribute("name", String.class);
        return DefaultSearchQueryPredicateBuilder.omni().extendedWith(new TrigramSearch<>(Product.class, name));
    }

    static class Names extends JpaCrudProvider.ReadOnly<Product, Long, String> {

        Names(EntityManager entityManager) {
            super(entityManager, builder(), Product.class);
        }

        @Override
        protected String mapOutput(Product product) {
            return product.name;
        }
    }
}
