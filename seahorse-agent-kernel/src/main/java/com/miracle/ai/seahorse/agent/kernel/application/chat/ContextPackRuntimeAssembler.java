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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextBuildItemCandidate;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextBuildRequest;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextItemSourceType;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextPack;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextResourceType;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextSensitivity;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ResourceRef;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.definition.AgentDefinition;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.runtime.AgentRuntimeConstants;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.RewriteResult;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.StreamChatContext;
import com.miracle.ai.seahorse.agent.kernel.domain.memory.MemoryContext;
import com.miracle.ai.seahorse.agent.kernel.domain.memory.MemoryItem;
import com.miracle.ai.seahorse.agent.kernel.domain.retrieval.RetrievalContext;
import com.miracle.ai.seahorse.agent.kernel.domain.retrieval.RetrievedChunk;
import com.miracle.ai.seahorse.agent.kernel.domain.trace.TraceRunScope;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ContextPackBuilderInboundPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

final class ContextPackRuntimeAssembler {

    private static final Logger LOG = LoggerFactory.getLogger(ContextPackRuntimeAssembler.class);

    private static final String GENERATED_RUN_PREFIX = "ctx-run-";
    private static final String USER_INPUT_SOURCE_PREFIX = "user-input-";
    private static final String MEMORY_SOURCE_PREFIX = "memory-";
    private static final String RAG_CHUNK_SOURCE_PREFIX = "rag-chunk-";
    private static final String UNKNOWN_RESOURCE_ID = "unknown";
    private static final String EMPTY_JSON_OBJECT = "{}";
    private static final String CITATION_SOURCE_FIELD = "source";
    private static final String CITATION_USER_INPUT = "user_input";
    private static final String CITATION_MEMORY = "memory";
    private static final String CITATION_RAG_CHUNK = "rag_chunk";
    private static final int DEFAULT_BUDGET_TOKENS = 2000;
    private static final int TOKEN_CHAR_RATIO = 4;
    private static final double USER_INPUT_SCORE = 1.0D;
    private static final double DEFAULT_CONFIDENCE = 1.0D;
    /**
     * 强事实记忆（Correction Ledger / Profile KV）的候选权重。必须高于普通记忆与 RAG
     * 分块，否则在 2000-token 预算下会被检索分块挤掉——这正是"回答里丢了用户画像
     * 强事实"的根因。仍低于 USER_INPUT，保证本轮问句永远优先。
     */
    private static final double STRONG_FACT_MEMORY_SCORE = 0.9D;
    private static final double DEFAULT_MEMORY_SCORE = 0.6D;
    private static final double DEFAULT_RAG_SCORE = 0.5D;
    private static final String CLARIFICATION_SOURCE_ID = "route-clarification";
    private static final String CITATION_CLARIFICATION = "route_clarification";
    /**
     * 路由没判断出意图时的澄清提示。措辞刻意是\"先确认再作答\"而不是\"请用户补充信息\"——
     * 后者会让模型在记忆其实够用时也去追问，把一次能答完的对话变成两轮。
     */
    private static final String ROUTE_CLARIFICATION_TEXT =
            "本次未能判断出用户这句话在问什么，已放宽范围召回了全部记忆，其中可能包含无关内容。"
                    + "若这些记忆不足以确定用户意图，先简要说明你的理解并请用户确认，再作答；"
                    + "若足以确定，则直接作答，不要因为看到这条提示就追问。";

    private final Optional<ContextPackBuilderInboundPort> contextPackBuilder;
    private final ConversationAttachmentContextAssembler attachmentContextAssembler;
    private final ObjectMapper objectMapper;

    ContextPackRuntimeAssembler() {
        this(Optional.empty(), new ObjectMapper());
    }

    ContextPackRuntimeAssembler(Optional<ContextPackBuilderInboundPort> contextPackBuilder) {
        this(contextPackBuilder, new ObjectMapper());
    }

    ContextPackRuntimeAssembler(Optional<ContextPackBuilderInboundPort> contextPackBuilder,
                                ConversationAttachmentContextAssembler attachmentContextAssembler) {
        this(contextPackBuilder, attachmentContextAssembler, new ObjectMapper());
    }

    ContextPackRuntimeAssembler(Optional<ContextPackBuilderInboundPort> contextPackBuilder,
                                ObjectMapper objectMapper) {
        this(contextPackBuilder, ConversationAttachmentContextAssembler.noop(), objectMapper);
    }

    ContextPackRuntimeAssembler(Optional<ContextPackBuilderInboundPort> contextPackBuilder,
                                ConversationAttachmentContextAssembler attachmentContextAssembler,
                                ObjectMapper objectMapper) {
        this.contextPackBuilder = contextPackBuilder == null ? Optional.empty() : contextPackBuilder;
        this.attachmentContextAssembler = Objects.requireNonNullElseGet(
                attachmentContextAssembler, ConversationAttachmentContextAssembler::noop);
        this.objectMapper = Objects.requireNonNullElseGet(objectMapper, ObjectMapper::new);
    }

    ContextPack assembleForRag(StreamChatContext context,
                               RetrievalContext retrievalContext,
                               RewriteResult rewriteResult) {
        StreamChatContext safeContext = Objects.requireNonNull(context, "context must not be null");
        String userId = trimToNull(safeContext.getUserId());
        if (userId == null) {
            return null;
        }
        String runId = runIdForRag(safeContext);
        String taskGoal = firstText(rewriteResult == null ? null : rewriteResult.rewrittenQuestion(),
                safeContext.getQuestion());
        List<ContextBuildItemCandidate> candidates = new ArrayList<>();
        addUserInputCandidate(candidates, safeContext.getQuestion(), runId, userId,
                AgentDefinition.DEFAULT_TENANT_ID);
        addAttachmentCandidates(candidates, safeContext.getConversationId(), userId, safeContext.getAttachmentIds());
        addMemoryCandidates(candidates, safeContext.getMemoryContext(), userId, AgentDefinition.DEFAULT_TENANT_ID);
        addRagCandidates(candidates, retrievalContext, userId);
        return build(new ContextBuildRequest(
                runId,
                AgentRuntimeConstants.LEGACY_REACT_AGENT_ID,
                null,
                AgentDefinition.DEFAULT_TENANT_ID,
                userId,
                taskGoal,
                DEFAULT_BUDGET_TOKENS,
                candidates));
    }

    ContextPack assembleForAgent(String question,
                                 String runId,
                                 String taskId,
                                 String agentId,
                                 String versionId,
                                 String tenantId,
                                 String userId,
                                 MemoryContext memoryContext) {
        return assembleForAgent(question, runId, taskId, agentId, versionId, tenantId, userId, memoryContext,
                null, List.of());
    }

    ContextPack assembleForAgent(String question,
                                 String runId,
                                 String taskId,
                                 String agentId,
                                 String versionId,
                                 String tenantId,
                                 String userId,
                                 MemoryContext memoryContext,
                                 String conversationId,
                                 List<String> attachmentIds) {
        String safeUserId = trimToNull(userId);
        if (safeUserId == null) {
            return null;
        }
        String safeTenantId = firstText(tenantId, AgentDefinition.DEFAULT_TENANT_ID);
        String safeRunId = firstText(runId, generatedRunId(taskId));
        List<ContextBuildItemCandidate> candidates = new ArrayList<>();
        addUserInputCandidate(candidates, question, safeRunId, safeUserId, safeTenantId);
        addAttachmentCandidates(candidates, conversationId, safeUserId, attachmentIds);
        addMemoryCandidates(candidates, memoryContext, safeUserId, safeTenantId);
        return build(new ContextBuildRequest(
                safeRunId,
                firstText(agentId, AgentRuntimeConstants.LEGACY_REACT_AGENT_ID),
                versionId,
                safeTenantId,
                safeUserId,
                firstText(question, "agent task"),
                DEFAULT_BUDGET_TOKENS,
                candidates));
    }

    private void addAttachmentCandidates(List<ContextBuildItemCandidate> candidates,
                                         String conversationId,
                                         String userId,
                                         List<String> attachmentIds) {
        candidates.addAll(attachmentContextAssembler.assemble(conversationId, userId, attachmentIds));
    }

    private ContextPack build(ContextBuildRequest request) {
        if (contextPackBuilder.isEmpty()) {
            return null;
        }
        try {
            return contextPackBuilder.get().build(request);
        } catch (RuntimeException ex) {
            LOG.warn("ContextPack assembly failed, fallback to legacy runtime context: runId={}, errorType={}, message={}",
                    request.runId(), ex.getClass().getSimpleName(), ex.getMessage());
            LOG.debug("ContextPack assembly failure details: runId={}", request.runId(), ex);
            return null;
        }
    }

    private void addUserInputCandidate(List<ContextBuildItemCandidate> candidates,
                                       String question,
                                       String runId,
                                       String userId,
                                       String tenantId) {
        String content = trimToNull(question);
        if (content == null) {
            return;
        }
        String sourceId = USER_INPUT_SOURCE_PREFIX + stableIdPart(runId);
        candidates.add(new ContextBuildItemCandidate(
                ContextItemSourceType.USER_INPUT,
                sourceId,
                content,
                null,
                USER_INPUT_SCORE,
                DEFAULT_CONFIDENCE,
                ContextSensitivity.INTERNAL,
                new ResourceRef(ContextResourceType.USER_INPUT, sourceId, tenantId, userId, EMPTY_JSON_OBJECT),
                json(Map.of(CITATION_SOURCE_FIELD, CITATION_USER_INPUT, "runId", runId)),
                estimateTokens(content),
                null));
    }

    private void addMemoryCandidates(List<ContextBuildItemCandidate> candidates,
                                     MemoryContext memoryContext,
                                     String userId,
                                     String tenantId) {
        if (memoryContext == null) {
            return;
        }
        int sequence = 1;
        // 强事实（纠错/画像）优先于普通记忆与 RAG 分块，避免预算截断时先丢用户画像。
        sequence = addMemoryList(candidates, memoryContext.getCorrectionMemories(), userId, tenantId, sequence,
                STRONG_FACT_MEMORY_SCORE);
        sequence = addMemoryList(candidates, memoryContext.getProfileMemories(), userId, tenantId, sequence,
                STRONG_FACT_MEMORY_SCORE);
        sequence = addMemoryList(candidates, memoryContext.getShortTermMemories(), userId, tenantId, sequence,
                DEFAULT_MEMORY_SCORE);
        sequence = addMemoryList(candidates, memoryContext.getBusinessDocumentMemories(), userId, tenantId, sequence,
                DEFAULT_MEMORY_SCORE);
        sequence = addMemoryList(candidates, memoryContext.getLongTermMemories(), userId, tenantId, sequence,
                DEFAULT_MEMORY_SCORE);
        addMemoryList(candidates, memoryContext.getSemanticMemories(), userId, tenantId, sequence,
                DEFAULT_MEMORY_SCORE);
        addRouteClarification(candidates, memoryContext, userId, tenantId);
    }

    /**
     * 路由没把握时把\"我没判断出来\"一并送进上下文，让模型有机会先确认再作答。
     *
     * <p>用 {@code SYSTEM_STATE} 而非 {@code MEMORY}：这不是一条记忆，混进记忆列表
     * 会让引用与归因把它当成用户说过的话。
     */
    private void addRouteClarification(List<ContextBuildItemCandidate> candidates,
                                       MemoryContext memoryContext,
                                       String userId,
                                       String tenantId) {
        if (!memoryContext.isRouteAmbiguous()) {
            return;
        }
        candidates.add(new ContextBuildItemCandidate(
                ContextItemSourceType.SYSTEM_STATE,
                CLARIFICATION_SOURCE_ID,
                ROUTE_CLARIFICATION_TEXT,
                null,
                USER_INPUT_SCORE,
                DEFAULT_CONFIDENCE,
                ContextSensitivity.INTERNAL,
                new ResourceRef(ContextResourceType.USER_INPUT, CLARIFICATION_SOURCE_ID, tenantId, userId,
                        EMPTY_JSON_OBJECT),
                json(Map.of(CITATION_SOURCE_FIELD, CITATION_CLARIFICATION)),
                estimateTokens(ROUTE_CLARIFICATION_TEXT),
                null));
    }

    private int addMemoryList(List<ContextBuildItemCandidate> candidates,
                              List<MemoryItem> memories,
                              String userId,
                              String tenantId,
                              int sequence,
                              double priorityScore) {
        if (memories == null || memories.isEmpty()) {
            return sequence;
        }
        int next = sequence;
        for (MemoryItem memory : memories) {
            String content = memory == null ? null : trimToNull(memory.getContent());
            if (content == null) {
                continue;
            }
            String sourceId = firstText(memory.getId(), MEMORY_SOURCE_PREFIX + next);
            String ownerUserId = firstText(memory.getUserId(), userId);
            // 强事实保留其语义权重（relevance/importance）作细分排序，但整体抬到 priorityScore
            // 基线之上；普通记忆维持原 DEFAULT_MEMORY_SCORE 语义不变。
            double baseScore = ratio(memory.getRelevanceScore(),
                    ratio(memory.getImportanceScore(), DEFAULT_MEMORY_SCORE));
            double score = priorityScore > DEFAULT_MEMORY_SCORE
                    ? Math.max(priorityScore, baseScore)
                    : baseScore;
            candidates.add(new ContextBuildItemCandidate(
                    ContextItemSourceType.MEMORY,
                    sourceId,
                    content,
                    null,
                    score,
                    ratio(memory.getConfidenceLevel(), DEFAULT_CONFIDENCE),
                    ContextSensitivity.CONFIDENTIAL,
                    new ResourceRef(ContextResourceType.MEMORY, sourceId, tenantId, ownerUserId,
                            firstText(memory.getMetadataJson(), EMPTY_JSON_OBJECT)),
                    json(Map.of(
                            CITATION_SOURCE_FIELD, CITATION_MEMORY,
                            "memoryId", sourceId,
                            "layer", memory.getLayer() == null ? "" : memory.getLayer().name())),
                    estimateTokens(content),
                    null));
            next++;
        }
        return next;
    }

    private void addRagCandidates(List<ContextBuildItemCandidate> candidates,
                                  RetrievalContext retrievalContext,
                                  String userId) {
        if (retrievalContext == null || retrievalContext.getIntentChunks() == null) {
            return;
        }
        int sequence = 1;
        for (Map.Entry<String, List<RetrievedChunk>> entry : retrievalContext.getIntentChunks().entrySet()) {
            List<RetrievedChunk> chunks = entry.getValue();
            if (chunks == null) {
                continue;
            }
            for (RetrievedChunk chunk : chunks) {
                String content = chunk == null ? null : trimToNull(chunk.getText());
                if (content == null) {
                    continue;
                }
                String sourceId = firstText(chunk.getId(), RAG_CHUNK_SOURCE_PREFIX + sequence);
                String tenantId = firstText(chunk.getTenantId(), AgentDefinition.DEFAULT_TENANT_ID);
                String resourceId = firstText(chunk.getDocId(), sourceId);
                String kbId = firstText(chunk.getKbId(), UNKNOWN_RESOURCE_ID);
                candidates.add(new ContextBuildItemCandidate(
                        ContextItemSourceType.RAG_CHUNK,
                        sourceId,
                        content,
                        null,
                        ratio(chunk.getScore() == null ? null : chunk.getScore().doubleValue(), DEFAULT_RAG_SCORE),
                        DEFAULT_CONFIDENCE,
                        ContextSensitivity.INTERNAL,
                        new ResourceRef(ContextResourceType.DOCUMENT, resourceId, tenantId, userId,
                                json(Map.of("kbId", kbId))),
                        json(Map.of(
                                CITATION_SOURCE_FIELD, CITATION_RAG_CHUNK,
                                "intent", firstText(entry.getKey(), UNKNOWN_RESOURCE_ID),
                                "chunkId", sourceId,
                                "docId", resourceId,
                                "kbId", kbId)),
                        estimateTokens(content),
                        null));
                sequence++;
            }
        }
    }

    private String runIdForRag(StreamChatContext context) {
        TraceRunScope scope = context.getTraceRunScope();
        if (scope != null && scope.active()) {
            String traceId = trimToNull(scope.traceId());
            if (traceId != null) {
                return traceId;
            }
        }
        return generatedRunId(context.getTaskId());
    }

    private String generatedRunId(String taskId) {
        return GENERATED_RUN_PREFIX + stableIdPart(firstText(taskId, UNKNOWN_RESOURCE_ID));
    }

    private int estimateTokens(String content) {
        int length = Objects.requireNonNullElse(content, "").length();
        return Math.max(1, (int) Math.ceil(length / (double) TOKEN_CHAR_RATIO));
    }

    private double ratio(Double value, double fallback) {
        if (value == null) {
            return fallback;
        }
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    private String json(Map<String, ?> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return EMPTY_JSON_OBJECT;
        }
    }

    private String stableIdPart(String value) {
        return Objects.requireNonNullElse(value, UNKNOWN_RESOURCE_ID)
                .replaceAll("[^A-Za-z0-9_-]", "_");
    }

    private String firstText(String first, String fallback) {
        String value = trimToNull(first);
        return value == null ? trimToNull(fallback) : value;
    }

    private String trimToNull(String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }
}
