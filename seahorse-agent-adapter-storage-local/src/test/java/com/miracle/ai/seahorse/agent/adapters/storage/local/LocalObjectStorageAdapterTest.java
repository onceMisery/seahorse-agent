package com.miracle.ai.seahorse.agent.adapters.storage.local;

import com.miracle.ai.seahorse.agent.ports.outbound.storage.StoredObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalObjectStorageAdapterTest {

    @TempDir
    Path tempDir;

    @Test
    void uploadOpenAndDeleteRoundTrip() throws IOException {
        LocalObjectStorageAdapter storage = new LocalObjectStorageAdapter(tempDir);
        storage.ensureBucket("docs");
        byte[] payload = "hello seahorse".getBytes(StandardCharsets.UTF_8);

        StoredObject stored = storage.upload(
                "docs",
                new ByteArrayInputStream(payload),
                payload.length,
                "note.txt",
                "text/plain");

        assertTrue(stored.url().startsWith("local://docs/"));
        try (InputStream in = storage.openStream(stored.url())) {
            assertEquals("hello seahorse", new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }

        storage.deleteByUrl(stored.url());
        assertThrows(IllegalStateException.class, () -> storage.openStream(stored.url()));
    }
}
