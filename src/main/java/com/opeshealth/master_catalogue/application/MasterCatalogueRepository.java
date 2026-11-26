package com.opeshealth.master_catalogue.application;

import com.opeshealth.master_catalogue.domain.MasterCatalogue.Item;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Status;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Type;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Port; every call runs inside the service's tenant-scoped transaction (platform writes additionally with the platform actor bound). */
public interface MasterCatalogueRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    record HistoryEntry(long id, long version, String action, String actor, Instant at, String snapshot) {}

    record Proposal(String tenantId, String id, Type type, String proposedName, String detail, String catalogueItemId, String status, String masterItemId,
                    String createdBy, Instant createdAt, String decidedBy, Instant decidedAt, String note) {}

    /** The master columns of one tenant catalogue item. */
    record Link(String itemId, String kind, String code, String name, String masterItemId, String masterStatus, String masterName) {}

    /** Binds the verified platform actor for this transaction (RLS write policy). */
    void bindPlatformActor(String actor);

    // master
    List<Item> all(Type type);
    Optional<Item> find(String id, boolean forUpdate);
    Optional<Item> findLiveByKey(Type type, String nameKey);
    void insert(Item i);
    boolean save(Item before, Item after);
    void history(Item i, String action, String actor, Instant at);
    Page<Item> list(Type type, Status status, String q, String cursor, int limit);
    Page<HistoryEntry> history(String id, String cursor, int limit);

    // proposals
    void insertProposal(Proposal p);
    Optional<Proposal> findProposal(String id, boolean forUpdate);
    Optional<Proposal> openProposalFor(String tenantId, String catalogueItemId);
    void decide(String tenantId, String id, String status, String masterItemId, String actor, Instant at, String note);
    /** {@code tenantId} null = every tenant (platform actor only). */
    Page<Proposal> proposals(String tenantId, String status, String cursor, int limit);

    // tenant links (revenue_cycle.catalogue_item master columns)
    Map<String, Link> links(String tenantId, Collection<String> itemIds);
    Optional<Link> link(String tenantId, String itemId, boolean forUpdate);
    Optional<Link> linkedTo(String tenantId, String masterItemId);
    List<Link> unlinked(String tenantId, int limit);
    /** Items of a kind whose code equals {@code code} or whose lower-cased name equals {@code name}. */
    Optional<Link> sameItem(String tenantId, String kind, String code, String name);
    void setLink(String tenantId, String itemId, String masterItemId, String masterStatus, Instant at);
    /** Applies decided, not yet applied proposals to this tenant's items (accepted/merged -> linked unless the master is already linked; rejected -> unmatched). */
    int applyDecisions(String tenantId, Instant at);
}
