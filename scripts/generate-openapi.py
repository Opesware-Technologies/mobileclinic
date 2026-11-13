#!/usr/bin/env python3
"""Generates openapi/opes-v1.json (OpenAPI 3.1) and docs/events/domain-events-v1.json from one module/resource table.
Field-level schemas are intentionally minimal (id, tenantId, facilityId, version, timestamps, data); each domain-module PR
elaborates its own schemas. No clinical rules, thresholds or prices are defined here."""
import json
import os

MODULES = {
    "patient_access": ["patients", "appointments", "insurance-policies"],
    "outpatient_clinical": ["encounters", "preconsults", "follow-ups"],
    "orders_medication": ["medication-orders", "prescriptions", "dispensations"],
    "diagnostics": ["lab-orders", "radiology-studies"],
    "inpatient_acute": ["admissions", "beds", "nursing-notes"],
    "specialties": ["pregnancy-records", "hiv-program-records"],
    "public_health": ["public-health-alerts"],
    "patient_engagement": ["messages", "sms-logs"],
    "revenue_cycle": ["invoices", "payments"],
    "hospital_operations": ["resources", "bookings", "inventory-items"],
    "workforce": ["staff-shifts"],
    "governance": ["audit-log-entries"],
    "research_ctms": ["export-jobs", "pipelines", "licensing-agreements", "scrubbing-logs"],
    "analytics_ai": ["ner-scrub-requests", "ai-decisions"],
}
# Resources whose creation/payment endpoints require Idempotency-Key
IDEMPOTENT = {"payments", "invoices", "dispensations", "medication-orders", "export-jobs"}
READ_ONLY = {"audit-log-entries", "ai-decisions"}


def pascal(s):
    return "".join(p.capitalize() for p in s.replace("_", "-").split("-"))


def singular(s):
    return s[:-3] + "y" if s.endswith("ies") else s[:-1] if s.endswith("s") else s


def build():
    paths, schemas, tags = {}, {}, []
    for mod, resources in MODULES.items():
        tags.append({"name": mod})
        for res in resources:
            name = pascal(singular(res))
            schemas[name] = {
                "type": "object",
                "required": ["id", "tenantId", "version"],
                "properties": {
                    "id": {"type": "string"},
                    "tenantId": {"type": "string"},
                    "facilityId": {"type": ["string", "null"], "description": "null for organisation-wide records"},
                    "version": {"type": "integer", "format": "int64"},
                    "createdAt": {"type": "string", "format": "date-time"},
                    "updatedAt": {"type": "string", "format": "date-time"},
                    "data": {"type": "object", "additionalProperties": True,
                             "description": "Placeholder: module PR defines the typed fields."},
                },
            }
            schemas[name + "Page"] = {
                "type": "object", "required": ["items"],
                "properties": {"items": {"type": "array", "items": {"$ref": f"#/components/schemas/{name}"}},
                               "nextCursor": {"type": ["string", "null"]}},
            }
            base = f"/api/v1/{mod.replace('_', '-')}/{res}"
            err = {"default": {"$ref": "#/components/responses/Problem"}}
            listing = {
                "tags": [mod], "operationId": f"list{pascal(res)}",
                "parameters": [{"$ref": "#/components/parameters/Cursor"}, {"$ref": "#/components/parameters/Limit"}],
                "responses": {"200": {"description": "Page", "content": {"application/json": {
                    "schema": {"$ref": f"#/components/schemas/{name}Page"}}}}, **err},
            }
            getter = {
                "tags": [mod], "operationId": f"get{name}",
                "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}}],
                "responses": {"200": {"description": "OK", "content": {"application/json": {
                    "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                              "404": {"$ref": "#/components/responses/Problem"}, **err},
            }
            paths[base] = {"get": listing}
            paths[base + "/{id}"] = {"get": getter}
            if res not in READ_ONLY:
                params = [{"$ref": "#/components/parameters/IdempotencyKey"}] if res in IDEMPOTENT else []
                if res in IDEMPOTENT:
                    params[0] = {"$ref": "#/components/parameters/IdempotencyKeyRequired"}
                else:
                    params = [{"$ref": "#/components/parameters/IdempotencyKey"}]
                paths[base]["post"] = {
                    "tags": [mod], "operationId": f"create{name}", "parameters": params,
                    "requestBody": {"required": True, "content": {"application/json": {
                        "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                    "responses": {"201": {"description": "Created", "content": {"application/json": {
                        "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                                  "409": {"$ref": "#/components/responses/Problem"}, **err},
                }
                paths[base + "/{id}"]["put"] = {
                    "tags": [mod], "operationId": f"update{name}",
                    "parameters": [{"name": "id", "in": "path", "required": True, "schema": {"type": "string"}},
                                   {"name": "If-Match", "in": "header", "required": True, "schema": {"type": "string"},
                                    "description": "Record version (optimistic concurrency)"}],
                    "requestBody": {"required": True, "content": {"application/json": {
                        "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                    "responses": {"200": {"description": "Updated", "content": {"application/json": {
                        "schema": {"$ref": f"#/components/schemas/{name}"}}}},
                                  "409": {"$ref": "#/components/responses/Problem"},
                                  "412": {"$ref": "#/components/responses/Problem"}, **err},
                }
    # platform sync
    schemas["SyncChange"] = {"type": "object", "required": ["opId", "entity", "recordId", "baseVersion", "action"],
                             "properties": {"opId": {"type": "string"}, "entity": {"type": "string"},
                                            "recordId": {"type": "string"}, "facilityId": {"type": ["string", "null"]},
                                            "baseVersion": {"type": "integer", "format": "int64"},
                                            "action": {"type": "string", "enum": ["UPSERT", "DELETE"]},
                                            "payload": {"type": "object", "additionalProperties": True}}}
    schemas["SyncResult"] = {"type": "object", "required": ["opId", "status"],
                             "properties": {"opId": {"type": "string"}, "status": {"type": "string", "enum": [
                                 "APPLIED", "DUPLICATE", "CONFLICT", "REVIEW_QUEUED", "REJECTED"]},
                                            "version": {"type": ["integer", "null"], "format": "int64"},
                                            "detail": {"type": ["string", "null"]}}}
    tags.append({"name": "platform"})
    paths["/api/v1/sync/push"] = {"post": {
        "tags": ["platform"], "operationId": "syncPush", "description": "Feature-flagged (opes.sync.enabled).",
        "requestBody": {"required": True, "content": {"application/json": {"schema": {
            "type": "object", "properties": {"changes": {"type": "array", "items": {"$ref": "#/components/schemas/SyncChange"}}}}}}},
        "responses": {"200": {"description": "Per-change results", "content": {"application/json": {"schema": {
            "type": "array", "items": {"$ref": "#/components/schemas/SyncResult"}}}}},
                      "default": {"$ref": "#/components/responses/Problem"}}}}
    paths["/api/v1/sync/pull"] = {"get": {
        "tags": ["platform"], "operationId": "syncPull",
        "parameters": [{"name": "cursor", "in": "query", "schema": {"type": "integer", "format": "int64", "default": 0}},
                       {"$ref": "#/components/parameters/Limit"}],
        "responses": {"200": {"description": "Page"}, "default": {"$ref": "#/components/responses/Problem"}}}}

    for pv in paths.values():
        for op in pv.values():
            op["summary"] = op["operationId"]
    spec = {
        "openapi": "3.1.0",
        "info": {"title": "OPES Health Platform API", "version": "1.0.0",
                 "description": "Contract-first API (v1). Errors are RFC 9457 problem details; lists use cursor pagination; "
                                "create/payment endpoints take an Idempotency-Key. Generated by scripts/generate-openapi.py."},
        "servers": [{"url": "/"}],
        "security": [{"bearerAuth": []}],
        "tags": tags,
        "paths": paths,
        "components": {
            "securitySchemes": {"bearerAuth": {"type": "http", "scheme": "bearer", "bearerFormat": "JWT"}},
            "parameters": {
                "Cursor": {"name": "cursor", "in": "query", "schema": {"type": "string"}},
                "Limit": {"name": "limit", "in": "query", "schema": {"type": "integer", "minimum": 1, "maximum": 500, "default": 50}},
                "IdempotencyKey": {"name": "Idempotency-Key", "in": "header", "required": False, "schema": {"type": "string", "maxLength": 128}},
                "IdempotencyKeyRequired": {"name": "Idempotency-Key", "in": "header", "required": True, "schema": {"type": "string", "maxLength": 128}},
            },
            "responses": {"Problem": {"description": "RFC 9457 problem details", "content": {
                "application/problem+json": {"schema": {"$ref": "#/components/schemas/ProblemDetail"}}}}},
            "schemas": {"ProblemDetail": {"type": "object", "properties": {
                "type": {"type": "string", "format": "uri"}, "title": {"type": "string"}, "status": {"type": "integer"},
                "detail": {"type": "string"}, "instance": {"type": "string"}}}, **schemas},
        },
    }

    events = {"version": 1, "envelope": {
        "eventId": "uuid", "tenantId": "string", "facilityId": "string|null", "eventType": "string",
        "schemaVersion": "int", "occurredAt": "date-time", "aggregateType": "string", "aggregateId": "string",
        "payload": "object"}, "modules": {}}
    for mod, resources in MODULES.items():
        evs = []
        for res in resources:
            agg = singular(res)
            for verb in (["created", "updated"] if res not in READ_ONLY else ["recorded"]):
                evs.append({"eventType": f"{mod}.{agg}.{verb}", "aggregateType": agg, "schemaVersion": 1})
        events["modules"][mod] = evs
    events["modules"]["platform"] = [{"eventType": "platform.sync.review_queued", "aggregateType": "sync_review", "schemaVersion": 1}]
    return spec, events


if __name__ == "__main__":
    spec, events = build()
    os.makedirs("openapi", exist_ok=True)
    os.makedirs("docs/events", exist_ok=True)
    json.dump(spec, open("openapi/opes-v1.json", "w"), indent=2)
    json.dump(events, open("docs/events/domain-events-v1.json", "w"), indent=2)
    n = sum(1 for p in spec["paths"].values() for _ in p)
    print("paths", len(spec["paths"]), "operations", n)
