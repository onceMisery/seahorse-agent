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

import com.miracle.ai.seahorse.agent.kernel.domain.agent.output.OutputGovernanceResult;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.output.OutputValidationRequest;
import com.miracle.ai.seahorse.agent.ports.common.NoopFallback;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.OutputValidationRecordPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolInvocationAuditPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryOperationLogPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryOutboxPort;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryReviewManagementRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.mq.OutboxEventRepositoryPort;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

import com.miracle.ai.seahorse.agent.ports.outbound.readiness.ReadinessProbePort;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Slice 2a：noop guard 启动期检测契约。
 */
class SeahorseAgentNoopPortGuardTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SeahorseAgentRuntimeGuardAutoConfiguration.class));

    /**
     * 关闭 A 类强制后的运行器，用于观察纯检测结果。
     *
     * <p>默认（强制）模式下 inspect() 遇到缺失或 noop 的 A 类端口会先抛出异常，无法断言
     * missing / noop 的分类，因此检测类断言必须在不强制的上下文中进行。
     */
    private final ApplicationContextRunner detectionRunner = contextRunner
            .withPropertyValues("seahorse-agent.runtime.noop-guard.enforce-class-a=false");

    @Test
    void registersGuardBeanByDefault() {
        detectionRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(SeahorseAgentNoopPortGuard.class);
        });
    }

    @Test
    void enforcesClassAByDefaultWithoutProductModeOptIn() {
        contextRunner.run(context -> assertThat(context)
                .hasFailed()
                .getFailure()
                .isInstanceOf(SeahorseAgentNoopPortGuard.NoopFallbackEnforcementException.class)
                .hasMessageContaining("missing"));
    }

    @Test
    void enforcesClassAEvenInDemoProductMode() {
        contextRunner
                .withPropertyValues("seahorse-agent.product-mode=demo")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .isInstanceOf(SeahorseAgentNoopPortGuard.NoopFallbackEnforcementException.class));
    }

    @Test
    void canStillOptOutOfEnforcement() {
        contextRunner
                .withPropertyValues("seahorse-agent.runtime.noop-guard.enforce-class-a=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(SeahorseAgentNoopPortGuard.class);
                });
    }

    @Test
    void skipsGuardBeanWhenExplicitlyDisabled() {
        contextRunner
                .withPropertyValues("seahorse-agent.runtime.noop-guard.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(SeahorseAgentNoopPortGuard.class));
    }

    @Test
    void identifiesNoopFallbackOnOptionalPort() {
        detectionRunner
                .withUserConfiguration(NoopOutputRecordConfiguration.class)
                .run(context -> {
                    SeahorseAgentNoopPortGuard guard = context.getBean(SeahorseAgentNoopPortGuard.class);
                    java.util.List<SeahorseAgentNoopPortGuard.Inspection> inspections = guard.inspect();
                    assertThat(inspections)
                            .filteredOn(i -> i.portClass() == OutputValidationRecordPort.class)
                            .singleElement()
                            .satisfies(only -> {
                                assertThat(only.riskClass())
                                        .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_B_WARN);
                                assertThat(only.isNoopFallback()).isTrue();
                                assertThat(only.missing()).isFalse();
                            });
                });
    }

    @Test
    void identifiesRealImplementationOnOptionalPort() {
        detectionRunner
                .withUserConfiguration(RealOutputRecordConfiguration.class)
                .run(context -> {
                    SeahorseAgentNoopPortGuard guard = context.getBean(SeahorseAgentNoopPortGuard.class);
                    java.util.List<SeahorseAgentNoopPortGuard.Inspection> inspections = guard.inspect();
                    assertThat(inspections)
                            .filteredOn(i -> i.portClass() == OutputValidationRecordPort.class)
                            .singleElement()
                            .satisfies(only -> {
                                assertThat(only.isNoopFallback()).isFalse();
                                assertThat(only.missing()).isFalse();
                            });
                });
    }

    @Test
    void reportsMissingWhenPortNotRegistered() {
        detectionRunner.run(context -> {
            SeahorseAgentNoopPortGuard guard = context.getBean(SeahorseAgentNoopPortGuard.class);
            java.util.List<SeahorseAgentNoopPortGuard.Inspection> inspections = guard.inspect();
            assertThat(inspections).isNotEmpty();
            assertThat(inspections).allSatisfy(inspection -> assertThat(inspection.missing()).isTrue());
        });
    }

    @Test
    void coversNewSlice2bClassAPortsInDefaultClassification() {
        detectionRunner.run(context -> {
            SeahorseAgentNoopPortGuard guard = context.getBean(SeahorseAgentNoopPortGuard.class);
            java.util.Set<Class<?>> portClasses = guard.inspect().stream()
                    .map(SeahorseAgentNoopPortGuard.Inspection::portClass)
                    .collect(java.util.stream.Collectors.toSet());
            assertThat(portClasses).contains(
                    OutputValidationRecordPort.class,
                    com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryOutboxPort.class,
                    com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryReviewManagementRepositoryPort.class,
                    com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryOperationLogPort.class,
                    com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolInvocationAuditPort.class,
                    OutboxEventRepositoryPort.class);
        });
    }

    @Test
    void coversSlice2cClassBAndClassCPortsInDefaultClassification() {
        detectionRunner.run(context -> {
            SeahorseAgentNoopPortGuard guard = context.getBean(SeahorseAgentNoopPortGuard.class);
            java.util.Map<Class<?>, SeahorseAgentNoopPortGuard.RiskClass> byClass = guard.inspect().stream()
                    .collect(java.util.stream.Collectors.toMap(
                            SeahorseAgentNoopPortGuard.Inspection::portClass,
                            SeahorseAgentNoopPortGuard.Inspection::riskClass));
            assertThat(byClass.get(com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryVectorPort.class))
                    .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_B_WARN);
            assertThat(byClass.get(com.miracle.ai.seahorse.agent.ports.outbound.observation.ObservationPort.class))
                    .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_B_WARN);
            assertThat(byClass.get(com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRefinerPort.class))
                    .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_C_OK);
            assertThat(byClass.get(
                            com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryCompactionSummarizerPort.class))
                    .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_C_OK);
            assertThat(byClass.get(com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryGraphPort.class))
                    .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_C_OK);
        });
    }

    @Test
    void detectsNoopFallbackForClassBVectorPort() {
        detectionRunner
                .withUserConfiguration(NoopMemoryVectorConfiguration.class)
                .run(context -> {
                    SeahorseAgentNoopPortGuard guard = context.getBean(SeahorseAgentNoopPortGuard.class);
                    guard.inspect().stream()
                            .filter(i -> i.portClass()
                                    == com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryVectorPort.class)
                            .findFirst()
                            .ifPresentOrElse(
                                    inspection -> {
                                        assertThat(inspection.isNoopFallback()).isTrue();
                                        assertThat(inspection.riskClass())
                                                .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_B_WARN);
                                    },
                                    () -> {
                                        throw new AssertionError("MemoryVectorPort inspection missing");
                                    });
                });
    }

    @Test
    void detectsNoopFallbackForClassCRefinerPort() {
        detectionRunner
                .withUserConfiguration(NoopRefinerConfiguration.class)
                .run(context -> {
                    SeahorseAgentNoopPortGuard guard = context.getBean(SeahorseAgentNoopPortGuard.class);
                    guard.inspect().stream()
                            .filter(i -> i.portClass()
                                    == com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRefinerPort.class)
                            .findFirst()
                            .ifPresentOrElse(
                                    inspection -> {
                                        assertThat(inspection.isNoopFallback()).isTrue();
                                        assertThat(inspection.riskClass())
                                                .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_C_OK);
                                    },
                                    () -> {
                                        throw new AssertionError("MemoryRefinerPort inspection missing");
                                    });
                });
    }

    @Configuration(proxyBeanMethods = false)
    static class NoopMemoryVectorConfiguration {

        @Bean
        com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryVectorPort noopMemoryVectorPort() {
            return com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryVectorPort.noop();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class NoopRefinerConfiguration {

        @Bean
        com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRefinerPort noopMemoryRefinerPort() {
            return com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryRefinerPort.noop();
        }
    }

    @Test
    void snapshotExposesLatestInspectionWithoutChangingClassification() {
        detectionRunner
                .withUserConfiguration(NoopMemoryVectorConfiguration.class)
                .run(context -> {
                    SeahorseAgentNoopPortGuard guard = context.getBean(SeahorseAgentNoopPortGuard.class);
                    List<SeahorseAgentNoopPortGuard.Inspection> startupSnapshot = guard.snapshot();
                    assertThat(startupSnapshot).isNotEmpty();
                    assertThat(startupSnapshot)
                            .filteredOn(i -> i.portClass()
                                    == com.miracle.ai.seahorse.agent.ports.outbound.memory.MemoryVectorPort.class)
                            .singleElement()
                            .satisfies(i -> {
                                assertThat(i.isNoopFallback()).isTrue();
                                assertThat(i.riskClass())
                                        .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_B_WARN);
                            });

                    List<SeahorseAgentNoopPortGuard.Inspection> inspected = guard.inspect();
                    assertThat(guard.snapshot()).containsExactlyElementsOf(inspected);
                });
    }

    @Test
    void readinessProbeReportsNoopGuardClassificationSummary() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        SeahorseAgentRuntimeGuardAutoConfiguration.class,
                        SeahorseAgentReadinessAutoConfiguration.class))
                .withUserConfiguration(
                        RealClassAPortsConfiguration.class,
                        NoopMemoryVectorConfiguration.class,
                        NoopRefinerConfiguration.class)
                .withBean(com.miracle.ai.seahorse.agent.adapters.web.AdvancedFeatureGate.class,
                        com.miracle.ai.seahorse.agent.adapters.web.AdvancedFeatureGate::allEnabledForTests)
                .withPropertyValues("seahorse-agent.runtime.noop-guard.enforce-class-a=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    ReadinessProbePort.ComponentStatus status = context.getBean(ReadinessProbePort.class)
                            .probeComponents()
                            .get("runtime.noop-ports");
                    assertThat(status).isNotNull();
                    assertThat(status.available()).isTrue();
                    assertThat(status.adapterType()).isEqualTo("noop-fallback");
                    assertThat(status.detail())
                            .contains("Class B NoopFallback=1 [MemoryVectorPort]")
                            .contains("Class C NoopFallback=1 [MemoryRefinerPort]");
                });
    }

    @Test
    void enforcementThrowsOnClassANoopFallback() {
        contextRunner
                .withUserConfiguration(NoopOutputRecordConfiguration.class)
                .withPropertyValues("seahorse-agent.runtime.noop-guard.enforce-class-a=true")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .isInstanceOf(SeahorseAgentNoopPortGuard.NoopFallbackEnforcementException.class));
    }

    @Test
    void enterpriseFailsWhenClassAPortIsMissing() {
        contextRunner
                .withPropertyValues("seahorse-agent.product-mode=enterprise")
                .run(context -> assertThat(context)
                        .hasFailed()
                        .getFailure()
                        .isInstanceOf(SeahorseAgentNoopPortGuard.NoopFallbackEnforcementException.class)
                        .hasMessageContaining("missing"));
    }

    @Test
    void enterpriseStartsWhenAllClassAPortsHaveRealImplementations() {
        contextRunner
                .withUserConfiguration(RealClassAPortsConfiguration.class)
                .withPropertyValues("seahorse-agent.product-mode=enterprise")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void enterpriseDoesNotFailWhenOptionalOutputRecordPortIsMissing() {
        contextRunner
                .withUserConfiguration(RealClassAPortsWithoutOutputRecordConfiguration.class)
                .withPropertyValues("seahorse-agent.product-mode=enterprise")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void allowsExplicitlyClassifiedClassCNoopFallback() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withUserConfiguration(NoopOutputRecordConfiguration.class)
                .withBean("seahorseAgentNoopPortGuard",
                        SeahorseAgentNoopPortGuard.class,
                        () -> null,
                        bd -> { });
        // 直接调用 inspect 避免对 AutoConfiguration 二次依赖，验证 classification map 可注入。
        Map<Class<?>, SeahorseAgentNoopPortGuard.RiskClass> classifications = Map.of(
                OutputValidationRecordPort.class, SeahorseAgentNoopPortGuard.RiskClass.CLASS_C_OK);
        runner.run(context -> {
            SeahorseAgentNoopPortGuard guard = new SeahorseAgentNoopPortGuard(context.getSourceApplicationContext(),
                    true, classifications);
            assertThat(guard.inspect()).hasSize(1);
            assertThat(guard.inspect().get(0).riskClass())
                    .isEqualTo(SeahorseAgentNoopPortGuard.RiskClass.CLASS_C_OK);
            assertThat(guard.inspect().get(0).isNoopFallback()).isTrue();
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class NoopOutputRecordConfiguration {

        @Bean
        OutputValidationRecordPort outputValidationRecordPort() {
            return OutputValidationRecordPort.noop();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class RealOutputRecordConfiguration {

        @Bean
        OutputValidationRecordPort outputValidationRecordPort() {
            return new RealOutputValidationRecordPort();
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class RealClassAPortsConfiguration {

        @Bean
        OutputValidationRecordPort outputValidationRecordPort() {
            return mock(OutputValidationRecordPort.class);
        }

        @Bean
        MemoryOutboxPort memoryOutboxPort() {
            return mock(MemoryOutboxPort.class);
        }

        @Bean
        MemoryReviewManagementRepositoryPort memoryReviewCandidatePort() {
            return mock(MemoryReviewManagementRepositoryPort.class);
        }

        @Bean
        MemoryOperationLogPort memoryOperationLogPort() {
            return mock(MemoryOperationLogPort.class);
        }

        @Bean
        ToolInvocationAuditPort toolInvocationAuditPort() {
            return mock(ToolInvocationAuditPort.class);
        }

        @Bean
        OutboxEventRepositoryPort outboxEventRepositoryPort() {
            return mock(OutboxEventRepositoryPort.class);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class RealClassAPortsWithoutOutputRecordConfiguration {

        @Bean
        MemoryOutboxPort memoryOutboxPort() {
            return mock(MemoryOutboxPort.class);
        }

        @Bean
        MemoryReviewManagementRepositoryPort memoryReviewCandidatePort() {
            return mock(MemoryReviewManagementRepositoryPort.class);
        }

        @Bean
        MemoryOperationLogPort memoryOperationLogPort() {
            return mock(MemoryOperationLogPort.class);
        }

        @Bean
        ToolInvocationAuditPort toolInvocationAuditPort() {
            return mock(ToolInvocationAuditPort.class);
        }

        @Bean
        OutboxEventRepositoryPort outboxEventRepositoryPort() {
            return mock(OutboxEventRepositoryPort.class);
        }
    }

    private static final class RealOutputValidationRecordPort implements OutputValidationRecordPort {
        @Override
        public void record(OutputValidationRequest request, OutputGovernanceResult result) {
            // intentionally empty for test purposes; the guard only checks instanceof NoopFallback.
        }
    }

    @SuppressWarnings("unused")
    private static final class MarkerNoopFallback implements OutputValidationRecordPort, NoopFallback {
        @Override
        public void record(OutputValidationRequest request, OutputGovernanceResult result) {
            // marker-only impl used for compile-only assertions in this test class
        }
    }
}
