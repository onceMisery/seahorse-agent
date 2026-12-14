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

package com.miracle.ai.seahorse.agent.ports.outbound.readiness;

/**
 * 外部依赖适配器可选实现的轻量健康探测契约。
 *
 * <p>实现应只执行低开销、幂等的连通性检查（例如 ping / head bucket / 模型端点探活），
 * 不执行写入或消耗型调用。就绪探针在独立超时内调用该接口，异常和超时都视为不可用。
 */
public interface ComponentHealthPort {

    HealthResult checkHealth();

    record HealthResult(boolean available, String detail) {
        public static HealthResult healthy(String detail) {
            return new HealthResult(true, detail == null ? "" : detail);
        }

        public static HealthResult unhealthy(String detail) {
            return new HealthResult(false, detail == null ? "health check failed" : detail);
        }
    }
}
