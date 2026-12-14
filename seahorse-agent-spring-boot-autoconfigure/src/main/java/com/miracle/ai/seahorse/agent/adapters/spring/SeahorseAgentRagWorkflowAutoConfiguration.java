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

import com.miracle.ai.seahorse.agent.adapters.ai.JinaRerankModelAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.retrieval.NoOpQueryRewriteAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.workflow.KernelWorkflowVisualizationService;
import com.miracle.ai.seahorse.agent.kernel.application.workflow.WorkflowEventPublisher;
import com.miracle.ai.seahorse.agent.ports.inbound.workflow.WorkflowVisualizationInboundPort;
import com.miracle.ai.seahorse.agent.ports.outbound.retrieval.QueryRewritePort;
import com.miracle.ai.seahorse.agent.ports.outbound.retrieval.RerankModelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRunRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.auth.CurrentUserPort;
import com.miracle.ai.seahorse.agent.ports.outbound.workflow.WorkflowVisualizationRepositoryPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Auto-configuration for Advanced RAG (Module 09) and Workflow Visualization (Module 08).
 *
 * <p>Registers the following beans:
 * <ul>
 *   <li>{@link JinaRerankModelAdapter} — when {@code seahorse-agent.jina.api-key} is set
 *       (legacy {@code seahorse.agent.jina.api-key} remains supported)</li>
 *   <li>{@link NoOpQueryRewriteAdapter} — when no other {@link QueryRewritePort} bean exists</li>
 *   <li>{@link KernelWorkflowVisualizationService} — when repository port is available</li>
 *   <li>{@link WorkflowEventPublisher} — always</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class SeahorseAgentRagWorkflowAutoConfiguration {

    // ── Module 09: Advanced RAG ──────────────────────────────────────

    /**
     * Jina AI rerank model adapter, activated only when the API key is provided.
     */
    @Bean
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.jina", name = "api-key")
    @ConditionalOnMissingBean(name = "advancedRagRerankModelPort")
    public RerankModelPort jinaRerankModelAdapter(Environment environment) {
        String apiKey = resolveProperty(environment,
                "seahorse-agent.jina.api-key", "seahorse.agent.jina.api-key");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "seahorse-agent.jina.api-key must not be blank when Jina rerank is enabled");
        }
        String model = resolveProperty(environment,
                "seahorse-agent.jina.rerank-model", "seahorse.agent.jina.rerank-model");
        return new JinaRerankModelAdapter(apiKey,
                model == null || model.isBlank() ? "jina-reranker-v2-base-multilingual" : model.trim());
    }

    private static String resolveProperty(Environment environment, String canonicalName, String legacyName) {
        String value = environment.getProperty(canonicalName);
        if (value == null || value.isBlank()) {
            value = environment.getProperty(legacyName);
        }
        return value;
    }

    /**
     * No-op query rewrite adapter, used when no LLM-based rewriting is configured.
     */
    @Bean
    @ConditionalOnMissingBean(name = "advancedRagQueryRewritePort")
    public QueryRewritePort noOpQueryRewriteAdapter() {
        return new NoOpQueryRewriteAdapter();
    }

    // ── Module 08: Workflow Visualization ────────────────────────────

    /**
     * Workflow visualization service — builds DAG from persisted execution steps.
     */
    @Bean
    @ConditionalOnBean(WorkflowVisualizationRepositoryPort.class)
    @ConditionalOnMissingBean(WorkflowVisualizationInboundPort.class)
    public KernelWorkflowVisualizationService workflowVisualizationService(
            WorkflowVisualizationRepositoryPort repository,
            ObjectProvider<AgentRunRepositoryPort> agentRunRepositoryPort,
            ObjectProvider<CurrentUserPort> currentUserPort) {
        return new KernelWorkflowVisualizationService(
                repository,
                agentRunRepositoryPort.getIfAvailable(),
                currentUserPort.getIfAvailable());
    }

    /**
     * Workflow event publisher for real-time step updates via SSE.
     */
    @Bean
    @ConditionalOnMissingBean(WorkflowEventPublisher.class)
    public WorkflowEventPublisher workflowEventPublisher() {
        return new WorkflowEventPublisher();
    }
}
