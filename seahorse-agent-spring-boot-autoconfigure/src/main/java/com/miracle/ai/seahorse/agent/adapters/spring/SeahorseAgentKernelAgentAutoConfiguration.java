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
import com.miracle.ai.seahorse.agent.adapters.spring.properties.TaskPlanningProperties;
import com.miracle.ai.seahorse.agent.adapters.web.AdvancedFeatureGate;
import com.miracle.ai.seahorse.agent.adapters.web.ProductMode;
import com.miracle.ai.seahorse.agent.kernel.application.agent.AgentLoopDependencies;
import com.miracle.ai.seahorse.agent.kernel.application.agent.AgentFinalModelTurnPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.AgentStreamEmitter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.CatalogBackedToolPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.GovernedToolExecutionPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.InMemoryToolRegistry;
import com.miracle.ai.seahorse.agent.kernel.application.agent.KernelAgentLoop;
import com.miracle.ai.seahorse.agent.kernel.application.agent.KernelAgentLoopOptions;
import com.miracle.ai.seahorse.agent.kernel.application.agent.ModelContextEnvelopeOptions;
import com.miracle.ai.seahorse.agent.kernel.application.agent.LocalGovernedToolExecutionPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.LocalToolGatewayPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.MarkdownNormalizer;
import com.miracle.ai.seahorse.agent.kernel.application.agent.McpToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.ToolCallParser;
import com.miracle.ai.seahorse.agent.kernel.application.agent.output.DdlSafetyOutputValidator;
import com.miracle.ai.seahorse.agent.kernel.application.agent.output.JsonSchemaOutputValidator;
import com.miracle.ai.seahorse.agent.kernel.application.agent.output.OutputGovernanceService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.output.SelfHealingOutputRepairService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.AgentApprovalWaitHandler;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.AgentRunStepRecorder;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentRunWorkerService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentRunResumeService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.RepositoryAgentApprovalWaitHandler;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.RepositoryAgentRunStepRecorder;
import com.miracle.ai.seahorse.agent.kernel.application.agent.handoff.KernelAgentHandoffService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.handoff.LocalAgentAsToolPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.connector.OpenApiAwareToolRegistryPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.connector.OpenApiToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.AgentToolJsonSupport;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.ChartVisualizationToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.FrontendDesignToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.GetDateTimeToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.GenerationToolArtifactPublicationPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.GitHubRepositoryReaderToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.ImageGenerationToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.KernelToolResultSpillService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.LoadSkillResourceToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.policy.TaskPlanningPolicy;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.DescribedToolPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.MemoryForgetToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.MemoryReadToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.MemoryWriteToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.NewsletterGenerationToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.PptGenerationToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.QueryMetadataToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.SandboxBrowserToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.SandboxFileConvertToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.SandboxPythonToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.SearchKnowledgeBaseToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.ToolSearchToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.ToolResultReadToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.ToolResultSpillOptions;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.WebFetchToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.WebSearchToolPortAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.agent.web.WebFetchSafetyPolicy;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.policy.ToolPolicyRequest;
import com.miracle.ai.seahorse.agent.kernel.application.memory.DefaultContextWeaver;
import com.miracle.ai.seahorse.agent.kernel.application.mcp.KernelMcpOrchestrator;
import com.miracle.ai.seahorse.agent.kernel.application.retrieval.KernelRetrievalEngine;
import com.miracle.ai.seahorse.agent.kernel.application.trace.KernelRagTraceRecorder;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunLeaseInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunQueryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunWorkerInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.QuotaManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.SandboxRuntimeInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.memory.MemoryGovernanceInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.memory.MemoryManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentCheckpointRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRunLeaseRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRunRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentArtifactRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRunEventBufferPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentToolBindingRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ApprovalRequestQueryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ConnectorCredentialBindingRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ConnectorRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.OutputRepairModelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.OutputValidationRecordPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.OutputValidatorPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolApprovalRequestRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolCatalogRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolGatewayPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolInvocationAuditPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolInvocationIdempotencyPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolInvocationUsagePort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolArtifactPublicationPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolOutputRedactionPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolPolicyPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolProviderExposurePolicyPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolResourceAccessPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolRegistryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolResultSpillPort;
import com.miracle.ai.seahorse.agent.ports.outbound.mcp.McpToolRegistryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.ContextWeaverPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryEnginePort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryIngestionWorkflowPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.ChatModelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.ImageGenerationPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.ModelContextWindowPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.StreamingChatModelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.TokenCounterPort;
import com.miracle.ai.seahorse.agent.ports.outbound.observation.ObservationPort;
import com.miracle.ai.seahorse.agent.ports.outbound.auth.CurrentUserPort;
import com.miracle.ai.seahorse.agent.ports.outbound.cache.KeyValueCachePort;
import com.miracle.ai.seahorse.agent.ports.outbound.credential.CredentialMaterial;
import com.miracle.ai.seahorse.agent.ports.outbound.credential.CredentialProviderPort;
import com.miracle.ai.seahorse.agent.ports.outbound.source.GitHubRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.storage.ObjectStoragePort;
import com.miracle.ai.seahorse.agent.ports.outbound.web.WebFetchPort;
import com.miracle.ai.seahorse.agent.ports.outbound.web.WebSearchPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Primary;
import org.springframework.core.type.AnnotatedTypeMetadata;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AgentLoop 鑷姩瑁呴厤銆傞粯璁ゅ叧闂紝浠呭湪鏄惧紡鎵撳紑 agent-mode-enabled 鍚庣敓鏁堛€?
 */
@AutoConfiguration
@AutoConfigureAfter({
        SeahorseAgentStorageAdapterAutoConfiguration.class,
        SeahorseAgentCacheAdapterAutoConfiguration.class,
        SeahorseAgentKernelMemoryAutoConfiguration.class,
        SeahorseAgentKernelRegistryAutoConfiguration.class,
        SeahorseAgentKernelRetrievalAutoConfiguration.class
})
@ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.kernel", name = "enabled", havingValue = "true",
        matchIfMissing = true)
@EnableConfigurationProperties(TaskPlanningProperties.class)
public class SeahorseAgentKernelAgentAutoConfiguration {

    private static final String PROP_AGENT_ENABLED = "seahorse-agent.chat.agent-mode-enabled";
    private static final String PROP_WEB_TASK_AGENT_ENABLED = "seahorse-agent.chat.web-task-agent-enabled";
    private static final String PROP_MAX_STEPS = "seahorse-agent.chat.agent.max-steps";
    private static final String PROP_PER_TOOL_TIMEOUT = "seahorse-agent.chat.agent.per-tool-timeout";
    private static final String PROP_MODEL_TURN_TIMEOUT = "seahorse-agent.chat.agent.model-turn-timeout";
    private static final String PROP_MAX_PARALLEL_TOOLS = "seahorse-agent.chat.agent.max-parallel-tools";
    private static final String PROP_PARALLEL_STEPS = "seahorse-agent.chat.agent.parallel-steps";
    private static final String PROP_MAX_PARALLEL_STEPS = "seahorse-agent.chat.agent.max-parallel-steps";
    private static final String PROP_CHECKPOINT_RESUME = "seahorse-agent.chat.agent.checkpoint-resume";
    private static final String PROP_MAX_MODEL_TURN_RETRIES = "seahorse-agent.chat.agent.max-model-turn-retries";
    private static final String PROP_REPEATED_TOOL_CALL_THRESHOLD =
            "seahorse-agent.chat.agent.repeated-tool-call-threshold";
    private static final String PROP_CONTEXT_ENVELOPE_PREFIX =
            "seahorse-agent.chat.agent.context-envelope";
    private static final String PROP_MCP_INCLUDE = "seahorse-agent.chat.agent.tools.mcp.include";
    private static final String PROP_DEFERRED_TOOL_SEARCH_ENABLED =
            "seahorse-agent.chat.agent.tools.deferred-search.enabled";
    private static final String PROP_TOOL_RESULT_SPILL_PREFIX =
            "seahorse-agent.chat.agent.tools.result-spill";
    private static final String PROP_TOOL_RESULT_SPILL_ENABLED = PROP_TOOL_RESULT_SPILL_PREFIX + ".enabled";
    private static final String PROP_SEARCH_TOOLS_ENABLED = "seahorse-agent.chat.agent.tools.search.enabled";
    private static final String PROP_MEMORY_TOOLS_ENABLED = "seahorse-agent.chat.agent.tools.memory.enabled";
    private static final String PROP_SANDBOX_TOOLS_ENABLED = "seahorse-agent.chat.agent.tools.sandbox.enabled";
    private static final String PROP_WEB_RESEARCH_TOOLS_ENABLED =
            "seahorse-agent.chat.agent.tools.web-research.enabled";
    private static final String PROP_WEB_FETCH_TIMEOUT =
            "seahorse-agent.chat.agent.tools.web-research.fetch-timeout";
    private static final String PROP_WEB_FETCH_MAX_BYTES =
            "seahorse-agent.chat.agent.tools.web-research.fetch-max-bytes";
    private static final String PROP_WEB_FETCH_USER_AGENT =
            "seahorse-agent.chat.agent.tools.web-research.user-agent";
    private static final String PROP_WEB_SEARCH_ENDPOINT =
            "seahorse-agent.chat.agent.tools.web-research.search-endpoint";
    private static final String PROP_WEB_SEARCH_TIMEOUT =
            "seahorse-agent.chat.agent.tools.web-research.search-timeout";
    private static final String PROP_WEB_SEARCH_USER_AGENT =
            "seahorse-agent.chat.agent.tools.web-research.search-user-agent";
    private static final String PROP_GITHUB_FETCH_TIMEOUT =
            "seahorse-agent.chat.agent.tools.github.fetch-timeout";
    private static final String PROP_GITHUB_USER_AGENT =
            "seahorse-agent.chat.agent.tools.github.user-agent";
    private static final String PROP_OPENAPI_TOOL_TIMEOUT =
            "seahorse-agent.chat.agent.tools.openapi.timeout";
    private static final String PROP_OPENAPI_TOOL_MAX_RESPONSE_BYTES =
            "seahorse-agent.chat.agent.tools.openapi.max-response-bytes";
    private static final String PROP_IMAGE_MODEL =
            "seahorse-agent.adapters.ai.image-model";
    private static final String PROP_CHAT_MODEL =
            "seahorse-agent.adapters.ai.chat-model";
    private static final String LEGACY_PROP_CHAT_MODEL =
            "seahorse.agent.adapters.ai.chat-model";
    private static final String PROP_PRODUCT_MODE = "seahorse-agent.product-mode";
    private static final String PROP_ADVANCED_AGENT_HANDOFF =
            "seahorse-agent.advanced.agent-handoff-enabled";
    private static final String PROP_ADVANCED_LOCAL_AGENT =
            "seahorse-agent.advanced.local-agent-enabled";
    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean(ToolRegistryPort.class)
    public InMemoryToolRegistry seahorseAgentToolRegistryPort() {
        return new InMemoryToolRegistry();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ConnectorRepositoryPort.class)
    @ConditionalOnMissingBean
    public OpenApiToolPortAdapter seahorseOpenApiToolPortAdapter(
            ConnectorRepositoryPort connectorRepositoryPort,
            ObjectProvider<ConnectorCredentialBindingRepositoryPort> credentialBindingRepositoryPort,
            ObjectProvider<CredentialProviderPort> credentialProviderPort,
            ObjectProvider<HttpClient> httpClient,
            ObjectProvider<ObjectMapper> objectMapper,
            Environment environment) {
        return new OpenApiToolPortAdapter(
                connectorRepositoryPort,
                credentialBindingRepositoryPort.getIfAvailable(ConnectorCredentialBindingRepositoryPort::empty),
                credentialProviderPort.getIfAvailable(() -> request -> CredentialMaterial.none()),
                httpClient.getIfAvailable(),
                objectMapper.getIfAvailable(ObjectMapper::new),
                parseDuration(environment.getProperty(PROP_OPENAPI_TOOL_TIMEOUT), Duration.ofSeconds(15)),
                environment.getProperty(PROP_OPENAPI_TOOL_MAX_RESPONSE_BYTES, Integer.class, 256 * 1024));
    }

    @Bean
    @Primary
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({InMemoryToolRegistry.class, OpenApiToolPortAdapter.class})
    @ConditionalOnMissingBean(OpenApiAwareToolRegistryPort.class)
    public OpenApiAwareToolRegistryPort seahorseOpenApiAwareToolRegistryPort(
            InMemoryToolRegistry inMemoryToolRegistry,
            OpenApiToolPortAdapter openApiToolPortAdapter) {
        return new OpenApiAwareToolRegistryPort(inMemoryToolRegistry, openApiToolPortAdapter);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public KernelAgentLoopOptions seahorseKernelAgentLoopOptions(Environment environment,
                                                                TaskPlanningProperties taskPlanning) {
        return KernelAgentLoopOptions.builder()
                .maxSteps(environment.getProperty(PROP_MAX_STEPS, Integer.class, 6))
                .perToolTimeout(parseDuration(environment.getProperty(PROP_PER_TOOL_TIMEOUT), Duration.ofSeconds(30)))
                .modelTurnTimeout(parseDuration(
                        environment.getProperty(PROP_MODEL_TURN_TIMEOUT), Duration.ofMinutes(3)))
                .maxParallelTools(environment.getProperty(PROP_MAX_PARALLEL_TOOLS, Integer.class, 1))
                .parallelSteps(environment.getProperty(PROP_PARALLEL_STEPS, Boolean.class, Boolean.FALSE))
                .maxParallelSteps(environment.getProperty(PROP_MAX_PARALLEL_STEPS, Integer.class, 2))
                .checkpointResume(environment.getProperty(PROP_CHECKPOINT_RESUME, Boolean.class, Boolean.FALSE))
                .maxModelTurnRetries(environment.getProperty(PROP_MAX_MODEL_TURN_RETRIES, Integer.class, 1))
                .repeatedToolCallThreshold(
                        environment.getProperty(PROP_REPEATED_TOOL_CALL_THRESHOLD, Integer.class, 2))
                .contextEnvelope(new ModelContextEnvelopeOptions(
                        ModelContextEnvelopeOptions.Mode.parse(environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".mode", "ENFORCE")),
                        environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".default-output-reserve-tokens",
                                Integer.class, 8_192),
                        environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".safety-buffer-tokens",
                                Integer.class, 2_048),
                        environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".conservative-safety-buffer-tokens",
                                Integer.class, 4_096),
                        environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".max-runtime-context-tokens",
                                Integer.class, 8_192),
                        environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".max-runtime-context-items",
                                Integer.class, 100),
                        environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".estimated-chars-per-token",
                                Integer.class, 4),
                        environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".message-overhead-tokens",
                                Integer.class, 6),
                        environment.getProperty(
                                PROP_CONTEXT_ENVELOPE_PREFIX + ".tool-overhead-tokens",
                                Integer.class, 12)))
                .taskPlanning(taskPlanning == null
                        ? TaskPlanningPolicy.defaults()
                        : taskPlanning.toPolicy())
                .build();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public ModelContextWindowPort seahorseModelContextWindowPort(Environment environment) {
        Map<String, Integer> modelWindows = new LinkedHashMap<>(Binder.get(environment)
                .bind(PROP_CONTEXT_ENVELOPE_PREFIX + ".model-windows",
                        Bindable.mapOf(String.class, Integer.class))
                .orElse(Map.of()));
        int defaultWindow = environment.getProperty(
                PROP_CONTEXT_ENVELOPE_PREFIX + ".default-context-window-tokens",
                Integer.class, ModelContextWindowPort.DEFAULT_CONTEXT_WINDOW_TOKENS);
        boolean safeDefaultProfileEnabled = environment.getProperty(
                PROP_CONTEXT_ENVELOPE_PREFIX + ".default-model-safe-profile-enabled",
                Boolean.class, false);
        String configuredChatModel = environment.getProperty(PROP_CHAT_MODEL, "").trim();
        if (configuredChatModel.isBlank()) {
            configuredChatModel = environment.getProperty(LEGACY_PROP_CHAT_MODEL, "").trim();
        }
        return ModelContextWindowPort.strictConfigured(
                modelWindows,
                "spring-context-envelope",
                configuredChatModel,
                safeDefaultProfileEnabled,
                defaultWindow);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public MarkdownNormalizer seahorseMarkdownNormalizer() {
        return new MarkdownNormalizer();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public AgentStreamEmitter seahorseAgentStreamEmitter() {
        return new AgentStreamEmitter();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public ToolCallParser seahorseToolCallParser() {
        return new ToolCallParser();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(StreamingChatModelPort.class)
    @ConditionalOnMissingBean
    public AgentLoopDependencies seahorseAgentLoopDependencies(
            StreamingChatModelPort modelPort,
            ObjectProvider<ToolRegistryPort> toolRegistry,
            KernelAgentLoopOptions options,
            ObjectProvider<KernelRagTraceRecorder> traceRecorder,
            ObjectProvider<ContextWeaverPort> contextWeaverPort,
            ObjectProvider<ToolGatewayPort> toolGatewayPort,
            ObjectProvider<AgentRunStepRecorder> runStepRecorder,
            ObjectProvider<AgentApprovalWaitHandler> approvalWaitHandler,
            ObjectProvider<OutputGovernanceService> outputGovernanceService,
            ObjectProvider<TokenCounterPort> tokenCounterPort,
            ObjectProvider<KeyValueCachePort> contextCalibrationCache,
            ModelContextWindowPort modelContextWindowPort,
            MarkdownNormalizer markdownNormalizer,
            AgentStreamEmitter streamEmitter,
            ToolCallParser toolCallParser,
            ObjectProvider<AgentCheckpointRepositoryPort> checkpointRepository) {
        ToolRegistryPort registry = toolRegistry.getIfAvailable(ToolRegistryPort::empty);
        return new AgentLoopDependencies(
                modelPort,
                registry,
                toolGatewayPort.getIfAvailable(),
                options,
                traceRecorder.getIfAvailable(KernelRagTraceRecorder::noop),
                contextWeaverPort.getIfAvailable(DefaultContextWeaver::new),
                runStepRecorder.getIfAvailable(AgentRunStepRecorder::noop),
                approvalWaitHandler.getIfAvailable(AgentApprovalWaitHandler::noop),
                outputGovernanceService.getIfAvailable(),
                markdownNormalizer,
                streamEmitter,
                toolCallParser,
                tokenCounterPort.getIfAvailable(TokenCounterPort::approximate),
                modelContextWindowPort,
                contextCalibrationCache.getIfAvailable(),
                checkpointRepository.getIfAvailable());
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(AgentLoopDependencies.class)
    @ConditionalOnMissingBean(KernelAgentLoop.class)
    public KernelAgentLoop seahorseKernelAgentLoop(AgentLoopDependencies dependencies) {
        return new KernelAgentLoop(dependencies);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean(name = "seahorseJsonSchemaOutputValidator")
    public JsonSchemaOutputValidator seahorseJsonSchemaOutputValidator(ObjectProvider<ObjectMapper> objectMapper) {
        return new JsonSchemaOutputValidator(objectMapper.getIfAvailable(ObjectMapper::new));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean(name = "seahorseDdlSafetyOutputValidator")
    public DdlSafetyOutputValidator seahorseDdlSafetyOutputValidator() {
        return new DdlSafetyOutputValidator();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(OutputRepairModelPort.class)
    @ConditionalOnMissingBean
    public SelfHealingOutputRepairService seahorseSelfHealingOutputRepairService(
            OutputRepairModelPort outputRepairModelPort) {
        return new SelfHealingOutputRepairService(outputRepairModelPort);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public OutputGovernanceService seahorseOutputGovernanceService(
            ObjectProvider<OutputValidatorPort> validators,
            ObjectProvider<OutputValidationRecordPort> recordPort,
            ObjectProvider<ObservationPort> observationPort,
            ObjectProvider<SelfHealingOutputRepairService> selfHealingService) {
        List<OutputValidatorPort> validatorBeans = validators.orderedStream().toList();
        return new OutputGovernanceService(
                validatorBeans,
                recordPort.getIfAvailable(OutputValidationRecordPort::noop),
                observationPort.getIfAvailable(ObservationPort::noop),
                null,
                selfHealingService.getIfAvailable());
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({ToolCatalogRepositoryPort.class, AgentToolBindingRepositoryPort.class})
    @ConditionalOnMissingBean
    public ToolPolicyPort seahorseCatalogBackedToolPolicyPort(
            ToolCatalogRepositoryPort toolCatalogRepositoryPort,
            AgentToolBindingRepositoryPort agentToolBindingRepositoryPort,
            ObjectProvider<ToolInvocationUsagePort> toolInvocationUsagePort,
            ObjectProvider<ToolResourceAccessPort> toolResourceAccessPort,
            ObjectProvider<QuotaManagementInboundPort> quotaManagementPort) {
        return new CatalogBackedToolPolicyPort(
                toolCatalogRepositoryPort,
                agentToolBindingRepositoryPort,
                toolInvocationUsagePort.getIfAvailable(ToolInvocationUsagePort::empty),
                ToolPolicyRequest::toolRegistered,
                toolResourceAccessPort.getIfAvailable(ToolResourceAccessPort::denyAll),
                quotaManagementPort.getIfAvailable());
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({AgentArtifactRepositoryPort.class, AgentRunEventBufferPort.class})
    @ConditionalOnMissingBean
    public ToolArtifactPublicationPort seahorseGenerationToolArtifactPublicationPort(
            AgentArtifactRepositoryPort artifactRepository,
            AgentRunEventBufferPort eventBuffer,
            ObjectProvider<ObjectStoragePort> objectStorage,
            ObjectProvider<ObjectMapper> objectMapper,
            ObjectProvider<Clock> clockProvider) {
        return new GenerationToolArtifactPublicationPort(
                artifactRepository,
                objectStorage.getIfAvailable(),
                eventBuffer,
                objectMapper.getIfAvailable(ObjectMapper::new),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public ToolResultSpillOptions seahorseToolResultSpillOptions(Environment environment) {
        ToolResultSpillOptions defaults = ToolResultSpillOptions.defaults();
        return new ToolResultSpillOptions(
                environment.getProperty(PROP_TOOL_RESULT_SPILL_ENABLED, Boolean.class, defaults.enabled()),
                environment.getProperty(PROP_TOOL_RESULT_SPILL_PREFIX + ".threshold-chars",
                        Integer.class, defaults.thresholdChars()),
                environment.getProperty(PROP_TOOL_RESULT_SPILL_PREFIX + ".preview-chars",
                        Integer.class, defaults.previewChars()),
                environment.getProperty(PROP_TOOL_RESULT_SPILL_PREFIX + ".max-read-chars",
                        Integer.class, defaults.maxReadChars()));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({AgentArtifactRepositoryPort.class, ObjectStoragePort.class})
    @ConditionalOnSeahorseAgentProperty(name = PROP_TOOL_RESULT_SPILL_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(ToolResultSpillPort.class)
    public ToolResultSpillPort seahorseToolResultSpillPort(
            AgentArtifactRepositoryPort artifactRepository,
            ObjectStoragePort objectStorage,
            ToolResultSpillOptions options,
            ObjectProvider<ObjectMapper> objectMapper,
            ObjectProvider<Clock> clockProvider) {
        return new KernelToolResultSpillService(
                artifactRepository,
                objectStorage,
                objectMapper.getIfAvailable(ObjectMapper::new),
                clockProvider.getIfAvailable(Clock::systemUTC),
                options);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public ToolOutputRedactionPort seahorseToolOutputRedactionPort() {
        return ToolOutputRedactionPort.basicSecretPatterns();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ToolRegistryPort.class)
    @ConditionalOnMissingBean
    public ToolGatewayPort seahorseToolGatewayPort(ToolRegistryPort toolRegistry,
                                                   ObjectProvider<ToolPolicyPort> toolPolicyPort,
                                                   ObjectProvider<ToolInvocationAuditPort> toolInvocationAuditPort,
                                                   ObjectProvider<ToolInvocationIdempotencyPort> toolInvocationIdempotencyPort,
                                                   ObjectProvider<ToolApprovalRequestRepositoryPort> toolApprovalRequestRepositoryPort,
                                                   ObjectProvider<ApprovalRequestQueryPort> approvalRequestQueryPort,
                                                   ObjectProvider<ToolOutputRedactionPort> toolOutputRedactionPort,
                                                   ObjectProvider<ToolArtifactPublicationPort> toolArtifactPublicationPort,
                                                   ObjectProvider<ToolResultSpillPort> toolResultSpillPort,
                                                   ObjectProvider<Clock> clockProvider) {
        return LocalToolGatewayPort.builder()
                .toolRegistry(toolRegistry)
                .toolPolicy(toolPolicyPort.getIfAvailable(ToolPolicyPort::defaults))
                .auditPort(toolInvocationAuditPort.getIfAvailable(ToolInvocationAuditPort::noop))
                .approvalRequestRepository(toolApprovalRequestRepositoryPort.getIfAvailable(ToolApprovalRequestRepositoryPort::noop))
                .approvalQueryPort(approvalRequestQueryPort.getIfAvailable(ApprovalRequestQueryPort::empty))
                .outputRedactionPort(toolOutputRedactionPort.getIfAvailable(ToolOutputRedactionPort::noop))
                .artifactPublicationPort(toolArtifactPublicationPort.getIfAvailable(ToolArtifactPublicationPort::noop))
                .toolResultSpillPort(toolResultSpillPort.getIfAvailable(ToolResultSpillPort::noop))
                .idempotencyPort(toolInvocationIdempotencyPort.getIfAvailable(ToolInvocationIdempotencyPort::noop))
                .clock(clockProvider.getIfAvailable(Clock::systemUTC))
                .build();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({ToolRegistryPort.class, ToolGatewayPort.class})
    @ConditionalOnMissingBean
    public GovernedToolExecutionPort seahorseGovernedToolExecutionPort(
            ToolRegistryPort toolRegistry,
            ToolGatewayPort toolGateway,
            ObjectProvider<ToolPolicyPort> toolPolicyPort,
            ObjectProvider<ToolApprovalRequestRepositoryPort> toolApprovalRequestRepositoryPort,
            ObjectProvider<ApprovalRequestQueryPort> approvalRequestQueryPort,
            ObjectProvider<ObjectMapper> objectMapper,
            ObjectProvider<Clock> clockProvider) {
        return new LocalGovernedToolExecutionPort(
                toolRegistry,
                toolGateway,
                toolPolicyPort.getIfAvailable(ToolPolicyPort::defaults),
                toolApprovalRequestRepositoryPort.getIfAvailable(ToolApprovalRequestRepositoryPort::noop),
                approvalRequestQueryPort.getIfAvailable(ApprovalRequestQueryPort::empty),
                objectMapper.getIfAvailable(ObjectMapper::new),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({AgentRunRepositoryPort.class, AgentCheckpointRepositoryPort.class})
    @ConditionalOnMissingBean
    public AgentApprovalWaitHandler seahorseAgentApprovalWaitHandler(
            AgentRunRepositoryPort agentRunRepositoryPort,
            AgentCheckpointRepositoryPort agentCheckpointRepositoryPort,
            ObjectProvider<Clock> clockProvider) {
        return new RepositoryAgentApprovalWaitHandler(
                agentRunRepositoryPort,
                agentCheckpointRepositoryPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({
            AgentRunRepositoryPort.class,
            AgentCheckpointRepositoryPort.class,
            ApprovalRequestQueryPort.class,
            ToolGatewayPort.class,
            AgentFinalModelTurnPort.class,
            CurrentUserPort.class
    })
    @ConditionalOnMissingBean(AgentRunQueryInboundPort.class)
    public KernelAgentRunResumeService seahorseAgentRunResumeService(
            AgentRunRepositoryPort agentRunRepositoryPort,
            AgentCheckpointRepositoryPort agentCheckpointRepositoryPort,
            ApprovalRequestQueryPort approvalRequestQueryPort,
            ToolGatewayPort toolGatewayPort,
            AgentFinalModelTurnPort finalModelTurnPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<Clock> clockProvider,
            ObjectProvider<ObjectMapper> objectMapperProvider,
            ObjectProvider<KernelRagTraceRecorder> traceRecorderProvider) {
        return new KernelAgentRunResumeService(
                agentRunRepositoryPort,
                agentCheckpointRepositoryPort,
                approvalRequestQueryPort,
                toolGatewayPort,
                finalModelTurnPort,
                currentUserPort,
                clockProvider.getIfAvailable(Clock::systemUTC),
                objectMapperProvider.getIfAvailable(ObjectMapper::new),
                traceRecorderProvider.getIfAvailable(KernelRagTraceRecorder::noop));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({
            AgentRunLeaseRepositoryPort.class,
            AgentRunRepositoryPort.class,
            AgentCheckpointRepositoryPort.class,
            ApprovalRequestQueryPort.class,
            AgentRunLeaseInboundPort.class,
            AgentRunQueryInboundPort.class
    })
    @ConditionalOnMissingBean(AgentRunWorkerInboundPort.class)
    public KernelAgentRunWorkerService seahorseAgentRunWorkerInboundPort(
            AgentRunLeaseRepositoryPort agentRunLeaseRepositoryPort,
            AgentRunRepositoryPort agentRunRepositoryPort,
            AgentCheckpointRepositoryPort agentCheckpointRepositoryPort,
            ApprovalRequestQueryPort approvalRequestQueryPort,
            AgentRunLeaseInboundPort agentRunLeaseInboundPort,
            AgentRunQueryInboundPort agentRunResumeInboundPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentRunWorkerService(
                agentRunLeaseRepositoryPort,
                agentRunRepositoryPort,
                agentCheckpointRepositoryPort,
                approvalRequestQueryPort,
                agentRunLeaseInboundPort,
                agentRunResumeInboundPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public AgentRunStepRecorder seahorseAgentRunStepRecorder(
            ObjectProvider<AgentRunRepositoryPort> agentRunRepositoryPort,
            ObjectProvider<Clock> clockProvider) {
        AgentRunRepositoryPort repository = agentRunRepositoryPort.getIfAvailable();
        if (repository == null) {
            return AgentRunStepRecorder.noop();
        }
        return new RepositoryAgentRunStepRecorder(repository, clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public AgentToolJsonSupport seahorseAgentToolJsonSupport(ObjectProvider<ObjectMapper> objectMapper) {
        return new AgentToolJsonSupport(objectMapper.getIfAvailable(ObjectMapper::new));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(KernelRetrievalEngine.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_SEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public SearchKnowledgeBaseToolPortAdapter seahorseSearchKnowledgeBaseToolPortAdapter(
            KernelRetrievalEngine retrievalEngine,
            AgentToolJsonSupport jsonSupport) {
        return new SearchKnowledgeBaseToolPortAdapter(retrievalEngine, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnSeahorseAgentProperty(name = PROP_SEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public QueryMetadataToolPortAdapter seahorseQueryMetadataToolPortAdapter(AgentToolJsonSupport jsonSupport) {
        return new QueryMetadataToolPortAdapter(jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(MemoryEnginePort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_MEMORY_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public MemoryReadToolPortAdapter seahorseMemoryReadToolPortAdapter(MemoryEnginePort memoryEnginePort,
                                                                       AgentToolJsonSupport jsonSupport) {
        return new MemoryReadToolPortAdapter(memoryEnginePort, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(MemoryEnginePort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_MEMORY_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public MemoryWriteToolPortAdapter seahorseMemoryWriteToolPortAdapter(MemoryEnginePort memoryEnginePort,
                                                                         ObjectProvider<MemoryIngestionWorkflowPort> memoryIngestionWorkflowPort,
                                                                         ObjectProvider<MemoryGovernanceInboundPort> memoryGovernancePort,
                                                                         AgentToolJsonSupport jsonSupport) {
        return new MemoryWriteToolPortAdapter(
                memoryEnginePort,
                memoryIngestionWorkflowPort.getIfAvailable(),
                memoryGovernancePort.getIfAvailable(),
                jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(MemoryManagementInboundPort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_MEMORY_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public MemoryForgetToolPortAdapter seahorseMemoryForgetToolPortAdapter(
            MemoryManagementInboundPort memoryManagementPort,
            AgentToolJsonSupport jsonSupport) {
        return new MemoryForgetToolPortAdapter(memoryManagementPort, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public GetDateTimeToolPortAdapter seahorseGetDateTimeToolPortAdapter() {
        return new GetDateTimeToolPortAdapter();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(SandboxRuntimeInboundPort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_SANDBOX_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public SandboxPythonToolPortAdapter seahorseSandboxPythonToolPortAdapter(
            SandboxRuntimeInboundPort sandboxRuntimeInboundPort,
            AgentToolJsonSupport jsonSupport) {
        return new SandboxPythonToolPortAdapter(sandboxRuntimeInboundPort, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(SandboxRuntimeInboundPort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_SANDBOX_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public SandboxFileConvertToolPortAdapter seahorseSandboxFileConvertToolPortAdapter(
            SandboxRuntimeInboundPort sandboxRuntimeInboundPort,
            AgentToolJsonSupport jsonSupport) {
        return new SandboxFileConvertToolPortAdapter(sandboxRuntimeInboundPort, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(SandboxRuntimeInboundPort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_SANDBOX_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public SandboxBrowserToolPortAdapter seahorseSandboxBrowserToolPortAdapter(
            SandboxRuntimeInboundPort sandboxRuntimeInboundPort,
            AgentToolJsonSupport jsonSupport) {
        return new SandboxBrowserToolPortAdapter(sandboxRuntimeInboundPort, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnSeahorseAgentProperty(name = PROP_WEB_RESEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public WebFetchSafetyPolicy seahorseWebFetchSafetyPolicy() {
        return new WebFetchSafetyPolicy();
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnSeahorseAgentProperty(name = PROP_WEB_RESEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(WebFetchPort.class)
    public JdkHttpWebFetchPortAdapter seahorseWebFetchPort(ObjectProvider<HttpClient> httpClient,
                                                           WebFetchSafetyPolicy safetyPolicy,
                                                           Environment environment) {
        return new JdkHttpWebFetchPortAdapter(
                httpClient.getIfAvailable(),
                safetyPolicy,
                parseDuration(environment.getProperty(PROP_WEB_FETCH_TIMEOUT), Duration.ofSeconds(10)),
                environment.getProperty(PROP_WEB_FETCH_MAX_BYTES, Integer.class, 512 * 1024),
                environment.getProperty(PROP_WEB_FETCH_USER_AGENT));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(WebFetchPort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_WEB_RESEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public WebFetchToolPortAdapter seahorseWebFetchToolPortAdapter(WebFetchPort webFetchPort,
                                                                   WebFetchSafetyPolicy safetyPolicy,
                                                                   AgentToolJsonSupport jsonSupport) {
        return new WebFetchToolPortAdapter(webFetchPort, safetyPolicy, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnSeahorseAgentProperty(name = PROP_WEB_RESEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(WebSearchPort.class)
    public JdkHttpWebSearchPortAdapter seahorseWebSearchPort(ObjectProvider<HttpClient> httpClient,
                                                             Environment environment) {
        return new JdkHttpWebSearchPortAdapter(
                httpClient.getIfAvailable(),
                environment.getProperty(PROP_WEB_SEARCH_ENDPOINT),
                parseDuration(environment.getProperty(PROP_WEB_SEARCH_TIMEOUT), Duration.ofSeconds(10)),
                environment.getProperty(PROP_WEB_SEARCH_USER_AGENT));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnSeahorseAgentProperty(name = PROP_WEB_RESEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(GitHubRepositoryPort.class)
    public JdkHttpGitHubRepositoryPortAdapter seahorseGitHubRepositoryPort(
            ObjectProvider<HttpClient> httpClient,
            ObjectProvider<ObjectMapper> objectMapper,
            ObjectProvider<Clock> clockProvider,
            Environment environment) {
        return new JdkHttpGitHubRepositoryPortAdapter(
                httpClient.getIfAvailable(),
                objectMapper.getIfAvailable(ObjectMapper::new),
                parseDuration(environment.getProperty(PROP_GITHUB_FETCH_TIMEOUT), Duration.ofSeconds(15)),
                environment.getProperty(PROP_GITHUB_USER_AGENT),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(GitHubRepositoryPort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_WEB_RESEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public GitHubRepositoryReaderToolPortAdapter seahorseGitHubRepositoryReaderToolPortAdapter(
            GitHubRepositoryPort gitHubRepositoryPort,
            AgentToolJsonSupport jsonSupport) {
        return new GitHubRepositoryReaderToolPortAdapter(gitHubRepositoryPort, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ImageGenerationPort.class)
    @ConditionalOnMissingBean
    public ImageGenerationToolPortAdapter seahorseImageGenerationToolPortAdapter(
            ImageGenerationPort imageGenerationPort,
            AgentToolJsonSupport jsonSupport,
            Environment environment) {
        return new ImageGenerationToolPortAdapter(
                imageGenerationPort,
                environment.getProperty(PROP_IMAGE_MODEL, ""),
                jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ChatModelPort.class)
    @ConditionalOnMissingBean
    public NewsletterGenerationToolPortAdapter seahorseNewsletterGenerationToolPortAdapter(
            ChatModelPort chatModelPort,
            AgentToolJsonSupport jsonSupport,
            Environment environment) {
        return new NewsletterGenerationToolPortAdapter(
                chatModelPort,
                environment.getProperty(PROP_CHAT_MODEL, ""),
                jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ChatModelPort.class)
    @ConditionalOnMissingBean
    public PptGenerationToolPortAdapter seahorsePptGenerationToolPortAdapter(
            ChatModelPort chatModelPort,
            AgentToolJsonSupport jsonSupport,
            Environment environment) {
        return new PptGenerationToolPortAdapter(
                chatModelPort,
                environment.getProperty(PROP_CHAT_MODEL, ""),
                jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ChatModelPort.class)
    @ConditionalOnMissingBean
    public ChartVisualizationToolPortAdapter seahorseChartVisualizationToolPortAdapter(
            ChatModelPort chatModelPort,
            AgentToolJsonSupport jsonSupport,
            Environment environment) {
        return new ChartVisualizationToolPortAdapter(
                chatModelPort,
                environment.getProperty(PROP_CHAT_MODEL, ""),
                jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ChatModelPort.class)
    @ConditionalOnMissingBean
    public FrontendDesignToolPortAdapter seahorseFrontendDesignToolPortAdapter(
            ChatModelPort chatModelPort,
            AgentToolJsonSupport jsonSupport,
            Environment environment) {
        return new FrontendDesignToolPortAdapter(
                chatModelPort,
                environment.getProperty(PROP_CHAT_MODEL, ""),
                jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(WebSearchPort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_WEB_RESEARCH_TOOLS_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public WebSearchToolPortAdapter seahorseWebSearchToolPortAdapter(WebSearchPort webSearchPort,
                                                                     AgentToolJsonSupport jsonSupport) {
        return new WebSearchToolPortAdapter(webSearchPort, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @Conditional(AdvancedLocalAgentToolEnabledCondition.class)
    @ConditionalOnBean(KernelAgentHandoffService.class)
    @ConditionalOnMissingBean
    public LocalAgentAsToolPort seahorseLocalAgentAsToolPort(KernelAgentHandoffService handoffService) {
        return new LocalAgentAsToolPort(handoffService);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnMissingBean
    public LoadSkillResourceToolPortAdapter seahorseLoadSkillResourceToolPortAdapter(
            AgentToolJsonSupport jsonSupport) {
        return new LoadSkillResourceToolPortAdapter(jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ToolRegistryPort.class)
    @ConditionalOnSeahorseAgentProperty(name = PROP_DEFERRED_TOOL_SEARCH_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public ToolSearchToolPortAdapter seahorseToolSearchToolPortAdapter(
            ToolRegistryPort toolRegistry,
            AgentToolJsonSupport jsonSupport) {
        return new ToolSearchToolPortAdapter(toolRegistry, jsonSupport);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({AgentArtifactRepositoryPort.class, ObjectStoragePort.class, ToolResultSpillPort.class})
    @ConditionalOnSeahorseAgentProperty(name = PROP_TOOL_RESULT_SPILL_ENABLED, havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean
    public ToolResultReadToolPortAdapter seahorseToolResultReadToolPortAdapter(
            AgentArtifactRepositoryPort artifactRepository,
            ObjectStoragePort objectStorage,
            ToolResultSpillOptions options,
            ObjectProvider<ObjectMapper> objectMapper) {
        return new ToolResultReadToolPortAdapter(
                artifactRepository,
                objectStorage,
                objectMapper.getIfAvailable(ObjectMapper::new),
                options);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(ToolRegistryPort.class)
    @ConditionalOnMissingBean
    public BuiltInAgentToolRegistrar seahorseBuiltInAgentToolRegistrar(
            ToolRegistryPort toolRegistry,
            ObjectProvider<DescribedToolPort> toolPorts,
            ObjectProvider<ToolCatalogRepositoryPort> toolCatalogRepository,
            ObjectProvider<Clock> clockProvider) {
        return new BuiltInAgentToolRegistrar(
                toolRegistry,
                toolPorts,
                toolCatalogRepository.getIfAvailable(ToolCatalogRepositoryPort::empty),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean(KernelMcpOrchestrator.class)
    @ConditionalOnMissingBean
    public McpToolPortAdapter seahorseMcpToolPortAdapter(KernelMcpOrchestrator orchestrator) {
        return new McpToolPortAdapter(orchestrator);
    }

    @Bean
    @ConditionalOnAgentRuntimeEnabled
    @ConditionalOnBean({McpToolPortAdapter.class, McpToolRegistryPort.class, ToolRegistryPort.class})
    @ConditionalOnMissingBean
    public McpToolAllowlistRegistrar seahorseMcpToolAllowlistRegistrar(McpToolPortAdapter adapter,
                                                                        McpToolRegistryPort mcpRegistry,
                                                                        ToolRegistryPort toolRegistry,
                                                                        Environment environment,
                                                                        ObjectProvider<ToolCatalogRepositoryPort> toolCatalogRepository,
                                                                        ObjectProvider<AdvancedFeatureGate> advancedFeatureGateProvider,
                                                                        ObjectProvider<ToolProviderExposurePolicyPort> toolProviderExposurePolicy,
                                                                        ObjectProvider<ObjectMapper> objectMapper,
                                                                        ObjectProvider<Clock> clockProvider) {
        return new McpToolAllowlistRegistrar(
                adapter,
                mcpRegistry,
                toolRegistry,
                toolCatalogRepository.getIfAvailable(ToolCatalogRepositoryPort::empty),
                advancedFeatureGateProvider.getIfAvailable(AdvancedFeatureGate::demoDefaults),
                toolProviderExposurePolicy.getIfAvailable(ToolProviderExposurePolicyPort::demoDefaults),
                parseCsv(environment.getProperty(PROP_MCP_INCLUDE, "")),
                objectMapper.getIfAvailable(ObjectMapper::new),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    private List<String> parseCsv(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(item -> !item.isBlank())
                .distinct()
                .toList();
    }

    private Duration parseDuration(String value, Duration defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return DurationStyle.detectAndParse(value);
    }

    @Target({ElementType.METHOD, ElementType.TYPE})
    @Retention(RetentionPolicy.RUNTIME)
    @Conditional(AgentRuntimeEnabledCondition.class)
    private @interface ConditionalOnAgentRuntimeEnabled {
    }

    private static final class AgentRuntimeEnabledCondition implements Condition {

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            Environment environment = context.getEnvironment();
            return isEnabled(environment, PROP_AGENT_ENABLED, false)
                    || isEnabled(environment, PROP_WEB_TASK_AGENT_ENABLED, true);
        }

        private boolean isEnabled(Environment environment, String propertyName, boolean defaultValue) {
            Boolean value = environment.getProperty(propertyName, Boolean.class);
            if (value != null) {
                return Boolean.TRUE.equals(value);
            }
            return Boolean.TRUE.equals(environment.getProperty(legacyPropertyName(propertyName), Boolean.class,
                    defaultValue));
        }
    }

    private static final class AdvancedLocalAgentToolEnabledCondition implements Condition {

        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            Environment environment = context.getEnvironment();
            return !isConsumerWebMode(environment)
                    && isEnabled(environment, PROP_ADVANCED_AGENT_HANDOFF)
                    && isEnabled(environment, PROP_ADVANCED_LOCAL_AGENT);
        }

        private boolean isConsumerWebMode(Environment environment) {
            try {
                String productMode = environment.getProperty(PROP_PRODUCT_MODE);
                if (productMode == null) {
                    productMode = environment.getProperty(legacyPropertyName(PROP_PRODUCT_MODE));
                }
                return ProductMode.fromProperty(productMode) == ProductMode.DEMO;
            } catch (IllegalArgumentException ex) {
                return true;
            }
        }

        private boolean isEnabled(Environment environment, String propertyName) {
            Boolean value = environment.getProperty(propertyName, Boolean.class);
            if (value != null) {
                return Boolean.TRUE.equals(value);
            }
            return Boolean.TRUE.equals(environment.getProperty(legacyPropertyName(propertyName), Boolean.class,
                    false));
        }
    }

    private static String legacyPropertyName(String propertyName) {
        if (propertyName != null && propertyName.startsWith("seahorse-agent.")) {
            return "seahorse.agent." + propertyName.substring("seahorse-agent.".length());
        }
        return propertyName;
    }
}
