# Errors

Errors are RFC 9457 problem details with media type `application/problem+json`.

```json
{ "type": "https://opeshealth.example/problems/not-found", "title": "NOT_FOUND", "status": 404, "detail": "..." }
```

| Field | Type | Required |
|---|---|---|
| `detail` | string | no |
| `instance` | string | no |
| `status` | integer | no |
| `title` | string | no |
| `type` | string (uri) | no |

| Status | Meaning |
|---|---|
| 400 | Invalid request (validation failed, missing `Idempotency-Key`, bad cursor or enum value) |
| 401 | No verified identity |
| 403 | Role or facility scope does not allow the action |
| 404 | Not found, or the module API is not enabled for the tenant |
| 409 | Conflict (idempotency key reused with a different request, version or state conflict) |
| 412 | Precondition failed (stale `If-Match` version) |

Error messages never contain SQL, stack traces or other tenants' data.
