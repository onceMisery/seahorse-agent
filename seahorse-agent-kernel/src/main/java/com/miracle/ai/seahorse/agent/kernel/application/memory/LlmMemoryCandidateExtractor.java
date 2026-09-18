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
import com.miracle.ai.seahorse.agent.kernel.domain.memory.InferredMemory;
import com.miracle.ai.seahorse.agent.kernel.policy.MemoryExtractionPolicy;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryInferencePort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRecord;
import com.miracle.ai.seahorse.agent.ports.outbound.model.StreamingChatModelPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 语义记忆抽取：让模型判断"这批发言里有什么值得长期记住"，正则抽取降级为兜底。
 *
 * <p>规则抽取的实际形态是几条正则（{@code 我(?:是|在|做|从事|负责|擅长|来自)(.{2,30})}），
 * 因此"我在用 PostgreSQL"能被抽到，而"数据库换成 PostgreSQL 了"、
 * "以后代码评审至少两个人"这类不含固定句式的说法一条都抽不出来——
 * 反过来，"我是说刚才那句不算"也会被当成自我声明写进记忆。
 *
 * <p>模型只输出{@code 类型|内容|置信度}这样的定长行，目标层、语义键的归一化仍然是
 * 确定性的（复用 {@link RuleBasedMemoryCandidateExtractor#normalizeSemanticKey}），
 * 不让自由文本直接变成记忆结构。这与路由器的取舍一致。
 *
 * <p><strong>兜底面刻意开得很宽</strong>：模型不可用、抛异常、超时、输出为空、
 * 解析不出任何一条候选，一律退回 {@link RuleBasedMemoryCandidateExtractor}。
 * 抽取结果会写进长期记忆，一次调用失败不该让整批治理白跑。
 *
 * <p>但有一条边界要说清楚：模型明确回答 {@code NONE}（"这批发言没什么值得记住的"）
 * <strong>不算失败</strong>，此时返回空列表而不是回退。这正是语义抽取相对正则的
 * 价值——正则只会把匹配到的东西照抄进去，不会判断它值不值得记。
 *
 * <p>默认不启用：{@code extraction-mode} 必须显式切成 {@code llm-with-rule-fallback}。
 */
public class LlmMemoryCandidateExtractor implements MemoryInferencePort {

    /**
     * 进质量快照的模式标识。写的是"这条链路是什么"而不是"这次走了哪条分支"：
     * 回退是瞬时事件，把它记进模式会让同一个端口在不同轮次给出不同答案，
     * 那样的字段没法用来做趋势比较。
     */
    public static final String INFERENCE_MODE = "llm-with-rule-fallback";


    private static final Logger LOG = LoggerFactory.getLogger(LlmMemoryCandidateExtractor.class);

    private static final double EXTRACTION_TEMPERATURE = 0.0D;
    private static final String NONE = "NONE";
    private static final String FIELD_SEPARATOR = "\\|";

    private final StreamingChatModelPort modelPort;
    private final MemoryExtractionPolicy policy;
    private final MemoryInferencePort fallback;

    public LlmMemoryCandidateExtractor(StreamingChatModelPort modelPort, MemoryExtractionPolicy policy) {
        this(modelPort, policy, null);
    }

    public LlmMemoryCandidateExtractor(StreamingChatModelPort modelPort,
                                       MemoryExtractionPolicy policy,
                                       MemoryInferencePort fallback) {
        this.modelPort = Objects.requireNonNull(modelPort, "modelPort must not be null");
        this.policy = Objects.requireNonNullElseGet(policy, MemoryExtractionPolicy::defaults);
        this.fallback = fallback != null ? fallback : new RuleBasedMemoryCandidateExtractor(this.policy);
    }

    @Override
    public String inferenceMode() {
        return INFERENCE_MODE;
    }

    @Override
    public List<InferredMemory> infer(String userId,
                                      List<MemoryRecord> shortTermMemories,
                                      List<MemoryRecord> semanticMemories) {
        List<MemoryRecord> userRecords = userRecords(shortTermMemories);
        if (userRecords.isEmpty()) {
            return List.of();
        }
        String utterances = render(userRecords);
        String raw;
        try {
            raw = extract(utterances);
        } catch (RuntimeException ex) {
            LOG.warn("LLM memory extraction failed; falling back to rule extraction: userId={}",
                    userId, ex);
            return fallback.infer(userId, shortTermMemories, semanticMemories);
        }
        if (raw.isBlank()) {
            LOG.debug("LLM memory extractor returned no text; falling back: userId={}", userId);
            return fallback.infer(userId, shortTermMemories, semanticMemories);
        }
        List<InferredMemory> candidates = parse(raw, userRecords);
        if (candidates.isEmpty() && !saysNone(raw)) {
            LOG.debug("LLM memory extractor output had no parseable candidate ({} chars); falling back",
                    raw.length());
            return fallback.infer(userId, shortTermMemories, semanticMemories);
        }
        return candidates;
    }

    private String extract(String utterances) {
        ChatRequest request = ChatRequest.builder()
                .messages(List.of(
                        ChatMessage.system(policy.renderExtractionPrompt(utterances, policy.maxCandidates())),
                        ChatMessage.user(utterances)))
                .samplingOptions(ChatSamplingOptions.builder()
                        .temperature(EXTRACTION_TEMPERATURE)
                        .build())
                .tools(List.of())
                .enableTools(Boolean.FALSE)
                .build();
        Collector collector = new Collector();
        StreamCancellationHandle handle = modelPort.streamChat(request, collector);
        Duration timeout = policy.extractionTimeout();
        if (!collector.await(timeout)) {
            cancelQuietly(handle);
            throw new IllegalStateException("LLM memory extraction timed out after " + timeout);
        }
        Throwable error = collector.error();
        if (error != null) {
            throw error instanceof RuntimeException runtime
                    ? runtime
                    : new IllegalStateException("LLM memory extraction failed", error);
        }
        return collector.content();
    }

    /** 模型明确表示"没什么值得记的"。这与"模型没答上来"是两回事，不能混为一谈。 */
    private static boolean saysNone(String raw) {
        for (String line : raw.split("\\R")) {
            if (NONE.equalsIgnoreCase(line.trim())) {
                return true;
            }
        }
        return false;
    }

    private List<InferredMemory> parse(String raw, List<MemoryRecord> userRecords) {
        List<String> sourceIds = userRecords.stream().map(MemoryRecord::id).toList();
        List<InferredMemory> candidates = new ArrayList<>();
        for (String line : raw.split("\\R")) {
            if (candidates.size() >= policy.maxCandidates()) {
                break;
            }
            String cleaned = stripBullet(line);
            if (cleaned.isEmpty()) {
                continue;
            }
            String[] fields = cleaned.split(FIELD_SEPARATOR, 3);
            if (fields.length < 2) {
                continue;
            }
            MemoryKind kind = MemoryKind.parse(fields[0]);
            if (kind == null) {
                continue;
            }
            String content = fields[1].trim();
            if (content.length() < policy.minValueLength()) {
                continue;
            }
            double parsed = fields.length > 2 ? confidenceOf(fields[2]) : -1D;
            // 置信度缺失或越界都回落到策略默认值：那只是模型少写一个数，
            // 不该因此丢弃整条已经抽出来的候选。
            double confidence = parsed >= 0D ? parsed : policy.llmFallbackConfidence();
            candidates.add(new InferredMemory(
                    kind.targetLayer(),
                    kind.semanticKey(content),
                    kind.name(),
                    content,
                    confidence,
                    sourceIds,
                    String.format(Locale.ROOT, "LLM 抽取: 类型=%s 置信度=%.2f", kind.name(), confidence)));
        }
        return candidates;
    }

    /**
     * 模型常在行首加 {@code -} 或 {@code 1.}，两者叠加也不罕见（{@code - 1. FACT|…}）。
     * 提示词里已经要求不要，但解析端多容忍一层比整批回退划算。
     */
    private static String stripBullet(String line) {
        String current = line;
        for (int i = 0; i < 2; i++) {
            String next = current.replaceFirst("^\\s*(?:[-*•]|\\d+[.)、])\\s*", "").trim();
            if (next.equals(current)) {
                break;
            }
            current = next;
        }
        return current;
    }

    private static double confidenceOf(String raw) {
        try {
            double value = Double.parseDouble(raw.trim());
            return value >= 0D && value <= 1D ? value : -1D;
        } catch (NumberFormatException ignored) {
            return -1D;
        }
    }

    private static List<MemoryRecord> userRecords(List<MemoryRecord> shortTermMemories) {
        if (shortTermMemories == null) {
            return List.of();
        }
        return shortTermMemories.stream()
                .filter(record -> record != null
                        && !record.content().isBlank()
                        && RuleBasedMemoryCandidateExtractor.isUserMessage(record))
                .toList();
    }

    /**
     * 一批发言拼成一次调用，而不是每条发言一次调用：批量抽取看的本来就是
     * "这些话放一起说明了什么"，逐条问既贵又会丢掉跨句子的上下文。
     */
    private static String render(List<MemoryRecord> userRecords) {
        StringBuilder out = new StringBuilder();
        for (MemoryRecord record : userRecords) {
            out.append("- ").append(record.content().trim()).append('\n');
        }
        return out.toString().trim();
    }

    private static void cancelQuietly(StreamCancellationHandle handle) {
        if (handle == null) {
            return;
        }
        try {
            handle.cancel();
        } catch (RuntimeException ignored) {
            // 取消失败不改变抽取语义：超时后本就会回退到规则抽取。
        }
    }

    /** 模型可输出的三个类别，以及各自落到哪一层、要不要语义键。 */
    private enum MemoryKind {
        PROFILE("semantic"),
        PREFERENCE("long_term"),
        FACT("long_term");

        private final String targetLayer;

        MemoryKind(String targetLayer) {
            this.targetLayer = targetLayer;
        }

        String targetLayer() {
            return targetLayer;
        }

        /** 只有 PROFILE 需要语义键——它是"关于用户的稳定属性"，值得按键去重与覆盖。 */
        String semanticKey(String content) {
            return this == PROFILE
                    ? "profile:" + RuleBasedMemoryCandidateExtractor.normalizeSemanticKey(content)
                    : "";
        }

        static MemoryKind parse(String raw) {
            String upper = raw.trim().toUpperCase(Locale.ROOT);
            for (MemoryKind kind : values()) {
                if (kind.name().equals(upper)) {
                    return kind;
                }
            }
            return null;
        }
    }

    /**
     * 把流式回调收敛成一次阻塞读取。抽取发生在记忆治理的批处理里，
     * 没有任何流式通道可用，因此必须等模型说完再解析。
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
                throw new IllegalStateException("LLM memory extraction interrupted", ex);
            }
        }
    }
}
