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

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, flag)) {
            throw new DocumentStoreException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        }
        return ctx;
    }

    protected PageView doList(String cursor, int limit) {
        TenantContext ctx = gate();
        DocumentStore.Page p = store.list(ctx, resource, cursor, limit);
        return new PageView(p.items().stream().map(d -> view(ctx, d)).toList(), p.nextCursor());
    }

    protected DocView doGet(String id) {
        TenantContext ctx = gate();
        return view(ctx, store.get(ctx, resource, id));
    }

    protected DocView doCreate(DocInput in, String idempotencyKey) {
        TenantContext ctx = gate();
        if (idempotencyRequired && (idempotencyKey == null || idempotencyKey.isBlank())) {
            throw new DocumentStoreException(Kind.INVALID, "Idempotency-Key header is required");
        }
        String json = mapper.writeValueAsString(in.data() == null ? Map.of() : in.data());
        return view(ctx, store.create(ctx, resource, in.id(), in.facilityId(), json, idempotencyKey));
    }

    protected DocView doUpdate(String id, long ifMatch, DocInput in) {
        TenantContext ctx = gate();
        String json = mapper.writeValueAsString(in.data() == null ? Map.of() : in.data());
        return view(ctx, store.update(ctx, resource, id, ifMatch, json));
    }

    private DocView view(TenantContext ctx, Doc d) {
        return new DocView(d.id(), ctx.tenantId(), d.facilityId(), d.version(), d.createdAt(), d.updatedAt(),
                mapper.readTree(d.dataJson()));
    }
}
