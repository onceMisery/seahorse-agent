package com.miracle.ai.seahorse.agent.kernel.application.chat;

import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextBuildItemCandidate;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextBuildRequest;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextItemSourceType;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.context.ContextPack;
import com.miracle.ai.seahorse.agent.kernel.domain.memory.MemoryContext;
import com.miracle.ai.seahorse.agent.kernel.domain.memory.MemoryItem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 路由"没判断出来"这件事必须真的进到模型上下文里，否则 {@code ambiguous} 只是一个
 * 没人看的布尔值。
 */
class ContextPackRouteClarificationTests {

    @Test
    void shouldCarryClarificationAsSystemStateWhenRouteIsAmbiguous() {
        CapturingBuilder builder = new CapturingBuilder();
        new ContextPackRuntimeAssembler(Optional.of(builder), new com.fasterxml.jackson.databind.ObjectMapper())
                .assembleForAgent("那个阈值是多少", "run-1", "task-1", "agent-1", null, "default", "user-1",
                        ambiguousContext());

        List<ContextBuildItemCandidate> candidates = builder.captured.candidates();
        assertTrue(candidates.stream().anyMatch(candidate ->
                        candidate.sourceType() == ContextItemSourceType.SYSTEM_STATE
                                && candidate.content().contains("未能判断出")),
                "歧义时要把澄清提示送进上下文");
    }

    @Test
    void shouldNotUseMemorySourceTypeForClarification() {
        CapturingBuilder builder = new CapturingBuilder();
        new ContextPackRuntimeAssembler(Optional.of(builder), new com.fasterxml.jackson.databind.ObjectMapper())
                .assembleForAgent("那个阈值是多少", "run-1", "task-1", "agent-1", null, "default", "user-1",
                        ambiguousContext());

        assertTrue(builder.captured.candidates().stream()
                        .filter(candidate -> candidate.content().contains("未能判断出"))
                        .allMatch(candidate -> candidate.sourceType() != ContextItemSourceType.MEMORY),
                "澄清提示不是一条记忆，混进记忆会让引用与归因把它当成用户说过的话");
    }

    @Test
    void shouldStaySilentWhenRouteIsConfident() {
        CapturingBuilder builder = new CapturingBuilder();
        new ContextPackRuntimeAssembler(Optional.of(builder), new com.fasterxml.jackson.databind.ObjectMapper())
                .assembleForAgent("报销额度是多少", "run-2", "task-2", "agent-1", null, "default", "user-1",
                        MemoryContext.builder()
                                .userId("user-1")
                                .semanticMemories(List.of(MemoryItem.builder().content("报销规则").build()))
                                .routeAmbiguous(false)
                                .build());

        assertFalse(builder.captured.candidates().stream()
                        .anyMatch(candidate -> candidate.content().contains("未能判断出")),
                "路由有把握时不该往上下文里塞追问提示");
    }

    @Test
    void shouldTreatUnsetFlagAsConfident() {
        CapturingBuilder builder = new CapturingBuilder();
        new ContextPackRuntimeAssembler(Optional.of(builder), new com.fasterxml.jackson.databind.ObjectMapper())
                .assembleForAgent("报销额度是多少", "run-3", "task-3", "agent-1", null, "default", "user-1",
                        MemoryContext.builder().userId("user-1").build());

        assertEquals(1, builder.captured.candidates().size(), "未置位时只有用户输入一条候选");
    }

    private static MemoryContext ambiguousContext() {
        return MemoryContext.builder()
                .userId("user-1")
                .semanticMemories(List.of(MemoryItem.builder().content("报销规则").build()))
                .routeAmbiguous(true)
                .build();
    }

    private static final class CapturingBuilder
            implements com.miracle.ai.seahorse.agent.ports.inbound.agent.ContextPackBuilderInboundPort {

        private ContextBuildRequest captured;

        @Override
        public ContextPack build(ContextBuildRequest request) {
            this.captured = request;
            return null;
        }
    }
}
