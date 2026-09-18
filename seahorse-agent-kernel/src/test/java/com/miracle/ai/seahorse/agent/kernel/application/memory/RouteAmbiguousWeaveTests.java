package com.miracle.ai.seahorse.agent.kernel.application.memory;

import com.miracle.ai.seahorse.agent.kernel.domain.memory.MemoryContext;
import com.miracle.ai.seahorse.agent.kernel.domain.memory.MemoryItem;
import com.miracle.ai.seahorse.agent.ports.outbound.memory.ContextBudget;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 旧编织路径同样要消费 {@code ambiguous}——它和 ContextPack 路径并存，
 * 只接一条等于有一半流量上的标志无人认领。
 */
class RouteAmbiguousWeaveTests {

    private static final String CLARIFICATION = "未能判断出";

    @Test
    void shouldSpeakUpEvenWhenNoMemoryWasRecalled() {
        DefaultContextWeaver weaver = new DefaultContextWeaver();

        String prompt = weaver.weave(MemoryContext.builder()
                .userId("user-1")
                .routeAmbiguous(true)
                .build(), ContextBudget.defaults());

        assertTrue(prompt.contains(CLARIFICATION),
                "一条记忆都没召回时恰恰最需要确认意图，旧的 hasMemory 短路会让它彻底沉默");
        assertFalse(prompt.contains("用户记忆上下文"), "没有记忆就不该挂记忆上下文的标题");
    }

    @Test
    void shouldKeepMemoryAndClarificationTogether() {
        DefaultContextWeaver weaver = new DefaultContextWeaver();

        String prompt = weaver.weave(MemoryContext.builder()
                .userId("user-1")
                .semanticMemories(List.of(MemoryItem.builder().content("报销规则").build()))
                .routeAmbiguous(true)
                .build(), ContextBudget.defaults());

        assertTrue(prompt.contains("报销规则"));
        assertTrue(prompt.contains(CLARIFICATION));
    }

    @Test
    void shouldStayEmptyWhenConfidentAndNoMemory() {
        DefaultContextWeaver weaver = new DefaultContextWeaver();

        String prompt = weaver.weave(MemoryContext.builder()
                .userId("user-1")
                .routeAmbiguous(false)
                .build(), ContextBudget.defaults());

        assertTrue(prompt.isEmpty(), "未置位时的行为必须与引入前一致");
    }

    @Test
    void shouldNotAskWhenConfident() {
        DefaultContextWeaver weaver = new DefaultContextWeaver();

        String prompt = weaver.weave(MemoryContext.builder()
                .userId("user-1")
                .semanticMemories(List.of(MemoryItem.builder().content("报销规则").build()))
                .build(), ContextBudget.defaults());

        assertTrue(prompt.contains("报销规则"));
        assertFalse(prompt.contains(CLARIFICATION), "路由有把握时不该让模型去追问");
    }
}
