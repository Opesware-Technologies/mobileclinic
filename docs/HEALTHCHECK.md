# Health checks (actuator)

Source of truth: `src/main/resources/application.yml`, `config/application-prod.yml`, `SecurityConfig`. Nothing here was run against a live system.

## Endpoints
| Endpoint | Auth in `keycloak` mode | Use |
|---|---|---|
| `GET /actuator/health/liveness` | anonymous (`/actuator/health/**` is the only open path) | container HEALTHCHECK, Cloud Run / Kubernetes liveness: the JVM and Spring context are up. Needs `management.endpoint.health.probes.enabled=true` (set in `config/application-prod.yml`) |
| `GET /actuator/health/readiness` | anonymous | load balancer readiness: the app accepts traffic |
| `GET /actuator/health` | anonymous | aggregate status. With the prod profile `show-details: never`, the body is only `{"status":"UP"}`. The shipped default is `show-details: always`, which would show datasource and disk details to anonymous callers (SECURITY_REVIEW finding 2): preflight fails on it |
| `GET /actuator/info` | JWT required | version string only |
| `/actuator/metrics`, `/actuator/prometheus` | JWT required; NOT exposed by the prod profile | enable only with a scrape identity and a plan (runbook section 11) |

## What a green check does and does not prove
- UP means the process is running and the datasource answers `SELECT 1`. It does NOT prove: that migrations are complete, that RLS is active, that Keycloak is reachable (token validation fetches the issuer keys lazily), that the outbox relay or webhook worker runs (both OFF by default), or that any tenant flag is on.
- Therefore the runbook adds functional smoke checks (section 9): migration state, role attributes, a 401 without a token, an authenticated `GET /api/v1/platform/api-flags`.

## Commands (read-only)
```
# container-local (what the Dockerfile HEALTHCHECK runs)
wget -q -O /dev/null http://127.0.0.1:8080/actuator/health/liveness && echo live
# from a monitoring host
curl -fsS https://<api-host>/actuator/health/readiness
# must be refused without a token (proves keycloak mode is active)
curl -s -o /dev/null -w '%{http_code}\n' https://<api-host>/api/v1/platform/api-flags      # expect 401
```

## Alerting suggestions (owner to tune; no thresholds are decided)
- Uptime probe on readiness from outside the network, 1 minute interval.
- 5xx rate (the existing terraform policy `api_5xx` alerts above 5 per 5 minutes: placeholder number).
- Database connection failures and a DB CPU/disk alarm on the Postgres instance.
- Outbox backlog (`platform.outbox_events where published_at is null`) once `opes.jobs.enabled` is on.
