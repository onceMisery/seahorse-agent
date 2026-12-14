import { readFileSync } from "node:fs";
import { resolve } from "node:path";

import { describe, expect, it } from "vitest";

const srcRoot = resolve(__dirname, "../../..");

function readSource(path: string) {
  return readFileSync(resolve(srcRoot, path), "utf8").replace(/\r\n/g, "\n");
}

describe("Run Profile admin route", () => {
  it("registers the run profile and run experiment admin routes behind agent run and experiment features", () => {
    const routerSource = readSource("router.tsx");
    const adminLayoutSource = readSource("pages/admin/AdminLayout.tsx");

    expect(routerSource).toContain(
      'const RunProfilePage = lazy(() =>\n  import("@/pages/admin/run-profiles/RunProfilePage").then((m) => ({ default: m.RunProfilePage }))\n);'
    );
    expect(routerSource).toContain(
      'const RunExperimentPage = lazy(() =>\n  import("@/pages/admin/run-profiles/RunExperimentPage").then((m) => ({ default: m.RunExperimentPage }))\n);'
    );
    expect(routerSource).toContain(
      'path: "run-profiles", element: withFeature(ADVANCED_ADMIN_FEATURES.AGENT_RUN_MANAGEMENT, "运行方案", <RunProfilePage />)'
    );
    expect(routerSource).toContain(
      'path: "run-experiments", element: withFeature(ADVANCED_ADMIN_FEATURES.RUN_EXPERIMENT, "对话实验", <RunExperimentPage />)'
    );
    expect(adminLayoutSource).toContain(
      'path: "/admin/run-profiles", feature: "AGENT_RUN_MANAGEMENT", label: "运行方案"'
    );
    expect(adminLayoutSource).toContain(
      'path: "/admin/run-experiments", feature: "RUN_EXPERIMENT", label: "对话实验"'
    );
    expect(adminLayoutSource).toContain('"run-profiles": "运行方案"');
    expect(adminLayoutSource).toContain('"run-experiments": "对话实验"');
  });
});
