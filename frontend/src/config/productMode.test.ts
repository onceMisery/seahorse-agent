import { readFileSync } from "node:fs";
import { resolve } from "node:path";

import { describe, expect, it } from "vitest";

import { ADVANCED_ADMIN_FEATURES, resolveProductMode } from "./productMode";

const repoRoot = resolve(__dirname, "../../..");

function readRepoSource(relativePath: string) {
  return readFileSync(resolve(repoRoot, relativePath), "utf8").replace(/\r\n/g, "\n");
}

function readFrontendSource(relativePath: string) {
  return readFileSync(resolve(__dirname, "..", relativePath), "utf8").replace(/\r\n/g, "\n");
}

describe("product mode resolution", () => {
  it("accepts supported values and defaults only when unset", () => {
    expect(resolveProductMode(undefined)).toBe("demo");
    expect(resolveProductMode("")).toBe("demo");
    expect(resolveProductMode(" demo ")).toBe("demo");
    expect(resolveProductMode("enterprise")).toBe("enterprise");
    expect(resolveProductMode("enterprise-platform")).toBe("enterprise");
    expect(resolveProductMode("RAG")).toBe("rag");
  });

  it("fails fast on unknown product mode values like the backend", () => {
    expect(() => resolveProductMode("invalid-mode")).toThrowError(/VITE_SEAHORSE_PRODUCT_MODE/);
  });
});

describe("advanced admin feature contract", () => {
  it("covers every backend AdvancedFeature enum value without unknown keys", () => {
    const enumSource = readRepoSource(
      "seahorse-agent-adapter-web/src/main/java/com/miracle/ai/seahorse/agent/adapters/web/AdvancedFeature.java"
    );
    const enumMatch = /public enum AdvancedFeature\s*\{([\s\S]*?)\}/.exec(enumSource);
    expect(enumMatch).not.toBeNull();
    const backendFeatures = enumMatch![1]
      .split(",")
      .map((value) => value.trim())
      .filter(Boolean);

    const frontendFeatures = Object.values(ADVANCED_ADMIN_FEATURES);
    expect(new Set(frontendFeatures)).toEqual(new Set(backendFeatures));
  });

  it("keeps admin routes and menu entries on backend-aligned feature keys", () => {
    const routerSource = readFrontendSource("router.tsx");
    const adminLayoutSource = readFrontendSource("pages/admin/AdminLayout.tsx");

    expect(routerSource).toContain(
      'path: "run-experiments", element: withFeature(ADVANCED_ADMIN_FEATURES.RUN_EXPERIMENT, "对话实验", <RunExperimentPage />)'
    );
    expect(routerSource).toContain(
      'path: "plugins", element: withFeature(ADVANCED_ADMIN_FEATURES.PLUGIN, "插件管理", <PluginManagementPage />)'
    );
    expect(routerSource).toContain(
      'path: "users", element: withFeature(ADVANCED_ADMIN_FEATURES.USER_MANAGEMENT, "用户管理", <UserListPage />)'
    );
    expect(routerSource).toContain(
      'path: "billing", element: withFeature(ADVANCED_ADMIN_FEATURES.BILLING, "计费管理", <BillingPage />)'
    );
    expect(routerSource).toContain(
      'path: "audit-logs", element: withFeature(ADVANCED_ADMIN_FEATURES.AUDIT_LOG, "审计日志", <AuditLogPage />)'
    );
    expect(routerSource).toContain(
      'path: "tenants", element: withFeature(ADVANCED_ADMIN_FEATURES.TENANT_MANAGEMENT, "租户管理", <TenantListPage />)'
    );
    expect(routerSource).toContain(
      'path: "marketplace-review", element: withFeature(ADVANCED_ADMIN_FEATURES.MARKETPLACE_REVIEW, "市场审核", <MarketplaceReviewPage />)'
    );

    expect(adminLayoutSource).toContain(
      'path: "/admin/run-experiments", feature: "RUN_EXPERIMENT", label: "对话实验"'
    );
    expect(adminLayoutSource).toContain('path: "/admin/plugins", feature: "PLUGIN", label: "插件管理"');
    expect(adminLayoutSource).toContain('path: "/admin/users", feature: "USER_MANAGEMENT", label: "用户管理"');
    expect(adminLayoutSource).toContain('path: "/admin/billing", feature: "BILLING", label: "计费管理"');
    expect(adminLayoutSource).toContain(
      'path: "/admin/audit-logs", feature: "AUDIT_LOG", label: "运营审计"'
    );
  });

  it("uses dedicated feature gates for plugin management and MCP servers", () => {
    const pluginPageSource = readFrontendSource("pages/admin/plugins/PluginManagementPage.tsx");
    const toolCatalogSource = readFrontendSource("pages/admin/tools/ToolCatalogPage.tsx");

    expect(pluginPageSource).toContain("getAdvancedFeatureState(ADVANCED_ADMIN_FEATURES.PLUGIN)");
    expect(pluginPageSource).not.toContain("getAdvancedFeatureState(ADVANCED_ADMIN_FEATURES.MCP_TOOL)");
    expect(toolCatalogSource).toContain("getAdvancedFeatureState(ADVANCED_ADMIN_FEATURES.MCP_TOOL)");
  });
});
