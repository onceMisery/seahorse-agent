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

package com.miracle.ai.seahorse.agent.adapters.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 非核心能力隔离拦截器（设计 §11 / ADR-001）。
 *
 * <p>按路径前缀或知识库子路径把未接入 AdvancedFeatureGate 的非核心控制器统一纳入运行时
 * 开关：功能未启用时统一抛出 {@link AdvancedFeatureDisabledException}，
 * 由全局异常处理器渲染为稳定的 403 ADVANCED_FEATURE_DISABLED 契约，
 * 与逐控制器 requireEnabled 的行为完全一致。路径匹配按段对齐，/api/billing
 * 不会误伤 /api/billing-xyz。
 *
 * <p>聊天核心交互 POST /memories/conflicts/interactive-resolve 由对话冲突卡片直接调用，
 * 不随记忆治理接口一起隔离。
 */
public final class FeatureQuarantineInterceptor implements HandlerInterceptor {

    /**
     * 路径前缀 → 功能开关。前缀按段匹配；同一前缀只允许映射一个功能。
     */
    private static final Map<String, AdvancedFeature> QUARANTINED_PREFIXES = buildPrefixes();

    /**
     * 带路径参数的嵌套接口（/knowledge-base/{kb-id}/...）按正则匹配。
     */
    private static final List<PathRule> QUARANTINED_PATTERNS = List.of(
            new PathRule(Pattern.compile("^/knowledge-base/[^/]+/metadata-(?:backfill|quality|schema)(?:/|$)"),
                    AdvancedFeature.METADATA_GOVERNANCE),
            new PathRule(Pattern.compile("^/knowledge-base/[^/]+/retrieval-(?:quality|evaluation-datasets|strategy-templates)(?:/|$)"),
                    AdvancedFeature.RAG_EVALUATION),
            new PathRule(Pattern.compile("^/knowledge-base/[^/]+/version-quality(?:/|$)"),
                    AdvancedFeature.RAG_EVALUATION));

    private static final List<String> CORE_EXEMPT_PREFIXES = List.of(
            "/memories/conflicts/interactive-resolve");

    private final AdvancedFeatureGate gate;

    public FeatureQuarantineInterceptor(AdvancedFeatureGate gate) {
        this.gate = gate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String uri = request.getRequestURI();
        AdvancedFeature feature = matchFeature(uri);
        if (feature != null) {
            gate.requireEnabled(feature);
        }
        return true;
    }

    private static AdvancedFeature matchFeature(String uri) {
        if (uri == null) {
            return null;
        }
        for (String exempt : CORE_EXEMPT_PREFIXES) {
            if (matchesSegment(uri, exempt)) {
                return null;
            }
        }
        for (Map.Entry<String, AdvancedFeature> entry : QUARANTINED_PREFIXES.entrySet()) {
            if (matchesSegment(uri, entry.getKey())) {
                return entry.getValue();
            }
        }
        for (PathRule rule : QUARANTINED_PATTERNS) {
            if (rule.pattern().matcher(uri).find()) {
                return rule.feature();
            }
        }
        return null;
    }

    private static boolean matchesSegment(String uri, String prefix) {
        return uri.equals(prefix)
                || uri.startsWith(prefix + "/")
                || uri.startsWith(prefix + "?")
                || uri.startsWith(prefix + ":");
    }

    private static Map<String, AdvancedFeature> buildPrefixes() {
        Map<String, AdvancedFeature> prefixes = new LinkedHashMap<>();
        prefixes.put("/api/admin/users", AdvancedFeature.ADMIN);
        prefixes.put("/api/admin/tenants", AdvancedFeature.ADMIN);
        prefixes.put("/api/admin/audit-logs", AdvancedFeature.AUDIT_LOG);
        prefixes.put("/api/admin/marketplace", AdvancedFeature.MARKETPLACE);
        prefixes.put("/users", AdvancedFeature.ADMIN);
        prefixes.put("/api/marketplace", AdvancedFeature.MARKETPLACE);
        prefixes.put("/marketplace", AdvancedFeature.MARKETPLACE);
        prefixes.put("/api/billing", AdvancedFeature.BILLING);
        prefixes.put("/api/cost-usage", AdvancedFeature.COST_ANALYTICS);
        prefixes.put("/api/run-experiments", AdvancedFeature.RUN_EXPERIMENT);
        prefixes.put("/run-experiments", AdvancedFeature.RUN_EXPERIMENT);
        prefixes.put("/api/audit-events", AdvancedFeature.AUDIT_LOG);
        prefixes.put("/api/notifications", AdvancedFeature.NOTIFICATION);
        prefixes.put("/notifications", AdvancedFeature.NOTIFICATION);
        prefixes.put("/agent/plugins", AdvancedFeature.PLUGIN);
        prefixes.put("/mcp/servers", AdvancedFeature.MCP_TOOL);
        prefixes.put("/api/mcp/servers", AdvancedFeature.MCP_TOOL);
        prefixes.put("/tool-invocations", AdvancedFeature.TOOL_CATALOG_MANAGEMENT);
        prefixes.put("/api/tool-invocations", AdvancedFeature.TOOL_CATALOG_MANAGEMENT);
        prefixes.put("/api/policy-adjustment-tickets", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memory-review", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/quality-snapshots", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/conflicts", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/profile-facts", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/corrections", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/operations", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/outbox", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/health", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/readiness", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/policy-config", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/governance", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/maintenance", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/maintenance-runs", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/recall-quality", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/memories/traces", AdvancedFeature.MEMORY_GOVERNANCE);
        prefixes.put("/metadata-backfill", AdvancedFeature.METADATA_GOVERNANCE);
        prefixes.put("/metadata-dictionaries", AdvancedFeature.METADATA_GOVERNANCE);
        prefixes.put("/metadata-extraction", AdvancedFeature.METADATA_GOVERNANCE);
        prefixes.put("/metadata-quarantine", AdvancedFeature.METADATA_GOVERNANCE);
        prefixes.put("/metadata-review", AdvancedFeature.METADATA_GOVERNANCE);
        prefixes.put("/metadata-schema", AdvancedFeature.METADATA_GOVERNANCE);
        return prefixes;
    }

    private record PathRule(Pattern pattern, AdvancedFeature feature) {
    }
}
