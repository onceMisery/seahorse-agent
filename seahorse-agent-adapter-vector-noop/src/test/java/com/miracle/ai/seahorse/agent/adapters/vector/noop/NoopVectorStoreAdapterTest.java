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
