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

package com.miracle.ai.seahorse.agent.kernel.application.chat;

import com.miracle.ai.seahorse.agent.kernel.application.agent.context.DefaultResourceAccessPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.KernelContextPackBuilderService;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextBuildItemCandidate;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextBuildRequest;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextItemSourceType;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextPack;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextSensitivity;
import com.miracle.ai.seahorse.agent.kernel.domain.memory.MemoryContext;
import com.miracle.ai.seahorse.agent.kernel.domain.memory.MemoryItem;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ContextPackBuilderInboundPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ContextPackRepositoryPort;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 强事实（Correction Ledger / Profile KV）在预算截断下必须优先于普通记忆与检索分块。
 *
 * <p>修复前所有记忆统一 0.6 分，RAG 分块 0.5 分但体量大，2000-token 预算下强事实
 * 会与普通记忆一同被挤掉，导致"画像事实在回答中消失"。
 */
class ContextPackStrongFactPriorityTests {

    @Test
    void shouldScoreStrongFactsAbovePlainMemoriesAndRagChunks() {
        CapturingBuilder builder = new CapturingBuilder();
        new ContextPackRuntimeAssembler(Optional.of(builder))
                .assembleForAgent("问题", "run-1", "task-1", "agent-1", null, "default", "user-1",
                        memoryContextWithAllMemoryKinds());

        List<ContextBuildItemCandidate> memoryCandidates = builder.captured.candidates().stream()
                .filter(c -> c.sourceType() == ContextItemSourceType.MEMORY)
                .toList();
        double correctionScore = scoreOf(memoryCandidates, "强事实-纠正");
        double profileScore = scoreOf(memoryCandidates, "强事实-画像");
        double plainScore = scoreOf(memoryCandidates, "普通-短期");

        assertTrue(correctionScore > plainScore,
                "Correction Ledger 权重必须高于普通记忆");
        assertTrue(profileScore > plainScore,
                "Profile KV 权重必须高于普通记忆");
        assertEquals(0.9D, correctionScore, 1e-9);
        assertEquals(0.9D, profileScore, 1e-9);
    }

    @Test
    void shouldKeepStrongFactsWhenBudgetTruncatesPlainMemories() {
        // 用真实 builder 以极小预算截断：强事实应留在 Pack，普通记忆被丢弃。
        Clock clock = Clock.fixed(Instant.parse("2026-05-24T00:00:00Z"), ZoneOffset.UTC);
        ContextPackBuilderInboundPort service = new KernelContextPackBuilderService(
                new DefaultResourceAccessPolicyPort(clock),
                com.miracle.ai.seahorse.agent.ports.outbound.agent.ContextPackRepositoryPort.empty(),
                clock);

        // 预算 3 token（每条候选估算 1 token）：按 score 降序保留 input(1.0)、
        // correction(0.9)、profile(0.9)，普通记忆 plain(0.6) 被截断。
        ContextPack pack = service.build(new ContextBuildRequest(
                "run-1", "agent-1", null, "default", "user-1", "问题", 3,
                List.of(
                        candidate("input", ContextItemSourceType.USER_INPUT, ContextSensitivity.INTERNAL, 1.0, 1),
                        candidate("correction", ContextItemSourceType.MEMORY, ContextSensitivity.CONFIDENTIAL, 0.9, 1),
                        candidate("profile", ContextItemSourceType.MEMORY, ContextSensitivity.CONFIDENTIAL, 0.9, 1),
                        candidate("plain", ContextItemSourceType.MEMORY, ContextSensitivity.CONFIDENTIAL, 0.6, 1))));

        List<String> kept = pack.items().stream().map(i -> i.sourceId()).toList();
        assertTrue(kept.contains("correction"), "预算截断后强事实纠正记忆应保留");
        assertTrue(kept.contains("profile"), "预算截断后强事实画像记忆应保留");
    }

    private static double scoreOf(List<ContextBuildItemCandidate> candidates, String content) {
        return candidates.stream()
                .filter(c -> content.equals(c.content()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("candidate not found: " + content))
                .score();
    }

    private static MemoryContext memoryContextWithAllMemoryKinds() {
        return MemoryContext.builder()
                .userId("user-1")
                .correctionMemories(List.of(MemoryItem.builder().content("强事实-纠正").build()))
                .profileMemories(List.of(MemoryItem.builder().content("强事实-画像").build()))
                .shortTermMemories(List.of(MemoryItem.builder().content("普通-短期").build()))
                .build();
    }

    private static ContextBuildItemCandidate candidate(String id, ContextItemSourceType type,
                                                        ContextSensitivity sensitivity, double score, int tokens) {
        return new ContextBuildItemCandidate(type, id, id, null, score, 1.0, sensitivity,
                new com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ResourceRef(
                        com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextResourceType.USER_INPUT,
                        id, "default", "user-1", "{}"),
                "{\"id\":\"" + id + "\"}", tokens, null);
    }

    private static final class CapturingBuilder implements ContextPackBuilderInboundPort {
        private ContextBuildRequest captured;

        @Override
        public ContextPack build(ContextBuildRequest request) {
            this.captured = request;
            return null;
        }
    }

}
