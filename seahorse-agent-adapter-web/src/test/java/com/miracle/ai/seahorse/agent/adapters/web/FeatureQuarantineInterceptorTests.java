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

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FeatureQuarantineInterceptorTests {

    private static final String[] QUARANTINED_PATHS = {
            "/api/billing/plans",
            "/marketplace/listings",
            "/api/admin/users",
            "/users",
            "/users/1",
            "/memory-review/items",
            "/api/policy-adjustment-tickets",
            "/memories/quality-snapshots",
            "/memories/conflicts",
            "/memories/conflicts/c1/resolve",
            "/memories/profile-facts",
            "/memories/corrections",
            "/memories/operations",
            "/memories/outbox",
            "/memories/health",
            "/memories/readiness",
            "/memories/policy-config",
            "/memories/governance/run",
            "/memories/maintenance/run",
            "/memories/maintenance-runs",
            "/memories/recall-quality/evaluate",
            "/memories/traces",
            "/metadata-backfill/jobs/j1",
            "/metadata-dictionaries/items",
            "/metadata-extraction/results",
            "/metadata-quarantine/items",
            "/metadata-review/items",
            "/metadata-schema/fields/f1",
            "/knowledge-base/kb1/metadata-backfill/jobs",
            "/knowledge-base/kb1/metadata-quality/report",
            "/knowledge-base/kb1/metadata-schema/fields",
            "/knowledge-base/kb1/retrieval-quality/evaluate",
            "/knowledge-base/kb1/retrieval-evaluation-datasets",
            "/knowledge-base/kb1/retrieval-strategy-templates",
            "/knowledge-base/kb1/version-quality/compare",
            "/mcp/servers",
            "/api/mcp/servers",
            "/api/cost-usage:aggregate",
            "/agent/plugins/status"
    };

    private static final String[] PASS_THROUGH_PATHS = {
            "/rag/v3/chat",
            "/memories",
            "/memories/short_term/m1",
            "/memories/conflicts/interactive-resolve",
            "/user/me",
            "/api/billing-xyz",
            "/api/cost-usage-records",
            "/memory-review-extra",
            "/metadata-review-extra",
            "/api/mcp/servers-extra",
            "/knowledge-base/kb1/metadata-backfill-extra",
            "/knowledge-base/kb1/retrieval-quality-extra"
    };

    @Test
    void quarantinedPathShouldReturnStable403WhenFeatureDisabled() throws Exception {
        MockMvc mvc = mvc(AdvancedFeatureGate.demoDefaults());

        for (String path : QUARANTINED_PATHS) {
            mvc.perform(get(path))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ADVANCED_FEATURE_DISABLED"));
        }
    }

    @Test
    void quarantinedPathShouldPassThroughWhenFeatureEnabled() throws Exception {
        MockMvc mvc = mvc(AdvancedFeatureGate.allEnabledForTests());

        for (String path : QUARANTINED_PATHS) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
    }

    @Test
    void coreInteractiveConflictResolveShouldPassThroughWhenMemoryGovernanceDisabled() throws Exception {
        MockMvc mvc = mvc(AdvancedFeatureGate.demoDefaults());

        mvc.perform(get("/memories")).andExpect(status().isOk());
        mvc.perform(get("/memories/short_term/m1")).andExpect(status().isOk());
        mvc.perform(get("/memories/conflicts/interactive-resolve")).andExpect(status().isOk());
    }

    @Test
    void eachQuarantinedDomainShouldUseItsOwnFeatureGate() throws Exception {
        AdvancedFeatureGate onlyMemoryGovernance = AdvancedFeatureGate.configured(
                ProductMode.DEMO,
                Map.of(AdvancedFeature.MEMORY_GOVERNANCE, true));
        MockMvc mvc = mvc(onlyMemoryGovernance);

        mvc.perform(get("/memory-review/items")).andExpect(status().isOk());
        mvc.perform(get("/api/policy-adjustment-tickets")).andExpect(status().isOk());
        mvc.perform(get("/memories/conflicts")).andExpect(status().isOk());

        mvc.perform(get("/metadata-review/items"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADVANCED_FEATURE_DISABLED"));
        mvc.perform(get("/knowledge-base/kb1/retrieval-quality/evaluate"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADVANCED_FEATURE_DISABLED"));
        mvc.perform(get("/api/mcp/servers"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADVANCED_FEATURE_DISABLED"));
        mvc.perform(get("/users"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADVANCED_FEATURE_DISABLED"));
    }

    @Test
    void toolInvocationAuditEndpointsFollowToolCatalogGate() throws Exception {
        MockMvc disabled = mvc(AdvancedFeatureGate.configured(
                ProductMode.ENTERPRISE, Map.of()));
        disabled.perform(get("/tool-invocations"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADVANCED_FEATURE_DISABLED"));
        disabled.perform(get("/api/tool-invocations"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADVANCED_FEATURE_DISABLED"));

        MockMvc enabled = mvc(AdvancedFeatureGate.configured(
                ProductMode.ENTERPRISE, Map.of(AdvancedFeature.TOOL_CATALOG_MANAGEMENT, true)));
        enabled.perform(get("/tool-invocations")).andExpect(status().isOk());
        enabled.perform(get("/api/tool-invocations")).andExpect(status().isOk());
    }

    @Test
    void nonQuarantinedPathShouldPassThroughWhenDisabled() throws Exception {
        MockMvc mvc = mvc(AdvancedFeatureGate.demoDefaults());

        for (String path : PASS_THROUGH_PATHS) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
    }

    @Test
    void prefixMatchingShouldBeSegmentSafe() throws Exception {
        MockMvc mvc = mvc(AdvancedFeatureGate.demoDefaults());

        mvc.perform(get("/api/billing-xyz")).andExpect(status().isOk());
        mvc.perform(get("/api/cost-usage-records")).andExpect(status().isOk());
    }

    private MockMvc mvc(AdvancedFeatureGate gate) {
        return MockMvcBuilders.standaloneSetup(new ProbeController())
                .addInterceptors(new FeatureQuarantineInterceptor(gate))
                .setControllerAdvice(new SeahorseWebExceptionHandler())
                .build();
    }

    @RestController
    static class ProbeController {

        @GetMapping({
                "/api/billing/plans", "/api/billing-xyz", "/marketplace/listings", "/api/admin/users",
                "/users", "/users/1", "/user/me", "/rag/v3/chat",
                "/memory-review/items", "/memory-review-extra",
                "/api/policy-adjustment-tickets",
                "/memories", "/memories/short_term/m1",
                "/memories/quality-snapshots", "/memories/conflicts", "/memories/conflicts/c1/resolve",
                "/memories/conflicts/interactive-resolve",
                "/memories/profile-facts", "/memories/corrections", "/memories/operations",
                "/memories/outbox", "/memories/health", "/memories/readiness", "/memories/policy-config",
                "/memories/governance/run", "/memories/maintenance/run", "/memories/maintenance-runs",
                "/memories/recall-quality/evaluate", "/memories/traces",
                "/metadata-backfill/jobs/j1", "/metadata-dictionaries/items", "/metadata-extraction/results",
                "/metadata-quarantine/items", "/metadata-review/items", "/metadata-review-extra",
                "/metadata-schema/fields/f1",
                "/knowledge-base/kb1/metadata-backfill/jobs",
                "/knowledge-base/kb1/metadata-backfill-extra",
                "/knowledge-base/kb1/metadata-quality/report",
                "/knowledge-base/kb1/metadata-schema/fields",
                "/knowledge-base/kb1/retrieval-quality/evaluate",
                "/knowledge-base/kb1/retrieval-quality-extra",
                "/knowledge-base/kb1/retrieval-evaluation-datasets",
                "/knowledge-base/kb1/retrieval-strategy-templates",
                "/knowledge-base/kb1/version-quality/compare",
                "/mcp/servers", "/api/mcp/servers", "/api/mcp/servers-extra",
                "/api/cost-usage:aggregate", "/api/cost-usage-records",
                "/tool-invocations", "/api/tool-invocations",
                "/agent/plugins/status"
        })
        public Map<String, String> ok() {
            return Map.of("code", "0");
        }
    }
}
