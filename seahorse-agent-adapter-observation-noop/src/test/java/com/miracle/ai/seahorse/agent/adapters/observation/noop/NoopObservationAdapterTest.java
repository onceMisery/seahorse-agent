package com.miracle.ai.seahorse.agent.adapters.observation.noop;

import com.miracle.ai.seahorse.agent.ports.outbound.observation.ObservationScope;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class NoopObservationAdapterTest {

    @Test
    void startAndRecordEventAreSafeNoops() {
        NoopObservationAdapter adapter = new NoopObservationAdapter();
        try (ObservationScope scope = adapter.start(null)) {
            assertNotNull(scope);
            assertDoesNotThrow(() -> scope.recordEvent(null));
        }
        assertDoesNotThrow(() -> adapter.recordEvent(null));
    }
}
