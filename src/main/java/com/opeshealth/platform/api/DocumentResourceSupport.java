package com.opeshealth.platform.api;

import com.opeshealth.platform.application.DocumentStore;
import com.opeshealth.platform.application.DocumentStore.Doc;
import com.opeshealth.platform.application.DocumentStore.Resource;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shared behaviour for module REST controllers: per-tenant feature flag gate (default OFF => 404),
 * Idempotency-Key handling, If-Match optimistic concurrency, JSON mapping. Contains no domain rules.
 */
public abstract class DocumentResourceSupport {

    public record DocInput(String id, String facilityId, Map<String, Object> data) {}

    public record DocView(String id, String tenantId, String facilityId, long version, String createdAt, String updatedAt,
                          JsonNode data) {}

    public record PageView(List<DocView> items, String nextCursor) {}

    private final DocumentStore store;
    private final TenantFeatureFlags flags;
    private final JsonMapper mapper;
    private final Resource resource;
    private final String flag;
    private final boolean idempotencyRequired;

    protected DocumentResourceSupport(DocumentStore store, TenantFeatureFlags flags, JsonMapper mapper, Resource resource,
                                      boolean idempotencyRequired) {
        this.store = store;
        this.flags = flags;
        this.mapper = mapper;
        this.resource = resource;
        this.flag = "api." + resource.module();
        this.idempotencyRequired = idempotencyRequired;
    }

    /** D292: the same staff roles every typed module uses (PatientService/StockService READ_ROLES and WRITE_ROLES); a patient, partner or role-less token gets 403. */
    public static final java.util.Set<String> READ_ROLES = java.util.Set.of("admin", "clinician", "saas_admin");
    public static final java.util.Set<String> WRITE_ROLES = java.util.Set.of("admin", "clinician");

    private TenantContext gate(java.util.Set<String> roles) {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, flag)) {
            throw new DocumentStoreException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        }
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new RoleNotPermittedException();
        return ctx;
    }

    protected PageView doList(String cursor, int limit) {
        TenantContext ctx = gate(READ_ROLES);
        DocumentStore.Page p = store.list(ctx, resource, cursor, limit);
        return new PageView(p.items().stream().map(d -> view(ctx, d)).toList(), p.nextCursor());
    }

    protected DocView doGet(String id) {
        TenantContext ctx = gate(READ_ROLES);
        return view(ctx, store.get(ctx, resource, id));
    }

    protected DocView doCreate(DocInput in, String idempotencyKey) {
        TenantContext ctx = gate(WRITE_ROLES);
        if (idempotencyRequired && (idempotencyKey == null || idempotencyKey.isBlank())) {
            throw new DocumentStoreException(Kind.INVALID, "Idempotency-Key header is required");
        }
        String json = mapper.writeValueAsString(in.data() == null ? Map.of() : in.data());
        return view(ctx, store.create(ctx, resource, in.id(), in.facilityId(), json, idempotencyKey));
    }

    protected DocView doUpdate(String id, long ifMatch, DocInput in) {
        TenantContext ctx = gate(WRITE_ROLES);
        String json = mapper.writeValueAsString(in.data() == null ? Map.of() : in.data());
        return view(ctx, store.update(ctx, resource, id, ifMatch, json));
    }

    private DocView view(TenantContext ctx, Doc d) {
        return new DocView(d.id(), ctx.tenantId(), d.facilityId(), d.version(), d.createdAt(), d.updatedAt(),
                mapper.readTree(d.dataJson()));
    }
}
