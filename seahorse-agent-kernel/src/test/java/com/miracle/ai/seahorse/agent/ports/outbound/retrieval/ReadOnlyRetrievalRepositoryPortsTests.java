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

package com.miracle.ai.seahorse.agent.ports.outbound.retrieval;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 契约测试：只读兜底仓储必须显式拒绝写入，不能返回 {@code false} 让 Web 层包装成
 * {@code code:"0", data:{deleted:false}} 的伪成功。
 */
class ReadOnlyRetrievalRepositoryPortsTests {

    @Test
    void templateEmptyRepositoryRejectsDeleteInsteadOfPretendingSuccess() {
        RetrievalStrategyTemplateRepositoryPort repository = RetrievalStrategyTemplateRepositoryPort.empty();

        assertTrue(repository.listTemplates("kb-1").isEmpty());
        assertThrows(UnsupportedOperationException.class,
                () -> repository.deleteTemplate("kb-1", "keyword_precise"));
    }

    @Test
    void datasetEmptyRepositoryRejectsDeleteInsteadOfPretendingSuccess() {
        RetrievalEvaluationDatasetRepositoryPort repository = RetrievalEvaluationDatasetRepositoryPort.empty();

        assertTrue(repository.listDatasets("kb-1", false).isEmpty());
        assertThrows(UnsupportedOperationException.class,
                () -> repository.deleteDataset("kb-1", "dataset-1"));
    }
}
