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

package com.miracle.ai.seahorse.agent.ports.outbound.memory;

import com.miracle.ai.seahorse.agent.kernel.domain.memory.InferredMemory;

import java.util.List;

/**
 * 记忆推理端口。
 *
 * <p>从用户近期短期记忆和已有语义记忆中推理出新的长期/语义记忆。
 * 该操作由 {@code KernelMemoryGovernanceService} 在显式配置开启时调用。
 */
public interface MemoryInferencePort {

    /**
     * 从短期记忆中推理新的长期/语义记忆。
     *
     * @param userId           用户 ID
     * @param shortTermMemories 近期短期记忆
     * @param semanticMemories  已有语义记忆（用于冲突检测）
     * @return 推理出的新记忆列表
     */
    List<InferredMemory> infer(String userId,
                               List<MemoryRecord> shortTermMemories,
                               List<MemoryRecord> semanticMemories);

    /**
     * 本次治理实际使用的抽取模式，进质量快照以便回溯"这条记忆是哪条链路抽出来的"。
     *
     * <p>做成默认方法而不是抽象方法：这是一个观测性标识，既有实现类不必为它改动。
     * 返回值描述的是"这条链路是什么"，不是"这次调用实际走了哪条分支"——
     * LLM 链路内部回退到规则是一次性的瞬时事件，把它记进模式会让同一个端口
     * 在不同轮次给出不同答案，那样的字段没法用来做趋势比较。
     */
    default String inferenceMode() {
        return "unknown";
    }

    static MemoryInferencePort noop() {
        return new MemoryInferencePort() {
            @Override
            public List<InferredMemory> infer(String userId,
                                              List<MemoryRecord> shortTermMemories,
                                              List<MemoryRecord> semanticMemories) {
                return List.of();
            }

            @Override
            public String inferenceMode() {
                return "noop";
            }
        };
    }
}
