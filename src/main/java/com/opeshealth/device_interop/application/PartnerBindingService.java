package com.opeshealth.device_interop.application;

import com.opeshealth.device_interop.application.DeviceInteropException.Kind;
import com.opeshealth.device_interop.application.DeviceInteropRepository.Binding;
import com.opeshealth.device_interop.application.DeviceInteropRepository.Page;
import com.opeshealth.device_interop.application.Ports.PartnerRegistry.PartnerRef;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Partner authentication for device interoperability. Reuses the module 86 interop partner registry (research_ctms): an admin binds a caller (the JWT subject of a
 * device or middleware service account) to an ACTIVE registered partner for one channel and one facility.
 * <ul>
 *   <li>{@code lab_results} and {@code vitals}: ingest is refused (403) unless the caller has an active binding whose partner is still active; data lands only in the
 *       binding's facility. {@code vitals} additionally requires a partner of protocol HL7-FHIR-R4.</li>
 *   <li>{@code dicomweb}: the per-tenant allowed DICOMweb hosts are the hosts of the https base URLs of active partners bound to this channel. No host is allowed
 *       until one is configured, and the platform never calls any of them (references only).</li>
 * </ul>
 * Admin only. Audit: {@code UPDATE_SYSTEM_CONFIG} (an existing action of the governance audit catalogue).
 */
public class PartnerBindingService {
    public static final Set<String> ROLES = Set.of("admin");
    public static final String LAB = "lab_results";
    public static final String VITALS = "vitals";
    public static final String DICOMWEB = "dicomweb";
    public static final Set<String> CHANNELS = Set.of(LAB, VITALS, DICOMWEB);
    public static final String FHIR_PROTOCOL = "HL7-FHIR-R4";
    public static final String NOT_BOUND = "caller is not bound to an active interop partner for this channel";

    public record Input(Long partnerId, String channel, String actorId, String facilityId) {}
    /** An authenticated ingest caller: its binding and the (active) partner. */
    public record Caller(Binding binding, PartnerRef partner) {}

    private final TenantScopedTransactions tx;
    private final DeviceInteropRepository repo;
    private final Ports.PartnerRegistry partners;
    private final IdempotencyKeys idem;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public PartnerBindingService(TenantScopedTransactions tx, DeviceInteropRepository repo, Ports.PartnerRegistry partners, IdempotencyKeys idem, Clock clock) {
        this.tx = tx; this.repo = repo; this.partners = partners; this.idem = idem; this.clock = clock;
    }

    public PartnerBindingService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    public Binding create(TenantContext ctx, Input in, String key) {
        Support.requireRole(ctx, ROLES);
        if (in.partnerId() == null || in.partnerId() <= 0) throw new DeviceInteropException(Kind.INVALID, "partnerId is required");
        if (in.channel() == null || !CHANNELS.contains(in.channel())) throw new DeviceInteropException(Kind.INVALID, "channel must be lab_results, vitals or dicomweb");
        boolean dicom = DICOMWEB.equals(in.channel());
        if (dicom && in.actorId() != null) throw new DeviceInteropException(Kind.INVALID, "a dicomweb binding has no actorId (it configures an allowed host, not a caller)");
        if (!dicom && (in.actorId() == null || in.actorId().isBlank() || in.actorId().length() > 120)) throw new DeviceInteropException(Kind.INVALID, "actorId is required (at most 120 characters)");
        if (!dicom && (in.facilityId() == null || in.facilityId().isBlank())) throw new DeviceInteropException(Kind.INVALID, "facilityId is required for lab_results and vitals bindings");
        if (in.facilityId() != null && (in.facilityId().length() > 64 || !ctx.canAccessFacility(in.facilityId()))) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("device-interop-binding|" + in);
            String prior = Support.replay(idem, ctx, key, hash);
            if (prior != null) return repo.findBinding(ctx.tenantId(), prior, false).orElseThrow();
            PartnerRef p = partners.find(ctx.tenantId(), in.partnerId()).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "interop partner not found"));
            if (!p.active()) throw new DeviceInteropException(Kind.INVALID, "interop partner is inactive");
            if (VITALS.equals(in.channel()) && !FHIR_PROTOCOL.equals(p.protocol())) throw new DeviceInteropException(Kind.INVALID, "a vitals binding needs a partner of protocol " + FHIR_PROTOCOL);
            if (dicom && httpsHost(p.baseUrl()) == null) throw new DeviceInteropException(Kind.INVALID, "the partner base URL is not an https URL with a host");
            if (!dicom && repo.findActiveBinding(ctx.tenantId(), in.channel(), in.actorId().trim()).isPresent())
                throw new DeviceInteropException(Kind.IDEMPOTENCY_CONFLICT, "this caller already has an active binding for this channel");
            Instant now = Support.now(clock);
            Binding b = new Binding(UUID.randomUUID().toString(), p.id(), in.channel(), dicom ? null : in.actorId().trim(), in.facilityId(), true, ctx.actorId(), now, ctx.actorId(), now, 1);
            repo.insertBinding(ctx.tenantId(), b);
            audit.record(ctx, b.facilityId(), "UPDATE_SYSTEM_CONFIG", b.id(), "Device interop partner binding " + b.id() + " created (channel " + b.channel() + ", partner " + b.partnerId() + ")");
            if (key != null && idem != null) idem.remember(ctx.tenantId(), key, hash, b.id());
            return b;
        });
    }

    public Binding setActive(TenantContext ctx, String id, long version, Boolean active) {
        Support.requireRole(ctx, ROLES);
        if (active == null) throw new DeviceInteropException(Kind.INVALID, "active is required");
        return tx.execute(ctx, () -> {
            Binding b = repo.findBinding(ctx.tenantId(), id, true).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "binding not found"));
            if (b.facilityId() != null && !ctx.canAccessFacility(b.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (b.version() != version) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            if (active && !b.active() && b.actorId() != null && repo.findActiveBinding(ctx.tenantId(), b.channel(), b.actorId()).isPresent())
                throw new DeviceInteropException(Kind.IDEMPOTENCY_CONFLICT, "this caller already has an active binding for this channel");
            Binding a = new Binding(b.id(), b.partnerId(), b.channel(), b.actorId(), b.facilityId(), active, b.createdBy(), b.createdAt(), ctx.actorId(), Support.now(clock), b.version());
            if (!repo.saveBinding(ctx.tenantId(), b, a)) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, b.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "Device interop partner binding " + id + (active ? " activated" : " deactivated"));
            return repo.findBinding(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public Binding get(TenantContext ctx, String id) {
        Support.requireRole(ctx, ROLES);
        return tx.execute(ctx, () -> repo.findBinding(ctx.tenantId(), id, false).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "binding not found")));
    }

    public Page<Binding> list(TenantContext ctx, String channel, String cursor, int limit) {
        Support.requireRole(ctx, ROLES);
        if (channel != null && !CHANNELS.contains(channel)) throw new DeviceInteropException(Kind.INVALID, "invalid channel");
        return tx.execute(ctx, () -> repo.bindings(ctx.tenantId(), channel, cursor, Support.bounded(limit)));
    }

    // ---- used by the ingest services, INSIDE their tenant transaction ----

    /** Authenticates the caller for an ingest channel: an active binding of this JWT subject to a still-active partner, in a facility the caller may access. */
    Caller authenticate(TenantContext ctx, String channel) {
        Binding b = repo.findActiveBinding(ctx.tenantId(), channel, ctx.actorId()).orElseThrow(() -> new DeviceInteropException(Kind.FORBIDDEN, NOT_BOUND));
        PartnerRef p = partners.find(ctx.tenantId(), b.partnerId()).filter(PartnerRef::active).orElseThrow(() -> new DeviceInteropException(Kind.FORBIDDEN, NOT_BOUND));
        if (VITALS.equals(channel) && !FHIR_PROTOCOL.equals(p.protocol())) throw new DeviceInteropException(Kind.FORBIDDEN, NOT_BOUND);
        if (b.facilityId() == null || !ctx.canAccessFacility(b.facilityId())) throw new DeviceInteropException(Kind.FORBIDDEN, NOT_BOUND);
        return new Caller(b, p);
    }

    /** The tenant's allowed DICOMweb hosts (lower case): hosts of active partners bound to the dicomweb channel. Empty = nothing allowed. */
    Set<String> allowedDicomWebHosts(String tenantId) {
        Set<String> hosts = new LinkedHashSet<>();
        for (Binding b : repo.activeBindings(tenantId, DICOMWEB)) partners.find(tenantId, b.partnerId()).filter(PartnerRef::active).map(p -> httpsHost(p.baseUrl())).ifPresent(hosts::add);
        return hosts;
    }

    static String httpsHost(String url) {
        if (url == null) return null;
        try {
            URI u = URI.create(url.trim());
            return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null && u.getUserInfo() == null ? u.getHost().toLowerCase(Locale.ROOT) : null;
        } catch (IllegalArgumentException e) { return null; }
    }
}
