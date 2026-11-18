package com.opeshealth.analytics_ai.application;

import com.opeshealth.analytics_ai.application.AiPorts.AiModelPort;
import com.opeshealth.analytics_ai.domain.RegexScrubber;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Module 84 inference entry point. Order is fixed: flag api.ai_services (404) -> role (403) -> body (400) -> tenant AI terms (403) -> model configured (503)
 * -> mandatory regex scrub (RegexScrubber, the existing scrubbing service) -> model call with SCRUBBED text only -> re-scrub of the output -> stored as a
 * suggestion that is PENDING_REVIEW until a clinician records ACCEPT / EDIT / REJECT in the governance decision log (suggestionRef = suggestion id).
 * The raw input is never stored (hash of the scrubbed input only). Nothing here writes to a clinical record.
 */
public class AiSuggestionService {
    static final Set<String> ROLES = Set.of("admin", "clinician");

    public record Suggestion(UUID id, String facilityId, String purpose, String modelName, String adapter, String inputHash, int redactionCount, String text, String requestedBy,
                             Instant createdAt, String requestHash, String decision) {
        public String status() { return decision == null ? "PENDING_REVIEW" : decision; }
    }

    public interface Store {
        Optional<Suggestion> findByKey(String tenantId, String key);
        void insert(String tenantId, String key, Suggestion s);
        /** Includes the latest decision from the governance log, or null. */
        Optional<Suggestion> find(String tenantId, UUID id);
    }

    private final TenantFeatureFlags flags;
    private final TenantScopedTransactions tx;
    private final Store store;
    private final AiModelPort model;
    private final AuditRecorder audit;
    private final String modelName, adapter;

    public AiSuggestionService(TenantFeatureFlags flags, TenantScopedTransactions tx, Store store, AiModelPort model, AuditRecorder audit, String modelName, String adapter) {
        this.flags = flags; this.tx = tx; this.store = store; this.model = model; this.audit = audit; this.modelName = modelName; this.adapter = adapter;
    }

    private void gate(TenantContext ctx) {
        if (!flags.isEnabled(ctx, "api.ai_services")) throw new DocumentStoreException(Kind.NOT_FOUND, "ai_services API not enabled for this tenant");
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new AiAccessException("role not permitted");
    }

    public Suggestion suggest(TenantContext ctx, String idemKey, String facilityId, String purpose, String text, String patientNameHint) {
        gate(ctx);
        if (idemKey == null || idemKey.isBlank() || idemKey.length() > 120) throw new DocumentStoreException(Kind.INVALID, "Idempotency-Key header is required (max 120 characters)");
        String purp = purpose == null ? "" : purpose.trim(), in = text == null ? "" : text.trim(), fac = facilityId == null || facilityId.isBlank() ? null : facilityId.trim();
        if (purp.isEmpty() || purp.length() > 80) throw new DocumentStoreException(Kind.INVALID, "purpose is required (max 80 characters)");
        if (in.isEmpty() || in.length() > 8000) throw new DocumentStoreException(Kind.INVALID, "text is required (max 8000 characters)");
        if (fac != null && !ctx.canAccessFacility(fac)) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
        String req = IdempotencyKeys.sha256("suggest|" + fac + "|" + purp + "|" + IdempotencyKeys.sha256(in) + "|" + patientNameHint);
        var prior = tx.execute(ctx, () -> store.findByKey(ctx.tenantId(), idemKey));
        if (prior.isPresent()) {
            if (prior.get().facilityId() != null && !ctx.canAccessFacility(prior.get().facilityId())) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");   // D521 replay re-check
            if (!prior.get().requestHash().equals(req)) throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
            return tx.execute(ctx, () -> store.find(ctx.tenantId(), prior.get().id())).orElse(prior.get());
        }
        if (!flags.aiEnabled(ctx)) throw new AiTermsNotSigned();
        if (modelName == null || modelName.isBlank() || "none".equals(adapter)) throw new AiNotConfiguredException("no AI model is configured");
        RegexScrubber.Result s1 = RegexScrubber.scrub(in, patientNameHint);
        String out = RegexScrubber.scrub(model.complete(modelName, s1.scrubbedText()), patientNameHint).scrubbedText();   // outside the DB transaction: no connection held during the call
        if (out.length() > 8000) out = out.substring(0, 8000);
        final String safe = out;
        return tx.execute(ctx, () -> {
            Suggestion sg = new Suggestion(UUID.randomUUID(), fac, purp, modelName, adapter, IdempotencyKeys.sha256(s1.scrubbedText()), s1.redactionCount(), safe, ctx.actorId(), Instant.now(), req, null);
            store.insert(ctx.tenantId(), idemKey, sg);
            audit.record(ctx, fac, "UPDATE_SYSTEM_CONFIG", sg.id().toString(), "AI suggestion generated (" + purp + ", model " + modelName + "); awaiting clinician decision");
            return sg;
        });
    }

    public Suggestion get(TenantContext ctx, UUID id) {
        gate(ctx);
        return tx.execute(ctx, () -> store.find(ctx.tenantId(), id)).filter(x -> x.facilityId() == null || ctx.canAccessFacility(x.facilityId()))
                .orElseThrow(() -> new DocumentStoreException(Kind.NOT_FOUND, "AI suggestion not found"));
    }

    /** Distinct type so the advice maps it like the NER endpoint (403, same wording). */
    static final class AiTermsNotSigned extends AiNerScrubService.AiDisabledException {
        AiTermsNotSigned() { super("AI is disabled for this tenant (terms not signed)"); }
    }
}
