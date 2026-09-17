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
import java.util.List;
import java.util.Objects;

/**
 * 记忆路由策略：判定"纠错 / 业务文档 / 情景回忆"三类轨迹的关键词表。
 *
 * <p>这些词表此前以字符串字面量写死在 {@code DefaultMemoryRouter#route} 中，所谓"语义路由"实际是
 * 关键词 contains。抽成载体后词表可由配置覆盖，内核依旧不依赖任何配置框架。
 *
 * <p>中文词表按原文匹配，拉丁词表按小写后的文本匹配，因此两组分开存放。
 */
public final class MemoryRoutingPolicy {

    /**
     * 路由方式。
     *
     * <p>默认 {@link #KEYWORD}：关键词包含匹配，行为与引入语义路由前完全一致。
     * {@link #LLM_WITH_KEYWORD_FALLBACK} 会让模型先做一次轻量分类，模型不可用、
     * 超时、输出为空或解析不出类别时一律退回关键词路由。
     */
    public enum RoutingMode {
        KEYWORD,
        LLM_WITH_KEYWORD_FALLBACK
    }

    /** 分类提示词里待替换的问题占位符。 */
    public static final String QUESTION_PLACEHOLDER = "{question}";

    /**
     * 默认分类提示词。要求模型**只输出一行**「类别 + 置信度」，不解释理由：
     * 路由器要的是可解析的结构，不是一段分析；自由文本会让解析无从下手。
     */
    public static final String DEFAULT_ROUTER_PROMPT = """
            你是一个记忆检索路由器。判断下面的用户问题该走哪条记忆轨迹，只输出一行，格式为：
            类别 置信度

            类别只能是以下四个之一：
            CORRECTION —— 用户在纠正之前的说法或结论（"不是…""改成…""你说错了"）
            BUSINESS —— 在问知识库/文档/制度/规则/接口/阈值等事实性内容
            EPISODIC —— 在回忆过去的对话、项目、决策、做过的事
            NONE —— 以上都不是

            置信度是 0 到 1 之间的小数，表示你有多确定。不要输出任何解释、前缀或标点以外的内容。

            用户问题：
            {question}
            """;

    private static final RoutingMode DEFAULT_ROUTING_MODE = RoutingMode.KEYWORD;
    /** 路由在每一轮对话的热路径上，超时必须远短于规划器的 30s。 */
    private static final Duration DEFAULT_ROUTER_TIMEOUT = Duration.ofSeconds(5);
    private static final double DEFAULT_MIN_CONFIDENCE = 0.6D;

    private final RoutingMode routingMode;
    private final Duration routerTimeout;
    private final String routerPrompt;
    private final double minConfidence;

    private static final List<String> DEFAULT_CORRECTION_KEYWORDS =
            List.of("不是", "错了", "改成", "以后别", "忘记");
    private static final List<String> DEFAULT_CORRECTION_KEYWORDS_LATIN =
            List.of("not anymore", "wrong", "correct", "change to", "forget");

    private static final List<String> DEFAULT_BUSINESS_KEYWORDS =
            List.of("知识库", "文档", "规则", "制度", "流程", "阈值", "接口", "API");
    private static final List<String> DEFAULT_BUSINESS_KEYWORDS_LATIN =
            List.of("knowledge", "document", "policy", "rule", "process", "threshold", "api");

    private static final List<String> DEFAULT_EPISODIC_KEYWORDS =
            List.of("上次", "之前", "历史", "项目", "决策", "讨论过", "做过", "长期记忆", "记忆", "记得");
    private static final List<String> DEFAULT_EPISODIC_KEYWORDS_LATIN =
            List.of("last time", "previous", "history", "project", "decision", "discussed",
                    "remember when", "long-term memory");

    private final List<String> correctionKeywords;
    private final List<String> correctionKeywordsLatin;
    private final List<String> businessKeywords;
    private final List<String> businessKeywordsLatin;
    private final List<String> episodicKeywords;
    private final List<String> episodicKeywordsLatin;

    private MemoryRoutingPolicy(Builder b) {
        this.correctionKeywords = copyOf(b.correctionKeywords, "correctionKeywords");
        this.correctionKeywordsLatin = copyOf(b.correctionKeywordsLatin, "correctionKeywordsLatin");
        this.businessKeywords = copyOf(b.businessKeywords, "businessKeywords");
        this.businessKeywordsLatin = copyOf(b.businessKeywordsLatin, "businessKeywordsLatin");
        this.episodicKeywords = copyOf(b.episodicKeywords, "episodicKeywords");
        this.episodicKeywordsLatin = copyOf(b.episodicKeywordsLatin, "episodicKeywordsLatin");
        this.routingMode = Objects.requireNonNull(b.routingMode, "routingMode must not be null");
        this.routerTimeout = Objects.requireNonNull(b.routerTimeout, "routerTimeout must not be null");
        if (b.routerTimeout.isZero() || b.routerTimeout.isNegative()) {
            throw new IllegalArgumentException("routerTimeout 必须为正数");
        }
        this.routerPrompt = normalizePrompt(b.routerPrompt);
        this.minConfidence = ratio(b.minConfidence, "minConfidence");
    }

    /** 分类结果的最低置信度；低于它的判定视为歧义，宁可多召回也不猜。 */
    public double minConfidence() {
        return minConfidence;
    }

    public RoutingMode routingMode() {
        return routingMode;
    }

    public Duration routerTimeout() {
        return routerTimeout;
    }

    public String routerPrompt() {
        return routerPrompt;
    }

    /** 把问题填进分类提示词。占位符缺失会让整份提示词失效，因此构造时就校验。 */
    public String renderRouterPrompt(String question) {
        return routerPrompt.replace(QUESTION_PLACEHOLDER, Objects.requireNonNullElse(question, ""));
    }

    public List<String> correctionKeywords() {
        return correctionKeywords;
    }

    public List<String> correctionKeywordsLatin() {
        return correctionKeywordsLatin;
    }

    public List<String> businessKeywords() {
        return businessKeywords;
    }

    public List<String> businessKeywordsLatin() {
        return businessKeywordsLatin;
    }

    public List<String> episodicKeywords() {
        return episodicKeywords;
    }

    public List<String> episodicKeywordsLatin() {
        return episodicKeywordsLatin;
    }

    public static MemoryRoutingPolicy defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    private static List<String> copyOf(List<String> values, String name) {
        return List.copyOf(Objects.requireNonNull(values, name + " must not be null"));
    }

    private static String normalizePrompt(String prompt) {
        String safe = Objects.requireNonNullElse(prompt, DEFAULT_ROUTER_PROMPT).trim();
        if (!safe.contains(QUESTION_PLACEHOLDER)) {
            throw new IllegalArgumentException("routerPrompt 必须包含占位符 " + QUESTION_PLACEHOLDER);
        }
        return safe;
    }

    private static double ratio(double value, String name) {
        if (value < 0D || value > 1D) {
            throw new IllegalArgumentException(name + " 必须落在 [0,1]");
        }
        return value;
    }

    public static final class Builder {
        private RoutingMode routingMode = DEFAULT_ROUTING_MODE;
        private Duration routerTimeout = DEFAULT_ROUTER_TIMEOUT;
        private String routerPrompt = DEFAULT_ROUTER_PROMPT;
        private double minConfidence = DEFAULT_MIN_CONFIDENCE;

        private List<String> correctionKeywords = DEFAULT_CORRECTION_KEYWORDS;
        private List<String> correctionKeywordsLatin = DEFAULT_CORRECTION_KEYWORDS_LATIN;
        private List<String> businessKeywords = DEFAULT_BUSINESS_KEYWORDS;
        private List<String> businessKeywordsLatin = DEFAULT_BUSINESS_KEYWORDS_LATIN;
        private List<String> episodicKeywords = DEFAULT_EPISODIC_KEYWORDS;
        private List<String> episodicKeywordsLatin = DEFAULT_EPISODIC_KEYWORDS_LATIN;

        public Builder correctionKeywords(List<String> correctionKeywords) {
            this.correctionKeywords = correctionKeywords;
            return this;
        }

        public Builder correctionKeywordsLatin(List<String> correctionKeywordsLatin) {
            this.correctionKeywordsLatin = correctionKeywordsLatin;
            return this;
        }

        public Builder businessKeywords(List<String> businessKeywords) {
            this.businessKeywords = businessKeywords;
            return this;
        }

        public Builder businessKeywordsLatin(List<String> businessKeywordsLatin) {
            this.businessKeywordsLatin = businessKeywordsLatin;
            return this;
        }

        public Builder episodicKeywords(List<String> episodicKeywords) {
            this.episodicKeywords = episodicKeywords;
            return this;
        }

        public Builder episodicKeywordsLatin(List<String> episodicKeywordsLatin) {
            this.episodicKeywordsLatin = episodicKeywordsLatin;
            return this;
        }

        public Builder routingMode(RoutingMode routingMode) {
            this.routingMode = routingMode;
            return this;
        }

        public Builder routerTimeout(Duration routerTimeout) {
            this.routerTimeout = routerTimeout;
            return this;
        }

        public Builder routerPrompt(String routerPrompt) {
            this.routerPrompt = routerPrompt;
            return this;
        }

        public Builder minConfidence(double minConfidence) {
            this.minConfidence = minConfidence;
            return this;
        }

        public MemoryRoutingPolicy build() {
            return new MemoryRoutingPolicy(this);
        }
    }
}
