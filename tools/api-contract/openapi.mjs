import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { isDeepStrictEqual } from 'node:util';
import ts from 'typescript';
import SwaggerParser from '@apidevtools/swagger-parser';
import Ajv2020 from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';
import openapiTS, { astToString } from 'openapi-typescript';

const api = new URL('../../specs/api/', import.meta.url);
const methods = new Set(['get', 'put', 'post', 'delete', 'options', 'head', 'patch', 'trace']);
const placeholders = /\{([^{}]+)\}/g;
const normalize = path => path.replaceAll(placeholders, '{}');
// Only explicitly reviewed private binary operations are included in this typed contract.
const binaryTransfers = new Map([
  ['GET /api/v1/me/profile/avatar', 'binary-download'],
  ['PUT /api/v1/me/profile/avatar', 'binary-upload'],
  ['GET /api/v1/me/profile/thumbnail', 'binary-download'],
  ['GET /api/v1/profiles/{principalId}/avatar', 'binary-download'],
  ['GET /api/v1/profiles/{principalId}/thumbnail', 'binary-download'],
  ['GET /api/v1/polls/{pollId}/ballots/named/people/{principalId}/avatar', 'binary-download'],
  ['GET /api/v1/works/{workId}/people/{principalId}/avatar', 'binary-download'],
  ['GET /api/v1/announcements/{id}/files/{f}/content', 'binary-download'],
  ['GET /api/v1/polls/{id}/files/{file}/content', 'binary-download'],
  ['GET /api/v1/works/{w}/files/{f}/content', 'binary-download'],
  ['POST /api/v1/projects/{project}/media/{purpose}/uploads', 'binary-upload'],
  ['GET /api/v1/projects/{project}/media/{purpose}/{image}/content', 'binary-download'],
  ['HEAD /api/v1/projects/{project}/media/{purpose}/{image}/content', 'binary-headers'],
  ['POST /api/v1/projects/{project}/media/{kind}/{document}/uploads', 'binary-upload'],
  ['GET /api/v1/projects/{project}/media/{kind}/{document}/{image}/content', 'binary-download'],
  ['HEAD /api/v1/projects/{project}/media/{kind}/{document}/{image}/content', 'binary-headers'],
  ['GET /api/v1/projects/{project}/media/cover/{image}/thumbnail', 'binary-download'],
  ['GET /api/v1/me/project-invitations/{invitation}/brief/cover/{revision}/{image}/thumbnail', 'binary-download'],
  ['POST /api/v1/projects/{project}/media/post/{post}/uploads', 'binary-upload'],
  ['GET /api/v1/projects/{project}/media/post/{post}/{image}/content', 'binary-download'],
  ['HEAD /api/v1/projects/{project}/media/post/{post}/{image}/content', 'binary-headers'],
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

// The parser has already resolved local references, including shared responses and examples.
async function checkExamples(spec, index) {
  const ajv = new Ajv2020({ strict: false });
  addFormats(ajv);
  const checked = new Set();
  function checkBody(body, label) {
    for (const [type, media] of Object.entries(body?.content ?? {})) {
      if (checked.has(media) || !('example' in media || 'examples' in media)) continue;
      checked.add(media);
      const examples = Object.entries(media.examples ?? {});
      if ('example' in media) examples.push(['example', { value: media.example }]);
      if (media.schema === undefined) throw new Error(`Missing schema for ${label} ${type}`);
      const validate = ajv.compile(media.schema);
      for (const [name, example] of examples) {
        if (!('value' in example)) throw new Error(`Expected inline value for ${label} ${type} ${name}`);
        if (!validate(example.value)) {
          throw new Error(`Invalid example for ${label} ${type} ${name}: ${ajv.errorsText(validate.errors)}`);
        }
      }
    }
  }
  for (const item of Object.values(spec.paths)) {
    for (const [method, op] of Object.entries(item)) {
      if (!methods.has(method)) continue;
      checkBody(op.requestBody, `${op.operationId} request`);
      for (const [status, response] of Object.entries(op.responses)) {
        checkBody(response, `${op.operationId} ${status}`);
      }
    }
  }
  // Bind snippets to a specific request or response, not just any valid example.
  for (const channel of ['browser', 'gateway']) {
    const file = `${channel}-api.md`;
    const text = await readFile(new URL(`../../docs/zh-CN/integration/${file}`, api), 'utf8');
    for (const [, format, label, block] of text.matchAll(/^```(json|http)([^\n]*)\n([\s\S]*?)\r?\n```/gm)) {
      let [method, path, part, name] = label.trim().split(/\s+/);
      let body = block;
      if (format === 'http') {
        const request = /^([A-Z]+) ([^?\s]+)(?:\?\S*)? HTTP\/1\.1\r?$/m.exec(block);
        if (!request) throw new Error(`${file}: expected an HTTP request line`);
        [, method, path] = request;
        part = 'request';
        body = block.match(/\r?\n\r?\n([\s\S]*)/)?.[1];
      }
      // Gateway routes have a machine contract, not a browser OpenAPI schema.
      if (channel === 'gateway') {
        if (!index.routes.some(r => r.channel === 'machine' && r.method === method && r.path === path)) {
          throw new Error(`${file}: unknown gateway route ${method} ${path}`);
        }
        JSON.parse(body);
        continue;
      }
      const op = spec.paths[path]?.[method.toLowerCase()];
      if (!op) throw new Error(`${file}: unknown browser route ${method} ${path}`);
      if (part === 'request' && body === undefined && !op.requestBody) continue;
      const message = part === 'request' ? op.requestBody : op.responses[part];
      const media = message?.content?.['application/json'];
      const expected = name ? media?.examples?.[name]?.value : media?.example;
      if (expected === undefined || !isDeepStrictEqual(JSON.parse(body), expected)) {
        throw new Error(`${file}: mismatched example for ${method} ${path} ${part} ${name ?? ''}`);
      }
    }
  }
}

function checkCoverage(spec, index) {
  const eligible = new Map();
  const uncovered = new Set();
  for (const route of [...index.routes, ...index.protocolRoutes]) {
    if (!route.typedEligible && binaryTransfers.get(`${route.method} ${route.path}`) !== route.transport) continue;
    for (const path of concretePaths(route.path)) {
      const label = `${route.method} ${path}`;
      const key = `${route.method} ${normalize(path)}`;
      if (eligible.has(key)) throw new Error(`Ambiguous route index key: ${label}`);
      eligible.set(key, { label, source: route.source });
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
      if (!route) throw new Error(`Operation is not an eligible browser JSON or private binary route: ${label}`);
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
  const spec = JSON.parse(await readFile(new URL('openapi.json', api), 'utf8'));
  const index = JSON.parse(await readFile(new URL('controller-routes.json', api), 'utf8'));
  if (spec.openapi !== '3.1.0' || index.version !== 'v1' || spec.info.version !== index.version || spec.webhooks) {
    throw new Error('Expected the v1 browser OpenAPI 3.1.0 contract without webhooks');
  }
  checkReferenceScope(spec);
  const parsed = await SwaggerParser.validate(structuredClone(spec), { resolve: { external: false } });
  checkCoverage(parsed, index);
  await checkExamples(parsed, index);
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
