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
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRunRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.billing.SubscriptionRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.knowledge.KnowledgeDocumentRepositoryPort;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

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
}
