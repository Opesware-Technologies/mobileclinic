package com.opeshealth.platform.application.mobileshell;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.mobileshell.MobileShellRepository.Acceptance;
import com.opeshealth.platform.application.mobileshell.MobileShellRepository.Facility;
import com.opeshealth.platform.application.mobileshell.MobileShellRepository.PrivacyRequest;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Mobile app shell (flag api.mobile_practitioner, checked by the controller):
 * <ul>
 *   <li>versioned privacy-notice / terms acceptance per user (staff and patient audiences); the current versions are configuration, so publishing a new
 *       version re-prompts every user at their next app start;</li>
 *   <li>patient privacy-rights requests (data export, account deletion) recorded for an administrator to process (nothing is exported or deleted here);</li>
 *   <li>the caller's facilities with their display names (the app's facility switcher).</li>
 * </ul>
 * The actor always comes from the verified token. Roles are placeholders (D37). Writes are audited and publish an outbox event (ids only).
 */
public class MobileShellService {
    public static final Set<String> STAFF_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll",
            "accountant", "research_officer", "saas_admin", "platform_admin");
    public static final Set<String> PATIENT_ROLES = Set.of("patient");
    public static final Set<String> TYPES = Set.of("export", "deletion");
    static final Pattern VERSION = Pattern.compile("^[A-Za-z0-9._-]{1,40}$");

    public record Policy(String audience, String currentVersion, String policyUrl, String acceptedVersion, String acceptedAt, boolean accepted) {}
    public record Accepted(Policy policy, boolean created) {}
    public record Created(PrivacyRequest request, boolean created) {}
    public record Versions(String staffVersion, String patientVersion, String staffUrl, String patientUrl) {
        public Versions {
            if (staffVersion == null || !VERSION.matcher(staffVersion).matches() || patientVersion == null || !VERSION.matcher(patientVersion).matches())
                throw new IllegalArgumentException("policy versions must match " + VERSION.pattern());
        }
    }

    /** Outbox port (ids only). */
    public interface Events { void publish(TenantContext ctx, String aggregateType, String aggregateId, String eventType, String payloadJson); }

    private final TenantScopedTransactions tx;
    private final MobileShellRepository repo;
    private final IdempotencyKeys idempotency;
    private final Events events;
    private final AuditRecorder audit;
    private final Versions versions;
    private final Clock clock;

    public MobileShellService(TenantScopedTransactions tx, MobileShellRepository repo, IdempotencyKeys idempotency, Events events, AuditRecorder audit, Versions versions, Clock clock) {
        this.tx = tx; this.repo = repo; this.idempotency = idempotency; this.events = events; this.audit = audit == null ? AuditRecorder.NONE : audit; this.versions = versions; this.clock = clock;
    }

    /** Staff or patient (a patient-only token is the patient audience). */
    public void authorizeAny(TenantContext ctx) { audience(ctx); }

    public void authorizeStaff(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(STAFF_ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    public void authorizePatient(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(PATIENT_ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    static String audienceOf(Set<String> roles) {
        if (roles.stream().anyMatch(STAFF_ROLES::contains)) return "staff";
        if (roles.stream().anyMatch(PATIENT_ROLES::contains)) return "patient";
        return null;
    }

    private String audience(TenantContext ctx) {
        String a = audienceOf(ctx.roles());
        if (a == null) throw new Failure(Kind.FORBIDDEN, "role not permitted");
        return a;
    }

    private String current(String audience) { return "staff".equals(audience) ? versions.staffVersion() : versions.patientVersion(); }
    private String url(String audience) { return "staff".equals(audience) ? versions.staffUrl() : versions.patientUrl(); }

    private Policy policy(String audience, Acceptance latestOrCurrent) {
        String cur = current(audience);
        boolean ok = latestOrCurrent != null && cur.equals(latestOrCurrent.version());
        return new Policy(audience, cur, url(audience), latestOrCurrent == null ? null : latestOrCurrent.version(),
                latestOrCurrent == null ? null : latestOrCurrent.acceptedAt().toString(), ok);
    }

    public Policy policy(TenantContext ctx) {
        String a = audience(ctx);
        return tx.execute(ctx, () -> {
            var exact = repo.findAcceptance(ctx.tenantId(), ctx.actorId(), a, current(a));
            return policy(a, exact.orElseGet(() -> repo.latestAcceptance(ctx.tenantId(), ctx.actorId(), a).orElse(null)));
        });
    }

    /** Accepting is naturally idempotent (one row per actor and version): a repeat answers the existing acceptance. Only the CURRENT version can be accepted (409 otherwise). */
    public Accepted accept(TenantContext ctx, String version, String appVersion) {
        String a = audience(ctx);
        if (version == null || !VERSION.matcher(version).matches()) throw new Failure(Kind.INVALID, "version is required");
        if (appVersion != null && (appVersion.isBlank() || appVersion.length() > 40)) throw new Failure(Kind.INVALID, "appVersion must be 1-40 characters");
        if (!version.equals(current(a))) throw new Failure(Kind.STATE_CONFLICT, "version " + version + " is not the current " + a + " policy version (" + current(a) + ")");
        return tx.execute(ctx, () -> {
            var prior = repo.findAcceptance(ctx.tenantId(), ctx.actorId(), a, version);
            if (prior.isPresent()) return new Accepted(policy(a, prior.get()), false);
            Acceptance acc = new Acceptance(a, version, Instant.now(clock).truncatedTo(ChronoUnit.MICROS), appVersion);
            repo.insertAcceptance(ctx.tenantId(), ctx.actorId(), acc);
            events.publish(ctx, "policy_acceptance", ctx.actorId(), "platform.policy.accepted", "{\"audience\":\"" + a + "\",\"version\":\"" + version + "\"}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "policy:" + a + ":" + version, "Privacy notice and terms version " + version + " accepted (" + a + ")");
            return new Accepted(policy(a, acc), true);
        });
    }

    /** Patient privacy rights (GDPR Art. 15/17/20; Cameroon Law 2024-017): the request is recorded for an administrator; one open request per type (a repeat answers the open one). */
    public Created request(TenantContext ctx, String type, String note, String idempotencyKey) {
        authorizePatient(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 200) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (type == null || !TYPES.contains(type)) throw new Failure(Kind.INVALID, "type must be export or deletion");
        String n = note == null || note.isBlank() ? null : note.strip();
        if (n != null && n.length() > 500) throw new Failure(Kind.INVALID, "note must be at most 500 characters");
        String hash = IdempotencyKeys.sha256("privacy-request|" + ctx.actorId() + "|" + type + "|" + (n == null ? "" : n));
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return new Created(repo.findRequest(ctx.tenantId(), ctx.actorId(), prior.get().resultId())
                        .orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource")), false);
            }
            var open = repo.openRequest(ctx.tenantId(), ctx.actorId(), type);
            if (open.isPresent()) {
                idempotency.remember(ctx.tenantId(), idempotencyKey, hash, open.get().id());
                return new Created(open.get(), false);
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            PrivacyRequest r = new PrivacyRequest(UUID.randomUUID().toString(), ctx.actorId(), type, "received", n, now, now, 1);
            repo.insertRequest(ctx.tenantId(), r);
            events.publish(ctx, "privacy_request", r.id(), "platform.privacy_request.received", "{\"requestId\":\"" + r.id() + "\",\"type\":\"" + type + "\"}");
            audit.record(ctx, null, "export".equals(type) ? "EXPORT_DATA" : "UPDATE_PATIENT", "privacy-request:" + r.id(),
                    ("export".equals(type) ? "Data export" : "Account deletion") + " requested by the patient (pending administrator processing)");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, r.id());
            return new Created(r, true);
        });
    }

    public List<PrivacyRequest> requests(TenantContext ctx) {
        authorizePatient(ctx);
        return tx.execute(ctx, () -> repo.listRequests(ctx.tenantId(), ctx.actorId()));
    }

    /** The caller's facilities with display names ("*" = every facility of the tenant). An allowed id without a facility row is returned with its id as name. */
    public List<Facility> facilities(TenantContext ctx) {
        authorizeStaff(ctx);
        boolean all = ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES);
        List<String> ids = all ? null : ctx.allowedFacilityIds().stream().sorted().toList();
        if (ids != null && ids.isEmpty()) return List.of();
        return tx.execute(ctx, () -> {
            List<Facility> found = repo.facilities(ctx.tenantId(), ids);
            if (all) return found;
            List<Facility> out = new ArrayList<>(found);
            for (String id : ids) if (found.stream().noneMatch(f -> f.facilityId().equals(id))) out.add(new Facility(id, id, null));
            out.sort(java.util.Comparator.comparing(Facility::name, String.CASE_INSENSITIVE_ORDER));
            return out;
        });
    }
}
