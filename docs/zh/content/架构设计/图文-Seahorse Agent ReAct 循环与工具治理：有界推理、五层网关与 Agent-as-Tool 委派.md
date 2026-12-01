# Seahorse Agent ReAct 循环与工具治理：有界推理、五层网关与 Agent-as-Tool 委派

> **导读**｜LLM Agent 的核心是一个"推理→执行→观察"的循环——但企业级场景下，一个裸循环远远不够。Seahorse Agent 构建了一套**有界 ReAct 循环**：最多 6 步推理，每步模型调用注入记忆与技能上下文，工具调用经过五层治理网关（审计→策略→审批→执行→脱敏），高风险工具触发人工审批暂停，模型超时时自动组装降级报告。更关键的是，Agent 间的委派被建模为一次工具调用（`local_agent_handoff`），复用了同一套治理管线。本文将从循环引擎、模型交互层、工具治理网关、Agent 委派、双引擎路由和优雅降级六个维度，拆解这套"有界推理 + 纵深治理"的工程实现。

---

## 一、为什么是有界循环？

### 1.1 裸 ReAct 的生产风险

ReAct（Reason + Act）模式是当前 LLM Agent 的主流范式：模型推理产生工具调用，工具执行结果反馈给模型，循环往复直到模型给出最终答案。但裸循环在生产环境面临三个致命问题：

- **无限循环**：模型可能反复调用同一组工具而无法收敛，token 成本失控。
- **无治理的工具调用**：模型可以调用任何注册工具，没有策略拦截、没有审批、没有审计——这在企业场景下不可接受。
- **无降级**：模型超时或步骤耗尽时，系统只能返回一个错误，用户看不到已经完成的部分工作。

Seahorse Agent 的 `KernelAgentLoop` 用三个设计决策解决这些问题：**有界步骤 + 治理网关 + 降级组装**。

### 1.2 循环全景

![ReAct 循环全景](../../../images/article/react-loop-overview.png)

`KernelAgentLoop` 实现 `ReActExecutorPort` 接口，对外暴露两个入口：

```java
public AgentLoopResult execute(AgentLoopRequest request);          // 同步
public StreamCancellationHandle streamExecute(                     // 流式
    AgentLoopRequest request, StreamCallback callback);
```

流式入口创建一个单线程守护执行器（线程名 `seahorse-agent-loop`），将 `run()` 方法提交后返回一个 `StreamCancellationHandle`——这是一个 lambda，指向 `AgentRunControl::cancel`，允许前端随时中断循环。

### 1.3 核心循环算法

`run()` 方法是整个系统的心脏，约 110 行，算法如下：

```java
private AgentLoopResult run(AgentLoopRequest request, StreamCallback callback,
                            AgentRunControl control, TraceRunScope traceRunScope) {
    // ① 初始化消息列表，注入运行时上下文（记忆 + 技能 + 上下文包）
    List<ChatMessage> messages = new ArrayList<>(request.history());
    modelTurns.installRuntimeContext(messages, request.contextPack(),
            request.memoryContext(), request.skillRuntimeContext());
    messages.add(ChatMessage.user(request.question()));

    int maxSteps = Math.min(request.maxSteps(), options.maxSteps());  // 有界
    Set<String> exhaustedToolIds = new HashSet<>();
    boolean hasToolObservations = false;

    for (int step = 0; step < maxSteps; step++) {
        control.checkCancelled();  // 每步检查取消信号

        // ② 模型推理
        ModelTurn turn = modelTurns.requestModelTurn(request, messages,
                control, exhaustedToolIds);

        // ③ 终止条件：模型未调用工具 → 最终答案
        if (turn.toolCalls().isEmpty()) {
            String finalContent = markdownNormalizer.normalizeFinalMarkdown(
                    applyOutputGovernance(request, turn.content()));
            streamEvents.emitContent(callback, finalContent);
            streamEvents.emitComplete(callback);
            return new AgentLoopResult(finalContent, steps, false);
        }

        // ④ 工具执行（并行）
        List<AgentObservation> observations = toolExecutor.executeTools(
                turn.toolCalls(), effectiveAllowedToolIds, ...);
        hasToolObservations = hasToolObservations || !observations.isEmpty();

        // ⑤ 审批拦截：高风险工具工具触发人工审批
        if (requiresApproval(observations)) {
            approvalWaitHandler.waitForApproval(...);
            return new AgentLoopResult(WAITING_APPROVAL_MESSAGE, steps, false,
                    AgentLoopExitReason.WAITING_APPROVAL);
        }

        // ⑥ 将工具结果注入消息列表，继续下一轮
        messages.add(ChatMessage.assistantToolCalls(turn.content(), turn.toolCalls()));
        for (AgentObservation obs : observations) {
            messages.add(ChatMessage.tool(obs.toolCallId(),
                    observationText(obs, toolIdForObservation(turn.toolCalls(), obs))));
        }
    }

    // ⑦ 步骤耗尽后的最终总结轮
    if (hasToolObservations) {
        AgentLoopResult result = requestFinalAnswerAfterToolSteps(
                request, messages, steps, ...);
        if (result != null) return result;
    }
    return new AgentLoopResult(TRUNCATED_MESSAGE, steps, true);
}
```

七个关键节点对应了循环的完整生命周期。下面逐一拆解。

### 1.4 关键常量

| 常量 | 值 | 含义 |
|------|-----|------|
| `maxSteps` | `min(request.maxSteps(), options.maxSteps())` | 默认 6 步，请求方可覆盖但不能超过系统上限 |
| `DEFAULT_TOOL_RISK_LEVEL` | `ToolRiskLevel.HIGH` | 未标注风险等级的工具默认视为高风险 |
| `TOOL_OBSERVATION_CONTEXT_PREVIEW_LIMIT` | 800 字符 | 大型制品返回给模型的预览长度 |
| `LARGE_ARTIFACT_TOOL_IDS` | chart / newsletter / ppt / frontend | 四类大型制品工具，observation 被截断 |
| `TRUNCATED_MESSAGE` | "Task step limit reached..." | 步骤耗尽时的兜底消息 |

> **💡 设计哲学**
>
> 有界循环的核心原则是**"循环必须有出口"**。`maxSteps` 是硬上限，`checkCancelled()` 是外部中断，`requiresApproval()` 是人工干预点，模型超时是弹性降级——四个出口保证了循环在任何异常情况下都能终止，而不是无限消耗 token。

---

## 二、模型交互层：AgentLoopModelTurns

### 2.1 职责边界

`AgentLoopModelTurns` 是 `KernelAgentLoop` 委托的模型交互代理，封装了与 LLM 通信的全部复杂性。`KernelAgentLoop` 不直接调用 `StreamingChatModelPort`——所有模型交互都经过 `modelTurns`。

| 方法 | 职责 |
|------|------|
| `installRuntimeContext()` | 将记忆上下文、上下文包、技能注入消息列表的 system prompt |
| `requestModelTurn()` | 发起一次模型流式调用，携带工具描述符和上下文 |
| `requestFinalModelTurn()` | 步骤耗尽后发起最终总结轮，`toolChoice="none"` 强制纯文本输出 |
| `effectiveAllowedToolIds()` | 计算当前步骤允许暴露给模型的工具 ID 列表 |
| `exposedToolIds()` | 排除已耗尽的工具后，返回实际暴露的工具 ID |

### 2.2 上下文编织

`installRuntimeContext()` 是循环启动时的关键步骤。它通过 `ContextWeaverPort`（实现类 `DefaultContextWeaver`）将六类运行时信息编织进 system prompt：

```
System Prompt 结构：
┌─────────────────────────────────┐
│ 角色卡（Role Card）定义           │
├─────────────────────────────────┤
│ 结构化调用协议指令                │  ← STRUCTURED_TOOL_CALL_PROTOCOL
├─────────────────────────────────┤
│ Correction Ledger（纠正台账）     │
│ Profile KV（用户画像键值）        │  ← 权威事实源
│ Short Window（短期记忆窗口）      │
│ Business Documents（业务文档）    │  ← ContextBudget 控制条目数
│ Semantic Memory（语义记忆）       │
│ Long-Term Episodic（长期情景记忆） │
├─────────────────────────────────┤
│ Context Pack（上下文包）          │  ← 含来源追踪和 ACL 决策
├─────────────────────────────────┤
│ 技能元数据 / 全文                │  ← SkillInjectMode 控制
└─────────────────────────────────┘
```

其中 Correction Ledger 和 Profile KV 被视为**权威事实源**——当它们与其他记忆区域冲突时，优先采信。`ContextBudget` 控制每个区域的条目数和字符数上限，防止上下文窗口溢出。

### 2.3 文本编码工具调用回退

并非所有模型都支持原生结构化 `tool_calls`。`AgentLoopModelTurns` 内置了一个 `ToolCallParser` 回退机制：当模型以文本标记形式输出工具调用（比如某些开源模型会在文本中嵌入特定格式的工具调用语法），`ToolCallParser` 会从文本中提取并转换为标准的 `AgentToolCall` 对象。

系统还注入了 `STRUCTURED_TOOL_CALL_PROTOCOL` 指令到 system prompt，明确告知模型"仅使用原生结构化 tool_calls，不要使用文本编码的工具调用"。回退解析器是兼容性安全网，不是首选路径。

### 2.4 Legacy 技能加载

当 `load_skill` 工具未在工具注册表中注册时，`AgentLoopModelTurns` 会注入一个硬编码的 `LEGACY_LOAD_SKILL_TOOL_DESCRIPTOR`：

```java
private static final ToolDescriptor LEGACY_LOAD_SKILL_DESCRIPTOR = new ToolDescriptor(
    "load_skill",                              // id
    "Load Skill Resource",                     // name
    "Load a skill's full body content...",     // description
    "{\"type\":\"object\",\"properties\":{" +
        "\"name\":{\"type\":\"string\"}}," +
        "\"required\":[\"name\"]}"              // JSON Schema
);
```

这保证了即使技能工具未通过正式的 `ToolRegistryPort` 注册，模型仍然可以按需加载技能内容。技能注入有两种模式：`METADATA_ONLY`（仅注入名称和描述）和 `FULL_BODY`（注入完整内容），由 `SkillInjectMode` 控制。

> **💡 设计哲学**
>
> 模型交互层的设计遵循**"单一委托 + 回退安全网"**原则。`KernelAgentLoop` 不关心模型调用的细节——上下文编织、工具描述符暴露、文本编码回退、超时控制全部封装在 `AgentLoopModelTurns` 中。这使得替换模型交互策略（比如切换到不同的上下文编织算法）不需要修改循环本身。

---

## 三、工具治理网关：LocalToolGatewayPort 的五层管线

### 3.1 为什么需要治理网关？

Agent 循环中的工具调用不是"模型说调用就调用"的简单操作。企业场景下，每次工具调用都需要回答五个问题：

1. **谁在调用？** → 审计记录
2. **允许调用吗？** → 策略裁决
3. **需要人工批准吗？** → 审批工作流
4. **输出需要脱敏吗？** → 输出脱敏
5. **结果需要发布为制品吗？** → 制品发布

`LocalToolGatewayPort` 是这五个问题的统一执行者。它实现 `ToolGatewayPort` 接口，是 Agent 循环调用工具的**唯一入口**——`KernelAgentLoop` 从不直接调用 `ToolPort`。

![工具治理管线](../../../images/article/tool-governance-pipeline.png)

### 3.2 九层构造函数与空对象模式

`LocalToolGatewayPort` 拥有 9 个重载构造函数，形成**伸缩 telescoping 链**：

```java
// 最小构造：仅工具注册表 + 默认策略
public LocalToolGatewayPort(ToolRegistryPort toolRegistry) {
    this(toolRegistry, ToolPolicyPort.defaults());
}

// 完整构造：8 个依赖全部注入
public LocalToolGatewayPort(ToolRegistryPort toolRegistry,
                            ToolPolicyPort toolPolicy,
                            ToolInvocationAuditPort auditPort,
                            ToolApprovalRequestRepositoryPort approvalRepo,
                            ApprovalRequestQueryPort approvalQuery,
                            ToolOutputRedactionPort outputRedaction,
                            ToolArtifactPublicationPort artifactPublication,
                            Clock clock) { ... }
```

每个依赖都有 `Objects.requireNonNullElse` / `requireNonNullElseGet` 防御，未传入的依赖自动降级为空对象（noop/empty）。这意味着：

- **最小部署**：只传 `ToolRegistryPort`，其他全部 noop → 无审计、无策略、无审批的直通网关
- **完整部署**：8 个依赖全部注入 → 五层管线全开

### 3.3 invoke() 方法的完整流程

```java
public ToolInvocationResult invoke(ToolInvocationRequest request) {
    String invocationId = nextInvocationId();  // Snowflake ID

    // ═══ 第 1 层：审计记录 ═══
    auditPort.recordRequested(new ToolInvocationAuditRecord(
            invocationId, effectiveRunId, ..., ToolInvocationStatus.REQUESTED,
            summarizeArguments(request), startedAt));

    Optional<ToolPort> toolPort = toolRegistry.find(request.toolId());

    // ═══ 第 2 层：策略裁决 ═══
    // 关键注释：策略裁决必须发生在真实工具执行之前；
    //          非 ALLOW 结果不得触达 ToolPort。
    PolicyDecision decision = toolPolicy.decide(
            ToolPolicyRequest.from(request, toolPort.isPresent()));

    boolean approvalSatisfied = approvalSatisfied(request, decision);
    auditPort.recordDecision(new ToolInvocationAuditDecision(
            invocationId, decision.decisionId(), decisionStatus));

    // ═══ 第 3 层：审批拦截 ═══
    if (!decision.allowsExecution() && !approvalSatisfied) {
        if (decision.effect() == PolicyDecision.Effect.APPROVAL_REQUIRED) {
            createApprovalRequest(request, decision, invocationId, ...);
        }
        return ToolInvocationResults.failed(decision.reasonCode(), approvalId);
    }

    // ═══ 第 4 层：工具执行 ═══
    ToolInvocationResult rawResult = executableTool instanceof ToolInvocationRequestAwarePort awareTool
            ? awareTool.invoke(request)                              // 完整请求感知
            : executableTool.invoke(request.toolCallId(), request.toolId(), request.arguments());

    if (rawResult.success()) {
        publishArtifacts(request, rawResult);  // 制品发布（best-effort）
    }

    // ═══ 第 5 层：输出脱敏 ═══
    ToolInvocationResult result = outputRedactionPort.redact(request, rawResult);

    auditPort.recordCompleted(new ToolInvocationAuditCompletion(
            invocationId, ToolInvocationStatus.SUCCEEDED,
            summarizeResult(result), null, clock.instant()));
    return result;
}
```

源码中那句中文注释——**"策略裁决必须发生在真实工具执行之前；非 ALLOW 结果不得触达 ToolPort"**——是整个管线的核心不变量。它保证了即使工具注册表中存在某个工具，策略层仍然可以拦截它。

### 3.4 策略决策链：CatalogBackedToolPolicyPort

`ToolPolicyPort.defaults()` 只是一个最小实现。生产环境使用 `CatalogBackedToolPolicyPort`，它的 `decide()` 方法是一条 **8 步决策管线**：

| 步骤 | 检查内容 | 拒绝原因码 |
|------|---------|-----------|
| ① 注册检查 | 工具是否在注册表中 | `TOOL_NOT_FOUND` |
| ② 绑定检查 | 工具是否在 Agent 的允许列表中 | `TOOL_NOT_BOUND` |
| ③ 目录检查 | 工具目录条目是否存在且启用 | `TOOL_DISABLED` |
| ④ 调用次数 | 当前 run 的调用次数是否超限 | `TOOL_CALL_LIMIT_EXCEEDED` |
| ⑤ 参数策略 | 工具参数是否合规 | `TOOL_ARGUMENT_POLICY_INVALID` |
| ⑥ 资源 ACL | 调用方是否有权访问目标资源 | `RESOURCE_FORBIDDEN` |
| ⑦ 配额检查 | token/call/cost 配额是否充足 | `QUOTA_HARD_LIMIT_EXCEEDED` |
| ⑧ 风险审批 | CRITICAL 风险或 DELETE/EXTERNAL_SEND 操作 | `TOOL_APPROVAL_REQUIRED` |

每一步拒绝都立即返回 `PolicyDecision.deny()`，不继续后续检查。配额检查有一个特殊处理：当配额决策的原因码是 `NO_POLICY_LOW_RISK` 或 `NO_POLICY_HIGH_RISK` 时，表示"没有配额策略"，此时不拦截——低风险的直接放行，高风险的交给后续的风险审批步骤。

```java
// 风险审批触发条件（满足任一即触发）
if (catalogEntry.approvalRequired()                    // 工具标记为需审批
    || riskLevel == ToolRiskLevel.CRITICAL             // 风险等级为 CRITICAL
    || APPROVAL_ACTION_TYPES.contains(actionType))     // DELETE 或 EXTERNAL_SEND
{
    return PolicyDecision.approvalRequired(...);
}
```

### 3.5 审批请求的安全设计

当策略裁决为 `APPROVAL_REQUIRED` 时，网关创建一个 `ApprovalRequest` 并持久化。关键安全决策：**审批请求只保存参数预览，不保存完整参数**。

```java
private String argumentsPreviewJson(ToolInvocationRequest request) {
    return OBJECT_MAPPER.writeValueAsString(Map.of(
        "argumentKeys",   request.arguments().keySet(),   // 参数名列表
        "argumentCount",  request.arguments().size(),      // 参数数量
        "resourceRefs",   request.resourceRefs()           // 资源引用
    ));
    // 注意：不包含 arguments 的值！
}
```

这是一个深思熟虑的安全决策：审批请求可能被存储、查询、展示，如果包含完整的工具参数（可能包含密码、API Key 等敏感数据），就会成为攻击目标。只保存"参数有哪些键、有多少个、引用了哪些资源"的元信息，足够人类审批者做决策，又不暴露敏感值。

### 3.6 工具风险等级

```java
public enum ToolRiskLevel {
    LOW,       // 只读操作：搜索、查询
    MEDIUM,    // 低风险写操作：创建文件
    HIGH,      // 中风险操作：代码执行（默认等级）
    CRITICAL   // 高风险操作：删除、外部发送
}
```

`HIGH` 是默认风险等级——未标注的工具自动视为 HIGH。这是一个**保守默认**：宁可多触发一次审批，也不放过一个高风险操作。

> **💡 设计哲学**
>
> 工具治理网关的设计遵循**"纵深防御"**原则。不是靠单一检查点把关，而是五层管线层层过滤：审计保证可追溯，策略保证合规，审批保证人工确认，脱敏保证输出安全，制品发布保证结果留存。每一层都可以独立启用或关闭（通过空对象模式），但组合起来形成了一套完整的企业级工具治理体系。

---

## 四、Agent-as-Tool：智能体委派即工具调用

### 4.1 核心洞察

多 Agent 协作有两种常见模式：

1. **编排器模式**：一个中央编排器显式调度多个 Agent，每个 Agent 是编排器的子任务。
2. **对等模式**：Agent 之间平等通信，通过消息传递协作。

Seahorse Agent 选择了第三种路：**把 Agent 委派建模为一次工具调用**。

![Agent 委派模式](../../../images/article/agent-handoff-pattern.png)

这意味着：当 Agent A 需要 Agent B 帮忙时，它不需要知道"委派"这个概念——它只是调用了一个名为 `local_agent_handoff` 的工具，就像调用 `web_search` 或 `chart_visualization` 一样。治理网关、审计记录、策略裁决全部自动生效。

### 4.2 LocalAgentAsToolPort

```java
public class LocalAgentAsToolPort implements DescribedToolPort {
    static final String TOOL_ID = "local_agent_handoff";
    static final String TOOL_NAME = "Local Agent Handoff";
    static final String TOOL_DESCRIPTION = "Delegate a governed local child Agent run.";

    // JSON Schema 定义了委派所需的全部参数
    static final String TOOL_SCHEMA = """
    {
      "type": "object",
      "properties": {
        "parentRunId":      {"type": "string"},
        "sourceAgentId":    {"type": "string"},
        "targetAgentId":    {"type": "string"},
        "inputSummary":     {"type": "string"},
        "contextPackId":    {"type": "string"},
        "depth":            {"type": "integer"},
        "ancestorAgentIds": {"type": "array", "items": {"type": "string"}}
      },
      "required": ["parentRunId", "sourceAgentId", "targetAgentId", "inputSummary"]
    }
    """;

    public ToolInvocationResult invoke(String toolCallId, String toolId,
                                       Map<String, String> arguments) {
        // 从参数中提取委派信息
        AgentHandoffCreateCommand command = new AgentHandoffCreateCommand(
            text(arguments, "tenantId"),
            text(arguments, "parentRunId"),
            text(arguments, "sourceAgentId"),
            text(arguments, "targetAgentId"),
            ...
            integer(arguments, "depth"),
            stringList(arguments, "ancestorAgentIds")
        );

        // 委派给 HandoffService
        AgentHandoff handoff = handoffService.createLocalHandoff(command);

        // 返回 JSON 结果
        return ToolInvocationResults.succeeded(Map.of(
            "handoffId", handoff.handoffId(),
            "childRunId", handoff.childRunId(),
            "status", handoff.status().name()
        ));
    }
}
```

### 4.3 网格策略：深度限制与环路检测

`DefaultMeshPolicyPort` 在委派发生前执行两项安全检查：

```java
public MeshPolicyDecision evaluate(AgentHandoffCreateRequest request) {
    // 检查 1：深度限制
    if (request.depth() > AgentHandoffLimits.MAX_LOCAL_HANDOFF_DEPTH) {  // 默认 3
        return MeshPolicyDecision.deny(AgentHandoffFailureCode.DEPTH_LIMIT_EXCEEDED);
    }

    // 检查 2：环路检测
    if (request.ancestorAgentIds().contains(request.targetAgentId())) {
        return MeshPolicyDecision.deny(AgentHandoffFailureCode.CYCLE_DETECTED);
    }

    return MeshPolicyDecision.allow();
}
```

深度限制为 3 意味着最多允许 A→B→C→D 的委派链。环路检测通过 `ancestorAgentIds` 列表实现——每次委派时，调用方将自己的 ID 加入祖先列表，被调用方在发起下一级委派时携带完整列表。如果目标 Agent 已经在祖先列表中，说明形成了环路。

### 4.4 AgentHandoff 状态机

```
CREATED ──policy allowed──→ RUNNING ──child succeed──→ SUCCEEDED
                               │
                               ├──child fail──→ FAILED
                               │
                               └──cancel──→ CANCELLED

CREATED ──policy denied──→ FAILED (立即终止)
```

所有状态转换方法都是**不可变的**——返回新的 `AgentHandoff` 实例而非修改原实例。终态（SUCCEEDED / FAILED / CANCELLED）的转换是**幂等的**——对已经终态的 Handoff 再次调用 `succeed()` 不会改变状态。

```java
public AgentHandoff running(String nextChildRunId, Instant now) {
    if (status == RUNNING && Objects.equals(childRunId, nextChildRunId)) return this;
    if (status.isTerminal()) return this;  // 幂等
    return new AgentHandoff(..., RUNNING, nextChildRunId, ...);
}
```

### 4.5 委派审计

`KernelAgentHandoffService` 在委派创建和完成时各写一条审计事件：

```java
// 创建时
auditLedger.record(AuditEvent.builder()
    .eventType(AuditEventType.AGENT_HANDOFF_CREATED)
    .actorType(AuditActorType.AGENT)
    .resourceType("agent-handoff")
    .payload(handoffMetadataJson)
    .build());

// 完成时（成功/失败/取消）
auditLedger.record(AuditEvent.builder()
    .eventType(AuditEventType.AGENT_HANDOFF_FINISHED)
    .payload(resultJson)
    .build());
```

审计日志中包含了 `handoffId`、`parentRunId`、`sourceAgentId`、`targetAgentId`、`contextPackId` 等完整元数据，支持事后追溯完整的委派链路。

> **💡 设计哲学**
>
> Agent-as-Tool 的核心洞察是**"统一抽象"**。不需要为 Agent 委派设计一套独立的通信协议、权限模型和审计系统——它只是一次工具调用，复用了 `LocalToolGatewayPort` 的全部治理管线。LLM 不需要理解"委派"的概念，它只需要像调用其他工具一样调用 `local_agent_handoff`。这大幅降低了系统的认知复杂度和代码量。

---

## 五、双引擎路由：ReActExecutorRouter

### 5.1 为什么需要多引擎？

Seahorse Agent 支持两种推理引擎：

| 引擎 | 实现 | 特点 |
|------|------|------|
| **Kernel 原生** | `KernelAgentLoop` | 有界 ReAct 循环，完整治理，同步/流式 |
| **AgentScope** | `AgentScopeReActExecutor` | 桥接 AgentScope 框架，响应式事件流 |

两种引擎实现同一个 `ReActExecutorPort` 接口，通过 `ReActExecutorRouter` 按请求路由。

### 5.2 路由实现

```java
public class ReActExecutorRouter implements ReActExecutorPort {
    private final Map<String, ReActExecutorPort> executorsByEngine;
    private final String defaultEngine;

    public ReActExecutorRouter(List<? extends ReActExecutorPort> executors,
                               String defaultEngine) {
        this.executorsByEngine = indexExecutors(executors);  // LinkedHashMap，保序
        this.defaultEngine = normalizeEngine(defaultEngine, "kernel");
    }

    public AgentLoopResult execute(AgentLoopRequest request) {
        return resolve(request.executorEngine()).execute(request);
    }

    private ReActExecutorPort resolve(String engine) {
        String key = normalizeEngine(engine, defaultEngine);
        ReActExecutorPort executor = executorsByEngine.get(key);
        if (executor == null) {
            throw new AgentLoopException("Unknown executor engine: " + key);
        }
        return executor;
    }
}
```

路由器的设计有几个值得注意的细节：

- **`LinkedHashMap`**：保持注册顺序，`putIfAbsent` 保证先到先得（第一个注册同 engineId 的生效）
- **自注册防护**：构造时过滤掉 `ReActExecutorRouter` 自身的实例，防止无限递归
- **规范化**：`normalizeEngine()` 做小写 + trim + fallback，容错处理

### 5.3 AgentScope 适配器

`AgentScopeReActExecutor` 是一个适配器，将 AgentScope 框架的响应式事件流（`Flux<AgentEvent>`）桥接为 Seahorse 的 `StreamCallback` 模型。它处理模型调用、工具调用、思考块、用户确认事件和详细的 trace 记录——所有这些都被翻译为 Seahorse 的统一事件格式，前端无需关心底层使用的是哪个引擎。

> **💡 设计哲学**
>
> 双引擎路由遵循**"策略模式 + 适配器模式"**的经典组合。`ReActExecutorPort` 是策略接口，`KernelAgentLoop` 和 `AgentScopeReActExecutor` 是具体策略，`ReActExecutorRouter` 是策略选择器。新增推理引擎只需实现接口并注册为 Spring Bean——路由器自动发现，调用方代码零修改。

---

## 六、优雅降级：永不返回空结果

### 6.1 三种降级场景

![双引擎路由与优雅降级](../../../images/article/dual-engine-degradation.png)

`KernelAgentLoop` 面对三种异常场景，每种都有对应的降级策略：

| 场景 | 触发条件 | 降级策略 |
|------|---------|---------|
| **模型超时** | `isModelTurnTimeout(ex)` 且已有工具结果 | 组装降级 Markdown 报告 |
| **步骤耗尽** | 循环达到 `maxSteps` 且仍有工具结果 | 发起最终总结轮（`toolChoice="none"`） |
| **大型制品** | 工具 ID 在 `LARGE_ARTIFACT_TOOL_IDS` 中 | 截断至 800 字符预览 |

### 6.2 模型超时降级

当模型在循环中途超时，且之前已经有一些工具执行结果时，系统不会返回错误，而是组装一个降级报告：

```java
private String assembleDegradedFinalAnswer(List<AgentStep> completedSteps) {
    StringBuilder md = new StringBuilder();
    md.append("# Agent Run Result\n\n");
    md.append("The agent encountered a timeout while processing your request. ");
    md.append("Below are the results collected before the timeout:\n\n");

    int index = 1;
    for (AgentStep step : completedSteps) {
        for (ToolObservation obs : step.successfulObservations()) {
            md.append("### ").append(index++).append(". ")
              .append(obs.toolId()).append("\n\n");
            md.append(truncate(obs.content(), 1200));  // 每段 1200 字符
            md.append("\n\n");
        }
    }
    return md.toString();
}
```

这个降级报告的价值在于：即使模型没能完成所有步骤，用户仍然能看到已经完成的工作成果。比如一个研究任务搜索了 5 个来源但还没来得及综合，用户至少能看到这 5 个来源的摘要。

### 6.3 步骤耗尽后的最终总结轮

当循环达到 `maxSteps` 但已有工具结果时，系统会发起一次额外的模型调用：

```java
private AgentLoopResult requestFinalAnswerAfterToolSteps(...) {
    // toolChoice="none" → 强制模型只输出文本，不再调用工具
    ModelTurn turn = modelTurns.requestFinalModelTurn(request, messages, control);

    if (turn != null && turn.toolCalls().isEmpty()) {
        // 模型成功生成了总结
        return new AgentLoopResult(turn.content(), steps, false);
    }
    // 模型仍然尝试调用工具 → 放弃，返回截断消息
    return null;
}
```

`requestFinalModelTurn()` 的关键设计是 `toolChoice="none"`——不暴露任何工具描述符给模型，强制它基于已有的对话历史生成纯文本总结。如果模型在这种情况下仍然尝试调用工具（`toolCalls` 非空），说明它无法收敛，此时返回 `TRUNCATED_MESSAGE`。

### 6.4 大型制品截断

四类工具（chart / newsletter / ppt / frontend）产生的内容可能数万字符。完整喂回给模型会迅速耗尽上下文窗口。`observationText()` 对这四类工具做了特殊处理：

```java
private String observationText(AgentObservation observation, String toolId) {
    if (!LARGE_ARTIFACT_TOOL_IDS.contains(toolId)) {
        return observation.content();  // 普通工具：完整返回
    }

    // 大型制品：解析 JSON，提取摘要
    JsonObject json = JsonParser.parseString(observation.content()).getAsJsonObject();
    String content = json.get("content").getAsString();

    return Map.of(
        "artifactType", json.get("artifactType").getAsString(),
        "format",       json.get("format").getAsString(),
        "contentPreview", truncate(content, 800),      // 仅 800 字符
        "contentChars",  String.valueOf(content.length()),
        "truncatedForModelContext", "true"
    ).toString();
}
```

模型只看到一个 800 字符的摘要，但完整的制品内容通过 `ToolArtifactPublicationPort` 发布给了最终用户。模型不需要"理解"完整的 PPT 内容才能继续工作——它只需要知道"PPT 已生成，共 N 字符"就足够了。

> **💡 设计哲学**
>
> 优雅降级的核心原则是**"尽力而为优于完美主义"**。模型超时时交付已有的部分结果，步骤耗尽时强制模型做总结，大型制品时只给模型看摘要——每种策略都在"完美结果"和"零结果"之间找到了一个有价值的中间地带。这与 Research Agent 的循环检测降级策略一脉相承。

---

## 总结

Seahorse Agent 的 ReAct 循环与工具治理系统围绕六个核心设计决策构建：

**1. 有界循环。** `maxSteps` 硬上限（默认 6 步）+ `checkCancelled()` 外部中断 + `requiresApproval()` 人工干预点 + 模型超时弹性降级——四个出口保证循环在任何异常情况下都能终止。

**2. 模型交互委托。** `AgentLoopModelTurns` 封装了上下文编织（六区域记忆 + ContextBudget）、工具描述符暴露、文本编码回退解析和超时控制的全部复杂性。`KernelAgentLoop` 不直接调用模型。

**3. 五层工具治理网关。** `LocalToolGatewayPort` 是所有工具调用的唯一入口：审计记录 → 策略裁决（8 步决策管线）→ 审批拦截（只保存参数预览，不保存敏感值）→ 工具执行 → 输出脱敏 + 制品发布。策略裁决必须在执行之前的不变量保证了治理的不可绕过性。

**4. Agent-as-Tool 委派。** `local_agent_handoff` 工具将 Agent 间委派建模为一次普通的工具调用，复用治理网关的全部管线。网格策略通过深度限制（≤3）和环路检测保证委派安全。`AgentHandoff` 状态机是不可变记录，终态转换幂等。

**5. 双引擎路由。** `ReActExecutorRouter` 通过策略模式支持 Kernel 原生和 AgentScope 两种推理引擎共存。新增引擎只需实现 `ReActExecutorPort` 接口并注册为 Spring Bean。

**6. 优雅降级。** 模型超时时组装已有工具结果为 Markdown 报告，步骤耗尽时发起 `toolChoice="none"` 的最终总结轮，大型制品截断至 800 字符预览（完整内容保留给用户）。核心原则：永远交付"有价值的部分结果"而非"完美的零结果"。

这套系统的核心价值在于：**用有界循环控制推理成本，用五层治理保证工具调用安全，用 Agent-as-Tool 统一委派抽象，用优雅降级兜底异常情况**。它不追求"Agent 永远一次做对"，而是追求"即使 Agent 中途出错，系统也能交付有价值的结果"——这正是企业级 AI Agent 从 demo 走向生产的关键一步。

---

*本文基于 [Seahorse Agent](https://github.com/your-repo/seahorse-agent) 项目源码分析。*