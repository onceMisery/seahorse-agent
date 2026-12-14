import { readFileSync } from "node:fs";
import { resolve } from "node:path";

import { describe, expect, it } from "vitest";

import {
  classifyEndpoint,
  readRuntimeRules
} from "../../scripts/lib/backend-endpoint-ownership.mjs";
import { backendEndpointManifest } from "./backendEndpointManifest";
import { backendEndpointOwnership } from "./backendEndpointOwnership";

const repoRoot = resolve(__dirname, "../../..");

function backendAdvancedFeatures() {
  const source = readFileSync(
    resolve(
      repoRoot,
      "seahorse-agent-adapter-web/src/main/java/com/miracle/ai/seahorse/agent/adapters/web/AdvancedFeature.java"
    ),
    "utf8"
  );
  const match = /public enum AdvancedFeature\s*\{([\s\S]*?)\}/.exec(source);
  if (!match) throw new Error("AdvancedFeature enum not found");
  return new Set(
    match[1]
      .split(",")
      .map((value) => value.trim())
      .filter(Boolean)
  );
}

describe("backend endpoint ownership manifest", () => {
  it("classifies every controller endpoint exactly once", () => {
    const manifestKeys = backendEndpointManifest.map((entry) => `${entry.method} ${entry.path}`);
    const ownershipKeys = backendEndpointOwnership.map((entry) => `${entry.method} ${entry.path}`);

    expect(new Set(ownershipKeys).size).toBe(ownershipKeys.length);
    expect([...ownershipKeys].sort()).toEqual([...manifestKeys].sort());
  });

  it("uses only backend AdvancedFeature enum values for gated endpoints", () => {
    const enumFeatures = backendAdvancedFeatures();
    for (const entry of backendEndpointOwnership) {
      if (entry.ownership === "feature" || entry.ownership === "quarantine") {
        expect(entry.features?.length ?? 0).toBeGreaterThan(0);
        for (const feature of entry.features ?? []) {
          expect(enumFeatures.has(feature)).toBe(true);
        }
      } else {
        expect(entry.features).toBeUndefined();
      }
    }
  });

  it("records the expected ownership for representative endpoints", () => {
    const byKey = new Map(
      backendEndpointOwnership.map((entry) => [`${entry.method} ${entry.path}`, entry])
    );

    expect(byKey.get("GET /api/features")?.ownership).toBe("public");
    expect(byKey.get("POST /internal/sandbox/runtime/sessions")?.ownership).toBe("public");
    expect(byKey.get("GET /api/billing/plans")?.ownership).toBe("quarantine");
    expect(byKey.get("GET /api/billing/plans")?.features).toEqual(["BILLING"]);
    expect(byKey.get("GET /api/cost-usage:aggregate")?.ownership).toBe("quarantine");
    expect(byKey.get("GET /api/cost-usage:aggregate")?.features).toEqual(["COST_ANALYTICS"]);
    expect(byKey.get("GET /api/tool-invocations")?.ownership).toBe("quarantine");
    expect(byKey.get("GET /api/tool-invocations")?.features).toEqual(["TOOL_CATALOG_MANAGEMENT"]);
    expect(byKey.get("POST /api/agents/{}/runs")?.ownership).toBe("feature");
    expect(byKey.get("POST /api/agents/{}/runs")?.features).toContain("AGENT_RUN_MANAGEMENT");
    expect(byKey.get("POST /api/admin/sandbox/runtime/registrations/{}/drain")?.features).toEqual([
      "SANDBOX"
    ]);
    expect(byKey.get("GET /rag/v3/chat")?.ownership).toBe("core");
    expect(byKey.get("POST /memories/conflicts/interactive-resolve")?.ownership).toBe("core");
  });

  it("fails closed for new controller endpoints that are not explicitly classified", () => {
    const rules = readRuntimeRules(repoRoot);
    const policy = {
      coreEndpoints: ["GET /core-allowlisted"],
      featureOverrides: {}
    };

    expect(
      classifyEndpoint({ method: "GET", path: "/api/new-domain/export" }, rules, policy)
    ).toMatchObject({ ownership: "unclassified" });
    expect(
      classifyEndpoint({ method: "GET", path: "/core-allowlisted" }, rules, policy)
    ).toMatchObject({ ownership: "core" });
    expect(
      classifyEndpoint(
        { method: "GET", path: "/api/new-domain/export", features: ["BILLING"] },
        rules,
        policy
      )
    ).toMatchObject({ ownership: "feature", features: ["BILLING"] });
  });
});
