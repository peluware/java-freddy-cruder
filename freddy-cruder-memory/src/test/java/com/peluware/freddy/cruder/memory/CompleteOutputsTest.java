package com.peluware.freddy.cruder.memory;

import com.peluware.domain.Order;
import com.peluware.domain.Pagination;
import com.peluware.domain.Sort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifica qué lotes recibe {@code completeOutputs} en cada operación de {@code EntityCrudProvider}. */
class CompleteOutputsTest {

    private static final Sort BY_AGE = Sort.by("age", Order.Direction.ASC);

    private final List<List<String>> batches = new ArrayList<>();

    private int window = 1;

    /** Anota los nombres de cada lote que recibe. */
    private final PersonProvider people = new PersonProvider() {
        @Override
        protected void completeOutputs(List<PersonOutput> outputs) {
            batches.add(names(outputs));
        }

        @Override
        protected int streamWindow() {
            return window;
        }
    };

    @Test
    @DisplayName("create, update y find completan su única salida")
    void singleOutputsAreCompleted() {
        people.create(new PersonInput("Ana", 30));
        people.update(1L, new PersonInput("Ana María", 31));
        people.find(1L);

        assertEquals(List.of(List.of("Ana"), List.of("Ana María"), List.of("Ana María")), batches);
    }

    @Test
    @DisplayName("list y page completan todo su contenido de una vez, y la página conserva su total")
    void listAndPageAreCompletedWhole() {
        seed("a", "b", "c");

        people.list(null, null, BY_AGE);
        var page = people.page(null, null, Pagination.of(0, 2), BY_AGE);

        assertEquals(List.of(List.of("a", "b", "c"), List.of("a", "b")), batches);
        assertEquals(3, page.getTotalElements());
    }

    @Test
    @DisplayName("stream completa ventana por ventana, sin perder ni reordenar entidades")
    void streamCompletesEachWindow() {
        seed("a", "b", "c", "d", "e");
        window = 2;

        try (var stream = people.stream(null, null, BY_AGE)) {
            assertEquals(List.of("a", "b", "c", "d", "e"), names(stream.toList()));
        }
        assertEquals(List.of(List.of("a", "b"), List.of("c", "d"), List.of("e")), batches);
    }

    @Test
    @DisplayName("sin ventana, stream completa cada entidad según la lee")
    void streamWithoutWindowCompletesEachEntity() {
        seed("a", "b", "c");

        try (var stream = people.stream(null, null, BY_AGE)) {
            stream.forEach(_ -> {
            });
        }
        assertEquals(List.of(List.of("a"), List.of("b"), List.of("c")), batches);
    }

    private void seed(String... names) {
        for (var i = 0; i < names.length; i++) {
            people.create(new PersonInput(names[i], 20 + i));
        }
        batches.clear();
    }

    private static List<String> names(List<PersonOutput> outputs) {
        return outputs.stream().map(PersonOutput::name).toList();
    }
}
