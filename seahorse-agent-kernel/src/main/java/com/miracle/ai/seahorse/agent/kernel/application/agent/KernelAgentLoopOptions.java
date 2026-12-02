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

package com.miracle.ai.seahorse.agent.kernel.application.agent;

import com.miracle.ai.seahorse.agent.kernel.policy.TaskPlanningPolicy;

import java.time.Duration;
import java.util.Objects;

/**
 * KernelAgentLoop 配置项：循环上限、单工具超时、最大并发工具数、任务规划策略。
 */
public final class KernelAgentLoopOptions {

    private static final int DEFAULT_MAX_STEPS = 6;
    private static final Duration DEFAULT_PER_TOOL_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration DEFAULT_MODEL_TURN_TIMEOUT = Duration.ofMinutes(3);
    private static final int DEFAULT_MAX_PARALLEL_TOOLS = 1;
    private static final boolean DEFAULT_PARALLEL_STEPS = false;
    private static final int DEFAULT_MAX_PARALLEL_STEPS = 2;
    private static final boolean DEFAULT_CHECKPOINT_RESUME = false;
    private static final int DEFAULT_MAX_MODEL_TURN_RETRIES = 1;
    private static final int DEFAULT_REPEATED_TOOL_CALL_THRESHOLD = 2;

    private final int maxSteps;
    private final Duration perToolTimeout;
    private final Duration modelTurnTimeout;
    private final int maxParallelTools;
    private final boolean parallelSteps;
    private final int maxParallelSteps;
    private final boolean checkpointResume;
    private final int maxModelTurnRetries;
    private final int repeatedToolCallThreshold;
    private final ModelContextEnvelopeOptions contextEnvelope;
    private final TaskPlanningPolicy taskPlanning;

    private KernelAgentLoopOptions(Builder b) {
        if (b.maxSteps <= 0) {
            throw new IllegalArgumentException("maxSteps 必须 > 0");
        }
        if (b.maxParallelTools <= 0) {
            throw new IllegalArgumentException("maxParallelTools 必须 > 0");
        }
        Objects.requireNonNull(b.perToolTimeout, "perToolTimeout 不能为 null");
        if (b.perToolTimeout.isZero() || b.perToolTimeout.isNegative()) {
            throw new IllegalArgumentException("perToolTimeout 必须 > 0");
        }
        Objects.requireNonNull(b.modelTurnTimeout, "modelTurnTimeout must not be null");
        if (b.modelTurnTimeout.isZero() || b.modelTurnTimeout.isNegative()) {
            throw new IllegalArgumentException("modelTurnTimeout must be > 0");
        }
        this.maxSteps = b.maxSteps;
        this.perToolTimeout = b.perToolTimeout;
        this.modelTurnTimeout = b.modelTurnTimeout;
        if (b.maxParallelSteps <= 0) {
            throw new IllegalArgumentException("maxParallelSteps 必须 > 0");
        }
        this.maxParallelTools = b.maxParallelTools;
        this.parallelSteps = b.parallelSteps;
        this.maxParallelSteps = b.maxParallelSteps;
        this.checkpointResume = b.checkpointResume;
        if (b.maxModelTurnRetries < 0) {
            throw new IllegalArgumentException("maxModelTurnRetries 必须 >= 0");
        }
        if (b.repeatedToolCallThreshold < 2) {
            throw new IllegalArgumentException("repeatedToolCallThreshold 必须 >= 2");
        }
        this.maxModelTurnRetries = b.maxModelTurnRetries;
        this.repeatedToolCallThreshold = b.repeatedToolCallThreshold;
        this.contextEnvelope = Objects.requireNonNullElseGet(
                b.contextEnvelope, ModelContextEnvelopeOptions::defaults);
        this.taskPlanning = Objects.requireNonNullElseGet(b.taskPlanning, TaskPlanningPolicy::defaults);
    }

    public int maxSteps() {
        return maxSteps;
    }

    public Duration perToolTimeout() {
        return perToolTimeout;
    }

    public Duration modelTurnTimeout() {
        return modelTurnTimeout;
    }

    public int maxParallelTools() {
        return maxParallelTools;
    }

    public ModelContextEnvelopeOptions contextEnvelope() {
        return contextEnvelope;
    }

    /**
     * @return 是否让同一个波次内互不依赖的步骤并发发起模型轮次，默认 false
     */
    public boolean parallelSteps() {
        return parallelSteps;
    }

    /**
     * @return 单个波次内并发发起的模型轮次上限，默认 2
     */
    public int maxParallelSteps() {
        return maxParallelSteps;
    }

    /**
     * @return 是否开启长时程续跑：每轮迭代落检查点，并用同一 runId 的下一次调用从断点继续，默认 false
     */
    public boolean checkpointResume() {
        return checkpointResume;
    }

    /**
     * @return 模型轮遇到可重试的瞬时错误（429/5xx）时，额外重试次数，默认 1
     */
    public int maxModelTurnRetries() {
        return maxModelTurnRetries;
    }

    /**
     * @return 同一“工具+参数”组合出现多少次后视为重复调用并抑制该工具，默认 2
     */
    public int repeatedToolCallThreshold() {
        return repeatedToolCallThreshold;
    }

    /**
     * @return 任务规划策略，默认关闭（{@link TaskPlanningPolicy#defaults()}）
     */
    public TaskPlanningPolicy taskPlanning() {
        return taskPlanning;
    }

    public static KernelAgentLoopOptions defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private int maxSteps = DEFAULT_MAX_STEPS;
        private Duration perToolTimeout = DEFAULT_PER_TOOL_TIMEOUT;
        private Duration modelTurnTimeout = DEFAULT_MODEL_TURN_TIMEOUT;
        private int maxParallelTools = DEFAULT_MAX_PARALLEL_TOOLS;
        private boolean parallelSteps = DEFAULT_PARALLEL_STEPS;
        private int maxParallelSteps = DEFAULT_MAX_PARALLEL_STEPS;
        private boolean checkpointResume = DEFAULT_CHECKPOINT_RESUME;
        private int maxModelTurnRetries = DEFAULT_MAX_MODEL_TURN_RETRIES;
        private int repeatedToolCallThreshold = DEFAULT_REPEATED_TOOL_CALL_THRESHOLD;
        private ModelContextEnvelopeOptions contextEnvelope = ModelContextEnvelopeOptions.defaults();
        private TaskPlanningPolicy taskPlanning = TaskPlanningPolicy.defaults();

        public Builder maxSteps(int maxSteps) {
            this.maxSteps = maxSteps;
            return this;
        }

        public Builder perToolTimeout(Duration perToolTimeout) {
            this.perToolTimeout = perToolTimeout;
            return this;
        }

        public Builder modelTurnTimeout(Duration modelTurnTimeout) {
            this.modelTurnTimeout = modelTurnTimeout;
            return this;
        }

        public Builder maxParallelTools(int maxParallelTools) {
            this.maxParallelTools = maxParallelTools;
            return this;
        }

        public Builder parallelSteps(boolean parallelSteps) {
            this.parallelSteps = parallelSteps;
            return this;
        }

        public Builder maxParallelSteps(int maxParallelSteps) {
            this.maxParallelSteps = maxParallelSteps;
            return this;
        }

        public Builder checkpointResume(boolean checkpointResume) {
            this.checkpointResume = checkpointResume;
            return this;
        }

        public Builder maxModelTurnRetries(int maxModelTurnRetries) {
            this.maxModelTurnRetries = maxModelTurnRetries;
            return this;
        }

        public Builder repeatedToolCallThreshold(int repeatedToolCallThreshold) {
            this.repeatedToolCallThreshold = repeatedToolCallThreshold;
            return this;
        }

        public Builder contextEnvelope(ModelContextEnvelopeOptions contextEnvelope) {
            this.contextEnvelope = contextEnvelope;
            return this;
        }

        public Builder taskPlanning(TaskPlanningPolicy taskPlanning) {
            this.taskPlanning = taskPlanning;
            return this;
        }

        public KernelAgentLoopOptions build() {
            return new KernelAgentLoopOptions(this);
        }
    }
}
