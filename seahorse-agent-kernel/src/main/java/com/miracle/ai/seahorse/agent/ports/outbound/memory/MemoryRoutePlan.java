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

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

public record MemoryRoutePlan(Set<MemoryTrack> activeTracks, boolean ambiguous) {

    public MemoryRoutePlan {
        activeTracks = activeTracks == null || activeTracks.isEmpty()
                ? Set.of()
                : Set.copyOf(activeTracks);
    }

    /**
     * 非歧义的便捷构造：既有的调用点都拿不出置信度，因此对它们而言"不确定"无从谈起，
     * 一律按确定处理。保留这个重载是为了不强迫所有调用方改签名。
     */
    public MemoryRoutePlan(Set<MemoryTrack> activeTracks) {
        this(activeTracks, false);
    }

    public static MemoryRoutePlan of(MemoryTrack first, MemoryTrack... rest) {
        Objects.requireNonNull(first, "first must not be null");
        EnumSet<MemoryTrack> tracks = EnumSet.of(first, rest);
        return new MemoryRoutePlan(tracks, false);
    }

    /**
     * 标记歧义：轨迹集合不变，只是告诉调用方"这次判定没有把握"。
     *
     * <p>刻意不改变 tracks 的语义——是否因为歧义而追问，是会话层的决策；
     * 路由只负责把"我没把握"这件事如实传出去。
     */
    public MemoryRoutePlan markAmbiguous() {
        return ambiguous ? this : new MemoryRoutePlan(activeTracks, true);
    }

    public boolean isActive(MemoryTrack track) {
        return activeTracks.contains(track);
    }
}
