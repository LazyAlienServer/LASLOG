import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import ts from 'typescript';
import SwaggerParser from '@apidevtools/swagger-parser';
import openapiTS, { astToString } from 'openapi-typescript';

const api = new URL('../../specs/api/', import.meta.url);
const methods = new Set(['get', 'put', 'post', 'delete', 'options', 'head', 'patch', 'trace']);
const placeholders = /\{([^{}]+)\}/g;
const normalize = path => path.replaceAll(placeholders, '{}');
// No other non-JSON transports are included in this typed contract.
const avatarTransfers = new Map([
  ['GET /api/v1/me/profile/avatar', 'binary-download'],
  ['PUT /api/v1/me/profile/avatar', 'binary-upload'],
  ['GET /api/v1/me/profile/thumbnail', 'binary-download'],
  ['GET /api/v1/profiles/{principalId}/avatar', 'binary-download'],
  ['GET /api/v1/profiles/{principalId}/thumbnail', 'binary-download'],
  ['GET /api/v1/polls/{pollId}/ballots/named/people/{principalId}/avatar', 'binary-download'],
  ['GET /api/v1/works/{workId}/people/{principalId}/avatar', 'binary-download'],
]);

function concretePaths(path) {
  // The only constrained Spring templates are the two project assignment families.
  const value = '{family:role-assignments|administrator-assignments}';
  if (path.includes(value)) {
    return ['role-assignments', 'administrator-assignments'].map(family => path.replace(value, family));
  }
  if (/\{[^}]*:/.test(path)) throw new Error(`Unreviewed Spring path constraint: ${path}`);
  return [path];
}

function checkReferenceScope(document) {
  const pending = [document];
  for (let value; pending.length;) {
    value = pending.pop();
    if (!value || typeof value !== 'object') continue;
    if ('$ref' in value && (typeof value.$ref !== 'string' || !value.$ref.startsWith('#/'))) {
      throw new Error(`Only document-local JSON Pointer references are supported: ${value.$ref}`);
    }
    pending.push(...Object.values(value));
  }
}

function checkCoverage(spec, index) {
  const eligible = new Map();
  const uncovered = new Set();
  for (const route of [...index.routes, ...index.protocolRoutes]) {
    if (!route.typedEligible && avatarTransfers.get(`${route.method} ${route.path}`) !== route.transport) continue;
    for (const path of concretePaths(route.path)) {
      const label = `${route.method} ${path}`;
      const key = `${route.method} ${normalize(path)}`;
      if (eligible.has(key)) throw new Error(`Ambiguous route index key: ${label}`);
      const source = route.line == null ? route.source : `${route.source}#L${route.line}`;
      eligible.set(key, { label, source });
      uncovered.add(label);
    }
  }
  const operationIds = new Set();
  let operations = 0;
  for (const [path, item] of Object.entries(spec.paths ?? {})) {
    const names = [...path.matchAll(placeholders)].map(match => match[1]);
    if (new Set(names).size !== names.length || names.some(name => !/^[\w-]+$/.test(name))) {
      throw new Error(`Invalid OpenAPI path template: ${path}`);
    }
    for (const [method, op] of Object.entries(item)) {
      if (!methods.has(method)) continue;
      const label = `${method.toUpperCase()} ${path}`;
      const route = eligible.get(`${method.toUpperCase()} ${normalize(path)}`);
      if (!route) throw new Error(`Operation is not an eligible browser JSON or private avatar route: ${label}`);
      if (!uncovered.delete(route.label)) throw new Error(`Duplicate normalized operation: ${label}`);
      if (op['x-source'] !== route.source) {
        throw new Error(`Stale x-source for ${label}: expected ${route.source}`);
      }
      if (typeof op.operationId !== 'string' || !op.operationId || operationIds.has(op.operationId)) {
        throw new Error(`Missing or duplicate operationId: ${label}`);
      }
      operationIds.add(op.operationId);
      const pathParams = new Map();
      for (const parameters of [item.parameters, op.parameters]) {
        const seen = new Set();
        for (const parameter of parameters ?? []) {
          if (parameter.in !== 'path') continue;
          if (seen.has(parameter.name)) throw new Error(`Repeated path parameter ${parameter.name}: ${label}`);
          seen.add(parameter.name);
          pathParams.set(parameter.name, parameter);
        }
      }
      if (pathParams.size !== names.length || names.some(name => pathParams.get(name)?.required !== true)) {
        throw new Error(`Path parameters do not match the required template variables: ${label}`);
      }
      if (op.callbacks) throw new Error(`Callback operations are outside the static browser contract: ${label}`);
      operations++;
    }
  }
  if (uncovered.size) {
    throw new Error(`Missing ${uncovered.size} eligible browser JSON operations:\n${[...uncovered].sort().join('\n')}`);
  }
  console.log(JSON.stringify({
    indexedRoutes: index.counts.total,
    typedEligibleMappings: index.counts.typedEligible,
    typedEligibleOperationKeys: eligible.size,
    openapiOperations: operations,
    uncoveredOperationKeys: uncovered.size,
  }));
}

async function checkBrowser(declarations) {
  const directory = await mkdtemp(resolve(tmpdir(), 'laslog-openapi-'));
  try {
    const generated = resolve(directory, 'openapi.d.ts');
    await writeFile(generated, declarations);
    const source = fileURLToPath(new URL('./browser.ts', import.meta.url));
    const program = ts.createProgram([source], {
      strict: true, noUncheckedIndexedAccess: true, noEmit: true, types: [],
      target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.Preserve,
      paths: { 'laslog-openapi': [generated] },
    });
    const diagnostics = ts.getPreEmitDiagnostics(program);
    if (diagnostics.length) throw new Error(ts.formatDiagnostics(diagnostics, {
      getCanonicalFileName: name => name,
      getCurrentDirectory: process.cwd,
      getNewLine: () => '\n',
    }));
    console.log('Browser projections and invitation inputs match the generated API types');
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
}

async function main() {
  const output = process.argv[2];
  if (process.argv.length > 3 || (output && output !== '--check-browser' && !output.endsWith('.d.ts'))) {
    throw new Error('Usage: node openapi.mjs [--check-browser | output.d.ts]');
  }
  const spec = JSON.parse(await readFile(new URL('openapi-v71.json', api), 'utf8'));
  const index = JSON.parse(await readFile(new URL('controller-routes-v71.json', api), 'utf8'));
  if (spec.openapi !== '3.1.0' || index.version !== 'V71' || spec.info.version !== index.version || spec.webhooks) {
    throw new Error('Expected the V71 browser OpenAPI 3.1.0 contract without webhooks');
  }
  checkReferenceScope(spec);
  const parsed = await SwaggerParser.validate(structuredClone(spec), { resolve: { external: false } });
  checkCoverage(parsed, index);
  // Type generation uses original references for reusable named component types.
  const declarations = astToString(await openapiTS(spec));
  if (output === '--check-browser') await checkBrowser(declarations);
  else if (output) await writeFile(resolve(output), declarations, { encoding: 'utf8', flag: 'wx' });
}

try {
  await main();
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
