/*
 * Generates `src/services/backendEndpointManifest.ts` from the backend Spring MVC
 * controllers, so the frontend contract baseline stops drifting from the server.
 *
 * The manifest is consumed by `serviceEndpointCoverage.test.ts` and
 * `frontendCapabilityContracts.test.ts`. Keeping it hand-copied meant the tests
 * could only ever compare the frontend against a stale snapshot of the backend.
 *
 * Usage: node scripts/generate-backend-endpoint-manifest.mjs [--check]
 *   --check  exit non-zero when the generated manifest differs from the file on disk
 */

import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

import { scanBackendEndpoints } from "./lib/backend-endpoint-scanner.mjs";

const here = resolve(fileURLToPath(new URL(".", import.meta.url)));
const frontendRoot = resolve(here, "..");
const repoRoot = resolve(frontendRoot, "..");
const OUTPUT_FILE = join(frontendRoot, "src", "services", "backendEndpointManifest.ts");

function renderManifest(endpoints) {
  const body = endpoints
    .map((endpoint) =>
      [
        "  {",
        `    "method": ${JSON.stringify(endpoint.method)},`,
        `    "path": ${JSON.stringify(endpoint.path)}`,
        "  }"
      ].join("\n")
    )
    .join(",\n");
  return `export const backendEndpointManifest = [\n${body}\n] as const;\n`;
}

const { endpoints, diagnostics } = scanBackendEndpoints(repoRoot);
const generated = renderManifest(endpoints);

if (diagnostics.length > 0) {
  console.warn("[endpoint-manifest] annotations that could not be parsed:");
  for (const diagnostic of diagnostics) console.warn(`  - ${diagnostic}`);
}

const checkOnly = process.argv.includes("--check");
const current = existsSync(OUTPUT_FILE) ? readFileSync(OUTPUT_FILE, "utf8") : null;

if (checkOnly) {
  if (current === generated) {
    console.log(`[endpoint-manifest] up to date (${endpoints.length} endpoints)`);
    process.exit(0);
  }
  console.error(
    `[endpoint-manifest] stale: generated ${endpoints.length} endpoints, file on disk differs. ` +
      "Run `npm run gen:endpoints`."
  );
  process.exit(1);
}

if (current === generated) {
  console.log(`[endpoint-manifest] unchanged (${endpoints.length} endpoints)`);
} else {
  writeFileSync(OUTPUT_FILE, generated, "utf8");
  const before = current ? (current.match(/"method"/g) ?? []).length : 0;
  console.log(
    `[endpoint-manifest] wrote ${endpoints.length} endpoints (was ${before}) -> ${OUTPUT_FILE}`
  );
}
