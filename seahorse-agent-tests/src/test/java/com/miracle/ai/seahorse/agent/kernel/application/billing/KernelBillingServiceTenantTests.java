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

import com.miracle.ai.seahorse.agent.kernel.domain.billing.Bill;
import com.miracle.ai.seahorse.agent.kernel.tenant.TenantContext;
import com.miracle.ai.seahorse.agent.ports.outbound.billing.BillRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.billing.SubscriptionPlanRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.billing.SubscriptionRepositoryPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KernelBillingServiceTenantTests {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void returnsLineItemsOnlyToOwningTenant() {
        BillRepositoryPort billRepository = mock(BillRepositoryPort.class);
        when(billRepository.findById(1L)).thenReturn(Optional.of(bill("tenant-a")));
        when(billRepository.findByBillId(1L)).thenReturn(List.of());
        KernelBillingService service = new KernelBillingService(billRepository,
                mock(SubscriptionRepositoryPort.class), mock(SubscriptionPlanRepositoryPort.class));

        TenantContext.set("tenant-b");
        assertTrue(service.getBillLineItems(1L).isEmpty());

        TenantContext.set("tenant-a");
        assertEquals(List.of(), service.getBillLineItems(1L));
    }

    @Test
    void rejectsLineItemsWhenTenantIsMissing() {
        BillRepositoryPort billRepository = mock(BillRepositoryPort.class);
        KernelBillingService service = new KernelBillingService(billRepository,
                mock(SubscriptionRepositoryPort.class), mock(SubscriptionPlanRepositoryPort.class));

        assertThrows(IllegalStateException.class, () -> service.getBillLineItems(1L));
    }

    private static Bill bill(String tenantId) {
        return new Bill(1L, "BILL-1", tenantId, "2026-12", BigDecimal.ONE,
                Bill.STATUS_GENERATED, Instant.now(), Instant.now());
    }
}
