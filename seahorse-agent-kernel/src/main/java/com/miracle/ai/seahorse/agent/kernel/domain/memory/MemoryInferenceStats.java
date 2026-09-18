package com.miracle.ai.seahorse.agent.kernel.domain.memory;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 一轮记忆抽取的观测统计。
 *
 * <p>此前抽取结果只进候选：置信度被用来做"要不要入库"的阈值判断，判断完就丢掉了。
 * 于是质量快照里能看出"存了多少条记忆"，看不出"这些记忆是怎么来的、把握有多大"——
 * 换一种抽取方式到底变好还是变坏，没有任何可回溯的依据。
 *
 * <p>这里的置信度统计覆盖**全部候选**，不只是入库的那些：被阈值挡掉的低置信候选
 * 恰恰是"模型在产生噪声"的证据，只统计入库项会把噪声掩盖掉。
 *
 * @param mode                      抽取模式（rule / llm-with-rule-fallback / noop / unknown）
 * @param candidateCount            候选总数
 * @param acceptedCount             通过阈值并成功入库的数量
 * @param lowConfidenceRejectedCount 未达阈值被丢弃的数量
 * @param failedCount               入库失败的数量
 * @param averageConfidence         全部候选的平均置信度；无候选时为 0
 * @param minConfidence             全部候选的最低置信度；无候选时为 0
 * @param maxConfidence             全部候选的最高置信度；无候选时为 0
 */
public record MemoryInferenceStats(
        String mode,
        int candidateCount,
        int acceptedCount,
        int lowConfidenceRejectedCount,
        int failedCount,
        double averageConfidence,
        double minConfidence,
        double maxConfidence
) {

    public MemoryInferenceStats {
        mode = Objects.requireNonNullElse(mode, "unknown");
    }

    /** 推理未开启时的占位：不写"抽到 0 条"，因为那和"抽了但一条都没中"是两回事。 */
    public static MemoryInferenceStats disabled() {
        return new MemoryInferenceStats("disabled", 0, 0, 0, 0, 0D, 0D, 0D);
    }

    public static MemoryInferenceStats of(String mode,
                                          List<InferredMemory> candidates,
                                          int acceptedCount,
                                          int failedCount) {
        List<InferredMemory> safe = Objects.requireNonNullElse(candidates, List.of());
        if (safe.isEmpty()) {
            return new MemoryInferenceStats(mode, 0, acceptedCount, 0, failedCount, 0D, 0D, 0D);
        }
        double sum = 0D;
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (InferredMemory candidate : safe) {
            double confidence = candidate.confidence();
            sum += confidence;
            min = Math.min(min, confidence);
            max = Math.max(max, confidence);
        }
        int rejected = Math.max(0, safe.size() - acceptedCount - failedCount);
        return new MemoryInferenceStats(mode, safe.size(), acceptedCount, rejected, failedCount,
                sum / safe.size(), min, max);
    }

    public boolean enabled() {
        return !"disabled".equals(mode);
    }

    public boolean hasCandidates() {
        return candidateCount > 0;
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT,
                "%s: candidates=%d accepted=%d rejected=%d failed=%d confidence[avg=%.2f min=%.2f max=%.2f]",
                mode, candidateCount, acceptedCount, lowConfidenceRejectedCount, failedCount,
                averageConfidence, minConfidence, maxConfidence);
    }
}
