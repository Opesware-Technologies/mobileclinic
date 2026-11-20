#!/usr/bin/env python3
"""Generates docs/developer/ (Markdown) from openapi/opes-v1.json and docs/events/domain-events-v1.json.

Usage:
  python3 scripts/generate-developer-docs.py           # (re)write docs/developer/
  python3 scripts/generate-developer-docs.py --check   # exit 1 when docs/developer/ is stale (used by src/__tests__/developerDocs.test.ts)

Output is deterministic (no timestamps). Guides state only what the spec and the code already define; commercial terms, quotas, SLAs and
partner onboarding are owner decisions and are only referenced (docs/API_PRODUCT_OWNER_INPUTS.md), never invented here.
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SPEC = os.path.join(ROOT, "openapi", "opes-v1.json")
EVENTS = os.path.join(ROOT, "docs", "events", "domain-events-v1.json")
OUT = os.path.join(ROOT, "docs", "developer")

# Display names for the product slugs used in x-opes-product. Slugs not listed here are shown as written.
PRODUCT_NAMES = {
    "patient-health-id": "Patient and Health ID",
    "resource-scheduling": "Scheduling and resources",
    "clinical-records": "Clinical records",
    "lab-imaging-results": "Lab and imaging results",
    "e-prescribing-pharmacy": "e-Prescribing and pharmacy",
    "billing-claims": "Billing and claims",
    "billing-payments": "Payments",
    "public-health-surveillance": "Public health reporting",
    "inpatient-ward-management": "Inpatient and ward management",
    "specialty-programs": "Specialty programmes",
    "patient-messaging": "Patient messaging",
    "platform-governance": "Platform governance",
    "hr-payroll": "HR and payroll",
    "platform": "Platform",
}
UNASSIGNED = "unassigned"
METHODS = ["get", "post", "put", "patch", "delete"]


def load():
    with open(SPEC, encoding="utf-8") as f:
        spec = json.load(f)
    with open(EVENTS, encoding="utf-8") as f:
        events = json.load(f)
    return spec, events


def resolve(spec, node):
    while isinstance(node, dict) and "$ref" in node:
        cur = spec
        for part in node["$ref"].lstrip("#/").split("/"):
            cur = cur[part]
        node = cur
    return node


def type_of(spec, schema):
    if not isinstance(schema, dict):
        return "any"
    if "$ref" in schema:
        return schema["$ref"].split("/")[-1]
    t = schema.get("type")
    if isinstance(t, list):
        t = " or ".join(t)
    if t == "array":
        return "array of " + type_of(spec, schema.get("items", {}))
    if schema.get("enum"):
        return (t or "string") + " (" + ", ".join(str(e) for e in schema["enum"]) + ")"
    if t and schema.get("format"):
        return f"{t} ({schema['format']})"
    return t or "object"


def fields_table(spec, schema, indent=""):
    s = resolve(spec, schema)
    props = s.get("properties") if isinstance(s, dict) else None
    if not props:
        return []
    required = set(s.get("required", []))
    lines = [indent + "| Field | Type | Required |", indent + "|---|---|---|"]
    for name in sorted(props):
        lines.append(f"{indent}| `{name}` | {type_of(spec, props[name])} | {'yes' if name in required else 'no'} |")
    return lines


def operations(spec):
    for path in sorted(spec["paths"]):
        for m in METHODS:
            op = spec["paths"][path].get(m)
            if op:
                yield path, m, op


def product_of(op):
    return op.get("x-opes-product") or UNASSIGNED


def slug_title(slug):
    if slug == UNASSIGNED:
        return "Unassigned operations (generic resources)"
    return PRODUCT_NAMES.get(slug, slug)


def param_rows(spec, op):
    rows = []
    for p in op.get("parameters", []):
        p = resolve(spec, p)
        rows.append((p["name"], p["in"], bool(p.get("required")), type_of(spec, p.get("schema", {}))))
    return rows


def op_markdown(spec, path, method, op):
    out = [f"### `{method.upper()} {path}`", ""]
    out.append(f"Operation: `{op['operationId']}`  ")
    out.append(f"Tag: {', '.join(op.get('tags', []))}")
    out.append("")
    if op.get("description"):
        out += [op["description"], ""]
    params = param_rows(spec, op)
    if params:
        out += ["| Parameter | In | Required | Type |", "|---|---|---|---|"]
        for n, i, r, t in params:
            out.append(f"| `{n}` | {i} | {'yes' if r else 'no'} | {t} |")
        out.append("")
    body = op.get("requestBody")
    if body:
        if "application/json" in body["content"]:
            schema = body["content"]["application/json"]["schema"]
            out += [f"Request body: `{type_of(spec, schema)}`", ""]
            out += fields_table(spec, schema)
        else:
            out.append("Request body: raw " + " or ".join(f"`{t}`" for t in body["content"]))
        out.append("")
    codes = []
    for code in sorted(op["responses"]):
        r = resolve(spec, op["responses"][code])
        schema = None
        for ct, c in r.get("content", {}).items():
            schema = c.get("schema")
        codes.append((code, r.get("description", ""), schema))
    out += ["| Response | Meaning | Schema |", "|---|---|---|"]
    for code, desc, schema in codes:
        out.append(f"| {code} | {desc} | {type_of(spec, schema) if schema else ''} |")
    out.append("")
    return out


# ---- guides --------------------------------------------------------------------------------------------------------------------------------

def page_index(spec, events, products):
    n_ops = sum(1 for _ in operations(spec))
    n_events = sum(len(v) for v in events["modules"].values())
    out = ["# Medicabria API: developer documentation", "",
           "GENERATED by `scripts/generate-developer-docs.py` from `openapi/opes-v1.json` and `docs/events/domain-events-v1.json`. Do not edit by hand; "
           "change the OpenAPI generator (`scripts/generate-openapi.py`) and regenerate. A test fails when these files are stale.", "",
           f"API version: `{spec['info']['version']}` (base path `/api/v1`). {n_ops} operations, {n_events} event types.", "",
           "## Guides", "",
           "- [Authentication](authentication.md)", "- [Idempotency](idempotency.md)", "- [Pagination](pagination.md)", "- [Errors](errors.md)",
           "- [Webhooks](webhooks.md)", "- [Event catalogue](events.md)", "", "## API products", "",
           "Every operation belongs to one product (`x-opes-product` in the OpenAPI document).", "",
           "| Product | Operations | Page |", "|---|---|---|"]
    for slug in sorted(products, key=lambda s: (s == UNASSIGNED, slug_title(s))):
        out.append(f"| {slug_title(slug)} | {len(products[slug])} | [{slug}](products/{slug}.md) |")
    out += ["", "## Conventions", "",
            "- Every module API is enabled per tenant by a feature flag `api.<module>`; while it is off the module answers `404`.",
            "- Records are never hard-deleted through the API; archive/cancel operations keep the record and require a reason where specified.",
            "- Commercial terms (plans, quotas, rate limits, SLAs) and partner onboarding are not defined by this documentation; see `docs/API_PRODUCT_OWNER_INPUTS.md`.", ""]
    return "\n".join(out)


def page_authentication(spec):
    scheme = spec["components"]["securitySchemes"]["bearerAuth"]
    return "\n".join([
        "# Authentication", "",
        f"All endpoints require `Authorization: Bearer <JWT>` (security scheme `bearerAuth`: {scheme['scheme']}, format {scheme['bearerFormat']}).", "",
        "- The tenant is taken from the verified token only. A request can never select another tenant through a header or a body field; all data access is isolated per tenant by the database (row-level security).",
        "- Facility-restricted users see only the facilities named in their token; organisation-wide records are visible to every user of the tenant.",
        "- Roles are enforced by the server per operation (see each operation's description, for example \"Admin only\").",
        "- Sensitive actions may require a recent second factor (step-up); the server answers `403` when it is missing.", "",
        "## Partner credentials", "",
        "Partner-specific credentials (OAuth 2.0 client credentials, SMART on FHIR scopes, API keys) are a separate workstream and are not described here until they are released. "
        "Open decisions are tracked in `docs/API_PRODUCT_OWNER_INPUTS.md`.", ""])


def page_idempotency(spec):
    req = spec["components"]["parameters"]["IdempotencyKeyRequired"]
    required_ops = []
    for path, m, op in operations(spec):
        for p in op.get("parameters", []):
            if p.get("$ref") == "#/components/parameters/IdempotencyKeyRequired":
                required_ops.append(f"`{m.upper()} {path}`")
    out = ["# Idempotency", "",
           f"Creating operations take the header `{req['name']}` (maximum {req['schema']['maxLength']} characters). Sending the same key with the same request returns the original result "
           "and creates nothing twice; the same key with a different request is rejected with `409`.", "",
           "- Generate one key per intended action (a UUID is fine) and reuse it when retrying after a timeout or a network error.",
           "- Where the header is required and missing, the server answers `400`.",
           "- Webhook subscription creation follows the same rule; a replayed creation does not show the signing secret again (it is shown once).", "",
           f"## Operations that require the header ({len(required_ops)})", ""]
    out += [f"- {x}" for x in required_ops]
    out.append("")
    return "\n".join(out)


def page_pagination(spec):
    cur = spec["components"]["parameters"]["Cursor"]
    lim = spec["components"]["parameters"]["Limit"]
    return "\n".join([
        "# Pagination", "",
        f"List endpoints use cursor (keyset) pagination: query `{cur['name']}` (opaque string) and `{lim['name']}` (integer {lim['schema']['minimum']} to {lim['schema']['maximum']}, default {lim['schema']['default']}; individual modules may cap lower).", "",
        "Responses have the shape:", "", "```json", '{ "items": [ ... ], "nextCursor": "opaque-or-null" }', "```", "",
        "- Pass `nextCursor` back as `cursor` to get the next page; `null` means the last page.",
        "- Treat cursors as opaque: do not parse or build them. An invalid cursor answers `400`.",
        "- Order is stable per endpoint (documented in the operation description where it matters), so paging does not skip or repeat records.", ""])


def page_errors(spec):
    pd = spec["components"]["schemas"]["ProblemDetail"]
    out = ["# Errors", "",
           "Errors are RFC 9457 problem details with media type `application/problem+json`.", "",
           "```json", '{ "type": "https://opeshealth.example/problems/not-found", "title": "NOT_FOUND", "status": 404, "detail": "..." }', "```", ""]
    out += fields_table(spec, pd)
    out += ["", "| Status | Meaning |", "|---|---|",
            "| 400 | Invalid request (validation failed, missing `Idempotency-Key`, bad cursor or enum value) |",
            "| 401 | No verified identity |",
            "| 403 | Role or facility scope does not allow the action |",
            "| 404 | Not found, or the module API is not enabled for the tenant |",
            "| 409 | Conflict (idempotency key reused with a different request, version or state conflict) |",
            "| 412 | Precondition failed (stale `If-Match` version) |", "",
            "Error messages never contain SQL, stack traces or other tenants' data.", ""]
    return "\n".join(out)


def page_webhooks(spec):
    ops = [(p, m, o) for p, m, o in operations(spec) if p.startswith("/api/v1/platform/webhooks")]
    out = ["# Webhooks", "",
           "Subscribe an HTTPS endpoint to events from the event catalogue ([events.md](events.md)). Webhooks are enabled per tenant by the flag `api.webhooks` (default off).", "",
           "## Subscriptions", "",
           "- The URL must be `https`, must not contain credentials, and must resolve to a public internet address. Private, loopback, link-local, carrier-grade NAT, documentation and multicast ranges and internal host names are refused. The check runs at registration and again before every delivery.",
           "- `eventTypes` lists catalogue event types (no wildcards). A subscription receives only events created after the subscription.",
           "- Subscriptions are never hard-deleted: set `status` to `disabled` (or `paused`).",
           "- The signing secret is returned once when the subscription is created or its secret is rotated. Only an encrypted copy and a fingerprint are stored.", "",
           "## Delivery", "",
           "Each event is sent as `POST` with `Content-Type: application/json` and these headers:", "",
           "| Header | Content |", "|---|---|",
           "| `Opes-Signature` | `t=<unix seconds>,v1=<hex>` where `v1 = HMAC-SHA256(secret, t + \".\" + raw body)` |",
           "| `Opes-Event-Id` | event id; deduplicate on it (delivery is at-least-once) |",
           "| `Opes-Event-Type` | event type |",
           "| `Opes-Delivery-Id` | id of the delivery record |", "",
           "Body (identifiers and metadata only; no clinical or personal values are ever included):", "",
           "```json",
           '{ "id": "<event id>", "type": "patient_access.patient.registered", "schemaVersion": 1, "occurredAt": "2026-01-01T00:00:00Z",',
           '  "tenantId": "<tenant>", "facilityId": "<facility or null>", "data": { "aggregateType": "patient", "aggregateId": "<id>" } }',
           "```", "",
           "Fetch the current state of the record through the corresponding API with your own credentials; that call is authorised and audited like any other.", "",
           "## Verifying a signature", "",
           "Recompute the HMAC over `t + \".\" + body` using the raw request body, compare in constant time, and reject timestamps more than 5 minutes from your clock (replay protection).", "",
           "```python",
           "import hmac, hashlib, time",
           "def verify(secret: str, header: str, body: bytes, tolerance: int = 300) -> bool:",
           "    parts = dict(p.split('=', 1) for p in header.split(','))",
           "    t = int(parts['t'])",
           "    if abs(time.time() - t) > tolerance:",
           "        return False",
           "    expected = hmac.new(secret.encode(), f'{t}.'.encode() + body, hashlib.sha256).hexdigest()",
           "    return hmac.compare_digest(expected, parts['v1'])",
           "```", "",
           "A receiver must answer with a 2xx status. Anything else (including redirects and timeouts) is a failed attempt.", "",
           "## Retries and dead letters", "",
           "A failed delivery is retried with exponential backoff (delay doubles after each failure up to a cap). After the maximum number of attempts it becomes `dead`. "
           "The schedule values are configuration placeholders owned by the platform operator. Every attempt is recorded in an append-only log (status code, error, duration). "
           "`POST /api/v1/platform/webhooks/deliveries/{id}/redeliver` starts a fresh cycle for a `dead` or `delivered` delivery; earlier attempts stay in the log.", "",
           "## Endpoints", ""]
    for p, m, o in ops:
        out.append(f"- `{m.upper()} {p}`: {o['operationId']}")
    out.append("")
    return "\n".join(out)


def page_events(events):
    out = ["# Event catalogue", "",
           "Event types that domain modules publish through the transactional outbox; the subscribable set for webhooks. Source: `docs/events/domain-events-v1.json`.", "",
           "Envelope fields: " + ", ".join(f"`{k}`" for k in events["envelope"]) + ".", ""]
    for mod in sorted(events["modules"]):
        evs = events["modules"][mod]
        if not evs:
            continue
        out += [f"## {mod}", "", "| Event type | Aggregate | Schema version |", "|---|---|---|"]
        for e in sorted(evs, key=lambda e: e["eventType"]):
            out.append(f"| `{e['eventType']}` | {e['aggregateType']} | {e['schemaVersion']} |")
        out.append("")
    return "\n".join(out)


def page_product(spec, slug, ops):
    out = [f"# {slug_title(slug)}", "", f"Product slug: `{slug}`. {len(ops)} operations.", ""]
    if slug == UNASSIGNED:
        out += ["These operations are generic module resources that are not assigned to an API product yet.", ""]
    out += ["| Method | Path | Operation |", "|---|---|---|"]
    for path, m, op in ops:
        out.append(f"| {m.upper()} | `{path}` | {op['operationId']} |")
    out.append("")
    for path, m, op in ops:
        out += op_markdown(spec, path, m, op)
    return "\n".join(out)


def build_files():
    spec, events = load()
    products = {}
    for path, m, op in operations(spec):
        products.setdefault(product_of(op), []).append((path, m, op))
    files = {
        "README.md": page_index(spec, events, products),
        "authentication.md": page_authentication(spec),
        "idempotency.md": page_idempotency(spec),
        "pagination.md": page_pagination(spec),
        "errors.md": page_errors(spec),
        "webhooks.md": page_webhooks(spec),
        "events.md": page_events(events),
    }
    for slug, ops in products.items():
        files[f"products/{slug}.md"] = page_product(spec, slug, ops)
    return {k: v.rstrip("\n") + "\n" for k, v in files.items()}


def existing():
    found = {}
    for base, _, names in os.walk(OUT):
        for n in names:
            full = os.path.join(base, n)
            found[os.path.relpath(full, OUT).replace(os.sep, "/")] = open(full, encoding="utf-8", newline="").read()
    return found


def main():
    files = build_files()
    if "--check" in sys.argv:
        have = existing()
        stale = sorted(k for k in files if have.get(k) != files[k]) + sorted(k for k in have if k not in files)
        if stale:
            print("docs/developer is stale; run: python3 scripts/generate-developer-docs.py\n  " + "\n  ".join(stale))
            return 1
        print("docs/developer is up to date (%d files)" % len(files))
        return 0
    for k in list(existing()):
        if k not in files:
            os.remove(os.path.join(OUT, k))
    for k, v in files.items():
        full = os.path.join(OUT, k)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, "w", encoding="utf-8", newline="\n") as f:
            f.write(v)
    print("wrote %d files to docs/developer" % len(files))
    return 0


if __name__ == "__main__":
    sys.exit(main())
