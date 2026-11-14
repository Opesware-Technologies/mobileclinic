import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

// docs/developer/ is generated from openapi/opes-v1.json + docs/events/domain-events-v1.json.
// After changing the OpenAPI generator run:  python3 scripts/generate-developer-docs.py
describe("developer documentation", () => {
  it("is not stale (regenerate with python3 scripts/generate-developer-docs.py)", () => {
    let out = "";
    try {
      out = execFileSync("python3", ["scripts/generate-developer-docs.py", "--check"], { encoding: "utf8" });
    } catch (e: any) {
      throw new Error(String(e.stdout || e.message));
    }
    expect(out).toContain("up to date");
  });

  it("documents the signature header", () => {
    const out = readFileSync("docs/developer/webhooks.md", "utf8");
    expect(out).toContain("Opes-Signature");
    expect(out).toContain("HMAC-SHA256");
  });
});
