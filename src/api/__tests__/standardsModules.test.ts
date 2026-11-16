/**
 * Re-derives the standards-pack registry from openapi/opes-v1.json (independently of scripts/generate-standards-modules.py) and checks the
 * generated file matches; also runs the generator on a synthetic three-family spec so the logic is covered while few packs are merged.
 * Regenerate: python3 scripts/generate-standards-modules.py
 */
import { describe, it, expect } from 'vitest';
import { readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { GENERATED_STANDARDS_MODULES } from '../standardsModules.generated';

type Spec = { paths: Record<string, Record<string, any>>; components: { schemas: Record<string, any> } };
const refName = (s: any): string => (s?.$ref ? String(s.$ref).split('/').pop()! : '');

function derive(d: Spec) {
  const out: any[] = [];
  for (const p of Object.keys(d.paths).sort()) {
    if (!p.endsWith('/standards') || !d.paths[p].get) continue;
    const base = p.slice(0, -'/standards'.length);
    const a = d.paths[`${base}/assessments`], one = d.paths[`${base}/assessments/{id}`], rev = d.paths[`${base}/assessments/{id}/review`];
    if (!(a?.post && a.get && one?.get && rev?.post)) continue;
    const props = d.components.schemas[refName(a.post.requestBody.content['application/json'].schema)]?.properties ?? {};
    const ruleField = ['ruleCode', 'instrument'].find((f) => f in props);
    if (!ruleField || !('inputs' in props)) continue;
    const subjectField = ['subjectRef', 'patientId'].find((f) => f in props) ?? null;
    const ia = props.inputs.additionalProperties ?? {};
    const kinds = ia.oneOf ? [...new Set<string>(ia.oneOf.map((o: any) => o.type).filter((t: string) => ['number', 'boolean', 'string'].includes(t)))].sort() : [];
    const std = d.components.schemas[refName(d.paths[p].get.responses['200'].content['application/json'].schema)];
    const rule = d.components.schemas[refName(std?.properties?.items?.items)];
    const rc = d.paths[`${base}/rule-config/{ruleCode}`];
    const cfg = !!rc?.put;
    const cr = cfg ? d.components.schemas[refName(rc.put.requestBody.content['application/json'].schema)] : undefined;
    out.push({
      module: base.split('/').pop()!.replace(/-/g, '_'), basePath: base, ruleField, subjectField,
      subjectMaxLength: subjectField ? props[subjectField].maxLength ?? null : null,
      inputKinds: kinds, ruleHasParams: !!rule?.properties?.params, ruleConfig: cfg, paramMaxLength: cr?.properties?.params?.additionalProperties?.maxLength ?? null,
      listFilters: (a.get.parameters ?? []).map((x: any) => x.name).filter((n: string) => ['ruleCode', 'instrument', 'status', 'patientId'].includes(n)).sort(),
    });
  }
  return out;
}

describe('standards modules registry', () => {
  it('matches what the spec on this branch exposes (regenerate with scripts/generate-standards-modules.py)', () => {
    const spec = JSON.parse(readFileSync('openapi/opes-v1.json', 'utf8')) as Spec;
    expect(GENERATED_STANDARDS_MODULES).toEqual(derive(spec));
  });

  it('has unique module keys that are real ApiModule flags', () => {
    const keys = GENERATED_STANDARDS_MODULES.map((m) => m.module);
    expect(new Set(keys).size).toBe(keys.length);
    const client = readFileSync('src/api/opesClient.ts', 'utf8');
    for (const k of keys) expect(client, k).toContain(`'${k}'`);
  });

  it('python generator and the TS derivation agree on a synthetic spec covering all pack families', () => {
    const mk = (base: string, rule: 'ruleCode' | 'instrument', subj: 'subjectRef' | 'patientId', cfg: boolean) => {
      const n = base.split('/').pop()!.replace(/-/g, '');
      const s: Record<string, any> = {
        [`${n}Rule`]: { properties: { code: {}, ...(cfg ? { params: {} } : {}) } },
        [`${n}Std`]: { properties: { items: { type: 'array', items: { $ref: `#/components/schemas/${n}Rule` } } } },
        [`${n}Req`]: { properties: { facilityId: {}, [rule]: {}, [subj]: { maxLength: 200 }, inputs: { additionalProperties: { oneOf: [{ type: 'number' }, { type: 'boolean' }, { type: 'string' }] } } } },
        [`${n}Cfg`]: { properties: { params: { additionalProperties: { maxLength: 60 } } } },
      };
      const ok = (name: string) => ({ '200': { content: { 'application/json': { schema: { $ref: `#/components/schemas/${name}` } } } } });
      const paths: Record<string, any> = {
        [`${base}/standards`]: { get: { responses: ok(`${n}Std`) } },
        [`${base}/assessments`]: { post: { requestBody: { content: { 'application/json': { schema: { $ref: `#/components/schemas/${n}Req` } } } } }, get: { parameters: [{ name: rule }, { name: 'status' }, { $ref: '#/x' }] } },
        [`${base}/assessments/{id}`]: { get: {} }, [`${base}/assessments/{id}/review`]: { post: {} },
      };
      if (cfg) paths[`${base}/rule-config/{ruleCode}`] = { put: { requestBody: { content: { 'application/json': { schema: { $ref: `#/components/schemas/${n}Cfg` } } } } } };
      return { s, paths };
    };
    const parts = [mk('/api/v1/operations-pack/cssd', 'ruleCode', 'subjectRef', true), mk('/api/v1/specialties/standards/dental', 'ruleCode', 'subjectRef', true), mk('/api/v1/standards-pack/charity-donor-grants', 'instrument', 'patientId', false)];
    const spec: Spec = { paths: { '/api/v1/cssd/records': { get: {} }, ...Object.assign({}, ...parts.map((p) => p.paths)) }, components: { schemas: Object.assign({}, ...parts.map((p) => p.s)) } };
    const dir = mkdtempSync(join(tmpdir(), 'std-'));
    const file = join(dir, 'spec.json');
    writeFileSync(file, JSON.stringify(spec));
    const py = JSON.parse(execFileSync('python3', ['-I', 'scripts/generate-standards-modules.py', '--spec', file, '--json'], { encoding: 'utf8' }));
    expect(py).toEqual(derive(spec));
    expect(py.map((m: any) => m.module).sort()).toEqual(['charity_donor_grants', 'cssd', 'dental']);
    expect(py.find((m: any) => m.module === 'charity_donor_grants')).toMatchObject({ ruleField: 'instrument', subjectField: 'patientId', ruleConfig: false });
  });
});
