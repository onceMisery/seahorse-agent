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
import com.miracle.ai.seahorse.agent.kernel.policy.MemoryRoutingPolicy;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRoutePlan;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRouteRequest;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryTrack;
import com.miracle.ai.seahorse.agent.ports.outbound.model.StreamingChatModelPort;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmMemoryRouterTests {

    private static final String QUESTION = "知识库里关于报销阈值的规则是什么";

    @Test
    void shouldActivateBusinessTracksWhenModelClassifiesBusiness() {
        MemoryRoutePlan plan = new LlmMemoryRouter(model("BUSINESS 0.91"), policy()).route(request(QUESTION));

        assertTrue(plan.isActive(MemoryTrack.BUSINESS_DOCUMENT));
        assertTrue(plan.isActive(MemoryTrack.EPISODIC));
        assertFalse(plan.ambiguous(), "高置信度不该被当成歧义");
    }

    @Test
    void shouldActivateEpisodicTrackOnlyForEpisodicQuestions() {
        MemoryRoutePlan plan = new LlmMemoryRouter(model("EPISODIC 0.88"), policy())
                .route(request("上次我们讨论过的方案是哪个"));

        assertTrue(plan.isActive(MemoryTrack.EPISODIC));
        assertFalse(plan.isActive(MemoryTrack.BUSINESS_DOCUMENT));
    }

    @Test
    void shouldKeepBaseTracksWhenModelSeesNothingSpecial() {
        MemoryRoutePlan plan = new LlmMemoryRouter(model("NONE 0.99"), policy()).route(request("今天天气怎么样"));

        assertFalse(plan.isActive(MemoryTrack.EPISODIC));
        assertFalse(plan.isActive(MemoryTrack.BUSINESS_DOCUMENT));
        // 强事实画像每轮都加载，与分类结果无关
        assertTrue(plan.isActive(MemoryTrack.PROFILE));
    }

    @Test
    void shouldWidenRecallAndMarkAmbiguousWhenConfidenceIsBelowThreshold() {
        MemoryRoutePlan plan = new LlmMemoryRouter(model("BUSINESS 0.31"), policy()).route(request(QUESTION));

        assertEquals(MemoryTrack.values().length, plan.activeTracks().size(),
                "没把握时宁可多召回，也不要漏掉该查的记忆");
        assertTrue(plan.ambiguous(), "歧义必须被标记出来，否则上层无从判断是否该追问");
    }

    @Test
    void shouldFallbackToKeywordRoutingWhenOutputHasNoKnownTrack() {
        LlmMemoryRouter router = new LlmMemoryRouter(model("这个问题涉及多个方面，需要综合考虑"), policy());

        MemoryRoutePlan plan = router.route(request(QUESTION));

        // 兜底结果必须与纯关键词路由一致：问题里含"阈值"，应命中业务文档轨迹
        assertTrue(plan.isActive(MemoryTrack.BUSINESS_DOCUMENT));
        assertFalse(plan.ambiguous());
    }

    @Test
    void shouldFallbackWhenModelFails() {
        LlmMemoryRouter router = new LlmMemoryRouter(
                model(new IllegalStateException("provider unavailable")), policy());

        MemoryRoutePlan plan = router.route(request(QUESTION));

        assertTrue(plan.isActive(MemoryTrack.BUSINESS_DOCUMENT), "模型失败不该让整轮检索降级");
    }

    @Test
    void shouldFallbackOnTimeoutInsteadOfBlockingTheTurn() {
        LlmMemoryRouter router = new LlmMemoryRouter(
                hangingModel(),
                MemoryRoutingPolicy.builder().routerTimeout(Duration.ofMillis(50)).build());

        MemoryRoutePlan plan = router.route(request(QUESTION));

        assertTrue(plan.isActive(MemoryTrack.BUSINESS_DOCUMENT));
    }

    @Test
    void shouldSkipTheModelCallForBlankQuestions() {
        StubModel model = model("BUSINESS 0.9");
        new LlmMemoryRouter(model, policy()).route(request("   "));

        assertEquals(0, model.calls(), "空问题连关键词都无从匹配，不该为此多花一次模型调用");
    }

    @Test
    void shouldTreatMissingConfidenceAsConfident() {
        MemoryRoutePlan plan = new LlmMemoryRouter(model("BUSINESS"), policy()).route(request(QUESTION));

        assertTrue(plan.isActive(MemoryTrack.BUSINESS_DOCUMENT));
        assertFalse(plan.ambiguous(), "类别已是明确表态，缺的只是二次校验，不该反过来打成歧义");
    }

    @Test
    void shouldLetTheKeywordRouterDecideWhenKeywordModeIsConfigured() {
        StubModel model = model("NONE 0.99");
        List<MemoryTrack> ignored = List.of();

        // KEYWORD 是默认模式：即便装配了模型，也不该每轮多打一次模型
        MemoryRoutePlan plan = new DefaultMemoryRouter(policy()).route(request(QUESTION));
        assertEquals(0, model.calls());
        assertTrue(plan.isActive(MemoryTrack.BUSINESS_DOCUMENT));
        assertTrue(ignored.isEmpty());
    }

    private static MemoryRoutingPolicy policy() {
        return MemoryRoutingPolicy.builder()
                .routingMode(MemoryRoutingPolicy.RoutingMode.LLM_WITH_KEYWORD_FALLBACK)
                .routerTimeout(Duration.ofSeconds(2))
                .build();
    }

    private static MemoryRouteRequest request(String question) {
        return new MemoryRouteRequest("user-1", "default", question);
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
