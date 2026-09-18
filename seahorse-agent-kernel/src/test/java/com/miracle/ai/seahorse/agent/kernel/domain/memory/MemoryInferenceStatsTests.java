package com.miracle.ai.seahorse.agent.kernel.domain.memory;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryInferenceStatsTests {

    private static final double EPS = 0.0001D;

    @Test
    void shouldSummarizeConfidenceAcrossCandidates() {
        MemoryInferenceStats stats = MemoryInferenceStats.of("llm-extraction",
                List.of(candidate(0.90D), candidate(0.80D), candidate(0.70D)), 3, 0);

        assertEquals(3, stats.candidateCount());
        assertEquals(3, stats.acceptedCount());
        assertEquals(0, stats.lowConfidenceRejectedCount());
        assertEquals(0.80D, stats.averageConfidence(), EPS);
        assertEquals(0.70D, stats.minConfidence(), EPS);
        assertEquals(0.90D, stats.maxConfidence(), EPS);
        assertTrue(stats.hasCandidates());
    }

    @Test
    void shouldDeriveRejectedCountFromCandidatesMinusAcceptedAndFailed() {
        // 3 条候选，1 条入库成功、1 条入库失败，剩下 1 条只能是未达阈值被丢弃
        MemoryInferenceStats stats = MemoryInferenceStats.of("rule",
                List.of(candidate(0.90D), candidate(0.60D), candidate(0.50D)), 1, 1);

        assertEquals(1, stats.lowConfidenceRejectedCount());
        assertEquals(1, stats.failedCount());
    }

    @Test
    void shouldClampRejectedCountAtZeroWhenAccountingOverlaps() {
        // 入库失败的那条可能同时被计进了 accepted，不能算出负数个"被丢弃"
        MemoryInferenceStats stats = MemoryInferenceStats.of("rule",
                List.of(candidate(0.90D)), 1, 1);

        assertEquals(0, stats.lowConfidenceRejectedCount());
    }

    @Test
    void shouldTreatEmptyCandidatesAsZeroRatherThanMissing() {
        MemoryInferenceStats stats = MemoryInferenceStats.of("llm-extraction", List.of(), 0, 0);

        assertEquals(0, stats.candidateCount());
        assertEquals(0D, stats.averageConfidence(), EPS);
        assertFalse(stats.hasCandidates());
    }

    @Test
    void shouldDistinguishDisabledFromRanButFoundNothing() {
        MemoryInferenceStats disabled = MemoryInferenceStats.disabled();
        MemoryInferenceStats ran = MemoryInferenceStats.of("rule", List.of(), 0, 0);

        assertFalse(disabled.enabled());
        assertTrue(ran.enabled(), "跑过但一条都没抽到，与\"压根没跑\"是两回事，不能混为一谈");
    }

    @Test
    void shouldFallBackToUnknownWhenModeIsMissing() {
        assertEquals("unknown", MemoryInferenceStats.of(null, List.of(), 0, 0).mode());
    }

    private static InferredMemory candidate(double confidence) {
        return new InferredMemory("long_term", "profile:occupation", "PROFILE",
                "content-" + confidence, confidence, List.of("m1"), "");
    }
}
