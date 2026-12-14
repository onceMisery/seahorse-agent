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

import com.miracle.ai.seahorse.agent.kernel.domain.billing.Bill;
import com.miracle.ai.seahorse.agent.kernel.tenant.TenantContext;
import com.miracle.ai.seahorse.agent.ports.inbound.billing.BillingInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.billing.PaymentSubscriptionInboundPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SeahorseBillingControllerTenantTests {

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void shouldReturnBillDetailToOwningTenant() {
        BillingInboundPort port = mock(BillingInboundPort.class);
        when(port.getBillDetail("BILL-1")).thenReturn(bill("tenant-a"));
        SeahorseBillingController controller = new SeahorseBillingController(null, provider(port));

        TenantContext.set("tenant-a");
        ApiResponse<Object> response = controller.getBillDetail("BILL-1");

        assertThat(response.code()).isEqualTo("0");
        assertThat(response.data()).isEqualTo(bill("tenant-a"));
    }

    @Test
    void shouldNotLeakBillDetailAcrossTenants() {
        BillingInboundPort port = mock(BillingInboundPort.class);
        when(port.getBillDetail("BILL-1")).thenReturn(bill("tenant-b"));
        SeahorseBillingController controller = new SeahorseBillingController(null, provider(port));

        TenantContext.set("tenant-a");
        ApiResponse<Object> response = controller.getBillDetail("BILL-1");

        assertThat(response.code()).isEqualTo("0");
        assertThat(response.data()).isNull();
    }

    @Test
    void shouldRejectBillingWritesWhenTenantContextIsMissing() {
        PaymentSubscriptionInboundPort port = mock(PaymentSubscriptionInboundPort.class);
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean(PaymentSubscriptionInboundPort.class.getName(), port);
        SeahorseBillingController controller = new SeahorseBillingController(
                beanFactory.getBeanProvider(PaymentSubscriptionInboundPort.class), null);

        assertThatThrownBy(() -> controller.subscribe(
                new SeahorseBillingController.SubscribeRequest(null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TenantContext");
        assertThatThrownBy(() -> controller.createOrder(
                new SeahorseBillingController.CreateOrderRequest(null, null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TenantContext");
    }

    @Test
    void shouldRejectBillDetailReadWhenTenantContextIsMissing() {
        BillingInboundPort port = mock(BillingInboundPort.class);
        SeahorseBillingController controller = new SeahorseBillingController(null, provider(port));

        assertThatThrownBy(() -> controller.getBillDetail("BILL-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TenantContext");
    }

    private static Bill bill(String tenantId) {
        return new Bill(1L, "BILL-1", tenantId, "2026-12", BigDecimal.TEN,
                Bill.STATUS_GENERATED, Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-16T00:00:00Z"));
    }

    private static ObjectProvider<BillingInboundPort> provider(BillingInboundPort port) {
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean(BillingInboundPort.class.getName(), port);
        return beanFactory.getBeanProvider(BillingInboundPort.class);
    }
}
