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

import com.miracle.ai.seahorse.agent.adapters.ai.JinaRerankModelAdapter;
import com.miracle.ai.seahorse.agent.kernel.application.retrieval.CachedRetrievalEngine;
import com.miracle.ai.seahorse.agent.ports.outbound.retrieval.RerankModelPort;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class SeahorseAgentRagWorkflowAutoConfigurationTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SeahorseAgentRagWorkflowAutoConfiguration.class));

    @Test
    void doesNotRegisterPlaceholderCachedRetrievalEngine() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(CachedRetrievalEngine.class);
        });
    }

    @Test
    void createsJinaRerankerFromCanonicalProperties() {
        contextRunner
                .withPropertyValues(
                        "seahorse-agent.jina.api-key=canonical-key",
                        "seahorse-agent.jina.rerank-model=canonical-model")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    RerankModelPort port = context.getBean(RerankModelPort.class);
                    assertThat(port).isInstanceOf(JinaRerankModelAdapter.class);
                    assertThat(ReflectionTestUtils.getField(port, "apiKey")).isEqualTo("canonical-key");
                    assertThat(ReflectionTestUtils.getField(port, "model")).isEqualTo("canonical-model");
                });
    }

    @Test
    void keepsLegacyJinaPropertyAliasWorking() {
        contextRunner
                .withPropertyValues("seahorse.agent.jina.api-key=legacy-key")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    RerankModelPort port = context.getBean(RerankModelPort.class);
                    assertThat(port).isInstanceOf(JinaRerankModelAdapter.class);
                    assertThat(ReflectionTestUtils.getField(port, "apiKey")).isEqualTo("legacy-key");
                    assertThat(ReflectionTestUtils.getField(port, "model"))
                            .isEqualTo("jina-reranker-v2-base-multilingual");
                });
    }

    @Test
    void canonicalJinaPropertyWinsOverLegacyAlias() {
        contextRunner
                .withPropertyValues(
                        "seahorse-agent.jina.api-key=canonical-key",
                        "seahorse.agent.jina.api-key=legacy-key")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    RerankModelPort port = context.getBean(RerankModelPort.class);
                    assertThat(ReflectionTestUtils.getField(port, "apiKey")).isEqualTo("canonical-key");
                });
    }

    @Test
    void doesNotCreateJinaRerankerWithoutApiKey() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(RerankModelPort.class);
        });
    }
}
