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

import com.miracle.ai.seahorse.agent.ports.inbound.retrieval.RetrievalStrategyTemplateInboundPort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ApiResponsesTests {

    @Test
    @SuppressWarnings("unchecked")
    void requirePortThrowsStableStateExceptionWhenBeanMissing() {
        ObjectProvider<Object> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        assertThatThrownBy(() -> ApiResponses.requirePort(provider))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(ApiResponses.SERVICE_NOT_AVAILABLE_MESSAGE);
    }

    @Test
    void requireServiceStillWrapsSuccessfulResult() {
        ObjectProvider<String> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn("value");

        ApiResponse<String> response = ApiResponses.requireService(provider, String::toUpperCase);

        assertThat(response.code()).isEqualTo(ApiResponse.SUCCESS_CODE);
        assertThat(response.data()).isEqualTo("VALUE");
    }

    @Test
    @SuppressWarnings("unchecked")
    void templateControllerRejectsMissingPortWithStateExceptionInsteadOfNpe() {
        ObjectProvider<RetrievalStrategyTemplateInboundPort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        SeahorseRetrievalStrategyTemplateController controller =
                new SeahorseRetrievalStrategyTemplateController(provider);

        assertThatThrownBy(() -> controller.listTemplates("kb-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(ApiResponses.SERVICE_NOT_AVAILABLE_MESSAGE);
    }
}
