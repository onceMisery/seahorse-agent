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

package com.miracle.ai.seahorse.agent.kernel.application.billing;

import com.miracle.ai.seahorse.agent.kernel.domain.billing.QuotaExceededException;
import com.miracle.ai.seahorse.agent.kernel.domain.billing.Subscription;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRunRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.billing.SubscriptionRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.knowledge.KnowledgeDocumentRepositoryPort;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class QuotaEnforcementServiceFailClosedTests {

    @Test
    void strictModeRejectsWhenUsageTrackingIsMissing() {
        QuotaEnforcementService service = new QuotaEnforcementService(
                mock(SubscriptionRepositoryPort.class),
                mock(KnowledgeDocumentRepositoryPort.class),
                mock(AgentRunRepositoryPort.class),
                null,
                true);

        assertThrows(QuotaExceededException.class, () -> service.checkTokenQuota("tenant-a"));
    }

    @Test
    void compatModeKeepsLegacyFailOpenBehavior() {
        QuotaEnforcementService service = new QuotaEnforcementService(
                mock(SubscriptionRepositoryPort.class),
                mock(KnowledgeDocumentRepositoryPort.class),
                mock(AgentRunRepositoryPort.class),
                null);

        assertDoesNotThrow(() -> service.checkTokenQuota("tenant-a"));
    }

    @Test
    void strictModeBlocksWhenSubscriptionLookupFails() {
        SubscriptionRepositoryPort subscriptionRepository = mock(SubscriptionRepositoryPort.class);
        when(subscriptionRepository.findActiveByTenantId("tenant-a"))
                .thenThrow(new IllegalStateException("DB_TIMEOUT"));

        QuotaEnforcementService service = new QuotaEnforcementService(
                subscriptionRepository,
                mock(KnowledgeDocumentRepositoryPort.class),
                mock(AgentRunRepositoryPort.class),
                null,
                true);

        QuotaExceededException ex = assertThrows(QuotaExceededException.class,
                () -> service.checkStorageQuota("tenant-a", 1L));
        assertEquals("QUOTA_CHECK_UNAVAILABLE", ex.getReasonCode());
    }

    @Test
    void strictModeBlocksWhenUsageLookupFails() {
        SubscriptionRepositoryPort subscriptionRepository = mock(SubscriptionRepositoryPort.class);
        Subscription active = new Subscription(
                1L, "tenant-a", null, Subscription.STATUS_ACTIVE,
                Instant.now().minusSeconds(3600), Instant.now().plusSeconds(3600),
                1_000L, 1_024L, 5);
        when(subscriptionRepository.findActiveByTenantId("tenant-a"))
                .thenReturn(Optional.of(active));
        KnowledgeDocumentRepositoryPort documentRepository = mock(KnowledgeDocumentRepositoryPort.class);
        when(documentRepository.sumTotalFileSizeByTenantId("tenant-a"))
                .thenThrow(new IllegalStateException("DB_TIMEOUT"));

        QuotaEnforcementService service = new QuotaEnforcementService(
                subscriptionRepository, documentRepository,
                mock(AgentRunRepositoryPort.class), null, true);

        QuotaExceededException ex = assertThrows(QuotaExceededException.class,
                () -> service.checkStorageQuota("tenant-a", 1L));
        assertEquals("QUOTA_CHECK_UNAVAILABLE", ex.getReasonCode());
    }

    @Test
    void compatModeKeepsFailOpenWhenSubscriptionLookupFails() {
        SubscriptionRepositoryPort subscriptionRepository = mock(SubscriptionRepositoryPort.class);
        when(subscriptionRepository.findActiveByTenantId("tenant-a"))
                .thenThrow(new IllegalStateException("DB_TIMEOUT"));

        QuotaEnforcementService service = new QuotaEnforcementService(
                subscriptionRepository,
                mock(KnowledgeDocumentRepositoryPort.class),
                mock(AgentRunRepositoryPort.class));

        assertDoesNotThrow(() -> service.checkStorageQuota("tenant-a", 1L));
    }
}
