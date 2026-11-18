package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.InteropPartnerRepository.Partner;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.domain.FhirBundleDryRun;
import java.util.List;
import java.util.Set;

/** Module 86: partner endpoint registry (clinic-entered; nothing is ever called) and the FHIR dry-run validator (stores nothing). Admin only. */
public class InteropPartnerService {
    public static final Set<String> ROLES = Set.of("admin");
    public static final Set<String> PROTOCOLS = Set.of("HL7-FHIR-R4", "DHIS2-REST", "MINSANTE-MPI-SOAP/REST");
    private final TenantScopedTransactions tx;
    private final InteropPartnerRepository repo;
    private final ResearchEvents events;
    private final IdempotencyKeys idempotency;

    public InteropPartnerService(TenantScopedTransactions tx, InteropPartnerRepository repo, ResearchEvents events, IdempotencyKeys idempotency) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency;
    }

    public static void requireRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
    }

    private static void check(String name, String url) {
        if (name == null || name.isBlank() || name.length() > 120) throw new ResearchException(Kind.INVALID, "name is required (max 120 characters)");
        if (url == null || !url.startsWith("https://") || url.length() > 500) throw new ResearchException(Kind.INVALID, "baseUrl must be an https:// URL (max 500 characters)");
    }

    public Partner create(TenantContext ctx, String name, String protocol, String baseUrl, Boolean active, String key) {
        requireRole(ctx);
        if (key == null || key.isBlank()) throw new ResearchException(Kind.INVALID, "Idempotency-Key header is required");
        check(name, baseUrl);
        if (protocol == null || !PROTOCOLS.contains(protocol)) throw new ResearchException(Kind.INVALID, "invalid protocol");
        final boolean isActive = active == null || active;
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("interop-partner|" + name + "|" + protocol + "|" + baseUrl + "|" + isActive);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new ResearchException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return get(ctx, Long.parseLong(prior.get().resultId()));
            }
            Partner p = repo.insert(ctx.tenantId(), name.trim(), protocol, baseUrl, isActive, ctx.actorId());
            events.publish(ctx, null, String.valueOf(p.id()), "interop_partner", "research_ctms.interop_partner.created", "{\"partnerId\":" + p.id() + "}");
            idempotency.remember(ctx.tenantId(), key, hash, String.valueOf(p.id()));
            return p;
        });
    }

    public List<Partner> list(TenantContext ctx, long afterId, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), afterId, limit));
    }

    public Partner get(TenantContext ctx, long id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.find(ctx.tenantId(), id).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "partner endpoint not found")));
    }

    public Partner update(TenantContext ctx, long id, int ifMatchVersion, String name, String protocol, String baseUrl, boolean active) {
        requireRole(ctx);
        check(name, baseUrl);
        if (protocol != null && !PROTOCOLS.contains(protocol)) throw new ResearchException(Kind.INVALID, "invalid protocol");
        return tx.execute(ctx, () -> {
            repo.find(ctx.tenantId(), id).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "partner endpoint not found"));
            Partner p = repo.update(ctx.tenantId(), id, ifMatchVersion, name.trim(), protocol, baseUrl, active).orElseThrow(() -> new ResearchException(Kind.VERSION_CONFLICT, "partner endpoint changed concurrently"));
            events.publish(ctx, null, String.valueOf(id), "interop_partner", "research_ctms.interop_partner.updated", "{\"partnerId\":" + id + "}");
            return p;
        });
    }

    /** Dry run only: validates structure, stores nothing, calls nothing. */
    public FhirBundleDryRun.Result dryRun(TenantContext ctx, Object payload) {
        requireRole(ctx);
        return FhirBundleDryRun.validate(payload);
    }
}
