/*
 * Shared Spring MVC controller scanner for the frontend backend-contract scripts.
 *
 * Extracts `METHOD /normalized/path` endpoints from backend controller sources,
 * resolves string constants (including concatenations such as `BASE_PATH + "/x"`),
 * and collects direct `advancedFeatureGate.requireEnabled(AdvancedFeature.X)` calls
 * inside each mapped method body.
 */

import { existsSync, readFileSync, readdirSync } from "node:fs";
import { join, sep } from "node:path";

export const CONTROLLER_ROOT_CANDIDATES = [
  ["seahorse-agent-adapter-web", "src", "main", "java"],
  ["seahorse-agent-adapter-agent-agentscope", "src", "main", "java"]
];

const METHOD_OF_ANNOTATION = {
  GetMapping: "GET",
  PostMapping: "POST",
  PutMapping: "PUT",
  DeleteMapping: "DELETE",
  PatchMapping: "PATCH"
};

/** Matches `@RequestMapping` and the shorthand variants, with an optional package prefix. */
const ANNOTATION_PATTERN =
  /@(?:[A-Za-z_$][\w$.]*\.)?(RequestMapping|GetMapping|PostMapping|PutMapping|DeleteMapping|PatchMapping)/g;

/** Collects `String NAME = expr;` declarations whose expression is literal/identifier concatenation. */
function collectStringConstants(source) {
  const raw = new Map();
  const pattern = /(?:static\s+final|final\s+static)\s+String\s+([A-Za-z_$][\w$]*)\s*=\s*([^;]+);/g;
  for (const match of source.matchAll(pattern)) {
    raw.set(match[1], match[2].trim());
  }

  const resolved = new Map();
  let changed = true;
  while (changed) {
    changed = false;
    for (const [name, expression] of raw) {
      if (resolved.has(name)) continue;
      const value = resolveExpression(expression, resolved, new Set([name]));
      if (value !== null) {
        resolved.set(name, value);
        changed = true;
      }
    }
  }
  return resolved;
}

function resolveExpression(expression, constants, visiting) {
  const tokenPattern = /"[^"]*"|[A-Za-z_$][\w$]*|\+|\./g;
  let output = "";
  let cursor = 0;
  let sawToken = false;
  for (const match of expression.matchAll(tokenPattern)) {
    const gap = expression.slice(cursor, match.index);
    if (gap.trim().length > 0) return null;
    cursor = match.index + match[0].length;
    const token = match[0];
    if (token === "+" || token === ".") continue;
    sawToken = true;
    if (token.startsWith('"')) {
      output += token.slice(1, -1);
      continue;
    }
    if (visiting.has(token) || !constants.has(token)) return null;
    output += constants.get(token);
  }
  if (expression.slice(cursor).trim().length > 0) return null;
  return sawToken || expression.trim() === '""' ? output : null;
}

function readBalancedArgs(source, openIndex) {
  let depth = 0;
  let inString = false;
  for (let i = openIndex; i < source.length; i += 1) {
    const char = source[i];
    if (inString) {
      if (char === "\\") i += 1;
      else if (char === '"') inString = false;
      continue;
    }
    if (char === '"') inString = true;
    else if (char === "(") depth += 1;
    else if (char === ")") {
      depth -= 1;
      if (depth === 0) return { args: source.slice(openIndex + 1, i), endIndex: i };
    }
  }
  return null;
}

function readBalancedBraces(source, openIndex) {
  let depth = 0;
  let state = "code";
  for (let i = openIndex; i < source.length; i += 1) {
    const char = source[i];
    const next = source[i + 1];
    if (state === "line-comment") {
      if (char === "\n") state = "code";
      continue;
    }
    if (state === "block-comment") {
      if (char === "*" && next === "/") {
        state = "code";
        i += 1;
      }
      continue;
    }
    if (state === "string") {
      if (char === "\\") i += 1;
      else if (char === '"') state = "code";
      continue;
    }
    if (state === "char") {
      if (char === "\\") i += 1;
      else if (char === "'") state = "code";
      continue;
    }
    if (char === "/" && next === "/") {
      state = "line-comment";
      i += 1;
      continue;
    }
    if (char === "/" && next === "*") {
      state = "block-comment";
      i += 1;
      continue;
    }
    if (char === '"') {
      state = "string";
      continue;
    }
    if (char === "'") {
      state = "char";
      continue;
    }
    if (char === "{") depth += 1;
    else if (char === "}") {
      depth -= 1;
      if (depth === 0) return source.slice(openIndex + 1, i);
    }
  }
  return null;
}

function splitArgs(args) {
  const parts = [];
  let depth = 0;
  let inString = false;
  let current = "";
  for (let i = 0; i < args.length; i += 1) {
    const char = args[i];
    if (inString) {
      current += char;
      if (char === "\\") {
        current += args[i + 1] ?? "";
        i += 1;
      } else if (char === '"') {
        inString = false;
      }
      continue;
    }
    if (char === '"') {
      inString = true;
      current += char;
      continue;
    }
    if (char === "(" || char === "{" || char === "[") depth += 1;
    else if (char === ")" || char === "}" || char === "]") depth -= 1;
    if (char === "," && depth === 0) {
      parts.push(current);
      current = "";
    } else {
      current += char;
    }
  }
  if (current.trim()) parts.push(current);
  return parts.map((part) => part.trim()).filter(Boolean);
}

function extractPaths(argsText, constants) {
  const parts = splitArgs(argsText);
  for (const part of parts) {
    const named = part.match(/^(?:value|path)\s*=\s*([\s\S]+)$/);
    const expression = named ? named[1].trim() : part;
    if (!named && /^[A-Za-z_$][\w$]*\s*=/.test(expression)) continue;

    if (expression.startsWith("{")) {
      const literals = [...expression.matchAll(/"([^"]*)"/g)].map((m) => m[1]);
      return literals
        .map((literal) => resolveLiteral(literal, constants))
        .filter((value) => value !== null);
    }

    const literal = expression.match(/^"([^"]*)"$/);
    if (literal) {
      const resolved = resolveLiteral(literal[1], constants);
      return resolved === null ? [] : [resolved];
    }

    const constant = expression.match(/^([A-Za-z_$][\w$]*)$/);
    if (constant) {
      return constants.has(constant[1]) ? [constants.get(constant[1])] : [];
    }

    if (!expression) return [""];
  }
  return [""];
}

function resolveLiteral(literal, constants) {
  if (constants.has(literal)) return constants.get(literal);
  if (!literal.includes("${")) return literal;
  const resolved = literal.replace(/\$\{[^:{}]*:([^{}]*)\}/g, "$1");
  return resolved.includes("${") ? null : resolved;
}

function extractMethods(argsText) {
  const methods = [];
  const pattern = /RequestMethod\.([A-Z]+)/g;
  for (const match of argsText.matchAll(pattern)) methods.push(match[1]);
  if (methods.length === 0) {
    const methodAttr = argsText.match(/method\s*=\s*([A-Za-z_$][\w$]*)/);
    if (methodAttr) return [methodAttr[1].toUpperCase()];
  }
  return methods;
}

function joinPath(prefix, suffix) {
  const normalizedPrefix = prefix.startsWith("/") ? prefix : `/${prefix}`;
  if (!suffix) return normalizedPrefix.replace(/\/{2,}/g, "/");
  const normalizedSuffix = suffix.startsWith("/") ? suffix : `/${suffix}`;
  return `${normalizedPrefix}${normalizedSuffix}`.replace(/\/{2,}/g, "/");
}

export function normalizePathVariables(path) {
  return path.replace(/\{[^{}]*\}/g, "{}");
}

function scanAnnotations(source, onAnnotation) {
  for (const match of source.matchAll(ANNOTATION_PATTERN)) {
    let cursor = match.index + match[0].length;
    while (cursor < source.length && /\s/.test(source[cursor])) cursor += 1;
    if (source[cursor] === "(") {
      const balanced = readBalancedArgs(source, cursor);
      if (balanced) onAnnotation(match[1], balanced.args, balanced.endIndex + 1);
    } else {
      onAnnotation(match[1], "", cursor);
    }
  }
}

function extractMethodGateFeatures(body, startIndex) {
  const braceIndex = body.indexOf("{", startIndex);
  if (braceIndex < 0) return [];
  const methodBody = readBalancedBraces(body, braceIndex);
  if (!methodBody) return [];
  const features = [];
  const pattern = /requireEnabled\(\s*AdvancedFeature\.([A-Z_]+)\s*\)/g;
  for (const match of methodBody.matchAll(pattern)) features.push(match[1]);
  return [...new Set(features)].sort();
}

/**
 * Parses a controller source into normalized endpoints.
 * Returns `{ endpoints, diagnostics }`.
 */
export function parseController(file, source) {
  const diagnostics = [];
  if (!/@(RestController|Controller)\b/.test(source)) return { endpoints: [], diagnostics };

  const constants = collectStringConstants(source);
  const classBodyIndex = source.search(/\b(?:public\s+|final\s+|abstract\s+)*class\s+\w+/);
  const classHeader = classBodyIndex >= 0 ? source.slice(0, classBodyIndex) : source;
  const body = classBodyIndex >= 0 ? source.slice(classBodyIndex) : "";

  const classPrefixes = [""];
  scanAnnotations(classHeader, (annotation, args) => {
    if (annotation !== "RequestMapping") return;
    const paths = extractPaths(args, constants);
    if (paths.length > 0 && paths[0] !== "") classPrefixes.length = 0;
    for (const path of paths) if (path) classPrefixes.push(path);
  });

  const endpoints = [];
  scanAnnotations(body, (annotation, args, annotationEndIndex) => {
    let methods;
    if (annotation === "RequestMapping") {
      methods = extractMethods(args);
      if (methods.length === 0) {
        diagnostics.push(`${file}: @RequestMapping without method`);
        return;
      }
    } else {
      methods = [METHOD_OF_ANNOTATION[annotation]];
    }

    const suffixes = extractPaths(args, constants);
    if (suffixes.length === 0) {
      diagnostics.push(`${file}: @${annotation} with an unresolvable path`);
      return;
    }
    const features = extractMethodGateFeatures(body, annotationEndIndex);
    for (const method of methods) {
      if (!["GET", "POST", "PUT", "DELETE", "PATCH"].includes(method)) {
        diagnostics.push(`${file}: @${annotation} with method ${method}`);
        continue;
      }
      for (const prefix of classPrefixes) {
        for (const suffix of suffixes) {
          endpoints.push({
            method,
            path: normalizePathVariables(joinPath(prefix, suffix)),
            file,
            features
          });
        }
      }
    }
  });
  return { endpoints, diagnostics };
}

export function listControllerFiles(root) {
  if (!existsSync(root)) return [];
  const files = [];
  const walk = (dir) => {
    for (const entry of readdirSync(dir, { withFileTypes: true })) {
      const full = join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (entry.isFile() && entry.name.endsWith("Controller.java")) files.push(full);
    }
  };
  walk(root);
  return files;
}

/** Scans all backend controller roots. Returns `{ endpoints, diagnostics }`. */
export function scanBackendEndpoints(repoRoot) {
  const endpointsByKey = new Map();
  const diagnosticsSet = new Set();
  for (const segments of CONTROLLER_ROOT_CANDIDATES) {
    const root = join(repoRoot, ...segments);
    for (const file of listControllerFiles(root)) {
      const relative = file.split(`${sep}`).join("/");
      const { endpoints, diagnostics } = parseController(relative, readFileSync(file, "utf8"));
      diagnostics.forEach((diagnostic) => diagnosticsSet.add(diagnostic));
      for (const endpoint of endpoints) {
        endpointsByKey.set(`${endpoint.method} ${endpoint.path}`, endpoint);
      }
    }
  }
  return {
    endpoints: [...endpointsByKey.values()].sort((a, b) =>
      a.method === b.method ? a.path.localeCompare(b.path) : a.method.localeCompare(b.method)
    ),
    diagnostics: [...diagnosticsSet]
  };
}
