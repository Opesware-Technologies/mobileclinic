import { execFileSync } from "node:child_process";
import { describe, expect, it } from "vitest";
import { OPERATIONS, OpesApiError, OpesClient, verifyWebhookSignature } from "../../sdk/typescript/src";

// sdk/typescript is generated from openapi/opes-v1.json. After changing the contract run: python3 scripts/generate-typescript-sdk.py
describe("TypeScript SDK (generated)", () => {
  it("is not stale", () => {
    let out = "";
    try {
      out = execFileSync("python3", ["scripts/generate-typescript-sdk.py", "--check"], { encoding: "utf8" });
    } catch (e: any) {
      throw new Error(String(e.stdout || e.message));
    }
    expect(out).toContain("up to date");
  });

  it("knows every operation of the contract with its idempotency requirement", () => {
    expect(OPERATIONS.createWebhookSubscription).toMatchObject({ method: "post", path: "/api/v1/platform/webhooks/subscriptions", idempotencyRequired: true });
    expect(OPERATIONS.getWebhookSubscription.idempotencyRequired).toBe(false);
  });

  it("builds the request (path, query, bearer, idempotency) without any real network", async () => {
    const calls: { url: string; init: any }[] = [];
    const fake = (async (url: string, init: any) => {
      calls.push({ url, init });
      return new Response(JSON.stringify({ items: [], nextCursor: null }), { status: 200, headers: { "Content-Type": "application/json" } });
    }) as unknown as typeof fetch;
    const client = new OpesClient({ baseUrl: "https://api.invalid/", getToken: () => "tok", fetch: fake });
    await client.call("listWebhookDeliveries", { query: { status: "dead", limit: 5 } });
    expect(calls[0].url).toBe("https://api.invalid/api/v1/platform/webhooks/deliveries?status=dead&limit=5");
    expect(calls[0].init.headers.Authorization).toBe("Bearer tok");
    await expect(client.call("createWebhookSubscription", { body: { url: "https://x.example.com", eventTypes: ["a"] } })).rejects.toThrow(/idempotencyKey/);
    await client.call("getWebhookSubscription", { path: { id: "a/b" } });
    expect(calls[1].url).toBe("https://api.invalid/api/v1/platform/webhooks/subscriptions/a%2Fb");
    await expect(client.call("getWebhookSubscription")).rejects.toThrow(/missing path parameter/);
  });

  it("raises OpesApiError with the problem details", async () => {
    const fake = (async () => new Response(JSON.stringify({ title: "NOT_FOUND", detail: "nope" }), { status: 404 })) as unknown as typeof fetch;
    const client = new OpesClient({ baseUrl: "https://api.invalid", fetch: fake });
    const err = await client.call("getWebhookSubscription", { path: { id: "x" } }).catch((e) => e);
    expect(err).toBeInstanceOf(OpesApiError);
    expect(err.status).toBe(404);
    expect(err.message).toBe("nope");
  });

  it("verifies webhook signatures against the server's known-answer vector and rejects replays", async () => {
    // same vector as WebhookDomainTest (computed independently with python hmac)
    const secret = "whsec_test_secret_0123456789";
    const body = '{"id":"11111111-1111-1111-1111-111111111111","type":"patient_access.patient.registered"}';
    const header = "t=1700000000,v1=bdb878e3672d2b1bee193410728abc5383d260b997eb7aabc76bb6afe3c4a203";
    const at = new Date(1700000100 * 1000);
    expect(await verifyWebhookSignature(secret, header, body, { now: at })).toBe(true);
    expect(await verifyWebhookSignature(secret, header, body + " ", { now: at })).toBe(false);
    expect(await verifyWebhookSignature("other", header, body, { now: at })).toBe(false);
    expect(await verifyWebhookSignature(secret, header, body, { now: new Date(1700000400 * 1000) })).toBe(false);
    expect(await verifyWebhookSignature(secret, null, body, { now: at })).toBe(false);
  });
});
