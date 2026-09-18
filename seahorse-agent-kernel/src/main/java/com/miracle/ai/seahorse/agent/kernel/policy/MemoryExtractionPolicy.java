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

package com.miracle.ai.seahorse.agent.kernel.policy;

import java.time.Duration;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 规则式记忆候选抽取策略：正则模式、置信度与最小取值长度。
 *
 * <p>这些模式与置信度此前写死在 {@code RuleBasedMemoryCandidateExtractor} 中；置信度是拍定的常数
 * （0.75 / 0.7），并不反映模型或统计得出的事实可靠程度。抽成载体后可按租户调整。
 */
public final class MemoryExtractionPolicy {

    /**
     * 抽取方式。
     *
     * <ul>
     *   <li>{@code RULE} —— 正则匹配，默认，行为与引入 LLM 抽取前完全一致。</li>
     *   <li>{@code LLM_WITH_RULE_FALLBACK} —— 模型抽取，失败时退回正则。</li>
     * </ul>
     */
    public enum ExtractionMode {
        RULE,
        LLM_WITH_RULE_FALLBACK
    }

    /** 抽取提示词里待替换的用户发言占位符。 */
    public static final String UTTERANCES_PLACEHOLDER = "{utterances}";
    /** 抽取提示词里待替换的候选上限占位符。 */
    public static final String MAX_CANDIDATES_PLACEHOLDER = "{maxCandidates}";

    /**
     * 默认抽取提示词。要求模型**每行输出一条**、字段用竖线分隔、不解释理由：
     * 抽取器要的是可解析的结构；一旦允许自由发挥，解析就无从下手，
     * 而"解析不出来"只能整批回退，等于这次调用白跑。
     */
    public static final String DEFAULT_EXTRACTION_PROMPT = """
            你是一个记忆抽取器。从下面的用户发言中抽取值得长期记住的事实与偏好。

            每条输出一行，三个字段用竖线分隔，格式为：
            类型|内容|置信度

            类型只能是以下三个之一：
            PROFILE —— 身份、职业、所在地、技术栈等稳定属性
            PREFERENCE —— 偏好、习惯、常用工具
            FACT —— 其他明确且长期有效的事实

            内容写成第三人称陈述句，去掉"我"这类主语，例如"使用 Java 17 与 Spring Boot 3"。
            置信度是 0 到 1 之间的小数，表示你有多确定这条值得记住。

            最多输出 {maxCandidates} 条。如果确实没有值得记住的内容，只输出一行 NONE。
            不要输出任何解释、标题、序号前缀或代码块。

            用户发言：
            {utterances}
            """;

    private static final ExtractionMode DEFAULT_EXTRACTION_MODE = ExtractionMode.RULE;
    /**
     * 抽取按"一批发言一次调用"跑，不在每轮对话的热路径上，因此比路由的 5s 宽；
     * 但它仍在记忆治理的批处理里，卡太久会拖住整批，故取 15s 而非规划器的 30s。
     */
    private static final Duration DEFAULT_EXTRACTION_TIMEOUT = Duration.ofSeconds(15);
    private static final int DEFAULT_MAX_CANDIDATES = 5;
    /** 模型没给置信度时采用的值。与规则抽取的 0.7 同档，不凭空拔高。 */
    private static final double DEFAULT_LLM_FALLBACK_CONFIDENCE = 0.7D;

    private final ExtractionMode extractionMode;
    private final Duration extractionTimeout;
    private final String extractionPrompt;
    private final int maxCandidates;
    private final double llmFallbackConfidence;

    private static final String DEFAULT_PROFILE_PATTERN = "我(?:是|在|做|从事|负责|擅长|来自)(.{2,30})";
    private static final String DEFAULT_PREFERENCE_PATTERN = "我(?:喜欢|偏好|习惯|常用|prefer|like)(.{2,30})";
    /** 需求声明模式；当前抽取器尚未启用该模式，保留以便按配置打开。 */
    private static final String DEFAULT_NEED_PATTERN = "我(?:需要|想要|希望|想|要)(.{2,30})";

    private static final double DEFAULT_PROFILE_CONFIDENCE = 0.75D;
    private static final double DEFAULT_PREFERENCE_CONFIDENCE = 0.7D;
    private static final int DEFAULT_MIN_VALUE_LENGTH = 2;

    private final Pattern profilePattern;
    private final Pattern preferencePattern;
    private final Pattern needPattern;
    private final double profileConfidence;
    private final double preferenceConfidence;
    private final int minValueLength;

    private MemoryExtractionPolicy(Builder b) {
        this.profilePattern = compile(b.profilePattern, "profilePattern");
        this.preferencePattern = compile(b.preferencePattern, "preferencePattern");
        this.needPattern = compile(b.needPattern, "needPattern");
        this.profileConfidence = requireConfidence(b.profileConfidence, "profileConfidence");
        this.preferenceConfidence = requireConfidence(b.preferenceConfidence, "preferenceConfidence");
        if (b.minValueLength < 0) {
            throw new IllegalArgumentException("minValueLength 必须 >= 0");
        }
        this.minValueLength = b.minValueLength;
        this.extractionMode = Objects.requireNonNull(b.extractionMode, "extractionMode must not be null");
        this.extractionTimeout = Objects.requireNonNull(b.extractionTimeout,
                "extractionTimeout must not be null");
        if (b.extractionTimeout.isZero() || b.extractionTimeout.isNegative()) {
            throw new IllegalArgumentException("extractionTimeout 必须为正数");
        }
        this.extractionPrompt = normalizePrompt(b.extractionPrompt);
        if (b.maxCandidates < 1) {
            throw new IllegalArgumentException("maxCandidates 必须 >= 1");
        }
        this.maxCandidates = b.maxCandidates;
        this.llmFallbackConfidence = requireConfidence(b.llmFallbackConfidence, "llmFallbackConfidence");
    }

    public ExtractionMode extractionMode() {
        return extractionMode;
    }

    public Duration extractionTimeout() {
        return extractionTimeout;
    }

    public String extractionPrompt() {
        return extractionPrompt;
    }

    /** 单次调用最多接受多少条候选；超出部分丢弃，避免模型一口气复述整段对话。 */
    public int maxCandidates() {
        return maxCandidates;
    }

    /** 模型输出没带置信度时采用的值。 */
    public double llmFallbackConfidence() {
        return llmFallbackConfidence;
    }

    /** 把用户发言与候选上限填进抽取提示词。 */
    public String renderExtractionPrompt(String utterances, int maxCandidates) {
        return extractionPrompt
                .replace(UTTERANCES_PLACEHOLDER, Objects.requireNonNullElse(utterances, ""))
                .replace(MAX_CANDIDATES_PLACEHOLDER, String.valueOf(maxCandidates));
    }

    public Pattern profilePattern() {
        return profilePattern;
    }

    public Pattern preferencePattern() {
        return preferencePattern;
    }

    public Pattern needPattern() {
        return needPattern;
    }

    public double profileConfidence() {
        return profileConfidence;
    }

    public double preferenceConfidence() {
        return preferenceConfidence;
    }

    public int minValueLength() {
        return minValueLength;
    }

    public static MemoryExtractionPolicy defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    private static Pattern compile(String regex, String name) {
        Objects.requireNonNull(regex, name + " must not be null");
        try {
            return Pattern.compile(regex);
        } catch (PatternSyntaxException ex) {
            throw new IllegalArgumentException(name + " 不是合法正则: " + regex, ex);
        }
    }

    private static double requireConfidence(double value, String name) {
        if (Double.isNaN(value) || value < 0 || value > 1) {
            throw new IllegalArgumentException(name + " 必须在 [0, 1] 之间");
        }
        return value;
    }

    /**
     * 提示词必须带上两个占位符，否则渲染出来的提示词不会告诉模型"抽什么"和"抽几条"，
     * 模型要么自由发挥要么沉默——两种情况都只能整批回退。
     */
    private static String normalizePrompt(String prompt) {
        String safe = Objects.requireNonNullElse(prompt, DEFAULT_EXTRACTION_PROMPT).trim();
        if (safe.isEmpty()) {
            return DEFAULT_EXTRACTION_PROMPT;
        }
        if (!safe.contains(UTTERANCES_PLACEHOLDER) || !safe.contains(MAX_CANDIDATES_PLACEHOLDER)) {
            throw new IllegalArgumentException("extractionPrompt 必须包含 "
                    + UTTERANCES_PLACEHOLDER + " 与 " + MAX_CANDIDATES_PLACEHOLDER);
        }
        return safe;
    }

    public static final class Builder {
        private ExtractionMode extractionMode = DEFAULT_EXTRACTION_MODE;
        private Duration extractionTimeout = DEFAULT_EXTRACTION_TIMEOUT;
        private String extractionPrompt = DEFAULT_EXTRACTION_PROMPT;
        private int maxCandidates = DEFAULT_MAX_CANDIDATES;
        private double llmFallbackConfidence = DEFAULT_LLM_FALLBACK_CONFIDENCE;

        private String profilePattern = DEFAULT_PROFILE_PATTERN;
        private String preferencePattern = DEFAULT_PREFERENCE_PATTERN;
        private String needPattern = DEFAULT_NEED_PATTERN;
        private double profileConfidence = DEFAULT_PROFILE_CONFIDENCE;
        private double preferenceConfidence = DEFAULT_PREFERENCE_CONFIDENCE;
        private int minValueLength = DEFAULT_MIN_VALUE_LENGTH;

        public Builder profilePattern(String profilePattern) {
            this.profilePattern = profilePattern;
            return this;
        }

        public Builder preferencePattern(String preferencePattern) {
            this.preferencePattern = preferencePattern;
            return this;
        }

        public Builder needPattern(String needPattern) {
            this.needPattern = needPattern;
            return this;
        }

        public Builder profileConfidence(double profileConfidence) {
            this.profileConfidence = profileConfidence;
            return this;
        }

        public Builder preferenceConfidence(double preferenceConfidence) {
            this.preferenceConfidence = preferenceConfidence;
            return this;
        }

        public Builder minValueLength(int minValueLength) {
            this.minValueLength = minValueLength;
            return this;
        }

        public Builder extractionMode(ExtractionMode extractionMode) {
            this.extractionMode = extractionMode;
            return this;
        }

        public Builder extractionTimeout(Duration extractionTimeout) {
            this.extractionTimeout = extractionTimeout;
            return this;
        }

        public Builder extractionPrompt(String extractionPrompt) {
            this.extractionPrompt = extractionPrompt;
            return this;
        }

        public Builder maxCandidates(int maxCandidates) {
            this.maxCandidates = maxCandidates;
            return this;
        }

        public Builder llmFallbackConfidence(double llmFallbackConfidence) {
            this.llmFallbackConfidence = llmFallbackConfidence;
            return this;
        }

        public MemoryExtractionPolicy build() {
            return new MemoryExtractionPolicy(this);
        }
    }
}
