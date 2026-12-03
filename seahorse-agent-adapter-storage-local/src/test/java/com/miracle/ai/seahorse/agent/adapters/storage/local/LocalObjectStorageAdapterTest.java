/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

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
