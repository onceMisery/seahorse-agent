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

import com.miracle.ai.seahorse.agent.kernel.domain.chat.ChatRequest;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.StreamCallback;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.StreamCancellationHandle;
import com.miracle.ai.seahorse.agent.kernel.domain.memory.InferredMemory;
import com.miracle.ai.seahorse.agent.kernel.policy.MemoryExtractionPolicy;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRecord;
import com.miracle.ai.seahorse.agent.ports.outbound.model.StreamingChatModelPort;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmMemoryCandidateExtractorTests {

    private static final String LLM_REPLY = """
            PROFILE|在杭州做后端开发|0.92
            PREFERENCE|偏好简洁的回复|0.81
            """;

    @Test
    void shouldMapProfileToSemanticLayerWithNormalizedKey() {
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(model(LLM_REPLY), policy()).infer(
                "u-1", List.of(userMessage("m-1", "我在杭州做后端开发，偏好简洁的回复")), List.of());

        assertEquals(2, candidates.size());
        InferredMemory profile = candidates.get(0);
        assertEquals("semantic", profile.targetLayer());
        assertEquals("profile:在杭州做后端开发", profile.semanticKey());
        assertEquals("PROFILE", profile.type());
        assertEquals(0.92D, profile.confidence(), 0.0001D);
        assertEquals(List.of("m-1"), profile.sourceIds(), "来源记整批用户发言，模型没说清是哪一句");
    }

    @Test
    void shouldMapPreferenceToLongTermLayerWithoutSemanticKey() {
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(model(LLM_REPLY), policy()).infer(
                "u-1", List.of(userMessage("m-1", "偏好简洁的回复")), List.of());

        InferredMemory preference = candidates.get(1);
        assertEquals("long_term", preference.targetLayer());
        assertEquals("", preference.semanticKey(), "只有稳定属性才需要按键去重");
        assertEquals("PREFERENCE", preference.type());
    }

    @Test
    void shouldRespectNoneAsADeliberateAnswerRatherThanAFailure() {
        StubModel model = model("NONE");
        List<InferredMemory> candidates =
                new LlmMemoryCandidateExtractor(model, policy()).infer(
                        "u-1", List.of(userMessage("m-1", "今天天气不错")), List.of());

        assertTrue(candidates.isEmpty());
        assertEquals(1, model.calls(), "模型明确说没什么值得记的，不该再回头跑一遍正则");
    }

    @Test
    void shouldTolerateBulletPrefixesAndMissingConfidence() {
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(
                model("- 1. FACT|数据库已切换到 PostgreSQL"), policy()).infer(
                "u-1", List.of(userMessage("m-1", "数据库我们换成 PostgreSQL 了")), List.of());

        assertEquals(1, candidates.size());
        assertEquals("FACT", candidates.get(0).type());
        assertEquals(0.7D, candidates.get(0).confidence(), 0.0001D,
                "模型少写一个数不该丢掉整条候选，回落到策略默认值");
    }

    @Test
    void shouldCapCandidatesAtPolicyLimit() {
        StringBuilder reply = new StringBuilder();
        for (int i = 1; i <= 7; i++) {
            reply.append("FACT|第").append(i).append("条|0.9\n");
        }
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(model(reply.toString()), policy())
                .infer("u-1", List.of(userMessage("m-1", "一堆事实")), List.of());

        assertEquals(5, candidates.size(), "模型一口气复述整段对话时不能照单全收");
    }

    @Test
    void shouldSkipNonUserMessagesBeforeCallingTheModel() {
        StubModel model = model(LLM_REPLY);
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(model, policy()).infer(
                "u-1", List.of(assistantMessage("m-1", "我是助手")), List.of());

        assertTrue(candidates.isEmpty());
        assertEquals(0, model.calls(), "助手消息不该触发一次模型调用");
    }

    @Test
    void shouldFallbackToRuleExtractionWhenOutputHasNoCandidate() {
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(
                model("这段话信息量不足，无法判断"), policy()).infer(
                "u-1", List.of(userMessage("m-1", "我是做后端开发的")), List.of());

        assertEquals(1, candidates.size());
        assertEquals("PROFILE", candidates.get(0).type());
        assertTrue(candidates.get(0).reasoning().contains("规则提取"),
                "解析不出候选时必须回退，否则这次治理就白跑了");
    }

    @Test
    void shouldFallbackToRuleExtractionWhenTheModelFails() {
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(
                model(new IllegalStateException("boom")), policy()).infer(
                "u-1", List.of(userMessage("m-1", "我是做后端开发的")), List.of());

        assertEquals(1, candidates.size());
        assertTrue(candidates.get(0).reasoning().contains("规则提取"));
    }

    @Test
    void shouldFallbackToRuleExtractionWhenTheModelTimesOut() {
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(
                hangingModel(), policy()).infer(
                "u-1", List.of(userMessage("m-1", "我是做后端开发的")), List.of());

        assertEquals(1, candidates.size());
        assertTrue(candidates.get(0).reasoning().contains("规则提取"));
    }

    @Test
    void shouldFallbackWhenModelReturnsBlankText() {
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(model("   "), policy()).infer(
                "u-1", List.of(userMessage("m-1", "我是做后端开发的")), List.of());

        assertEquals(1, candidates.size());
        assertTrue(candidates.get(0).reasoning().contains("规则提取"));
    }

    @Test
    void shouldDropCandidatesShorterThanMinValueLength() {
        List<InferredMemory> candidates = new LlmMemoryCandidateExtractor(
                model("FACT|好|0.9\nFACT|使用 PostgreSQL|0.9"), policy()).infer(
                "u-1", List.of(userMessage("m-1", "好，使用 PostgreSQL")), List.of());

        assertEquals(1, candidates.size());
        assertEquals("使用 PostgreSQL", candidates.get(0).content());
        assertFalse(candidates.get(0).content().equals("好"));
    }

    @Test
    void shouldDeclareItsOwnInferenceModeEvenWhenFallingBack() {
        // 模式描述的是"这条链路是什么"，不是"这次调用实际走了哪条分支"。
        // 否则同一个端口在不同轮次会给出不同答案，进快照后没法做趋势比较。
        // 刻意断言字面量而非常量：这是快照里的线值，下游按字符串解析。
        assertEquals("llm-with-rule-fallback",
                new LlmMemoryCandidateExtractor(model("NONE"), policy()).inferenceMode());
        assertEquals("llm-with-rule-fallback",
                new LlmMemoryCandidateExtractor(model(""), policy()).inferenceMode());
        assertEquals("rule", new RuleBasedMemoryCandidateExtractor(
                MemoryExtractionPolicy.defaults()).inferenceMode());
        assertNotEquals("rule",
                new LlmMemoryCandidateExtractor(model("FACT|a|0.9"), policy()).inferenceMode(),
                "两种模式必须可区分，否则快照里的 inference.mode 没有信息量");
    }

    private static MemoryExtractionPolicy policy() {
        return MemoryExtractionPolicy.builder()
                .extractionMode(MemoryExtractionPolicy.ExtractionMode.LLM_WITH_RULE_FALLBACK)
                .extractionTimeout(Duration.ofMillis(300))
                .build();
    }

    private static MemoryRecord userMessage(String id, String content) {
        return new MemoryRecord(id, "short_term", "CONVERSATION", content,
                Map.of("role", "user"), Instant.now());
    }

    private static MemoryRecord assistantMessage(String id, String content) {
        return new MemoryRecord(id, "short_term", "CONVERSATION", content,
                Map.of("role", "assistant"), Instant.now());
    }

    private static StubModel model(String reply) {
        return new StubModel(reply, null, false);
    }

    private static StubModel model(RuntimeException failure) {
        return new StubModel(null, failure, false);
    }

    private static StubModel hangingModel() {
        return new StubModel(null, null, true);
    }

    private static final class StubModel implements StreamingChatModelPort {

        private final String reply;
        private final RuntimeException failure;
        private final boolean hang;
        private int calls;

        private StubModel(String reply, RuntimeException failure, boolean hang) {
            this.reply = reply;
            this.failure = failure;
            this.hang = hang;
        }

        @Override
        public StreamCancellationHandle streamChat(ChatRequest request, StreamCallback callback) {
            calls++;
            if (hang) {
                return () -> {
                };
            }
            if (failure != null) {
                callback.onError(failure);
                return () -> {
                };
            }
            callback.onContent(reply);
            callback.onComplete();
            return () -> {
            };
        }

        private int calls() {
            return calls;
        }
    }
}
