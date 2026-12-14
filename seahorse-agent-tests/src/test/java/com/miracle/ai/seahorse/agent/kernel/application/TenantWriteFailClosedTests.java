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

package com.miracle.ai.seahorse.agent.kernel.application;

import com.miracle.ai.seahorse.agent.kernel.application.agent.marketplace.KernelAgentMarketplaceService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.marketplace.RevenueService;
import com.miracle.ai.seahorse.agent.kernel.application.knowledge.KernelKnowledgeBaseVersionService;
import com.miracle.ai.seahorse.agent.kernel.application.knowledge.KnowledgeBasePermissionService;
import com.miracle.ai.seahorse.agent.kernel.application.knowledge.KnowledgeBaseShareService;
import com.miracle.ai.seahorse.agent.kernel.tenant.TenantContext;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.marketplace.AgentPublishReviewRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.marketplace.AgentRatingRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.marketplace.AgentSubscriptionRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.marketplace.RevenueShareRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.knowledge.KnowledgeBasePermissionRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.knowledge.KnowledgeBaseShareRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.knowledge.KnowledgeBaseVersionRepositoryPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class TenantWriteFailClosedTests {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void marketplaceWritePathsRejectMissingTenant() {
        AgentPublishReviewRepositoryPort reviewRepository = mock(AgentPublishReviewRepositoryPort.class);
        AgentSubscriptionRepositoryPort subscriptionRepository = mock(AgentSubscriptionRepositoryPort.class);
        AgentRatingRepositoryPort ratingRepository = mock(AgentRatingRepositoryPort.class);
        KernelAgentMarketplaceService service = new KernelAgentMarketplaceService(
                reviewRepository, subscriptionRepository, ratingRepository);

        assertThrows(IllegalStateException.class, () -> service.submitForReview("agent-1", "submitter"));
        assertThrows(IllegalStateException.class, () -> service.subscribe("agent-1", 1L));
        verifyNoInteractions(reviewRepository, subscriptionRepository, ratingRepository);
    }

    @Test
    void revenueWritePathRejectsMissingTenant() {
        RevenueShareRepositoryPort repository = mock(RevenueShareRepositoryPort.class);
        RevenueService service = new RevenueService(repository);

        assertThrows(IllegalStateException.class,
                () -> service.calculateRevenue("agent-1", "2026-12", BigDecimal.TEN, 1L));
        verifyNoInteractions(repository);
    }

    @Test
    void knowledgeShareAndPermissionWritesRejectMissingTenant() {
        KnowledgeBaseShareRepositoryPort shareRepository = mock(KnowledgeBaseShareRepositoryPort.class);
        KnowledgeBasePermissionRepositoryPort permissionRepository =
                mock(KnowledgeBasePermissionRepositoryPort.class);
        KnowledgeBaseShareService shareService = new KnowledgeBaseShareService(shareRepository);
        KnowledgeBasePermissionService permissionService = new KnowledgeBasePermissionService(permissionRepository);

        assertThrows(IllegalStateException.class, () -> shareService.createShare(1L, null, 0, 7));
        assertThrows(IllegalStateException.class,
                () -> permissionService.grantPermission(1L, 1L, "READ"));
        verifyNoInteractions(shareRepository, permissionRepository);
    }

    @Test
    void knowledgeVersionWritesRejectMissingTenant() {
        KnowledgeBaseVersionRepositoryPort repository = mock(KnowledgeBaseVersionRepositoryPort.class);
        KernelKnowledgeBaseVersionService service = new KernelKnowledgeBaseVersionService(repository);

        assertThrows(IllegalStateException.class,
                () -> service.createVersion(1L, "{}", "change", "operator"));
        assertThrows(IllegalStateException.class,
                () -> service.rollbackToVersion(1L, 1, "operator"));
        verifyNoInteractions(repository);
    }
}
