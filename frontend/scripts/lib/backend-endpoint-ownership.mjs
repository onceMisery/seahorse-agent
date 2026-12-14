/*
 * Classifies every backend controller endpoint into a runtime ownership bucket:
 *
 *  - public      : excluded from Sa-Token / tenant interceptors (auth, features, readiness, sandbox transport)
 *  - feature     : controller method calls advancedFeatureGate.requireEnabled(...) (or a policy override)
 *  - quarantine  : covered by FeatureQuarantineInterceptor path prefix/pattern rules
 *  - core        : explicitly allowlisted in backend-endpoint-ownership-policy.mjs
 *
 * Anything else is `unclassified` and fails the check so a new controller endpoint
 * cannot silently bypass feature governance.
 */

import { readFileSync } from "node:fs";
import { join } from "node:path";

const QUARANTINE_INTERCEPTOR =
  "seahorse-agent-adapter-web/src/main/java/com/miracle/ai/seahorse/agent/adapters/web/FeatureQuarantineInterceptor.java";
const SECURITY_CONFIG =
  "seahorse-agent-adapter-web/src/main/java/com/miracle/ai/seahorse/agent/adapters/web/SeahorseSecurityWebMvcConfiguration.java";
const ADVANCED_FEATURE_ENUM =
  "seahorse-agent-adapter-web/src/main/java/com/miracle/ai/seahorse/agent/adapters/web/AdvancedFeature.java";

function decodeJavaString(literal) {
  return literal
    .replace(/\\\\/g, "\\")
    .replace(/\\"/g, '"')
    .replace(/\\t/g, "\t")
    .replace(/\\n/g, "\n");
}

function stringsIn(block) {
  return [...block.matchAll(/"((?:[^"\\]|\\.)*)"/g)].map((match) => decodeJavaString(match[1]));
}

function parseSetOf(source, constantName, diagnostics, file) {
  const match = new RegExp(`${constantName}\\s*=\\s*Set\\.of\\(([\\s\\S]*?)\\);`).exec(source);
  if (!match) {
    diagnostics.push(`${file}: missing ${constantName}`);
    return [];
  }
  return stringsIn(match[1]);
}

export function readRuntimeRules(repoRoot) {
  const diagnostics = [];
  const securitySource = readFileSync(join(repoRoot, SECURITY_CONFIG), "utf8");
  const publicExact = new Set(parseSetOf(securitySource, "PUBLIC_EXACT_PATHS", diagnostics, SECURITY_CONFIG));
  const publicPrefixes = new Set(parseSetOf(securitySource, "PUBLIC_PATH_PREFIXES", diagnostics, SECURITY_CONFIG));
  for (const match of securitySource.matchAll(/\.excludePathPatterns\(([\s\S]*?)\)/g)) {
    for (const pattern of stringsIn(match[1])) {
      if (pattern.endsWith("/**")) {
        const base = pattern.slice(0, -3);
        if (base) {
          publicExact.add(base);
          publicPrefixes.add(`${base}/`);
        }
      } else {
        publicExact.add(pattern);
      }
    }
  }

  const interceptorSource = readFileSync(join(repoRoot, QUARANTINE_INTERCEPTOR), "utf8");
  const exemptBlock = /CORE_EXEMPT_PREFIXES\s*=\s*List\.of\(([\s\S]*?)\);/.exec(interceptorSource);
  if (!exemptBlock) diagnostics.push(`${QUARANTINE_INTERCEPTOR}: missing CORE_EXEMPT_PREFIXES`);
  const exemptPrefixes = exemptBlock ? stringsIn(exemptBlock[1]) : [];
  const prefixRules = [];
  for (const match of interceptorSource.matchAll(
    /prefixes\.put\(\s*"([^"]+)"\s*,\s*AdvancedFeature\.([A-Z_]+)\s*\)\s*;/g
  )) {
    prefixRules.push({ prefix: match[1], feature: match[2] });
  }
  if (prefixRules.length === 0) {
    diagnostics.push(`${QUARANTINE_INTERCEPTOR}: no quarantined prefixes parsed`);
  }
  const patternRules = [];
  for (const match of interceptorSource.matchAll(
    /new PathRule\(\s*Pattern\.compile\("((?:[^"\\]|\\.)*)"\)\s*,\s*AdvancedFeature\.([A-Z_]+)\s*\)/g
  )) {
    patternRules.push({ regex: new RegExp(decodeJavaString(match[1])), feature: match[2] });
  }

  const enumSource = readFileSync(join(repoRoot, ADVANCED_FEATURE_ENUM), "utf8");
  const enumMatch = /public enum AdvancedFeature\s*\{([\s\S]*?)\}/.exec(enumSource);
  if (!enumMatch) diagnostics.push(`${ADVANCED_FEATURE_ENUM}: enum not parsed`);
  const advancedFeatures = enumMatch
    ? enumMatch[1]
        .split(",")
        .map((value) => value.trim())
        .filter(Boolean)
    : [];

  return {
    publicExact,
    publicPrefixes,
    exemptPrefixes,
    prefixRules,
    patternRules,
    advancedFeatures,
    diagnostics
  };
}

function matchesSegment(path, prefix) {
  return path === prefix || path.startsWith(`${prefix}/`) || path.startsWith(`${prefix}:`);
}

export function isPublicPath(path, rules) {
  if (rules.publicExact.has(path)) return true;
  for (const prefix of rules.publicPrefixes) {
    if (path.startsWith(prefix)) return true;
  }
  return false;
}

export function matchQuarantineFeature(path, rules) {
  for (const exempt of rules.exemptPrefixes) {
    if (matchesSegment(path, exempt)) return null;
  }
  for (const rule of rules.prefixRules) {
    if (matchesSegment(path, rule.prefix)) return rule.feature;
  }
  for (const rule of rules.patternRules) {
    if (rule.regex.test(path)) return rule.feature;
  }
  return null;
}

const keyOf = (endpoint) => `${endpoint.method} ${endpoint.path}`;

/**
 * @returns {{ method: string, path: string, ownership: string, features?: string[] }}
 */
export function classifyEndpoint(endpoint, rules, policy) {
  if (isPublicPath(endpoint.path, rules)) {
    return { method: endpoint.method, path: endpoint.path, ownership: "public" };
  }

  const key = keyOf(endpoint);
  const overrideFeatures = policy.featureOverrides?.[key] ?? [];
  const directFeatures = [...new Set([...(endpoint.features ?? []), ...overrideFeatures])].sort();
  const quarantineFeature = matchQuarantineFeature(endpoint.path, rules);

  if (directFeatures.length > 0) {
    const features = [...new Set(quarantineFeature ? [...directFeatures, quarantineFeature] : directFeatures)].sort();
    return { method: endpoint.method, path: endpoint.path, ownership: "feature", features };
  }
  if (quarantineFeature) {
    return { method: endpoint.method, path: endpoint.path, ownership: "quarantine", features: [quarantineFeature] };
  }
  if (policy.coreEndpoints?.includes(key)) {
    return { method: endpoint.method, path: endpoint.path, ownership: "core" };
  }
  return { method: endpoint.method, path: endpoint.path, ownership: "unclassified" };
}

export function classifyEndpoints(endpoints, rules, policy) {
  return endpoints.map((endpoint) => classifyEndpoint(endpoint, rules, policy));
}

export function findStalePolicyEntries(endpoints, rules, policy) {
  const known = new Set(
    endpoints.flatMap((endpoint) => {
      const keys = [keyOf(endpoint)];
      return keys;
    })
  );
  const stale = [];
  for (const key of policy.coreEndpoints ?? []) {
    if (!known.has(key)) stale.push(`coreEndpoints: ${key}`);
  }
  for (const key of Object.keys(policy.featureOverrides ?? {})) {
    if (!known.has(key)) stale.push(`featureOverrides: ${key}`);
  }
  for (const overrideKey of Object.keys(policy.featureOverrides ?? {})) {
    const features = policy.featureOverrides[overrideKey];
    for (const feature of features) {
      if (!rules.advancedFeatures.includes(feature)) {
        stale.push(`featureOverrides: ${overrideKey} references unknown AdvancedFeature ${feature}`);
      }
    }
  }
  return stale;
}

export { keyOf };
