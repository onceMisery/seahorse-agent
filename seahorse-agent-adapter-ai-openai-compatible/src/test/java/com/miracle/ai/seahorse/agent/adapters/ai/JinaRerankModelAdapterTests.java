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

package com.miracle.ai.seahorse.agent.adapters.ai;

import com.miracle.ai.seahorse.agent.ports.outbound.retrieval.RerankModelPort.RerankResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 契约测试：rerank 失败降级不得编造相关性分数。
 */
class JinaRerankModelAdapterTests {

    @Test
    void fallbackKeepsOriginalOrderWithoutInventingScores() {
        List<RerankResult> results = JinaRerankModelAdapter.fallbackResults(
                List.of("a", "b", "c", "d"), 3);

        assertThat(results).extracting(RerankResult::index).containsExactly(0, 1, 2);
        assertThat(results).extracting(RerankResult::score).containsExactly(0.0D, 0.0D, 0.0D);
        assertThat(results).allSatisfy(result -> assertThat(result.score()).isNotEqualTo(1.0D));
    }

    @Test
    void fallbackBoundsTopKByDocumentCount() {
        List<RerankResult> results = JinaRerankModelAdapter.fallbackResults(List.of("a"), 10);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).index()).isZero();
    }

    @Test
    void fallbackToleratesNonPositiveTopK() {
        assertThat(JinaRerankModelAdapter.fallbackResults(List.of("a", "b"), 0)).isEmpty();
        assertThat(JinaRerankModelAdapter.fallbackResults(List.of("a", "b"), -1)).isEmpty();
    }

    @Test
    void emptyDocumentsNeverInvokeRerankProvider() {
        JinaRerankModelAdapter adapter = new JinaRerankModelAdapter("test-key");

        assertThat(adapter.rerank("q", List.of(), 5)).isEmpty();
        assertThat(adapter.rerank("q", null, 5)).isEmpty();
    }
}
