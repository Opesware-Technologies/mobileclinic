#!/usr/bin/env python3
"""Firestore export -> PostgreSQL SQL for the DEMO sandbox tenant only (no connection to Firestore or any live system).

Input: a JSON file {"patients": {"<docId>": {...}}, "pharmacyDispensations": {...}} produced by the owner's own export.
Output: SQL on stdout. Review it, then run with psql as the migration owner. All rows go to the tenant given by --tenant
(default ten_opes_demo_sandbox) and --facility (default fac_demo_site_01); real facility ids are NEVER imported
automatically (real tenants are created via onboarding). Idempotent (ON CONFLICT DO NOTHING).
"""
import argparse
import json
import sys


def q(v):
    return "NULL" if v is None else "'" + str(v).replace("'", "''") + "'"


def rows(table, docs, tenant, facility):
    out = []
    for doc_id, data in sorted(docs.items()):
        payload = json.dumps(data, sort_keys=True, default=str).replace("'", "''")
        out.append(
            f"INSERT INTO {table} (tenant_id, id, facility_id, version, data) VALUES "
            f"({q(tenant)}, {q(doc_id)}, {q(facility)}, 1, '{payload}'::jsonb) ON CONFLICT DO NOTHING;"
        )
    return out


def convert(export, tenant, facility):
    sql = ["BEGIN;", f"SELECT set_config('app.tenant_id', {q(tenant)}, true);"]
    sql += rows("patient_access.patients", export.get("patients", {}), tenant, facility)
    sql += rows("orders_medication.dispensations", export.get("pharmacyDispensations", {}), tenant, facility)
    sql.append("COMMIT;")
    return "\n".join(sql) + "\n"


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("export_json")
    ap.add_argument("--tenant", default="ten_opes_demo_sandbox")
    ap.add_argument("--facility", default="fac_demo_site_01")
    a = ap.parse_args()
    sys.stdout.write(convert(json.load(open(a.export_json)), a.tenant, a.facility))
