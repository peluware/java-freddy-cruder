package com.peluware.freddy.cruder.jpa.query;

import jakarta.persistence.FlushModeType;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

class JpaResultSettingsTest {

    private final List<String> events = new ArrayList<>();

    private final JpaResult<Object, String> base = _ -> {
        events.add("result");
        return "done";
    };

    @SuppressWarnings("unchecked")
    private TypedQuery<Object> typedQuery() {
        return (TypedQuery<Object>) Proxy.newProxyInstance(
            getClass().getClassLoader(),
            new Class<?>[]{TypedQuery.class},
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "setLockMode" -> events.add("lock:" + args[0]);
                    case "setFlushMode" -> events.add("flush:" + args[0]);
                    case "setHint" -> events.add("hint:" + args[0]);
                    default -> throw new UnsupportedOperationException(method.getName());
                }
                return proxy;
            }
        );
    }

    @Test
    @DisplayName("fija el bloqueo en la consulta antes de materializar el resultado")
    void locksBeforeTheResult() {
        var result = base.withLockMode(LockModeType.PESSIMISTIC_WRITE);

        assertEquals("done", result.result(typedQuery()));
        assertIterableEquals(List.of("lock:PESSIMISTIC_WRITE", "result"), events);
    }

    @Test
    @DisplayName("encadenados, aplica cada ajuste una vez y materializa al final")
    void chainedSettingsApplyOnce() {
        var result = base
            .withLockMode(LockModeType.PESSIMISTIC_WRITE)
            .withFlushMode(FlushModeType.COMMIT)
            .withHints(Map.of(JpaHints.LOCK_TIMEOUT, 3_000));

        result.result(typedQuery());

        assertIterableEquals(List.of("hint:" + JpaHints.LOCK_TIMEOUT, "flush:COMMIT", "lock:PESSIMISTIC_WRITE", "result"), events);
    }
}
