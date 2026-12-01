package com.miracle.ai.seahorse.agent.adapters.vector.noop;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoopVectorStoreAdapterTest {

    @Test
    void collectionTrackingAndEmptySearch() {
        NoopVectorStoreAdapter adapter = new NoopVectorStoreAdapter();
        assertFalse(adapter.collectionExists("kb_1"));

        adapter.ensureCollection("kb_1");
        assertTrue(adapter.collectionExists("kb_1"));

        adapter.ensureCollection("  ");
        assertFalse(adapter.collectionExists("  "));

        adapter.indexDocumentChunks("kb_2", "doc-1", List.of());
        assertTrue(adapter.collectionExists("kb_2"));
        assertTrue(adapter.search(null).isEmpty());
    }
}
