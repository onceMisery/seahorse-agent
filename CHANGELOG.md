# Changelog

本项目的所有重要变更记录在此文件中。
格式基于 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本遵循 [语义化版本](https://semver.org/lang/zh-CN/)。

## [Unreleased]

### 核心运行时稳定性（2026-07-27 设计规范的实施批次）

#### Added
- Agent 团队编排（Multi-Agent A2A 设计 §6 P1，Supervisor/Team 编排首个后端闭环）：
  `AgentTeamDefinition`（SUPERVISOR / WORKFLOW_DAG 两种模式，成员与协作边）
  与 `AgentTeamRun` 聚合；`AgentTeamInboundPort`/`AgentTeamRepositoryPort`
  （端口 351 → 353，特性驱动新增，见 port-inventory §6.3 记录）与 JDBC
  适配器（`sa_agent_team`/`sa_agent_team_run`，V61 迁移）；`KernelAgentTeamService`
  实现 Supervisor 规划-分派-汇总（子任务全部经由 handoff 分派，child run 与
  handoff 完成态收敛，带审计）与 Workflow DAG 拓扑执行；REST API
  `POST/GET /api/agent-teams`、
  `POST /api/agent-teams/{teamId}/runs`、`GET /api/agent-team-runs/{runId}`
  （沿用 AGENT_HANDOFF feature gate）；前端 Teams tab（`/admin/agent-teams`，
  团队列表/定义详情/受控运行/节点状态视图）与 Agent Inspector handoff 树
  （parent→child 委托链逐层下钻、failureCode 徽标、child run 深链，
  设计 §9.1/§9.2）；WORKFLOW_DAG 失败策略（设计 §6.3）：FAIL_FAST /
  SKIP（继续其余分支，ON_FAILURE 补偿边生效，部分失败运行收敛 FAILED
  且保留成功输出）/ RETRY（每节点重试 maxRetries 次后等同 FAIL_FAST，
  每次尝试独立 handoff 审计）；handoff 完成态回写（设计 §5.2 P0 项）：
  `AgentHandoffCompletionService` 按 childRunId 幂等收敛 handoff 到
  SUCCEEDED/FAILED/CANCELLED 并写完成审计，`KernelAgentRunService` 在
  succeed/fail/cancel/cancelExecution 终态转移处自动触发，
  `AgentHandoffRepositoryPort` 新增 `findByChildRunId`（4 → 5 操作）。
- Handoff 协作授权矩阵（Multi-Agent A2A 设计 §5.3 P0）：
  `AgentCollaborationPolicyPort`（decide/savePolicy/listPolicies/deletePolicy，
  端口 353 → 354）在 `createLocalHandoff` 对全部分派路径（agent-as-tool /
  team 分派）强制 source→target 授权；内核默认实现为内存策略表（无显式
  策略放行兼容既有链路），生产经 JDBC 适配器装载 `sa_agent_collaboration_policy`
  （V62 迁移）收紧为显式 allowlist；受控创建 API `POST /api/agent-handoffs`
  上线（默认仅 ADMIN 可用，缺失认证上下文一律拒绝）。
- 错误契约（设计 §9）补齐 `traceId` 字段（tracing 启用时由 MDC 提供），
  `retryable` 语义、`UNAUTHORIZED`/`AUTH_SESSION_INVALID`/`DB_TIMEOUT` 等稳定 code。
- UNKNOWN 工具调用对账机制：`ToolInvocationReconciliationService` 按 30 分钟宽限期
  扫描、以幂等键关联同源调用的真实终态，无证据时收敛为 FAILED（设计 §9 / ADR-003）。
- 非核心能力隔离拦截器 `FeatureQuarantineInterceptor`：marketplace/billing/experiments/
  admin/audit/notification/plugin 六个域纳入统一 403 `ADVANCED_FEATURE_DISABLED` 契约。
- 安全自动化：dependabot（maven/npm/actions）与 gitleaks 密钥扫描工作流。
- E2E 测试分类：`@Tag("e2e")` + 按组排除，CI 移除按名排除的历史 hack。
- 复杂度报告新增装配层独立棘轮指标 `autoconfig_large_classes_gt_800`。

#### Changed
- `KernelChatInboundService` 构造器家族收敛为 Builder（-139 行）。
- `DefaultMemoryEnginePort` 的 16 个望远镜构造器（最多 21 参）收敛为唯一 Builder 路径
  （1050 → 599 行）。
- `HybridMemoryRecallPipeline` 的 6 个望远镜构造器（最多 18 参）收敛为唯一 Builder 路径。
- `ToolArgumentAuditSummary`（687 行）按业务阶段拆出 `SandboxToolArgumentSummaries`。
- 前端路由级代码分割 + vendor manualChunks：主包 3,725 kB → 2,712 kB（-27%）；
  修复被遗留 vite.config.js 遮蔽的构建配置后按库族函数式拆分，首包 index
  最终 78 kB（gzip 20.7 kB），构建不再出现 >500kB 警告；mermaid 改为运行时
  动态加载（懒 chunk，不占关键路径）。
- 前端错误处理统一到契约感知的 `mapApiError`/`isAuthExpiredError`，废弃中文子串匹配。
- 默认模型上下文窗口预算（32_768）与安全档位开关决策下沉到 `ModelContextWindowPort`。

#### Fixed
- 非核心能力隔离补齐（2026-12-14 设计承诺一致性审计）：`FeatureQuarantineInterceptor`
  将 `MEMORY_GOVERNANCE` / `RAG_EVALUATION` / `METADATA_GOVERNANCE` 的记忆治理、
  元数据治理与知识库嵌套接口纳入门禁，补齐 `/users`、MCP server 双路径及策略工单；
  仅豁免聊天链路 `POST /memories/conflicts/interactive-resolve`；路径按段/正则匹配。
- 前端能力契约与后端 `AdvancedFeature` 对齐：`ADVANCED_ADMIN_FEATURES` 将不存在的
  `TENANT_MANAGEMENT`/`MARKETPLACE_REVIEW`/`USER_MANAGEMENT` 映射为 `ADMIN`/`MARKETPLACE`，
  新增 `BILLING`/`RUN_EXPERIMENT`/`PLUGIN`/`NOTIFICATION`；`/admin/run-experiments`、
  `/admin/plugins`、`/admin/audit-logs` 路由与菜单改用专属功能键，`/admin/users` 与
  `/admin/billing` 补 `withFeature` 守卫；`ToolCatalogPage` 按 `MCP_TOOL` 真实门控并
  新增前后端枚举覆盖的契约测试。
- `/api/features` 在 DEMO 模式下核心功能返回 `enabled=true` 但 `visible=false` 的
  自相矛盾修正为 `visible = enabled || productMode != DEMO`。
- Readiness `database` 探针不再仅判断 DataSource Bean 存在，改为真实获取连接、
  `isValid(2)` 校验并上报数据库产品名，失败详情经 `CredentialTextRedactor` 脱敏；
  移除 `SeahorseAgentRagWorkflowAutoConfiguration` 中永远返回空列表且无消费者的
  `CachedRetrievalEngine` 占位 Bean。
- 核心能力加固批次（P0/P1，落地 `docs/优化实施计划.md` 剩余项）：
  `CachedRetrievalEngine` 在租户隔离键（此前已修）之上补齐容量上限
  （默认 4096，FIFO 淘汰 + 失效清理，消除长尾无界内存泄漏）；
  `ContextPackRuntimeAssembler` 将 Correction Ledger / Profile KV 强事实的候选权重
  由 0.6 提升到 0.9（仍低于本轮输入的 1.0），使 2000-token 预算截断时优先保留画像
  强事实而非先丢弃——ContextPack 是唯一授权事实源（6 类记忆均已带 ResourceRef/citation
  提升进 Pack），weave 层保持"Pack 优先、空则回退"以避免同一事实重复注入和收尾指令
  自相矛盾；`DefaultMemoryRouter` 将 PROFILE 轨道加入默认集合，画像不再依赖问句
  关键词臆想才召回。
- 配额检查故障静默放行（fail-open）改为 fail-closed（设计 §9 必需依赖语义）。
- `AiModelConfigController` 六个端点吞掉认证异常导致登录过期返回 200 错误信封的问题。
- 前端 SSE 终态幂等：同一序列号去重、首个终态事件后忽略迟到事件。
- 取消语义闭环：客户端预生成 taskId、引擎侧取消落 `CANCELLED` 终态、迟到回调幂等。
- 同聚合仓储 Port 碎片合并（四波）：`AgentRunQueue`→`AgentRunLease`、
  `MemoryReviewCandidate`→`MemoryReviewManagementRepositoryPort`、
  `BillLineItem`→`Bill`、`PaymentCallbackLog`→`PaymentOrder`、
  `MemoryRecallGoldenHarness`→`MemoryRecallEvaluation`、
  `SandboxArtifactQuery`→`SandboxArtifactPort`、
  `MetadataExtractionResultManagement`→`MetadataExtractionResultRepositoryPort`、
  `MetadataQuarantineManagement`→`MetadataQuarantinePort`、
  `MetadataReviewManagement`→`MetadataReviewQueuePort`
  （Port 360 → 351）。
- 跨子域边溶解：SkillRuntimeComposer/SkillSetJsonSupport/RunContextSnapshotRedactor
  移入 domain，chat 相关跨域白名单 47 → 40（回到 Phase 0 水位）。
- 复杂度报告 `--update-baseline` 不再丢失手工维护的基线字段。

#### Security
- gitleaks 密钥扫描接入 CI（push/PR/每日）。
- 未跟踪的构建日志加入 `.gitignore`，移除误提交的 Playwright 控制台日志。
