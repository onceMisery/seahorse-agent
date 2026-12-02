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

package com.miracle.ai.seahorse.agent.kernel.application.memory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.LongTermMemoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRecord;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.SemanticMemoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.ShortTermMemoryMaintenancePort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.ShortTermMemoryPort;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefaultMemoryEnginePortDecayTests {

    @Test
    void executesMaintenanceScanAndDeletesDecayedMemories() {
        ShortTermMemoryMaintenancePort maintenance = mock(ShortTermMemoryMaintenancePort.class);
        MemoryRecord record = new MemoryRecord("m-1", "SHORT_TERM", "FACT", "old",
                Map.of(), Instant.now().minusSeconds(86_400));
        when(maintenance.scanExpiredOrDecayed(any(), anyDouble(), anyInt())).thenReturn(List.of(record));
        when(maintenance.markDeleted(List.of("m-1"))).thenReturn(1);
        DefaultMemoryEnginePort engine = DefaultMemoryEnginePort.builder(
                        mock(ShortTermMemoryPort.class),
                        mock(LongTermMemoryPort.class),
                        mock(SemanticMemoryPort.class),
                        new ObjectMapper())
                .shortTermMaintenancePort(maintenance)
                .build();

        engine.executeMemoryDecay();

        verify(maintenance).scanExpiredOrDecayed(any(), anyDouble(), anyInt());
        verify(maintenance).markDeleted(List.of("m-1"));
    }
}
