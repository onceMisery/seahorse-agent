package com.miracle.ai.seahorse.agent.adapters.cache.local;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalCacheAdapterTest {

    @Test
    void setGetAndDeleteWork() {
        LocalCacheAdapter adapter = new LocalCacheAdapter();
        adapter.set("k1", "v1", Duration.ofMinutes(1));
        assertEquals("v1", adapter.get("k1").orElseThrow());
        assertTrue(adapter.delete("k1"));
        assertTrue(adapter.get("k1").isEmpty());
        assertFalse(adapter.delete("k1"));
    }

    @Test
    void expiredEntryIsEvictedOnGet() throws InterruptedException {
        LocalCacheAdapter adapter = new LocalCacheAdapter();
        adapter.set("expiring", "val", Duration.ofMillis(10));
        Thread.sleep(25);
        assertTrue(adapter.get("expiring").isEmpty());
    }

    @Test
    void cacheEvictsExpiredAndBoundsSizeOnSet() throws InterruptedException {
        LocalCacheAdapter adapter = new LocalCacheAdapter(2);
        adapter.set("k1", "v1", Duration.ofMillis(10));
        adapter.set("k2", "v2", Duration.ofMinutes(1));
        Thread.sleep(25);

        adapter.set("k3", "v3", Duration.ofMinutes(1));
        assertTrue(adapter.get("k1").isEmpty());
        assertEquals("v2", adapter.get("k2").orElseThrow());
        assertEquals("v3", adapter.get("k3").orElseThrow());
    }
}
