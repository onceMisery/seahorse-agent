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

package com.miracle.ai.seahorse.agent.adapters.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.miracle.ai.seahorse.agent.adapters.spring.properties.MemoryProperties;
import com.miracle.ai.seahorse.agent.kernel.application.memory.DefaultMemoryRetrievalPipeline;
import com.miracle.ai.seahorse.agent.kernel.application.memory.DefaultMemoryRouter;
import com.miracle.ai.seahorse.agent.kernel.application.memory.LlmMemoryRouter;
import com.miracle.ai.seahorse.agent.kernel.policy.MemoryRoutingPolicy;
import com.miracle.ai.seahorse.agent.kernel.application.memory.MemoryEngineOptions;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.ClasspathMemoryRecallGoldenCaseRepository;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.GraphMemoryRecallChannel;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.HybridMemoryRecallPipeline;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.KeywordMemoryRecallChannel;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.LayeredScoredMemoryVectorPort;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.MemoryRecallEvaluationService;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.MemoryRecallGoldenHarnessService;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.ModelMemoryRecallReranker;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.RrfMemoryFusion;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.VectorMemoryRecallChannel;
import com.miracle.ai.seahorse.agent.kernel.application.memory.retrieval.VectorSearchScoredMemoryVectorPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.CorrectionLedgerPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.LongTermMemoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryAliasPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryBusinessDocumentRetrieverPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryFusionPolicy;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryGraphPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryKeywordSearchPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryLifecyclePort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRecallChannelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRecallFusionPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRecallGoldenCaseRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRecallRerankerPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRetrievalPipelinePort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRouterPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.StreamingChatModelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryTraceRecorder;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryVectorPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.ProfileMemoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.ScoredMemoryVectorPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.SemanticMemoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.ShortTermMemoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.EmbeddingModelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.RerankModelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.observation.ObservationPort;
import com.miracle.ai.seahorse.agent.ports.outbound.vector.VectorSearchPort;
import com.miracle.ai.seahorse.agent.ports.inbound.memory.MemoryRecallEvaluationInboundPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Spec §9.2：memory recall 子能力域 auto configuration（最后一刀）。
 *
 * <p>从原 {@link SeahorseAgentKernelMemoryAutoConfiguration} 拆出 14 个 recall 相关 bean，
 * 聚焦"混合召回 + 重排 + 多通道融合 + golden harness"能力域：
 *
 * <ul>
 *     <li>{@link DefaultMemoryRouter}：路由决策（layer / track 选择）。</li>
 *     <li>{@link DefaultMemoryRetrievalPipeline}：传统单通道 fallback（hybrid 关闭时启用）。</li>
 *     <li>{@link MemoryFusionPolicy} + {@link RrfMemoryFusion}：RRF 融合策略与默认 fusion port。</li>
 *     <li>{@link ModelMemoryRecallReranker} + noop fallback。</li>
 *     <li>{@link VectorSearchScoredMemoryVectorPort} + {@link LayeredScoredMemoryVectorPort}：
 *         两种 vector port 实现，按 vector-search-enabled 切换。</li>
 *     <li>3 个 recall channel（vector / keyword / graph）。</li>
 *     <li>{@link HybridMemoryRecallPipeline}：默认 hybrid recall 主线。</li>
 *     <li>{@link MemoryRecallEvaluationService} + {@link MemoryRecallGoldenHarnessService} +
 *         {@link ClasspathMemoryRecallGoldenCaseRepository}：召回评测套件。</li>
 * </ul>
 *
 * <p>所有 @ConditionalOnBean / @ConditionalOnProperty / @ConditionalOnExpression 与
 * @ConditionalOnMissingBean 完全保留，property key 与历史一致。
 */
@Configuration(proxyBeanMethods = false)
@AutoConfigureAfter(SeahorseAgentKernelMemoryAutoConfiguration.class)
@EnableConfigurationProperties(MemoryProperties.class)
public class SeahorseAgentMemoryRecallAutoConfiguration {

    /**
     * 记忆路由器：默认关键词路由，配置切成 {@code llm-with-keyword-fallback} 且模型端口可用时
     * 才换成语义路由。
     *
     * <p>模型端口不可用时静默退回关键词路由，而不是让上下文启动失败——路由是检索的入口，
     * 一个可选的增强不该成为整条记忆链路的单点。
     */
    @Bean
    @ConditionalOnMissingBean(MemoryRouterPort.class)
    public MemoryRouterPort seahorseMemoryRouter(
            ObjectProvider<MemoryRoutingPolicy> memoryRoutingPolicy,
            ObjectProvider<StreamingChatModelPort> modelPort) {
        MemoryRoutingPolicy policy = memoryRoutingPolicy.getIfAvailable(MemoryRoutingPolicy::defaults);
        StreamingChatModelPort model = modelPort.getIfAvailable();
        if (policy.routingMode() == MemoryRoutingPolicy.RoutingMode.LLM_WITH_KEYWORD_FALLBACK
                && model != null) {
            return new LlmMemoryRouter(model, policy);
        }
        return new DefaultMemoryRouter(policy);
    }

    @Bean
    @ConditionalOnBean({ShortTermMemoryPort.class, LongTermMemoryPort.class, SemanticMemoryPort.class})
    @ConditionalOnMissingBean(MemoryRetrievalPipelinePort.class)
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "hybrid-enabled",
            havingValue = "false")
    public DefaultMemoryRetrievalPipeline seahorseMemoryRetrievalPipeline(
            ShortTermMemoryPort shortTermMemoryPort,
            LongTermMemoryPort longTermMemoryPort,
            SemanticMemoryPort semanticMemoryPort,
            ObjectProvider<ProfileMemoryPort> profileMemoryPort,
            ObjectProvider<CorrectionLedgerPort> correctionLedgerPort,
            ObjectProvider<MemoryRouterPort> memoryRouterPort,
            ObjectProvider<MemoryVectorPort> memoryVectorPort,
            ObjectProvider<MemoryBusinessDocumentRetrieverPort> businessDocumentRetrieverPort,
            ObjectProvider<MemoryLifecyclePort> memoryLifecyclePort,
            ObjectProvider<ObjectMapper> objectMapperProvider,
            MemoryProperties memoryProperties) {
        ObjectMapper objectMapper = objectMapperProvider.getIfAvailable(ObjectMapper::new);
        MemoryEngineOptions options = new MemoryEngineOptions(
                memoryProperties.getShortTermLimit(),
                memoryProperties.getLongTermLimit(),
                memoryProperties.getSemanticLimit(),
                memoryProperties.isCaptureEnabled());
        return new DefaultMemoryRetrievalPipeline(
                shortTermMemoryPort,
                longTermMemoryPort,
                semanticMemoryPort,
                objectMapper,
                options,
                profileMemoryPort.getIfAvailable(ProfileMemoryPort::noop),
                correctionLedgerPort.getIfAvailable(CorrectionLedgerPort::noop),
                memoryRouterPort.getIfAvailable(DefaultMemoryRouter::new),
                memoryVectorPort.getIfAvailable(MemoryVectorPort::noop),
                businessDocumentRetrieverPort.getIfAvailable(MemoryBusinessDocumentRetrieverPort::noop),
                memoryLifecyclePort.getIfAvailable(MemoryLifecyclePort::noop));
    }

    @Bean
    @ConditionalOnMissingBean(MemoryFusionPolicy.class)
    public MemoryFusionPolicy seahorseMemoryFusionPolicy(MemoryProperties memoryProperties) {
        MemoryProperties.Recall recall = memoryProperties.getRecall();
        return new MemoryFusionPolicy(
                recall.getRrfK(),
                recall.getDecayLambda(),
                recall.getFinalTopK(),
                recall.isTimeDecayEnabled(),
                recall.getChannelTimeoutMs(),
                Map.copyOf(recall.getChannelWeights()));
    }

    @Bean
    @ConditionalOnMissingBean(MemoryRecallFusionPort.class)
    public RrfMemoryFusion seahorseRrfMemoryFusion() {
        return new RrfMemoryFusion();
    }

    @Bean
    @ConditionalOnBean(RerankModelPort.class)
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "rerank-enabled",
            havingValue = "true")
    @ConditionalOnMissingBean(MemoryRecallRerankerPort.class)
    public ModelMemoryRecallReranker seahorseModelMemoryRecallReranker(
            RerankModelPort rerankModelPort,
            MemoryProperties memoryProperties) {
        MemoryProperties.Recall recall = memoryProperties.getRecall();
        return new ModelMemoryRecallReranker(rerankModelPort,
                recall.getRerankModel(),
                recall.getRerankInputTopK(),
                recall.getRerankMaxTextChars());
    }

    @Bean
    @ConditionalOnMissingBean(MemoryRecallRerankerPort.class)
    public MemoryRecallRerankerPort seahorseMemoryRecallRerankerPort() {
        return MemoryRecallRerankerPort.noop();
    }

    @Bean
    @ConditionalOnBean({
            ShortTermMemoryPort.class,
            LongTermMemoryPort.class,
            SemanticMemoryPort.class,
            VectorSearchPort.class,
            EmbeddingModelPort.class
    })
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "hybrid-enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "vector-search-enabled",
            havingValue = "true")
    @ConditionalOnMissingBean(ScoredMemoryVectorPort.class)
    public VectorSearchScoredMemoryVectorPort seahorseVectorSearchScoredMemoryVectorPort(
            VectorSearchPort vectorSearchPort,
            EmbeddingModelPort embeddingModelPort,
            MemoryProperties memoryProperties) {
        MemoryProperties.Recall recall = memoryProperties.getRecall();
        return new VectorSearchScoredMemoryVectorPort(
                vectorSearchPort,
                embeddingModelPort,
                recall.getVectorCollection(),
                recall.getEmbeddingModel());
    }

    @Bean
    @ConditionalOnBean({ShortTermMemoryPort.class, LongTermMemoryPort.class, SemanticMemoryPort.class})
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "hybrid-enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(ScoredMemoryVectorPort.class)
    public ScoredMemoryVectorPort seahorseScoredMemoryVectorPort(ObjectProvider<MemoryVectorPort> memoryVectorPort,
                                                                 ShortTermMemoryPort shortTermPort,
                                                                 LongTermMemoryPort longTermPort,
                                                                 SemanticMemoryPort semanticPort) {
        return new LayeredScoredMemoryVectorPort(
                memoryVectorPort.getIfAvailable(MemoryVectorPort::noop),
                shortTermPort,
                longTermPort,
                semanticPort);
    }

    @Bean
    @ConditionalOnBean(ScoredMemoryVectorPort.class)
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "hybrid-enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "seahorseVectorMemoryRecallChannel")
    public VectorMemoryRecallChannel seahorseVectorMemoryRecallChannel(ScoredMemoryVectorPort vectorPort) {
        return new VectorMemoryRecallChannel(vectorPort);
    }

    @Bean
    @ConditionalOnBean(MemoryKeywordSearchPort.class)
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "hybrid-enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "seahorseKeywordMemoryRecallChannel")
    public KeywordMemoryRecallChannel seahorseKeywordMemoryRecallChannel(MemoryKeywordSearchPort keywordSearchPort) {
        return new KeywordMemoryRecallChannel(keywordSearchPort);
    }

    @Bean
    @ConditionalOnBean(MemoryGraphPort.class)
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "hybrid-enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "seahorseGraphMemoryRecallChannel")
    public GraphMemoryRecallChannel seahorseGraphMemoryRecallChannel(
            MemoryGraphPort graphPort,
            MemoryProperties memoryProperties) {
        return new GraphMemoryRecallChannel(graphPort, memoryProperties.getRecall().getGraphMaxHops());
    }

    @Bean
    @ConditionalOnBean({ShortTermMemoryPort.class, LongTermMemoryPort.class, SemanticMemoryPort.class})
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.memory.recall", name = "hybrid-enabled",
            havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(MemoryRetrievalPipelinePort.class)
    public HybridMemoryRecallPipeline seahorseHybridMemoryRecallPipeline(
            ShortTermMemoryPort shortTermMemoryPort,
            LongTermMemoryPort longTermMemoryPort,
            SemanticMemoryPort semanticMemoryPort,
            ObjectProvider<ProfileMemoryPort> profileMemoryPort,
            ObjectProvider<CorrectionLedgerPort> correctionLedgerPort,
            ObjectProvider<MemoryRouterPort> memoryRouterPort,
            ObjectProvider<MemoryBusinessDocumentRetrieverPort> businessDocumentRetrieverPort,
            ObjectProvider<MemoryLifecyclePort> memoryLifecyclePort,
            ObjectProvider<MemoryAliasPort> memoryAliasPort,
            ObjectProvider<ObjectMapper> objectMapperProvider,
            List<MemoryRecallChannelPort> recallChannels,
            MemoryRecallFusionPort recallFusionPort,
            MemoryRecallRerankerPort recallRerankerPort,
            MemoryFusionPolicy fusionPolicy,
            ObjectProvider<MemoryTraceRecorder> traceRecorder,
            ObjectProvider<ObservationPort> observationPort,
            @Qualifier("ragRetrievalThreadPoolExecutor") ObjectProvider<Executor> recallExecutor,
            MemoryProperties memoryProperties) {
        ObjectMapper objectMapper = objectMapperProvider.getIfAvailable(ObjectMapper::new);
        return HybridMemoryRecallPipeline.builder(
                        shortTermMemoryPort,
                        longTermMemoryPort,
                        semanticMemoryPort,
                        objectMapper,
                        profileMemoryPort.getIfAvailable(ProfileMemoryPort::noop),
                        correctionLedgerPort.getIfAvailable(CorrectionLedgerPort::noop),
                        memoryRouterPort.getIfAvailable(DefaultMemoryRouter::new),
                        businessDocumentRetrieverPort.getIfAvailable(MemoryBusinessDocumentRetrieverPort::noop),
                        memoryLifecyclePort.getIfAvailable(MemoryLifecyclePort::noop))
                .channels(recallChannels)
                .fusionPort(recallFusionPort)
                .fusionPolicy(fusionPolicy)
                .channelTopK(memoryProperties.getRecall().getChannelTopK())
                .traceRecorder(traceRecorder.getIfAvailable(MemoryTraceRecorder::noop))
                .recallExecutor(recallExecutor.getIfAvailable())
                .memoryAliasPort(memoryAliasPort.getIfAvailable(MemoryAliasPort::noop))
                .recallRerankerPort(recallRerankerPort)
                .observationPort(observationPort.getIfAvailable(ObservationPort::noop))
                .build();
    }

    @Bean
    @ConditionalOnBean(MemoryRetrievalPipelinePort.class)
    @ConditionalOnMissingBean(MemoryRecallEvaluationInboundPort.class)
    public MemoryRecallGoldenHarnessService seahorseMemoryRecallEvaluationInboundPort(
            MemoryRetrievalPipelinePort retrievalPipelinePort,
            ObjectProvider<MemoryRecallGoldenCaseRepositoryPort> repositoryPort,
            ObjectProvider<ObservationPort> observationPort) {
        MemoryRecallEvaluationService evaluationService = new MemoryRecallEvaluationService(
                retrievalPipelinePort,
                observationPort.getIfAvailable(ObservationPort::noop));
        return new MemoryRecallGoldenHarnessService(
                repositoryPort.getIfAvailable(MemoryRecallGoldenCaseRepositoryPort::empty),
                evaluationService,
                observationPort.getIfAvailable(ObservationPort::noop));
    }

    @Bean
    @ConditionalOnMissingBean(MemoryRecallGoldenCaseRepositoryPort.class)
    public ClasspathMemoryRecallGoldenCaseRepository seahorseClasspathGoldenCaseRepository(
            ObjectProvider<ObjectMapper> objectMapper) {
        return new ClasspathMemoryRecallGoldenCaseRepository(
                objectMapper.getIfAvailable(ObjectMapper::new),
                Thread.currentThread().getContextClassLoader(),
                ClasspathMemoryRecallGoldenCaseRepository.DEFAULT_ROOT);
    }

}
