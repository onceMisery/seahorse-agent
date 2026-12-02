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

package com.miracle.ai.seahorse.agent.adapters.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.miracle.ai.seahorse.agent.adapters.web.HttpSandboxRemoteRuntimeAdapter;
import com.miracle.ai.seahorse.agent.adapters.web.ProductMode;
import com.miracle.ai.seahorse.agent.adapters.web.SandboxRuntimeTransportAuthenticator;
import com.miracle.ai.seahorse.agent.kernel.application.agent.registry.KernelAgentDefinitionService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.artifact.KernelAgentArtifactFacade;
import com.miracle.ai.seahorse.agent.kernel.application.agent.artifact.KernelAgentArtifactQueryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.artifact.KernelAgentArtifactUpdateService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentCheckpointQueryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentRunQueryFacade;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentRunResumeService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentRunLeaseService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentRunService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentRunSnapshotService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.runtime.KernelAgentRunWorkflowService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.approval.KernelApprovalManagementService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.audit.KernelAuditLedgerService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.connector.KernelOpenApiConnectorImportService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.AclBackedResourceAccessPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.AuditedResourceAccessPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.DefaultResourceAccessPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.KernelAccessDecisionQueryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.KernelContextPackBuilderService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.KernelContextPackQueryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.KernelResourceAclManagementService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.context.PolicyBackedToolResourceAccessPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.cost.KernelAgentRunCostSummaryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.cost.KernelCostUsageQueryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.eval.KernelAgentEvalQueryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.factory.KernelAgentFactoryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.gate.KernelProductionGateService;
import com.miracle.ai.seahorse.agent.kernel.application.gate.KernelGateResultService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.handoff.DefaultMeshPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.handoff.DefaultAgentCollaborationPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.handoff.KernelAgentHandoffService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.handoff.AgentHandoffCompletionService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.quota.KernelQuotaDecisionService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.quota.KernelQuotaSummaryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.readiness.KernelEnterprisePilotReadinessService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.rollout.KernelAgentRolloutCostSummaryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.rollout.KernelAgentRolloutFacade;
import com.miracle.ai.seahorse.agent.kernel.application.agent.rollout.KernelAgentRolloutService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.sandbox.DefaultSandboxArtifactScannerPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.sandbox.DefaultSandboxPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.sandbox.KernelSandboxRuntimeService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.sandbox.KernelSandboxRuntimeNodeRegistryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.sandbox.RepositoryBackedSandboxPolicyPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.sre.KernelSreHealthQueryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.skill.KernelAgentSkillBindingService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.skill.KernelAgentSkillManagementService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.skill.SkillVectorIndexService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.task.KernelTaskTemplateQueryService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.KernelAgentToolBindingManagementService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.KernelToolCatalogManagementService;
import com.miracle.ai.seahorse.agent.kernel.application.agent.tool.KernelToolInvocationAuditQueryService;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentDefinitionInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunQueryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentArtifactInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentFactoryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentHandoffInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentEvalInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunLeaseInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunSnapshotInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunWorkflowInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentToolBindingManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.skill.AgentSkillBindingInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.skill.AgentSkillManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ApprovalManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AccessDecisionQueryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AuditQueryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ContextPackBuilderInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ContextPackInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.CostUsageInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.EnterprisePilotReadinessInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.OpenApiConnectorInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ProductionGateInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.QuotaManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.QuotaSummaryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ResourceAclManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.SandboxRuntimeInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.SandboxRuntimeNodeRegistryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.SreHealthInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRolloutInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentRunInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.AgentTeamInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.chat.ChatInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.conversation.ConversationManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentTeamRepositoryPort;
import com.miracle.ai.seahorse.agent.kernel.application.agent.team.KernelAgentTeamService;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.TaskTemplateQueryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ToolCatalogManagementInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.agent.ToolInvocationAuditQueryInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.runprofile.RunProfileInboundPort;
import com.miracle.ai.seahorse.agent.ports.inbound.gate.GateResultInboundPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AccessDecisionLogPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AccessDecisionQueryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentCatalogQueryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentArtifactRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentDefinitionRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentEvalSummaryRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentHandoffRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentPublishCheckRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRolloutRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRunLeaseRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentRunRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentSkillRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentTemplateRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentToolBindingRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentVersionActivationRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ApprovalRequestDecisionPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentCheckpointRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ApprovalRequestQueryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AuditEventRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ConnectorCredentialBindingRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ConnectorRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ContextPackRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.CostUsageRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.EnterprisePilotReadinessRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.MeshPolicyPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.AgentCollaborationPolicyPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.OpenApiSpecParserPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ProductionGateRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.gate.GateResultRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.QuotaPolicyRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ReadinessEvidencePort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ResourceAccessPolicyPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ResourceAclRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxArtifactPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxBrowserProfileRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxArtifactScannerPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxEgressPolicyRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxExecutionRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxPolicyPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxRuntimeProfilePolicyRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxRemoteRuntimePort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxRuntimeCapacityReservationPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxRuntimeNodeRegistryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxRuntimePort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SandboxSessionRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.SreHealthContributorPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolCatalogRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolProviderExposurePolicyPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolInvocationAuditQueryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.agent.ToolResourceAccessPort;
import com.miracle.ai.seahorse.agent.ports.outbound.auth.CurrentUserPort;
import com.miracle.ai.seahorse.agent.ports.outbound.runcontext.RunContextSnapshotRepositoryPort;
import com.miracle.ai.seahorse.agent.ports.outbound.storage.ObjectStoragePort;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.audit.AuditRedactionPolicy;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.audit.AuditWriteFailurePolicy;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.sandbox.SandboxNetworkPolicy;
import com.miracle.ai.seahorse.agent.kernel.domain.agent.sandbox.SandboxRuntimeNodeOwnerIdentity;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@AutoConfigureAfter({
        SeahorseAgentRegistryRepositoryAutoConfiguration.class,
        SeahorseAgentKernelAuthAutoConfiguration.class
})
@ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.kernel", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SeahorseAgentKernelRegistryAutoConfiguration {

    @Bean
    @ConditionalOnBean({AgentDefinitionRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentDefinitionInboundPort.class)
    public KernelAgentDefinitionService seahorseAgentDefinitionInboundPort(
            AgentDefinitionRepositoryPort agentDefinitionRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentDefinitionService(
                agentDefinitionRepositoryPort,
                currentUserPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({AgentDefinitionRepositoryPort.class, AgentRunRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentRunInboundPort.class)
    public KernelAgentRunService seahorseAgentRunInboundPort(
            AgentDefinitionRepositoryPort agentDefinitionRepositoryPort,
            AgentRunRepositoryPort agentRunRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<Clock> clockProvider,
            ObjectProvider<com.miracle.ai.seahorse.agent.kernel.application.billing.QuotaEnforcementService> quotaEnforcementProvider,
            ObjectProvider<RunContextSnapshotRepositoryPort> runContextSnapshotRepositoryProvider,
            ObjectProvider<RunProfileInboundPort> runProfilePortProvider,
            ObjectProvider<AgentHandoffCompletionService> handoffCompletionServiceProvider) {
        return new KernelAgentRunService(
                agentDefinitionRepositoryPort,
                agentRunRepositoryPort,
                currentUserPort,
                clockProvider.getIfAvailable(Clock::systemUTC),
                quotaEnforcementProvider.getIfAvailable(),
                runContextSnapshotRepositoryProvider.getIfAvailable(RunContextSnapshotRepositoryPort::noop),
                runProfilePortProvider.getIfAvailable(),
                handoffCompletionServiceProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnBean({AgentArtifactRepositoryPort.class, AgentRunRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentArtifactInboundPort.class)
    public KernelAgentArtifactQueryService seahorseAgentArtifactQueryService(
            AgentArtifactRepositoryPort agentArtifactRepositoryPort,
            AgentRunRepositoryPort agentRunRepositoryPort,
            CurrentUserPort currentUserPort) {
        return new KernelAgentArtifactQueryService(
                agentArtifactRepositoryPort,
                agentRunRepositoryPort,
                currentUserPort);
    }

    @Bean
    @ConditionalOnBean({AgentArtifactRepositoryPort.class, ObjectStoragePort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentArtifactInboundPort.class)
    public KernelAgentArtifactUpdateService seahorseAgentArtifactUpdateService(
            AgentArtifactRepositoryPort agentArtifactRepositoryPort,
            ObjectStoragePort objectStoragePort,
            CurrentUserPort currentUserPort) {
        return new KernelAgentArtifactUpdateService(
                agentArtifactRepositoryPort,
                objectStoragePort,
                currentUserPort);
    }

    @Bean
    @ConditionalOnBean({KernelAgentArtifactQueryService.class, KernelAgentArtifactUpdateService.class})
    @ConditionalOnMissingBean(AgentArtifactInboundPort.class)
    public KernelAgentArtifactFacade seahorseAgentArtifactFacade(
            KernelAgentArtifactQueryService queryService,
            KernelAgentArtifactUpdateService updateService) {
        return new KernelAgentArtifactFacade(queryService, updateService);
    }

    @Bean
    @ConditionalOnBean({AgentRunRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentRunSnapshotInboundPort.class)
    public KernelAgentRunSnapshotService seahorseAgentRunSnapshotInboundPort(
            AgentRunRepositoryPort agentRunRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<AgentCheckpointRepositoryPort> agentCheckpointRepositoryPort,
            ObjectProvider<ContextPackRepositoryPort> contextPackRepositoryPort,
            ObjectProvider<ApprovalRequestQueryPort> approvalRequestQueryPort,
            ObjectProvider<AgentArtifactRepositoryPort> agentArtifactRepositoryPort) {
        return new KernelAgentRunSnapshotService(
                agentRunRepositoryPort,
                agentCheckpointRepositoryPort.getIfAvailable(),
                contextPackRepositoryPort.getIfAvailable(),
                approvalRequestQueryPort.getIfAvailable(),
                agentArtifactRepositoryPort.getIfAvailable(),
                currentUserPort);
    }

    @Bean
    @ConditionalOnBean({AgentRunRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentRunWorkflowInboundPort.class)
    public KernelAgentRunWorkflowService seahorseAgentRunWorkflowInboundPort(
            AgentRunRepositoryPort agentRunRepositoryPort,
            CurrentUserPort currentUserPort) {
        return new KernelAgentRunWorkflowService(agentRunRepositoryPort, currentUserPort);
    }

    @Bean
    @ConditionalOnBean({AgentRunRepositoryPort.class, AgentRunLeaseRepositoryPort.class})
    @ConditionalOnMissingBean(AgentRunLeaseInboundPort.class)
    public KernelAgentRunLeaseService seahorseAgentRunLeaseInboundPort(
            AgentRunRepositoryPort agentRunRepositoryPort,
            AgentRunLeaseRepositoryPort agentRunLeaseRepositoryPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentRunLeaseService(
                agentRunRepositoryPort,
                agentRunLeaseRepositoryPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({AgentRunRepositoryPort.class, AgentCheckpointRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentRunQueryInboundPort.class)
    public KernelAgentCheckpointQueryService seahorseAgentCheckpointQueryService(
            AgentRunRepositoryPort agentRunRepositoryPort,
            AgentCheckpointRepositoryPort agentCheckpointRepositoryPort,
            CurrentUserPort currentUserPort) {
        return new KernelAgentCheckpointQueryService(agentRunRepositoryPort, agentCheckpointRepositoryPort,
                currentUserPort);
    }

    @Bean
    @ConditionalOnMissingBean(ResourceAccessPolicyPort.class)
    public ResourceAccessPolicyPort seahorseResourceAccessPolicyPort(ObjectProvider<Clock> clockProvider,
                                                                     ObjectProvider<ResourceAclRepositoryPort> aclRepositoryPort,
                                                                     ObjectProvider<AccessDecisionLogPort> logPort,
                                                                     ObjectProvider<KernelAuditLedgerService> auditLedgerService) {
        Clock clock = clockProvider.getIfAvailable(Clock::systemUTC);
        ResourceAccessPolicyPort policy = new DefaultResourceAccessPolicyPort(clock);
        ResourceAclRepositoryPort aclRepository = aclRepositoryPort.getIfAvailable();
        if (aclRepository != null) {
            policy = new AclBackedResourceAccessPolicyPort(aclRepository, policy, clock);
        }
        AccessDecisionLogPort auditLog = logPort.getIfAvailable();
        if (auditLog == null) {
            return policy;
        }
        return new AuditedResourceAccessPolicyPort(policy, auditLog, auditLedgerService.getIfAvailable());
    }

    @Bean
    @ConditionalOnBean(ResourceAccessPolicyPort.class)
    @ConditionalOnMissingBean(ToolResourceAccessPort.class)
    public ToolResourceAccessPort seahorseToolResourceAccessPort(
            ResourceAccessPolicyPort resourceAccessPolicyPort) {
        return new PolicyBackedToolResourceAccessPort(resourceAccessPolicyPort);
    }

    @Bean
    @ConditionalOnBean({ContextPackRepositoryPort.class, ResourceAccessPolicyPort.class})
    @ConditionalOnMissingBean(ContextPackBuilderInboundPort.class)
    public KernelContextPackBuilderService seahorseContextPackBuilderInboundPort(
            ContextPackRepositoryPort contextPackRepositoryPort,
            ResourceAccessPolicyPort resourceAccessPolicyPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelContextPackBuilderService(
                resourceAccessPolicyPort,
                contextPackRepositoryPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({ContextPackRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(ContextPackInboundPort.class)
    public KernelContextPackQueryService seahorseContextPackInboundPort(
            ContextPackRepositoryPort contextPackRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelContextPackQueryService(
                contextPackRepositoryPort,
                currentUserPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({AccessDecisionQueryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AccessDecisionQueryInboundPort.class)
    public KernelAccessDecisionQueryService seahorseAccessDecisionQueryInboundPort(
            AccessDecisionQueryPort accessDecisionQueryPort,
            CurrentUserPort currentUserPort) {
        return new KernelAccessDecisionQueryService(accessDecisionQueryPort, currentUserPort);
    }

    @Bean
    @ConditionalOnMissingBean(ToolProviderExposurePolicyPort.class)
    public ToolProviderExposurePolicyPort seahorseToolProviderExposurePolicyPort(
            @Value("${seahorse-agent.product-mode:demo}") String productMode) {
        return ProductMode.fromProperty(productMode) == ProductMode.DEMO
                ? ToolProviderExposurePolicyPort.demoDefaults()
                : ToolProviderExposurePolicyPort.allEnabled();
    }

    @Bean
    @ConditionalOnBean({ResourceAclRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(ResourceAclManagementInboundPort.class)
    public KernelResourceAclManagementService seahorseResourceAclManagementInboundPort(
            ResourceAclRepositoryPort resourceAclRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<KernelAuditLedgerService> auditLedgerService,
            ObjectProvider<Clock> clockProvider) {
        return new KernelResourceAclManagementService(
                resourceAclRepositoryPort,
                currentUserPort,
                auditLedgerService.getIfAvailable(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({ToolCatalogRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(ToolCatalogManagementInboundPort.class)
    public KernelToolCatalogManagementService seahorseToolCatalogManagementInboundPort(
            ToolCatalogRepositoryPort toolCatalogRepositoryPort,
            CurrentUserPort currentUserPort,
            ToolProviderExposurePolicyPort toolProviderExposurePolicyPort) {
        return new KernelToolCatalogManagementService(
                toolCatalogRepositoryPort,
                currentUserPort,
                toolProviderExposurePolicyPort);
    }

    @Bean
    @ConditionalOnBean({AgentToolBindingRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentToolBindingManagementInboundPort.class)
    public KernelAgentToolBindingManagementService seahorseAgentToolBindingManagementInboundPort(
            AgentToolBindingRepositoryPort agentToolBindingRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<Clock> clockProvider,
            ObjectProvider<ToolCatalogRepositoryPort> toolCatalogRepositoryPort,
            ToolProviderExposurePolicyPort toolProviderExposurePolicyPort) {
        return new KernelAgentToolBindingManagementService(
                agentToolBindingRepositoryPort,
                currentUserPort,
                clockProvider.getIfAvailable(Clock::systemUTC),
                toolCatalogRepositoryPort.getIfAvailable(),
                toolProviderExposurePolicyPort);
    }

    @Bean
    @ConditionalOnBean({AgentSkillRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentSkillManagementInboundPort.class)
    public KernelAgentSkillManagementService seahorseAgentSkillManagementInboundPort(
            AgentSkillRepositoryPort agentSkillRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<Clock> clockProvider,
            ObjectProvider<SkillVectorIndexService> skillVectorIndexService) {
        return new KernelAgentSkillManagementService(
                agentSkillRepositoryPort,
                currentUserPort,
                clockProvider.getIfAvailable(Clock::systemUTC),
                skillVectorIndexService.getIfAvailable());
    }

    @Bean
    @ConditionalOnBean({AgentSkillRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentSkillBindingInboundPort.class)
    public KernelAgentSkillBindingService seahorseAgentSkillBindingInboundPort(
            AgentSkillRepositoryPort agentSkillRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentSkillBindingService(
                agentSkillRepositoryPort,
                currentUserPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean(KernelAgentSkillManagementService.class)
    @ConditionalOnMissingBean
    public BuiltInAgentSkillRegistrar seahorseBuiltInAgentSkillRegistrar(
            KernelAgentSkillManagementService skillManagementService) {
        return new BuiltInAgentSkillRegistrar(skillManagementService);
    }

    @Bean
    @ConditionalOnBean({ToolInvocationAuditQueryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(ToolInvocationAuditQueryInboundPort.class)
    public KernelToolInvocationAuditQueryService seahorseToolInvocationAuditQueryInboundPort(
            ToolInvocationAuditQueryPort toolInvocationAuditQueryPort,
            CurrentUserPort currentUserPort) {
        return new KernelToolInvocationAuditQueryService(toolInvocationAuditQueryPort, currentUserPort);
    }

    @Bean
    @ConditionalOnBean({ApprovalRequestQueryPort.class, ApprovalRequestDecisionPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(ApprovalManagementInboundPort.class)
    public KernelApprovalManagementService seahorseApprovalManagementInboundPort(
            ApprovalRequestQueryPort approvalRequestQueryPort,
            ApprovalRequestDecisionPort approvalRequestDecisionPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<AgentRunRepositoryPort> agentRunRepositoryPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelApprovalManagementService(
                approvalRequestQueryPort,
                approvalRequestDecisionPort,
                currentUserPort,
                agentRunRepositoryPort.getIfAvailable(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({
            ConnectorRepositoryPort.class,
            OpenApiSpecParserPort.class,
            ToolCatalogRepositoryPort.class,
            CurrentUserPort.class
    })
    @ConditionalOnMissingBean(OpenApiConnectorInboundPort.class)
    public KernelOpenApiConnectorImportService seahorseOpenApiConnectorInboundPort(
            ConnectorRepositoryPort connectorRepositoryPort,
            OpenApiSpecParserPort openApiSpecParserPort,
            ToolCatalogRepositoryPort toolCatalogRepositoryPort,
            CurrentUserPort currentUserPort,
            ObjectProvider<ConnectorCredentialBindingRepositoryPort> connectorCredentialBindingRepositoryPort,
            ObjectProvider<KernelAuditLedgerService> auditLedgerService,
            ObjectProvider<Clock> clockProvider) {
        return new KernelOpenApiConnectorImportService(
                connectorRepositoryPort,
                openApiSpecParserPort,
                toolCatalogRepositoryPort,
                connectorCredentialBindingRepositoryPort.getIfAvailable(),
                auditLedgerService.getIfAvailable(),
                currentUserPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({
            AgentTemplateRepositoryPort.class,
            AgentDefinitionInboundPort.class,
            AgentPublishCheckRepositoryPort.class,
            ToolCatalogRepositoryPort.class,
            AgentDefinitionRepositoryPort.class,
            AgentVersionActivationRepositoryPort.class,
            AgentCatalogQueryPort.class
    })
    @ConditionalOnMissingBean(AgentFactoryInboundPort.class)
    public KernelAgentFactoryService seahorseAgentFactoryInboundPort(
            AgentTemplateRepositoryPort agentTemplateRepositoryPort,
            AgentDefinitionInboundPort agentDefinitionInboundPort,
            AgentPublishCheckRepositoryPort agentPublishCheckRepositoryPort,
            ToolCatalogRepositoryPort toolCatalogRepositoryPort,
            AgentDefinitionRepositoryPort agentDefinitionRepositoryPort,
            AgentVersionActivationRepositoryPort agentVersionActivationRepositoryPort,
            AgentCatalogQueryPort agentCatalogQueryPort,
            ToolProviderExposurePolicyPort toolProviderExposurePolicyPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentFactoryService(
                agentTemplateRepositoryPort,
                agentDefinitionInboundPort,
                agentPublishCheckRepositoryPort,
                toolCatalogRepositoryPort,
                agentDefinitionRepositoryPort,
                agentVersionActivationRepositoryPort,
                agentCatalogQueryPort,
                toolProviderExposurePolicyPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnMissingBean(MeshPolicyPort.class)
    public DefaultMeshPolicyPort seahorseMeshPolicyPort() {
        return new DefaultMeshPolicyPort();
    }

    @Bean
    @ConditionalOnMissingBean(AgentCollaborationPolicyPort.class)
    public DefaultAgentCollaborationPolicyPort seahorseAgentCollaborationPolicyPort() {
        return new DefaultAgentCollaborationPolicyPort();
    }

    @Bean
    @ConditionalOnBean(AgentHandoffRepositoryPort.class)
    @ConditionalOnMissingBean(AgentHandoffCompletionService.class)
    public AgentHandoffCompletionService seahorseAgentHandoffCompletionService(
            AgentHandoffRepositoryPort agentHandoffRepositoryPort,
            ObjectProvider<KernelAuditLedgerService> auditLedgerService,
            ObjectProvider<Clock> clockProvider) {
        return new AgentHandoffCompletionService(
                agentHandoffRepositoryPort,
                auditLedgerService.getIfAvailable(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({AgentHandoffRepositoryPort.class, AgentRunInboundPort.class, MeshPolicyPort.class})
    @ConditionalOnMissingBean(AgentHandoffInboundPort.class)
    public KernelAgentHandoffService seahorseAgentHandoffInboundPort(
            AgentHandoffRepositoryPort agentHandoffRepositoryPort,
            AgentRunInboundPort agentRunInboundPort,
            MeshPolicyPort meshPolicyPort,
            ObjectProvider<AgentCollaborationPolicyPort> collaborationPolicyProvider,
            ObjectProvider<KernelAuditLedgerService> auditLedgerService,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentHandoffService(
                agentHandoffRepositoryPort,
                agentRunInboundPort,
                meshPolicyPort,
                collaborationPolicyProvider.getIfAvailable(),
                auditLedgerService.getIfAvailable(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({AgentTeamRepositoryPort.class, AgentHandoffInboundPort.class,
            AgentRunInboundPort.class, ChatInboundPort.class,
            ConversationManagementInboundPort.class})
    @ConditionalOnMissingBean(AgentTeamInboundPort.class)
    public KernelAgentTeamService seahorseAgentTeamInboundPort(
            AgentTeamRepositoryPort agentTeamRepositoryPort,
            KernelAgentHandoffService handoffService,
            AgentRunInboundPort agentRunInboundPort,
            ChatInboundPort chatInboundPort,
            ConversationManagementInboundPort conversationManagementInboundPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentTeamService(
                agentTeamRepositoryPort,
                handoffService,
                agentRunInboundPort,
                chatInboundPort,
                conversationManagementInboundPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean(AgentEvalSummaryRepositoryPort.class)
    @ConditionalOnMissingBean(AgentEvalInboundPort.class)
    public KernelAgentEvalQueryService seahorseAgentEvalInboundPort(
            AgentEvalSummaryRepositoryPort agentEvalSummaryRepositoryPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentEvalQueryService(
                agentEvalSummaryRepositoryPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean(QuotaPolicyRepositoryPort.class)
    @ConditionalOnMissingBean(QuotaManagementInboundPort.class)
    public KernelQuotaDecisionService seahorseQuotaManagementInboundPort(
            QuotaPolicyRepositoryPort quotaPolicyRepositoryPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelQuotaDecisionService(
                quotaPolicyRepositoryPort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnMissingBean(QuotaSummaryInboundPort.class)
    public KernelQuotaSummaryService seahorseQuotaSummaryInboundPort(
            ObjectProvider<QuotaPolicyRepositoryPort> quotaPolicyRepositoryPort,
            ObjectProvider<CostUsageRepositoryPort> costUsageRepositoryPort,
            ObjectProvider<TaskTemplateQueryInboundPort> taskTemplateQueryPort) {
        return new KernelQuotaSummaryService(
                quotaPolicyRepositoryPort.getIfAvailable(),
                costUsageRepositoryPort.getIfAvailable(),
                taskTemplateQueryPort.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean(TaskTemplateQueryInboundPort.class)
    public KernelTaskTemplateQueryService seahorseTaskTemplateQueryInboundPort() {
        return new KernelTaskTemplateQueryService();
    }

    @Bean
    @ConditionalOnBean(CostUsageRepositoryPort.class)
    @ConditionalOnMissingBean(CostUsageInboundPort.class)
    public KernelCostUsageQueryService seahorseCostUsageInboundPort(
            CostUsageRepositoryPort costUsageRepositoryPort) {
        return new KernelCostUsageQueryService(costUsageRepositoryPort);
    }

    @Bean
    @ConditionalOnBean({AgentRunRepositoryPort.class, CostUsageRepositoryPort.class, CurrentUserPort.class})
    @ConditionalOnMissingBean(AgentRunQueryInboundPort.class)
    public KernelAgentRunCostSummaryService seahorseAgentRunCostSummaryService(
            AgentRunRepositoryPort agentRunRepositoryPort,
            CostUsageRepositoryPort costUsageRepositoryPort,
            CurrentUserPort currentUserPort) {
        return new KernelAgentRunCostSummaryService(
                agentRunRepositoryPort,
                costUsageRepositoryPort,
                currentUserPort);
    }

    @Bean
    @ConditionalOnBean({
            KernelAgentCheckpointQueryService.class,
            KernelAgentRunCostSummaryService.class
    })
    @ConditionalOnMissingBean(AgentRunQueryInboundPort.class)
    public KernelAgentRunQueryFacade seahorseAgentRunQueryFacade(
            KernelAgentCheckpointQueryService checkpointQueryService,
            KernelAgentRunCostSummaryService costSummaryService,
            ObjectProvider<KernelAgentRunResumeService> resumeServiceProvider) {
        return new KernelAgentRunQueryFacade(checkpointQueryService, costSummaryService,
                resumeServiceProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean(SreHealthInboundPort.class)
    public KernelSreHealthQueryService seahorseSreHealthInboundPort(
            ObjectProvider<SreHealthContributorPort> sreHealthContributorPorts,
            ObjectProvider<Clock> clockProvider) {
        return new KernelSreHealthQueryService(
                sreHealthContributorPorts.orderedStream().toList(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnMissingBean(AuditRedactionPolicy.class)
    public AuditRedactionPolicy seahorseAuditRedactionPolicy() {
        return new AuditRedactionPolicy();
    }

    @Bean
    @ConditionalOnBean({AuditEventRepositoryPort.class, AuditRedactionPolicy.class})
    @ConditionalOnMissingBean(AuditQueryInboundPort.class)
    public KernelAuditLedgerService seahorseAuditQueryInboundPort(
            AuditEventRepositoryPort auditEventRepositoryPort,
            AuditRedactionPolicy auditRedactionPolicy) {
        return new KernelAuditLedgerService(
                auditEventRepositoryPort,
                auditRedactionPolicy,
                AuditWriteFailurePolicy.FAIL_CLOSED);
    }

    @Bean
    @ConditionalOnBean(GateResultRepositoryPort.class)
    @ConditionalOnMissingBean(GateResultInboundPort.class)
    public KernelGateResultService seahorseGateResultInboundPort(
            GateResultRepositoryPort gateResultRepositoryPort) {
        return new KernelGateResultService(gateResultRepositoryPort);
    }

    @Bean
    @ConditionalOnBean({ProductionGateRepositoryPort.class, AgentDefinitionRepositoryPort.class})
    @ConditionalOnMissingBean(ProductionGateInboundPort.class)
    public KernelProductionGateService seahorseProductionGateInboundPort(
            ProductionGateRepositoryPort productionGateRepositoryPort,
            AgentDefinitionRepositoryPort agentDefinitionRepositoryPort,
            ObjectProvider<AgentEvalSummaryRepositoryPort> agentEvalSummaryRepositoryPort,
            ObjectProvider<QuotaPolicyRepositoryPort> quotaPolicyRepositoryPort,
            ObjectProvider<SreHealthInboundPort> sreHealthInboundPort,
            ObjectProvider<AgentPublishCheckRepositoryPort> agentPublishCheckRepositoryPort,
            ObjectProvider<GateResultRepositoryPort> gateResultRepositoryPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelProductionGateService(
                productionGateRepositoryPort,
                agentDefinitionRepositoryPort,
                agentEvalSummaryRepositoryPort.getIfAvailable(),
                quotaPolicyRepositoryPort.getIfAvailable(),
                sreHealthInboundPort.getIfAvailable(),
                agentPublishCheckRepositoryPort.getIfAvailable(),
                gateResultRepositoryPort.getIfAvailable(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({
            AgentRolloutRepositoryPort.class,
            ProductionGateRepositoryPort.class,
            AgentFactoryInboundPort.class
    })
    @ConditionalOnMissingBean(AgentRolloutInboundPort.class)
    public KernelAgentRolloutService seahorseAgentRolloutInboundPort(
            AgentRolloutRepositoryPort agentRolloutRepositoryPort,
            ProductionGateRepositoryPort productionGateRepositoryPort,
            AgentFactoryInboundPort agentFactoryInboundPort,
            ObjectProvider<KernelAuditLedgerService> auditLedgerService,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentRolloutService(
                agentRolloutRepositoryPort,
                productionGateRepositoryPort,
                agentFactoryInboundPort,
                auditLedgerService.getIfAvailable(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({AgentRolloutRepositoryPort.class, CostUsageRepositoryPort.class})
    @ConditionalOnMissingBean(AgentRolloutInboundPort.class)
    public KernelAgentRolloutCostSummaryService seahorseAgentRolloutCostSummaryInboundPort(
            AgentRolloutRepositoryPort agentRolloutRepositoryPort,
            CostUsageRepositoryPort costUsageRepositoryPort,
            ObjectProvider<AgentRunRepositoryPort> agentRunRepositoryPort,
            ObjectProvider<ApprovalRequestQueryPort> approvalRequestQueryPort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelAgentRolloutCostSummaryService(
                agentRolloutRepositoryPort,
                costUsageRepositoryPort,
                agentRunRepositoryPort.getIfAvailable(),
                approvalRequestQueryPort.getIfAvailable(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean({KernelAgentRolloutService.class, KernelAgentRolloutCostSummaryService.class})
    @ConditionalOnMissingBean(AgentRolloutInboundPort.class)
    public KernelAgentRolloutFacade seahorseAgentRolloutFacade(
            KernelAgentRolloutService rolloutService,
            KernelAgentRolloutCostSummaryService costSummaryService) {
        return new KernelAgentRolloutFacade(rolloutService, costSummaryService);
    }

    @Bean
    @ConditionalOnBean(AgentDefinitionRepositoryPort.class)
    @ConditionalOnMissingBean(ReadinessEvidencePort.class)
    public ReadinessEvidencePort seahorseReadinessEvidencePort(
            AgentDefinitionRepositoryPort agentDefinitionRepositoryPort) {
        return ConservativeReadinessEvidenceAdapters.aggregate(agentDefinitionRepositoryPort);
    }

    @Bean
    @ConditionalOnBean({
            EnterprisePilotReadinessRepositoryPort.class,
            ReadinessEvidencePort.class
    })
    @ConditionalOnMissingBean(EnterprisePilotReadinessInboundPort.class)
    public KernelEnterprisePilotReadinessService seahorseEnterprisePilotReadinessInboundPort(
            EnterprisePilotReadinessRepositoryPort enterprisePilotReadinessRepositoryPort,
            ReadinessEvidencePort readinessEvidencePort,
            ObjectProvider<Clock> clockProvider) {
        return new KernelEnterprisePilotReadinessService(
                enterprisePilotReadinessRepositoryPort,
                readinessEvidencePort,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnMissingBean(SandboxPolicyPort.class)
    public SandboxPolicyPort seahorseSandboxPolicyPort(
            @Value("${seahorse.agent.sandbox.network-policy:DENY_ALL}") SandboxNetworkPolicy networkPolicy,
            @Value("${seahorse.agent.sandbox.allowlisted-hosts:}") String allowlistedHosts,
            @Value("${seahorse.agent.sandbox.browser-private-network-allowed-hosts:}") String browserPrivateNetworkAllowedHosts,
            ObjectProvider<SandboxEgressPolicyRepositoryPort> sandboxEgressPolicyRepositoryPort) {
        SandboxEgressPolicyRepositoryPort repositoryPort = sandboxEgressPolicyRepositoryPort.getIfAvailable();
        if (repositoryPort != null) {
            return new RepositoryBackedSandboxPolicyPort(
                    networkPolicy,
                    csvList(allowlistedHosts),
                    csvList(browserPrivateNetworkAllowedHosts),
                    repositoryPort);
        }
        return new DefaultSandboxPolicyPort(
                networkPolicy,
                csvList(allowlistedHosts),
                csvList(browserPrivateNetworkAllowedHosts));
    }

    @Bean
    @ConditionalOnMissingBean(SandboxRuntimePort.class)
    public SandboxRuntimePort seahorseSandboxRuntimePort() {
        return SandboxRuntimePort.unsupported();
    }

    @Bean
    @ConditionalOnMissingBean(SandboxRuntimeNodeOwnerIdentity.class)
    public SandboxRuntimeNodeOwnerIdentity seahorseSandboxRuntimeNodeOwnerIdentity() {
        return SandboxRuntimeNodeOwnerIdentity.random();
    }

    @Bean
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.sandbox.node-transport", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean(SandboxRuntimeTransportAuthenticator.class)
    public SandboxRuntimeTransportAuthenticator seahorseSandboxRuntimeTransportAuthenticator(
            @Value("${seahorse.agent.sandbox.node-transport.shared-secret:}") String sharedSecret,
            @Value("${seahorse-agent.adapters.sandbox.container.node-id:local-container-docker}") String nodeId,
            @Value("${seahorse.agent.sandbox.node-transport.allowed-skew-ms:120000}") long allowedSkewMs,
            @Value("${seahorse.agent.sandbox.node-transport.request-timeout-ms:60000}") long requestTimeoutMs,
            @Value("${seahorse.agent.sandbox.node-transport.operation-lease-ttl-ms:90000}") long operationLeaseTtlMs,
            SandboxRuntimeNodeOwnerIdentity ownerIdentity,
            SandboxRuntimeNodeRegistryPort registryPort) {
        if (operationLeaseTtlMs <= requestTimeoutMs || operationLeaseTtlMs > Duration.ofMinutes(10).toMillis()) {
            throw new IllegalArgumentException(
                    "sandbox transport operation lease TTL must exceed request timeout and be at most 10 minutes");
        }
        Duration operationLeaseTtl = Duration.ofMillis(operationLeaseTtlMs);
        return new SandboxRuntimeTransportAuthenticator(
                sharedSecret,
                nodeId,
                ownerIdentity.ownerId(),
                Duration.ofMillis(allowedSkewMs),
                (requestedNodeId, requestedOwnerId) -> registryPort.reserveOperationLease(
                        requestedNodeId,
                        requestedOwnerId,
                        operationLeaseTtl),
                new SandboxRuntimeTransportAuthenticator.CreateOperationTracker() {
                    @Override
                    public boolean begin(String requestedNodeId,
                                         String requestedOwnerId,
                                         String operationId) {
                        return registryPort.beginCreateOperation(
                                requestedNodeId,
                                requestedOwnerId,
                                operationId);
                    }

                    @Override
                    public boolean end(String requestedNodeId,
                                       String requestedOwnerId,
                                       String operationId) {
                        return registryPort.endCreateOperation(
                                requestedNodeId,
                                requestedOwnerId,
                                operationId);
                    }
                });
    }

    @Bean
    @ConditionalOnSeahorseAgentProperty(prefix = "seahorse-agent.sandbox.node-transport", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean(SandboxRemoteRuntimePort.class)
    public SandboxRemoteRuntimePort seahorseSandboxRemoteRuntimePort(
            ObjectMapper objectMapper,
            @Value("${seahorse.agent.sandbox.node-transport.shared-secret:}") String sharedSecret,
            @Value("${seahorse.agent.sandbox.node-transport.connect-timeout-ms:5000}") long connectTimeoutMs,
            @Value("${seahorse.agent.sandbox.node-transport.request-timeout-ms:60000}") long requestTimeoutMs,
            @Value("${seahorse.agent.sandbox.node-transport.max-artifact-bytes:67108864}") long maxArtifactBytes,
            @Value("${seahorse.agent.sandbox.node-transport.allow-insecure-http:false}") boolean allowInsecureHttp) {
        return new HttpSandboxRemoteRuntimeAdapter(
                objectMapper,
                sharedSecret,
                Duration.ofMillis(connectTimeoutMs),
                Duration.ofMillis(requestTimeoutMs),
                maxArtifactBytes,
                allowInsecureHttp);
    }

    @Bean
    @ConditionalOnBean({
            SandboxRuntimePort.class,
            SandboxSessionRepositoryPort.class,
            SandboxRuntimeNodeRegistryPort.class
    })
    @ConditionalOnMissingBean(SandboxRuntimeNodeRegistryInboundPort.class)
    public KernelSandboxRuntimeNodeRegistryService seahorseSandboxRuntimeNodeRegistryInboundPort(
            SandboxRuntimePort sandboxRuntimePort,
            SandboxSessionRepositoryPort sandboxSessionRepositoryPort,
            SandboxRuntimeNodeRegistryPort sandboxRuntimeNodeRegistryPort,
            @Value("${seahorse.agent.sandbox.node-transport.base-url:}") String transportBaseUrl,
            @Value("${seahorse.agent.sandbox.node-transport.allow-insecure-http:false}") boolean allowInsecureHttp,
            SandboxRuntimeNodeOwnerIdentity ownerIdentity,
            ObjectProvider<Clock> clockProvider) {
        return new KernelSandboxRuntimeNodeRegistryService(
                sandboxRuntimePort,
                sandboxSessionRepositoryPort,
                sandboxRuntimeNodeRegistryPort,
                transportBaseUrl,
                allowInsecureHttp,
                ownerIdentity,
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    private static List<String> csvList(String value) {
        if (value == null || value.trim().isEmpty()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .toList();
    }

    @Bean
    @ConditionalOnMissingBean(SandboxArtifactScannerPort.class)
    public SandboxArtifactScannerPort seahorseSandboxArtifactScannerPort() {
        return new DefaultSandboxArtifactScannerPort();
    }

    @Bean
    @ConditionalOnBean({
            SandboxPolicyPort.class,
            SandboxRuntimePort.class,
            SandboxArtifactPort.class,
            SandboxSessionRepositoryPort.class,
            SandboxExecutionRepositoryPort.class,
            SandboxArtifactScannerPort.class,
            SandboxRuntimeProfilePolicyRepositoryPort.class,
            SandboxBrowserProfileRepositoryPort.class
    })
    @ConditionalOnMissingBean(SandboxRuntimeInboundPort.class)
    public KernelSandboxRuntimeService seahorseSandboxRuntimeInboundPort(
            SandboxPolicyPort sandboxPolicyPort,
            SandboxRuntimePort sandboxRuntimePort,
            SandboxArtifactPort sandboxArtifactPort,
            SandboxSessionRepositoryPort sandboxSessionRepositoryPort,
            SandboxExecutionRepositoryPort sandboxExecutionRepositoryPort,
            SandboxArtifactScannerPort sandboxArtifactScannerPort,
            SandboxRuntimeProfilePolicyRepositoryPort sandboxRuntimeProfilePolicyRepositoryPort,
            SandboxBrowserProfileRepositoryPort sandboxBrowserProfileRepositoryPort,
            ObjectProvider<SandboxEgressPolicyRepositoryPort> sandboxEgressPolicyRepositoryPort,
            ObjectProvider<ObjectStoragePort> objectStoragePort,
            ObjectProvider<AgentRunRepositoryPort> agentRunRepositoryPort,
            ObjectProvider<CurrentUserPort> currentUserPort,
            ObjectProvider<KernelAuditLedgerService> auditLedgerService,
            ObjectProvider<SandboxRemoteRuntimePort> sandboxRemoteRuntimePort,
            ObjectProvider<SandboxRuntimeNodeRegistryPort> sandboxRuntimeNodeRegistryPort,
            ObjectProvider<SandboxRuntimeCapacityReservationPort> sandboxRuntimeCapacityReservationPort,
            ObjectProvider<Clock> clockProvider) {
        SandboxEgressPolicyRepositoryPort egressPolicyRepositoryPort =
                sandboxEgressPolicyRepositoryPort.getIfAvailable();
        if (egressPolicyRepositoryPort == null) {
            return KernelSandboxRuntimeService.builder()
                    .policyPort(sandboxPolicyPort)
                    .runtimePort(sandboxRuntimePort)
                    .artifactPort(sandboxArtifactPort)
                    .sessionRepositoryPort(sandboxSessionRepositoryPort)
                    .executionRepositoryPort(sandboxExecutionRepositoryPort)
                    .artifactQueryPort(sandboxArtifactPort)
                    .artifactScannerPort(sandboxArtifactScannerPort)
                    .artifactStoragePort(objectStoragePort.getIfAvailable())
                    .runtimeProfilePolicyRepositoryPort(sandboxRuntimeProfilePolicyRepositoryPort)
                    .runRepository(agentRunRepositoryPort.getIfAvailable())
                    .currentUserPort(currentUserPort.getIfAvailable())
                    .authRequired(true)
                    .auditLedger(auditLedgerService.getIfAvailable())
                    .clock(clockProvider.getIfAvailable(Clock::systemUTC))
                    .remoteRuntimePort(sandboxRemoteRuntimePort.getIfAvailable())
                    .runtimeNodeRegistryPort(sandboxRuntimeNodeRegistryPort.getIfAvailable())
                    .capacityReservationPort(sandboxRuntimeCapacityReservationPort.getIfAvailable())
                    .build();
        }
        return KernelSandboxRuntimeService.builder()
                .policyPort(sandboxPolicyPort)
                .runtimePort(sandboxRuntimePort)
                .artifactPort(sandboxArtifactPort)
                .sessionRepositoryPort(sandboxSessionRepositoryPort)
                .executionRepositoryPort(sandboxExecutionRepositoryPort)
                .artifactQueryPort(sandboxArtifactPort)
                .artifactScannerPort(sandboxArtifactScannerPort)
                .artifactStoragePort(objectStoragePort.getIfAvailable())
                .runtimeProfilePolicyRepositoryPort(sandboxRuntimeProfilePolicyRepositoryPort)
                .egressPolicyRepositoryPort(egressPolicyRepositoryPort)
                .browserProfileRepositoryPort(sandboxBrowserProfileRepositoryPort)
                .runRepository(agentRunRepositoryPort.getIfAvailable())
                .currentUserPort(currentUserPort.getIfAvailable())
                .auditLedger(auditLedgerService.getIfAvailable())
                .clock(clockProvider.getIfAvailable(Clock::systemUTC))
                .remoteRuntimePort(sandboxRemoteRuntimePort.getIfAvailable())
                .runtimeNodeRegistryPort(sandboxRuntimeNodeRegistryPort.getIfAvailable())
                .capacityReservationPort(sandboxRuntimeCapacityReservationPort.getIfAvailable())
                .build();
    }
}
