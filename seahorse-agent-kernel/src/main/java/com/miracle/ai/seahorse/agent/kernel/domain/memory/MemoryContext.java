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

package com.miracle.ai.seahorse.agent.kernel.domain.memory;

import com.miracle.ai.seahorse.agent.kernel.domain.chat.ChatMessage;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 加载后的多层记忆上下文。
 */
@Value
@Builder
public class MemoryContext {

    String conversationId;
    String userId;
    String currentQuestion;
    List<ChatMessage> workingMemory;
    List<MemoryItem> correctionMemories;
    List<MemoryItem> profileMemories;
    List<MemoryItem> shortTermMemories;
    List<MemoryItem> businessDocumentMemories;
    List<MemoryItem> longTermMemories;
    List<MemoryItem> semanticMemories;
    List<ChatMessage> promptMessages;

    /**
     * 路由是否没能判断出这句话在问什么。
     *
     * <p>为真意味着本次召回是\"放宽\"的结果——所有轨迹都被激活，而不是按需挑选。
     * 召回到的记忆因此可能是散的，对话层应当据此先确认意图再作答，而不是拿着
     * 一堆未必相关的记忆硬答。
     *
     * <p>默认 false：关键词路由从不置位，只有语义路由在置信度不足时才置位。
     */
    boolean routeAmbiguous;
}
