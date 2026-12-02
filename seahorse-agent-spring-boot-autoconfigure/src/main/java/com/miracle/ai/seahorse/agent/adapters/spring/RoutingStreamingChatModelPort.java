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

import com.miracle.ai.seahorse.agent.kernel.application.model.KernelModelRoutingService;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.ChatRequest;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.ChatTokenUsage;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.StreamCallback;
import com.miracle.ai.seahorse.agent.kernel.domain.chat.StreamCancellationHandle;
import com.miracle.ai.seahorse.agent.ports.outbound.model.ModelRequestFingerprint;
import com.miracle.ai.seahorse.agent.ports.outbound.model.StreamingChatModelPort;
import com.miracle.ai.seahorse.agent.ports.outbound.model.ToolCallCollector;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Objects;

/**
 * 纯委托装饰：在调用底层模型前用路由服务选出模型并写回 {@link ChatRequest}，
 * 同时在回调中记录健康状态。避免直接给路由服务注入自身造成的循环依赖。
 */
public final class RoutingStreamingChatModelPort implements StreamingChatModelPort {

    private final StreamingChatModelPort delegate;
    private final ObjectProvider<KernelModelRoutingService> routingServiceProvider;

    public RoutingStreamingChatModelPort(StreamingChatModelPort delegate,
                                         ObjectProvider<KernelModelRoutingService> routingServiceProvider) {
        this.delegate = Objects.requireNonNull(delegate, "delegate must not be null");
        this.routingServiceProvider = Objects.requireNonNull(routingServiceProvider,
                "routingServiceProvider must not be null");
    }

    @Override
    public StreamCancellationHandle streamChat(ChatRequest request, StreamCallback callback) {
        KernelModelRoutingService routing = routing();
        if (routing == null) {
            return delegate.streamChat(request, callback);
        }
        String selected = routing.selectStreamingModel(request);
        applySelectedModel(request, selected);
        return delegate.streamChat(request, tracked(callback, routing, selected));
    }

    @Override
    public StreamCancellationHandle streamChatWithTools(ChatRequest request,
                                                        StreamCallback callback,
                                                        ToolCallCollector toolCallCollector) {
        KernelModelRoutingService routing = routing();
        if (routing == null) {
            return delegate.streamChatWithTools(request, callback, toolCallCollector);
        }
        String selected = routing.selectStreamingModel(request);
        applySelectedModel(request, selected);
        return delegate.streamChatWithTools(request, tracked(callback, routing, selected), toolCallCollector);
    }

    @Override
    public boolean supportsToolCalls() {
        return delegate.supportsToolCalls();
    }

    @Override
    public ModelRequestFingerprint fingerprint(ChatRequest request) {
        return delegate.fingerprint(request);
    }

    private KernelModelRoutingService routing() {
        return routingServiceProvider.getIfAvailable();
    }

    private static void applySelectedModel(ChatRequest request, String selected) {
        if (request != null && selected != null && !selected.isBlank()) {
            request.setModelId(selected);
        }
    }

    private static StreamCallback tracked(StreamCallback callback,
                                          KernelModelRoutingService routing,
                                          String selected) {
        if (callback == null || selected == null || selected.isBlank() || routing == null) {
            return callback;
        }
        return new StreamCallback() {
            @Override
            public void onContent(String content) {
                callback.onContent(content);
            }

            @Override
            public void onThinking(String content) {
                callback.onThinking(content);
            }

            @Override
            public void onRunStarted(String runId) {
                callback.onRunStarted(runId);
            }

            @Override
            public void onEvent(String eventName, Object payload) {
                callback.onEvent(eventName, payload);
            }

            @Override
            public void onUsage(ChatTokenUsage usage) {
                callback.onUsage(usage);
            }

            @Override
            public void onComplete() {
                routing.recordSuccess(selected);
                callback.onComplete();
            }

            @Override
            public void onError(Throwable error) {
                routing.recordFailure(selected, error);
                callback.onError(error);
            }
        };
    }
}
