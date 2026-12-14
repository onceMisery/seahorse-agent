export type BackendEndpointOwnershipKind =
  | "public"
  | "core"
  | "feature"
  | "quarantine"
  | "unclassified";

export interface BackendEndpointInput {
  method: string;
  path: string;
  features?: string[];
}

export interface BackendEndpointOwnershipRules {
  publicExact: Set<string>;
  publicPrefixes: Set<string>;
  exemptPrefixes: string[];
  prefixRules: { prefix: string; feature: string }[];
  patternRules: { regex: RegExp; feature: string }[];
  advancedFeatures: string[];
  diagnostics: string[];
}

export interface BackendEndpointOwnershipPolicy {
  coreEndpoints?: readonly string[];
  featureOverrides?: Record<string, readonly string[]>;
}

export interface BackendEndpointClassification {
  method: string;
  path: string;
  ownership: BackendEndpointOwnershipKind;
  features?: string[];
}

export function readRuntimeRules(repoRoot: string): BackendEndpointOwnershipRules;

export function classifyEndpoint(
  endpoint: BackendEndpointInput,
  rules: BackendEndpointOwnershipRules,
  policy: BackendEndpointOwnershipPolicy
): BackendEndpointClassification;

export function classifyEndpoints(
  endpoints: BackendEndpointInput[],
  rules: BackendEndpointOwnershipRules,
  policy: BackendEndpointOwnershipPolicy
): BackendEndpointClassification[];
