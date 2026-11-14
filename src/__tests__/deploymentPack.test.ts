// @vitest-environment node
import { describe, it, expect } from 'vitest';
import { spawnSync } from 'node:child_process';
import { readdirSync, readFileSync } from 'node:fs';

describe('deployment pack (D320-D329)', () => {
  it('every workflow parses as YAML (python yaml.safe_load)', () => {
    const files = readdirSync('.github/workflows').filter((f) => f.endsWith('.yml'));
    expect(files).toContain('ci-full.yml');
    expect(files).toContain('build-image.yml');
    const py = 'import sys,yaml\nfor f in sys.argv[1:]:\n    d=yaml.safe_load(open(f))\n    assert isinstance(d,dict) and d.get("jobs"), f\nprint("ok")';
    const r = spawnSync('python3', ['-I', '-c', py, ...files.map((f) => `.github/workflows/${f}`)], { encoding: 'utf8' });
    expect(r.stderr).toBe('');
    expect(r.stdout.trim()).toBe('ok');
  });

  it('build-image is manual-dispatch only, uses no secret and pushes nothing', () => {
    const y = readFileSync('.github/workflows/build-image.yml', 'utf8');
    const py = 'import sys,yaml\nd=yaml.safe_load(open(sys.argv[1]))\non=d.get("on", d.get(True))\nprint(",".join(sorted(on)))';
    const r = spawnSync('python3', ['-I', '-c', py, '.github/workflows/build-image.yml'], { encoding: 'utf8' });
    expect(r.stdout.trim()).toBe('workflow_dispatch');
    expect(y).not.toMatch(/secrets\./);
    expect(y).not.toMatch(/docker (push|login)|id-token|auth@/);
  });

  it('staging-smoke self-test passes against a local fake server and the script is read-only', () => {
    const script = readFileSync('scripts/staging-smoke.sh', 'utf8');
    expect(script).not.toMatch(/-X (POST|PUT|PATCH|DELETE)|--data|-d /);
    const r = spawnSync('bash', ['scripts/staging-smoke-selftest.sh'], { encoding: 'utf8', timeout: 120_000 });
    expect(r.stdout + r.stderr).toContain('staging-smoke selftest: OK');
    expect(r.status).toBe(0);
  });
});
