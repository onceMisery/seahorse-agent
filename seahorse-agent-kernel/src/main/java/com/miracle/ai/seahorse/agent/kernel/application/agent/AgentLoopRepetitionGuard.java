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

package com.miracle.ai.seahorse.agent.kernel.application.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.AgentLoopRequest;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.AgentToolCall;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 检测“相同工具 + 相同参数”的重复调用，达到阈值后抑制该工具并提示模型停止重复。
 */
final class AgentLoopRepetitionGuard {

    static final String NUDGE =
            "重复检测到相同的工具调用，已暂停该工具。请基于已有工具观察直接给出最终答案，不要再调用工具。";

    private static final Logger LOG = LoggerFactory.getLogger(AgentLoopRepetitionGuard.class);

    private final int threshold;
    private final ObjectMapper objectMapper;

    AgentLoopRepetitionGuard(int threshold, ObjectMapper objectMapper) {
        this.threshold = Math.max(2, threshold);
        this.objectMapper = objectMapper;
    }

    void inspect(AgentLoopRequest request,
                 List<AgentToolCall> toolCalls,
                 List<ChatMessage> messages,
                 Set<String> exhaustedToolIds,
                 Map<String, Integer> counts) {
        if (toolCalls == null || toolCalls.isEmpty() || exhaustedToolIds == null
                || counts == null || messages == null) {
            return;
        }
        boolean nudged = false;
        for (AgentToolCall call : toolCalls) {
            if (call == null || call.toolId() == null || call.toolId().isBlank()) {
                continue;
            }
            int count = counts.merge(fingerprint(call), 1, Integer::sum);
            if (count >= threshold && exhaustedToolIds.add(call.toolId())) {
                LOG.warn("Repeated tool call detected: tool={}, count={}, runId={}",
                        call.toolId(), count, request == null ? "n/a" : request.runId());
                nudged = true;
            }
        }
        if (nudged) {
            messages.add(ChatMessage.user(NUDGE));
        }
    }

    private String fingerprint(AgentToolCall call) {
        Map<String, Object> sortedArguments = call.arguments() == null
                ? Map.of()
                : new TreeMap<>(call.arguments());
        try {
            return call.toolId() + "|" + objectMapper.writeValueAsString(sortedArguments);
        } catch (Exception ex) {
            return call.toolId() + "|" + sortedArguments;
        }
    }
}
