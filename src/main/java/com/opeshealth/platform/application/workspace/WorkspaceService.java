package com.opeshealth.platform.application.workspace;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.Workspaces;
import java.time.Clock;
import java.util.*;

/**
 * Workspaces (services-based): GET the caller's resolved workspace for a facility, and an admin's GET/PUT of a facility's type and services.
 * HIDE, NEVER BLOCK: nothing here gates another endpoint. Kernel (no feature flag): with the backfill every existing facility has every service.
 * Role checks run before any header or body is read (controller calls authorize* first).
 */
public class WorkspaceService {
    /** Every staff login role (patients and integration partners have no staff workspace). */
    public static final Set<String> STAFF_ROLES = Set.of("saas_admin", "research_officer", "admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "pharmacy_assistant", "cashier",
            "lab_technician", "radiographer", "hr_payroll", "accountant");
    public static final Set<String> ADMIN_ROLES = Set.of("admin");

    public record Resolved(Workspaces.Workspace workspace, String etag) {}
    public record ServiceOption(String key, boolean common, String labelEn, String labelFr) {}
    public record FacilityServices(String facilityId, String facilityType, List<String> services, List<String> commonServices, List<String> typeDefaults,
                                   List<ServiceOption> available, long version) {}
    public record Change(String facilityType, List<String> services, String reason) {}

    public interface Events { void publish(TenantContext ctx, String facilityId, String eventType, String payloadJson); }

    private final TenantScopedTransactions tx;
    private final WorkspaceRepository repo;
    private final IdempotencyKeys idem;
    private final Events events;
    private final AuditRecorder audit;
    private final Clock clock;

    public WorkspaceService(TenantScopedTransactions tx, WorkspaceRepository repo, IdempotencyKeys idem, Events events, AuditRecorder audit, Clock clock) {
        this.tx = tx; this.repo = repo; this.idem = idem; this.events = events; this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock;
    }

    public static void authorizeStaff(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(STAFF_ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    public static void authorizeAdmin(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ADMIN_ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    private static void facilityAccess(TenantContext ctx, String facilityId) {
        if (facilityId == null || facilityId.isBlank() || facilityId.length() > 64) throw new Failure(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not permitted");
    }

    public Resolved workspace(TenantContext ctx, String facilityId) {
        authorizeStaff(ctx);
        facilityAccess(ctx, facilityId);
        return tx.execute(ctx, () -> {
            var f = repo.facility(facilityId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "facility not found"));
            var c = repo.catalogue();
            var w = Workspaces.resolve(c, f.facilityId(), f.facilityType(), f.services(), ctx.roles(), repo.override(Workspaces.normalizeType(f.facilityType())));
            return new Resolved(w, Workspaces.etag(w));
        });
    }

    public FacilityServices services(TenantContext ctx, String facilityId) {
        authorizeAdmin(ctx);
        facilityAccess(ctx, facilityId);
        return tx.execute(ctx, () -> view(repo.catalogue(), repo.facility(facilityId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "facility not found"))));
    }

    private static FacilityServices view(Workspaces.Catalogue c, WorkspaceRepository.Facility f) {
        String type = Workspaces.normalizeType(f.facilityType());
        var p = c.profiles().get(type);
        return new FacilityServices(f.facilityId(), type, Workspaces.enabled(c, f.services()),
                c.services().stream().filter(Workspaces.Service::common).map(Workspaces.Service::key).toList(), p == null ? List.of() : p.defaultServices(),
                c.services().stream().sorted(Comparator.comparingInt(Workspaces.Service::sortOrder)).map(s -> new ServiceOption(s.key(), s.common(), s.labelEn(), s.labelFr())).toList(),
                f.version());
    }

    /** PUT: If-Match (current version) and Idempotency-Key required. Turning a service off hides it; nothing is deleted. Audited (UPDATE_FACILITY) + outbox. */
    public FacilityServices setServices(TenantContext ctx, String facilityId, Long ifMatch, String idempotencyKey, Change in) {
        authorizeAdmin(ctx);
        facilityAccess(ctx, facilityId);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 200) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (ifMatch == null) throw new Failure(Kind.INVALID, "If-Match header (the current version) is required");
        if (in == null || in.services() == null) throw new Failure(Kind.INVALID, "services is required");
        if (in.facilityType() != null && !Workspaces.FACILITY_TYPES.contains(in.facilityType())) throw new Failure(Kind.INVALID, "unknown facilityType");
        if (in.reason() != null && in.reason().length() > 300) throw new Failure(Kind.INVALID, "reason is limited to 300 characters");
        String hash = IdempotencyKeys.sha256(facilityId + "|" + ifMatch + "|" + in.facilityType() + "|" + new TreeSet<>(in.services()));
        return tx.execute(ctx, () -> {
            var c = repo.catalogue();
            var prior = idem.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return view(c, repo.facility(facilityId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "facility not found")));
            }
            Set<String> optional = new HashSet<>(Workspaces.optionalServiceKeys(c));
            Set<String> common = new HashSet<>();
            c.services().stream().filter(Workspaces.Service::common).forEach(s -> common.add(s.key()));
            List<String> wanted = new ArrayList<>();
            for (String s : in.services()) {
                if (s == null) throw new Failure(Kind.INVALID, "services must not contain null");
                if (common.contains(s)) continue;   // always on, never stored
                if (!optional.contains(s)) throw new Failure(Kind.INVALID, "unknown service: " + s);
                if (!wanted.contains(s)) wanted.add(s);
            }
            wanted.sort(Comparator.comparingInt(Workspaces.optionalServiceKeys(c)::indexOf));
            var before = repo.facility(facilityId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "facility not found"));
            if (before.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + before.version());
            String type = in.facilityType() != null ? in.facilityType() : Workspaces.normalizeType(before.facilityType());
            if (!repo.updateServices(facilityId, type, wanted, ifMatch, clock.instant(), ctx.actorId()))
                throw new Failure(Kind.VERSION_CONFLICT, "facility changed concurrently");
            List<String> was = Workspaces.enabled(c, before.services());
            List<String> added = wanted.stream().filter(s -> !was.contains(s)).toList();
            List<String> removed = was.stream().filter(s -> !wanted.contains(s)).toList();
            audit.record(ctx, facilityId, "UPDATE_FACILITY", "facility:" + facilityId, "Workspace services changed: type " + Workspaces.normalizeType(before.facilityType()) + " -> " + type
                    + "; added " + added + "; hidden " + removed + " (hidden only, no data deleted)" + (in.reason() == null || in.reason().isBlank() ? "" : "; reason given"));
            events.publish(ctx, facilityId, "platform.facility.services_changed", "{\"facilityId\":\"" + facilityId + "\",\"facilityType\":\"" + type + "\",\"version\":" + (ifMatch + 1) + "}");
            idem.remember(ctx.tenantId(), idempotencyKey, hash, facilityId);
            return view(c, repo.facility(facilityId).orElseThrow());
        });
    }
}
