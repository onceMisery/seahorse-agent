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

import com.miracle.ai.seahorse.agent.adapters.web.AdvancedFeatureGate;
import com.miracle.ai.seahorse.agent.ports.inbound.readiness.ReadinessCheck;
import com.miracle.ai.seahorse.agent.ports.inbound.readiness.ReadinessInboundPort;
import com.miracle.ai.seahorse.agent.ports.outbound.cache.KeyValueCachePort;
import com.miracle.ai.seahorse.agent.ports.outbound.readiness.ComponentHealthPort;
import com.miracle.ai.seahorse.agent.ports.outbound.readiness.ComponentHealthPort.HealthResult;
import com.miracle.ai.seahorse.agent.ports.outbound.readiness.ReadinessProbePort;
import com.miracle.ai.seahorse.agent.ports.outbound.readiness.ReadinessProbePort.ComponentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class SeahorseAgentReadinessHealthProbeTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SeahorseAgentReadinessAutoConfiguration.class))
            .withBean(AdvancedFeatureGate.class, AdvancedFeatureGate::allEnabledForTests);

    @Test
    void healthAwareAdapterFailureMakesComponentUnavailableAndRedactsCredentials() {
        HealthAwareCache cache = new HealthAwareCache(
                () -> HealthResult.unhealthy("redis auth failed password=hunter2 api_key=sk-secret-token"));

        contextRunner.withBean(KeyValueCachePort.class, () -> cache).run(context -> {
            assertThat(context).hasNotFailed();

            ComponentStatus status = context.getBean(ReadinessProbePort.class)
                    .probeComponents()
                    .get("cache");
            assertThat(status.available()).isFalse();
            assertThat(status.detail())
                    .contains("cache readiness probe failed")
                    .contains("[REDACTED]")
                    .doesNotContain("hunter2")
                    .doesNotContain("sk-secret-token");
        });
    }

    @Test
    void healthAwareAdapterSuccessReportsDetailAndCachesWithinTtl() {
        AtomicInteger calls = new AtomicInteger();
        HealthAwareCache cache = new HealthAwareCache(() -> {
            calls.incrementAndGet();
            return HealthResult.healthy("redis reachable");
        });

        contextRunner.withBean(KeyValueCachePort.class, () -> cache).run(context -> {
            assertThat(context).hasNotFailed();

            ReadinessProbePort probe = context.getBean(ReadinessProbePort.class);
            ComponentStatus first = probe.probeComponents().get("cache");
            ComponentStatus second = probe.probeComponents().get("cache");
            assertThat(first.available()).isTrue();
            assertThat(first.detail()).isEqualTo("redis reachable");
            assertThat(second.available()).isTrue();
            assertThat(calls).hasValue(1);
        });
    }

    @Test
    void healthProbeTimesOutAndReportsUnavailable() {
        HealthAwareCache cache = new HealthAwareCache(() -> {
            try {
                Thread.sleep(1_000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return HealthResult.healthy("too late");
        });

        contextRunner
                .withPropertyValues("seahorse-agent.readiness.probe-timeout-ms=50")
                .withBean(KeyValueCachePort.class, () -> cache)
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    ComponentStatus status = context.getBean(ReadinessProbePort.class)
                            .probeComponents()
                            .get("cache");
                    assertThat(status.available()).isFalse();
                    assertThat(status.detail()).contains("timed out after 50ms");
                });
    }

    @Test
    void unsetEmbeddingDimensionIsReportedAsSkippedInsteadOfAvailable() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();

            ComponentStatus status = context.getBean(ReadinessProbePort.class)
                    .probeComponents()
                    .get("embedding.dimension");
            assertThat(status.available()).isFalse();
            assertThat(status.adapterType()).isEqualTo("skipped");

            ReadinessCheck check = context.getBean(ReadinessInboundPort.class)
                    .runCheck("embedding.dimension");
            assertThat(check.status()).isEqualTo(ReadinessCheck.Status.SKIPPED);
        });
    }

    private static final class HealthAwareCache implements KeyValueCachePort, ComponentHealthPort {

        private final java.util.function.Supplier<HealthResult> healthCheck;

        private HealthAwareCache(java.util.function.Supplier<HealthResult> healthCheck) {
            this.healthCheck = healthCheck;
        }

        @Override
        public HealthResult checkHealth() {
            return healthCheck.get();
        }

        @Override
        public Optional<String> get(String key) {
            return Optional.empty();
        }

        @Override
        public void set(String key, String value, Duration ttl) {
        }

        @Override
        public boolean delete(String key) {
            return false;
        }
    }
}
