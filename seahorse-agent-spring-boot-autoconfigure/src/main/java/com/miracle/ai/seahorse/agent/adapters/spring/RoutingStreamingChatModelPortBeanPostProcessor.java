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
import com.miracle.ai.seahorse.agent.ports.outbound.model.StreamingChatModelPort;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

/**
 * 在流式模型 Bean 初始化完成后套一层路由装饰，避免新增同类型 Bean 造成的
 * “多候选 / 自引用 / @Primary 冲突”。测试或用户自定义的 StreamingChatModelPort 也会被覆盖。
 */
public final class RoutingStreamingChatModelPortBeanPostProcessor implements BeanPostProcessor {

    private final ObjectProvider<KernelModelRoutingService> routingServices;

    public RoutingStreamingChatModelPortBeanPostProcessor(
            ObjectProvider<KernelModelRoutingService> routingServices) {
        this.routingServices = routingServices;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof StreamingChatModelPort port
                && !(bean instanceof RoutingStreamingChatModelPort)) {
            return new RoutingStreamingChatModelPort(port, routingServices);
        }
        return bean;
    }
}
