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

import com.miracle.ai.seahorse.agent.kernel.domain.chat.ChatMessage;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.ChatRequest;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.ChatSamplingOptions;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.StreamCallback;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.StreamCancellationHandle;
import com.miracle.ai.seahorse.agent.kernel.policy.MemoryRoutingPolicy;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRoutePlan;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRouteRequest;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRouterPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryTrack;
import com.miracle.ai.seahorse.agent.ports.outbound.model.StreamingChatModelPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 语义记忆路由：让模型先做一次轻量分类，关键词路由降级为兜底。
 *
 * <p>关键词路由的实际形态是 {@code question.contains(关键词)}，因此"把阈值调成 0.8"
 * 这种不含任何关键词的说法走不到业务文档轨迹，而"阈值"两个字出现在闲聊里又会误命中。
 * 这里让模型判断"这句话在问什么"，再落回既有的轨迹集合——模型只产出一个类别和一个
 * 置信度，轨迹的组装仍然是确定性的，不让自由文本直接变成检索范围。
 *
 * <p><strong>兜底面刻意开得很宽</strong>：模型不可用、抛异常、超时、输出为空、
 * 解析不出类别，一律退回 {@link DefaultMemoryRouter}。路由在每一轮对话的热路径上，
 * 一次分类失败不应该让整轮检索降级。
 *
 * <p>置信度低于阈值时不做猜测，而是<strong>放宽召回</strong>（激活全部轨迹）并把
 * 结果标记为歧义。多召回只是多花一点成本，猜错则会漏掉该查的记忆。
 * "要不要因为歧义而追问用户"是对话层的决策，路由只负责把"我没把握"如实传出去。
 *
 * <p>默认不启用：每轮多一次模型调用是实打实的延迟与成本，
 * 必须显式把 {@code routing-mode} 切成 {@code llm-with-keyword-fallback}。
 */
public class LlmMemoryRouter implements MemoryRouterPort {

    private static final Logger LOG = LoggerFactory.getLogger(LlmMemoryRouter.class);

    private static final double CLASSIFICATION_TEMPERATURE = 0.0D;
    private static final Pattern DECIMAL = Pattern.compile("\\d+(?:\\.\\d+)?");

    private final StreamingChatModelPort modelPort;
    private final MemoryRoutingPolicy policy;
    private final MemoryRouterPort fallback;

    public LlmMemoryRouter(StreamingChatModelPort modelPort, MemoryRoutingPolicy policy) {
        this(modelPort, policy, null);
    }

    public LlmMemoryRouter(StreamingChatModelPort modelPort,
                           MemoryRoutingPolicy policy,
                           MemoryRouterPort fallback) {
        this.modelPort = Objects.requireNonNull(modelPort, "modelPort must not be null");
        this.policy = Objects.requireNonNullElseGet(policy, MemoryRoutingPolicy::defaults);
        this.fallback = fallback != null ? fallback : new DefaultMemoryRouter(this.policy);
    }

    @Override
    public MemoryRoutePlan route(MemoryRouteRequest request) {
        MemoryRouteRequest safe = request == null ? new MemoryRouteRequest("", "default", "") : request;
        if (safe.question().isBlank()) {
            return fallback.route(safe);
        }
        String raw;
        try {
            raw = classify(safe.question());
        } catch (RuntimeException ex) {
            LOG.warn("LLM memory routing failed; falling back to keyword routing: tenantId={}",
                    safe.tenantId(), ex);
            return fallback.route(safe);
        }
        if (raw.isBlank()) {
            LOG.debug("LLM memory router returned no text; falling back: tenantId={}", safe.tenantId());
            return fallback.route(safe);
        }
        Track label = Track.parse(raw);
        if (label == null) {
            LOG.debug("LLM memory router output was not a known track ({} chars); falling back",
                    raw.length());
            return fallback.route(safe);
        }
        double confidence = confidenceOf(raw);
        if (confidence < policy.minConfidence()) {
            LOG.debug("LLM memory router is not confident enough ({}) for {}; widening recall",
                    confidence, label);
            return new MemoryRoutePlan(EnumSet.allOf(MemoryTrack.class), true);
        }
        return new MemoryRoutePlan(label.tracks(), false);
    }

    private String classify(String question) {
        ChatRequest request = ChatRequest.builder()
                .messages(List.of(
                        ChatMessage.system(policy.renderRouterPrompt(question)),
                        ChatMessage.user(question)))
                .samplingOptions(ChatSamplingOptions.builder()
                        .temperature(CLASSIFICATION_TEMPERATURE)
                        .build())
                .tools(List.of())
                .enableTools(Boolean.FALSE)
                .build();
        Collector collector = new Collector();
        StreamCancellationHandle handle = modelPort.streamChat(request, collector);
        Duration timeout = policy.routerTimeout();
        if (!collector.await(timeout)) {
            cancelQuietly(handle);
            throw new IllegalStateException("LLM memory routing timed out after " + timeout);
        }
        Throwable error = collector.error();
        if (error != null) {
            throw error instanceof RuntimeException runtime
                    ? runtime
                    : new IllegalStateException("LLM memory routing failed", error);
        }
        return collector.content();
    }

    /**
     * 置信度取模型输出里的第一个小数。模型没给数字时按"有把握"处理——
     * 类别本身已经是明确表态，缺的只是二次校验，不应反过来把整次判定打成歧义。
     */
    private static double confidenceOf(String raw) {
        Matcher matcher = DECIMAL.matcher(raw);
        if (!matcher.find()) {
            return 1.0D;
        }
        try {
            double value = Double.parseDouble(matcher.group());
            return value >= 0D && value <= 1D ? value : 1.0D;
        } catch (NumberFormatException ignored) {
            return 1.0D;
        }
    }

    private static void cancelQuietly(StreamCancellationHandle handle) {
        if (handle == null) {
            return;
        }
        try {
            handle.cancel();
        } catch (RuntimeException ignored) {
            // 取消失败不改变路由语义：超时后本就会回退到关键词路由。
        }
    }

    /** 模型可输出的四个类别，以及各自对应的轨迹集合。 */
    private enum Track {
        CORRECTION,
        BUSINESS,
        EPISODIC,
        NONE;

        private static final EnumSet<MemoryTrack> BASE = EnumSet.of(
                MemoryTrack.CORRECTION,
                MemoryTrack.SHORT_WINDOW,
                MemoryTrack.PROFILE);

        EnumSet<MemoryTrack> tracks() {
            EnumSet<MemoryTrack> tracks = EnumSet.copyOf(BASE);
            if (this == BUSINESS) {
                tracks.add(MemoryTrack.BUSINESS_DOCUMENT);
                tracks.add(MemoryTrack.EPISODIC);
            } else if (this == EPISODIC) {
                tracks.add(MemoryTrack.EPISODIC);
            }
            return tracks;
        }

        /**
         * 取文本里最先出现的类别名。模型偶尔会多说一句，但只要它先给出了类别，
         * 后面的解释不影响判定；一个都认不出来才返回 null 交给调用方兜底。
         */
        static Track parse(String raw) {
            String upper = raw.toUpperCase(Locale.ROOT);
            Track best = null;
            int bestIndex = Integer.MAX_VALUE;
            for (Track candidate : values()) {
                int index = upper.indexOf(candidate.name());
                if (index >= 0 && index < bestIndex) {
                    best = candidate;
                    bestIndex = index;
                }
            }
            return best;
        }
    }

    /**
     * 把流式回调收敛成一次阻塞读取。路由发生在检索开始之前，还没有流式通道可用，
     * 因此这里必须等模型说完再解析。
     */
    private static final class Collector implements StreamCallback {

        private final StringBuilder content = new StringBuilder();
        private final CountDownLatch done = new CountDownLatch(1);
        private volatile Throwable error;

        @Override
        public void onContent(String chunk) {
            if (chunk != null) {
                content.append(chunk);
            }
        }

        @Override
        public void onComplete() {
            done.countDown();
        }

        @Override
        public void onError(Throwable error) {
            this.error = error;
            done.countDown();
        }

        private String content() {
            return content.toString();
        }

        private Throwable error() {
            return error;
        }

        private boolean await(Duration timeout) {
            try {
                return done.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("LLM memory routing interrupted", ex);
            }
        }
    }
}
