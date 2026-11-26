package com.opeshealth.master_catalogue.application;

import com.opeshealth.master_catalogue.application.MasterCatalogueRepository.HistoryEntry;
import com.opeshealth.master_catalogue.application.MasterCatalogueRepository.Link;
import com.opeshealth.master_catalogue.application.MasterCatalogueRepository.Page;
import com.opeshealth.master_catalogue.application.MasterCatalogueRepository.Proposal;
import com.opeshealth.master_catalogue.domain.MasterCatalogue;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Action;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Candidate;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Fields;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Indexed;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Item;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Status;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Type;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.CatalogueRepository;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Catalogue;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Anti-duplicate master catalogue. Platform side (platform_admin): curate entries (versioned, audited, never deleted: deprecate or merge), import, decide facility
 * proposals. Tenant side: typeahead search + batch match (read roles), and for the clinic admin: add a catalogue item FROM a master entry, link/unlink, propose an
 * unmatched item, auto-link existing items, and the onboarding import that reconciles an Excel/CSV file against the master list (dry run, then commit).
 * Role is always checked before any body is parsed (controllers call {@link #requireTenantWrite} / {@link #requirePlatform} first).
 */
public class MasterCatalogueService {
    public static final String PLATFORM_ROLE = "platform_admin";
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin", "system");
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    public static final int MAX_MATCH_ROWS = 500;
    public static final int MAX_CANDIDATES = 5;
    private static final long CACHE_MILLIS = 30_000;

    private final TenantScopedTransactions tx;
    private final MasterCatalogueRepository repo;
    private final CatalogueRepository catalogue;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;
    private final Map<Type, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(long at, List<Indexed> entries) {}

    public MasterCatalogueService(TenantScopedTransactions tx, MasterCatalogueRepository repo, CatalogueRepository catalogue, Clock clock) {
        this.tx = tx; this.repo = repo; this.catalogue = catalogue; this.clock = clock;
    }

    public MasterCatalogueService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit); return this; }

    // ------------------------------------------------------------------------------------------------------------------------------ records
    public record ItemInput(String type, Fields fields) {}
    public record MatchRow(String type, String name) {}
    public record MatchResult(int row, String type, String name, String normalized, String action, List<Candidate> candidates) {}
    public record ImportMasterResult(boolean dryRun, int created, int synonymsAdded, int duplicates, int rejected, List<Reject> rejects) {}
    public record Reject(int row, String reason) {}
    public record AutoLinkResult(boolean dryRun, int linked, int proposed, int review, int unchanged) {}
    public record Decision(int row, String action, String masterItemId) {}
    public record ReconcileRow(int row, String kind, String code, String name, String tariffCode, String action, String masterItemId, List<Candidate> candidates, String existingItemId, String status, String reason) {}
    public record ReconcileResult(boolean dryRun, List<ReconcileRow> rows, int created, int linked, int proposed, int skipped, int rejected) {}

    // ------------------------------------------------------------------------------------------------------------------------------ gates
    public void requirePlatform(TenantContext ctx) { if (!ctx.hasRole(PLATFORM_ROLE)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted"); }
    public void requireTenantRead(TenantContext ctx) { requireAny(ctx, READ_ROLES); }
    public void requireTenantWrite(TenantContext ctx) { requireAny(ctx, WRITE_ROLES); }

    private static void requireAny(TenantContext ctx, Set<String> roles) {
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }

    private <T> T platform(TenantContext ctx, Supplier<T> work) {
        requirePlatform(ctx);
        return tx.execute(ctx, () -> { repo.bindPlatformActor(ctx.actorId()); return work.get(); });
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static Type type(String s) {
        if (s == null || s.isBlank()) throw new RevenueException(Kind.INVALID, "type is required");
        Type t = Type.ofKind(s);
        if (t == null) throw new RevenueException(Kind.INVALID, "type must be drug, lab_test, imaging or service");
        return t;
    }

    public static Type typeOrNull(String s) { return s == null || s.isBlank() ? null : type(s); }

    public static Status statusOrNull(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Status.fromDb(s); } catch (IllegalArgumentException e) { throw new RevenueException(Kind.INVALID, "invalid status"); }
    }

    private static <T> T valid(Supplier<T> s) {
        try { return s.get(); } catch (MasterCatalogue.ValidationException | Catalogue.CatalogueValidationException e) { throw new RevenueException(Kind.INVALID, e.getMessage()); }
    }

    private List<Indexed> entries(Type t) {
        Cached c = cache.get(t);
        long ms = clock.millis();
        if (c == null || ms - c.at() > CACHE_MILLIS) {
            c = new Cached(ms, repo.all(t).stream().map(Indexed::of).toList());
            cache.put(t, c);
        }
        return c.entries();
    }

    private void invalidate() { cache.clear(); }

    // ------------------------------------------------------------------------------------------------------------------------------ platform
    public Page<Item> listItems(TenantContext ctx, String type, String status, String q, String cursor, int limit) {
        Type t = typeOrNull(type);
        Status s = statusOrNull(status);
        return platform(ctx, () -> repo.list(t, s, q, cursor, limit));
    }

    public Item create(TenantContext ctx, ItemInput in) {
        Type t = type(in.type());
        if (in.fields() == null) throw new RevenueException(Kind.INVALID, "name is required");
        return platform(ctx, () -> {
            Instant now = now();
            Item i = new Item(UUID.randomUUID().toString(), t, in.fields(), Status.ACTIVE, null, 1, ctx.actorId(), now, ctx.actorId(), now);
            var dup = repo.findLiveByKey(t, i.nameKey());
            if (dup.isPresent()) throw new RevenueException(Kind.STATE_CONFLICT, "duplicate of master item " + dup.get().id() + " (" + dup.get().name() + "): add a synonym there instead");
            repo.insert(i);
            repo.history(i, "create", ctx.actorId(), now);
            audit.record(ctx, null, "UPDATE_TARIFF", i.id(), "Master catalogue: added " + t.db() + " " + i.name());
            invalidate();
            return i;
        });
    }

    public Item update(TenantContext ctx, String id, long version, Fields fields, String status) {
        if (fields == null) throw new RevenueException(Kind.INVALID, "name is required");
        Status s = statusOrNull(status);
        if (s == Status.MERGED) throw new RevenueException(Kind.INVALID, "use the merge operation");
        return platform(ctx, () -> {
            Item before = repo.find(id, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "master item not found"));
            if (before.version() != version) throw new RevenueException(Kind.VERSION_CONFLICT, "version mismatch");
            if (before.status() == Status.MERGED) throw new RevenueException(Kind.STATE_CONFLICT, "a merged item cannot be edited");
            Instant now = now();
            Item after = new Item(id, before.type(), fields, s == null ? before.status() : s, null, before.version() + 1, before.createdBy(), before.createdAt(), ctx.actorId(), now);
            var dup = repo.findLiveByKey(after.type(), after.nameKey());
            if (dup.isPresent() && !dup.get().id().equals(id)) throw new RevenueException(Kind.STATE_CONFLICT, "duplicate of master item " + dup.get().id() + " (" + dup.get().name() + ")");
            if (!repo.save(before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "version mismatch");
            repo.history(after, "update", ctx.actorId(), now);
            audit.record(ctx, null, "UPDATE_TARIFF", id, "Master catalogue: updated " + after.type().db() + " " + after.name());
            invalidate();
            return after;
        });
    }

    /** {@code id} is folded into {@code intoId}: its name and synonyms become synonyms of the survivor; tenant links keep pointing at the merged id (resolved on read). */
    public Item merge(TenantContext ctx, String id, String intoId) {
        if (intoId == null || intoId.isBlank()) throw new RevenueException(Kind.INVALID, "intoId is required");
        if (intoId.equals(id)) throw new RevenueException(Kind.INVALID, "cannot merge an item into itself");
        return platform(ctx, () -> {
            Item from = repo.find(id, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "master item not found"));
            Item into = repo.find(intoId, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "target master item not found"));
            if (from.status() == Status.MERGED || into.status() == Status.MERGED) throw new RevenueException(Kind.STATE_CONFLICT, "already merged");
            if (from.type() != into.type()) throw new RevenueException(Kind.INVALID, "both items must have the same type");
            Instant now = now();
            Item gone = new Item(from.id(), from.type(), from.fields(), Status.MERGED, into.id(), from.version() + 1, from.createdBy(), from.createdAt(), ctx.actorId(), now);
            List<String> more = new ArrayList<>(List.of(from.name()));
            more.addAll(from.fields().synonyms());
            Fields merged = valid(() -> into.fields().withSynonyms(more));
            Item kept = new Item(into.id(), into.type(), merged, into.status(), null, into.version() + 1, into.createdBy(), into.createdAt(), ctx.actorId(), now);
            if (!repo.save(from, gone) || !repo.save(into, kept)) throw new RevenueException(Kind.VERSION_CONFLICT, "changed concurrently");
            repo.history(gone, "merged_into", ctx.actorId(), now);
            repo.history(kept, "merge", ctx.actorId(), now);
            audit.record(ctx, null, "UPDATE_TARIFF", id, "Master catalogue: merged " + from.name() + " into " + into.name());
            invalidate();
            return kept;
        });
    }

    public Page<HistoryEntry> history(TenantContext ctx, String id, String cursor, int limit) {
        if (cursor != null && !cursor.isBlank() && !cursor.matches("\\d{1,18}")) throw new RevenueException(Kind.INVALID, "invalid cursor");
        return platform(ctx, () -> {
            repo.find(id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "master item not found"));
            return repo.history(id, cursor, limit);
        });
    }

    /**
     * Master import (header: type,name[,strength,form,route,atc,loinc,specimen,unit,referenceRange,modality,bodyPart,category,synonyms] with synonyms separated by
     * '|' or ';'). A row whose identity already exists adds its new synonyms to that entry instead of creating a duplicate. Dry run counts, apply is all-or-nothing.
     */
    public ImportMasterResult importMaster(TenantContext ctx, String csv, String xlsxBase64, boolean dryRun) {
        requirePlatform(ctx);
        List<List<String>> table;
        try { table = SpreadsheetRows.read(csv, xlsxBase64); } catch (IllegalArgumentException e) { throw new RevenueException(Kind.INVALID, e.getMessage()); }
        List<String> h = table.get(0);
        int cType = SpreadsheetRows.column(h, "type", "itemType", "kind"), cName = SpreadsheetRows.column(h, "name", "nom", "inn", "dci", "testName"), cStr = SpreadsheetRows.column(h, "strength", "dosage"),
                cForm = SpreadsheetRows.column(h, "form", "forme"), cRoute = SpreadsheetRows.column(h, "route", "voie"), cAtc = SpreadsheetRows.column(h, "atc", "atcCode"), cLoinc = SpreadsheetRows.column(h, "loinc", "loincCode"),
                cSpec = SpreadsheetRows.column(h, "specimen", "echantillon"), cUnit = SpreadsheetRows.column(h, "unit", "unite"), cRange = SpreadsheetRows.column(h, "referenceRange", "range"),
                cMod = SpreadsheetRows.column(h, "modality", "modalite"), cBody = SpreadsheetRows.column(h, "bodyPart", "region"), cCat = SpreadsheetRows.column(h, "category", "categorie"),
                cSyn = SpreadsheetRows.column(h, "synonyms", "synonymes", "brands", "aliases");
        if (cType < 0 || cName < 0) throw new RevenueException(Kind.INVALID, "header must contain type and name");
        return platform(ctx, () -> {
            int created = 0, syn = 0, dups = 0;
            List<Reject> rejects = new ArrayList<>();
            Map<String, Item> pending = new HashMap<>();
            Instant now = now();
            for (int r = 1; r < table.size(); r++) {
                List<String> row = table.get(r);
                final int at = r;
                try {
                    Type t = type(SpreadsheetRows.cell(row, cType));
                    String synCell = SpreadsheetRows.cell(row, cSyn);
                    List<String> synonyms = synCell == null ? List.of() : List.of(synCell.split("[|;]"));
                    Fields f = valid(() -> new Fields(SpreadsheetRows.cell(row, cName), SpreadsheetRows.cell(row, cStr), SpreadsheetRows.cell(row, cForm), SpreadsheetRows.cell(row, cRoute), SpreadsheetRows.cell(row, cAtc),
                            SpreadsheetRows.cell(row, cLoinc), SpreadsheetRows.cell(row, cSpec), SpreadsheetRows.cell(row, cUnit), SpreadsheetRows.cell(row, cRange), SpreadsheetRows.cell(row, cMod),
                            SpreadsheetRows.cell(row, cBody), SpreadsheetRows.cell(row, cCat), synonyms));
                    String key = t.db() + "#" + MasterCatalogue.key(t, f);
                    Item existing = pending.containsKey(key) ? pending.get(key) : repo.findLiveByKey(t, MasterCatalogue.key(t, f)).orElse(null);
                    if (existing == null) {
                        Item i = new Item(UUID.randomUUID().toString(), t, f, Status.ACTIVE, null, 1, ctx.actorId(), now, ctx.actorId(), now);
                        if (!dryRun) { repo.insert(i); repo.history(i, "import", ctx.actorId(), now); }
                        pending.put(key, i);
                        created++;
                    } else {
                        Set<String> have = new HashSet<>();
                        existing.fields().synonyms().forEach(s -> have.add(s.toLowerCase(Locale.ROOT)));
                        have.add(existing.name().toLowerCase(Locale.ROOT));
                        List<String> add = f.synonyms().stream().filter(s -> !have.contains(s.toLowerCase(Locale.ROOT))).toList();
                        if (!f.name().equalsIgnoreCase(existing.name()) && !have.contains(f.name().toLowerCase(Locale.ROOT))) { add = new ArrayList<>(add); add.add(f.name()); }
                        if (add.isEmpty()) { dups++; continue; }
                        final List<String> toAdd = add;
                        Item after = new Item(existing.id(), existing.type(), valid(() -> existing.fields().withSynonyms(toAdd)), existing.status(), null, existing.version() + 1, existing.createdBy(), existing.createdAt(), ctx.actorId(), now);
                        if (!dryRun) {
                            if (!repo.save(existing, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "changed concurrently");
                            repo.history(after, "import_synonyms", ctx.actorId(), now);
                        }
                        pending.put(key, after);
                        syn += toAdd.size();
                    }
                } catch (RevenueException e) {
                    if (e.kind() != Kind.INVALID) throw e;
                    if (!dryRun) throw new RevenueException(Kind.INVALID, "row " + at + ": " + e.getMessage());
                    if (rejects.size() < 200) rejects.add(new Reject(at, e.getMessage()));
                }
            }
            if (!dryRun) {
                audit.record(ctx, null, "IMPORT_DATA", "master-catalogue", "Master catalogue import: " + created + " created, " + syn + " synonyms added, " + dups + " duplicates skipped");
                invalidate();
            }
            return new ImportMasterResult(dryRun, created, syn, dups, rejects.size(), rejects);
        });
    }

    public Page<Proposal> platformProposals(TenantContext ctx, String status, String cursor, int limit) {
        String s = proposalStatus(status);
        return platform(ctx, () -> repo.proposals(null, s, cursor, limit));
    }

    private static String proposalStatus(String s) {
        if (s == null || s.isBlank()) return null;
        if (!Set.of("pending", "accepted", "merged", "rejected").contains(s)) throw new RevenueException(Kind.INVALID, "invalid status");
        return s;
    }

    /** accept = create a master entry (from {@code item} or the proposed name) and link; merge = link to the existing {@code masterItemId} and add the name as a synonym; reject. */
    public Proposal decide(TenantContext ctx, String id, String action, String masterItemId, ItemInput item, String note) {
        requirePlatform(ctx);
        if (action == null || !Set.of("accept", "merge", "reject").contains(action)) throw new RevenueException(Kind.INVALID, "action must be accept, merge or reject");
        if (note != null && note.length() > 300) throw new RevenueException(Kind.INVALID, "note is too long");
        if ("reject".equals(action) && (note == null || note.isBlank())) throw new RevenueException(Kind.INVALID, "a reason (note) is required to reject");
        Proposal p0 = platform(ctx, () -> repo.findProposal(id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "proposal not found")));
        if (!"pending".equals(p0.status())) throw new RevenueException(Kind.STATE_CONFLICT, "proposal already decided");
        String masterId;
        switch (action) {
            case "accept" -> {
                Fields f = item != null && item.fields() != null ? item.fields() : valid(() -> new Fields(p0.proposedName(), null, null, null, null, null, null, null, null, null, null, null, List.of()));
                ItemInput in = new ItemInput(item != null && item.type() != null ? item.type() : p0.type().db(), f);
                Type t = type(in.type());
                var existing = platform(ctx, () -> repo.findLiveByKey(t, MasterCatalogue.key(t, f)));
                masterId = existing.isPresent() ? existing.get().id() : create(ctx, in).id();
            }
            case "merge" -> {
                if (masterItemId == null || masterItemId.isBlank()) throw new RevenueException(Kind.INVALID, "masterItemId is required to merge");
                Item target = platform(ctx, () -> repo.find(masterItemId, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "master item not found")));
                if (target.status() == Status.MERGED) throw new RevenueException(Kind.STATE_CONFLICT, "target is merged into " + target.mergedInto());
                if (target.type() != p0.type()) throw new RevenueException(Kind.INVALID, "the master item has a different type");
                boolean known = target.name().equalsIgnoreCase(p0.proposedName()) || target.fields().synonyms().stream().anyMatch(s -> s.equalsIgnoreCase(p0.proposedName()));
                if (!known) update(ctx, target.id(), target.version(), valid(() -> target.fields().withSynonyms(List.of(p0.proposedName()))), null);
                masterId = target.id();
            }
            default -> masterId = null;
        }
        String status = switch (action) { case "accept" -> "accepted"; case "merge" -> "merged"; default -> "rejected"; };
        return platform(ctx, () -> {
            Proposal p = repo.findProposal(id, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "proposal not found"));
            if (!"pending".equals(p.status())) throw new RevenueException(Kind.STATE_CONFLICT, "proposal already decided");
            Instant now = now();
            repo.decide(p.tenantId(), p.id(), status, masterId, ctx.actorId(), now, note == null || note.isBlank() ? null : note.trim());
            audit.record(ctx, null, "UPDATE_TARIFF", id, "Master catalogue proposal " + status + ": " + p.proposedName() + (masterId == null ? "" : " -> " + masterId));
            return repo.findProposal(id, false).orElseThrow();
        });
    }

    // ------------------------------------------------------------------------------------------------------------------------------ tenant: search / match
    public List<Candidate> search(TenantContext ctx, String type, String q, int offset, int limit) {
        requireTenantRead(ctx);
        Type t = type(type);
        if (q == null || q.trim().length() < 2) return List.of();
        if (q.length() > 200) throw new RevenueException(Kind.INVALID, "q is too long");
        return tx.execute(ctx, () -> {
            List<Candidate> all = MasterCatalogue.rank(q, entries(t), Math.min(offset + limit + 1, 200));
            return all.size() <= offset ? List.of() : all.subList(offset, all.size());
        });
    }

    public List<MatchResult> match(TenantContext ctx, List<MatchRow> rows) {
        requireTenantRead(ctx);
        if (rows == null || rows.isEmpty()) throw new RevenueException(Kind.INVALID, "rows are required");
        if (rows.size() > MAX_MATCH_ROWS) throw new RevenueException(Kind.INVALID, "at most " + MAX_MATCH_ROWS + " rows");
        List<Type> types = new ArrayList<>();
        for (MatchRow r : rows) {
            types.add(type(r == null ? null : r.type()));
            if (r.name() == null || r.name().isBlank() || r.name().length() > 300) throw new RevenueException(Kind.INVALID, "every row needs a name of at most 300 characters");
        }
        return tx.execute(ctx, () -> {
            List<MatchResult> out = new ArrayList<>();
            for (int i = 0; i < rows.size(); i++) {
                List<Candidate> c = MasterCatalogue.rank(rows.get(i).name(), entries(types.get(i)), MAX_CANDIDATES);
                var p = MasterCatalogue.parse(rows.get(i).name());
                out.add(new MatchResult(i + 1, types.get(i).db(), rows.get(i).name(), (p.base() + " " + p.strength() + " " + p.form()).trim().replaceAll("\\s+", " "), MasterCatalogue.action(c).db(), c));
            }
            return out;
        });
    }

    /** The master entry an id resolves to (follows merged-into). */
    private Item resolve(String masterId) {
        Item i = repo.find(masterId, false).orElseThrow(() -> new RevenueException(Kind.INVALID, "unknown master item"));
        for (int hops = 0; i.status() == Status.MERGED && hops < 10; hops++) i = repo.find(i.mergedInto(), false).orElseThrow();
        return i;
    }

    // ------------------------------------------------------------------------------------------------------------------------------ tenant: links
    public Map<String, Link> links(TenantContext ctx, List<String> itemIds) {
        return tx.execute(ctx, () -> repo.links(ctx.tenantId(), itemIds));
    }

    /** Applies the platform's decisions on this tenant's proposals (lazy: the platform never writes into a tenant's rows). */
    public int syncDecisions(TenantContext ctx) {
        return tx.execute(ctx, () -> repo.applyDecisions(ctx.tenantId(), now()));
    }

    public Catalogue.Item createFromMaster(TenantContext ctx, String masterItemId, String code, String tariffCode) {
        requireTenantWrite(ctx);
        if (masterItemId == null || masterItemId.isBlank()) throw new RevenueException(Kind.INVALID, "masterItemId is required");
        return tx.execute(ctx, () -> {
            Item m = resolve(masterItemId);
            if (m.status() != Status.ACTIVE) throw new RevenueException(Kind.INVALID, "the master item is deprecated");
            var have = repo.linkedTo(ctx.tenantId(), m.id());
            if (have.isPresent()) throw new RevenueException(Kind.STATE_CONFLICT, "already in your catalogue as " + have.get().code() + " (" + have.get().itemId() + ")");
            return insertLinked(ctx, m, code, tariffCode, true);
        });
    }

    private Catalogue.Item insertLinked(TenantContext ctx, Item m, String code, String tariffCode, boolean active) {
        Catalogue.Kind kind = Catalogue.Kind.fromDb(m.type().kind());
        String c = code == null || code.isBlank() ? freeCode(ctx, kind, m.name()) : code.trim();
        if (catalogue.findByCode(ctx.tenantId(), kind, c, false).isPresent()) throw new RevenueException(Kind.STATE_CONFLICT, "a catalogue item with this kind and code already exists");
        Instant now = now();
        String label = m.name() + (m.fields().strength() == null ? "" : " " + m.fields().strength()) + (m.fields().form() == null ? "" : " " + m.fields().form());
        Catalogue.Item i = valid(() -> new Catalogue.Item(UUID.randomUUID().toString(), kind, c, label.length() > 300 ? label.substring(0, 300) : label, tariffCode, active, ctx.actorId(), now, now, 1));
        catalogue.insert(ctx.tenantId(), i);
        repo.setLink(ctx.tenantId(), i.id(), m.id(), "linked", now);
        audit.record(ctx, null, "UPDATE_TARIFF", i.id(), "Added catalogue item " + kind.db() + " " + c + " from master " + m.id());
        return catalogue.find(ctx.tenantId(), i.id(), false).orElseThrow();
    }

    private String freeCode(TenantContext ctx, Catalogue.Kind kind, String name) {
        String base = MasterCatalogue.normalize(name).replace(' ', '-').replaceAll("[^a-z0-9.-]", "");
        if (base.isEmpty()) base = "item";
        if (base.length() > 50) base = base.substring(0, 50);
        String c = base;
        for (int n = 2; catalogue.findByCode(ctx.tenantId(), kind, c, false).isPresent(); n++) c = base + "-" + n;
        return c;
    }

    public Link link(TenantContext ctx, String itemId, String masterItemId) {
        requireTenantWrite(ctx);
        if (masterItemId == null || masterItemId.isBlank()) throw new RevenueException(Kind.INVALID, "masterItemId is required");
        return tx.execute(ctx, () -> {
            Link l = repo.link(ctx.tenantId(), itemId, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "catalogue item not found"));
            Item m = resolve(masterItemId);
            Type t = Type.ofKind(l.kind());
            if (t != m.type()) throw new RevenueException(Kind.INVALID, "the master item is a " + m.type().db() + ", this catalogue item is a " + l.kind());
            if (m.id().equals(l.masterItemId())) return l;
            var other = repo.linkedTo(ctx.tenantId(), m.id());
            if (other.isPresent()) throw new RevenueException(Kind.STATE_CONFLICT, "another item of your catalogue (" + other.get().code() + ") is already linked to this master item");
            repo.setLink(ctx.tenantId(), itemId, m.id(), "linked", now());
            audit.record(ctx, null, "UPDATE_TARIFF", itemId, "Linked catalogue item " + l.code() + " to master " + m.id());
            return repo.link(ctx.tenantId(), itemId, false).orElseThrow();
        });
    }

    public Link unlink(TenantContext ctx, String itemId) {
        requireTenantWrite(ctx);
        return tx.execute(ctx, () -> {
            Link l = repo.link(ctx.tenantId(), itemId, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "catalogue item not found"));
            if (l.masterItemId() == null) return l;
            repo.setLink(ctx.tenantId(), itemId, null, "unmatched", now());
            audit.record(ctx, null, "UPDATE_TARIFF", itemId, "Unlinked catalogue item " + l.code() + " from master " + l.masterItemId());
            return repo.link(ctx.tenantId(), itemId, false).orElseThrow();
        });
    }

    public Proposal propose(TenantContext ctx, String itemId, String note) {
        requireTenantWrite(ctx);
        if (note != null && note.length() > 500) throw new RevenueException(Kind.INVALID, "note is too long");
        return tx.execute(ctx, () -> {
            Link l = repo.link(ctx.tenantId(), itemId, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "catalogue item not found"));
            return proposeLocked(ctx, l, note);
        });
    }

    private Proposal proposeLocked(TenantContext ctx, Link l, String note) {
        Type t = Type.ofKind(l.kind());
        if (t == null) throw new RevenueException(Kind.INVALID, "beds and packages have no master catalogue");
        if (l.masterItemId() != null) throw new RevenueException(Kind.STATE_CONFLICT, "already linked to the master catalogue");
        var open = repo.openProposalFor(ctx.tenantId(), l.itemId());
        if (open.isPresent()) return open.get();
        Instant now = now();
        Proposal p = new Proposal(ctx.tenantId(), UUID.randomUUID().toString(), t, l.name(), note == null || note.isBlank() ? null : note.trim(), l.itemId(), "pending", null, ctx.actorId(), now, null, null, null);
        repo.insertProposal(p);
        repo.setLink(ctx.tenantId(), l.itemId(), null, "pending_review", now);
        audit.record(ctx, null, "UPDATE_TARIFF", l.itemId(), "Proposed catalogue item " + l.code() + " for the master catalogue");
        return p;
    }

    public Page<Proposal> tenantProposals(TenantContext ctx, String status, String cursor, int limit) {
        requireTenantRead(ctx);
        String s = proposalStatus(status);
        return tx.execute(ctx, () -> { repo.applyDecisions(ctx.tenantId(), now()); return repo.proposals(ctx.tenantId(), s, cursor, limit); });
    }

    /** Matches every unlinked item: high-confidence -> linked, no candidate -> proposed, in between -> left for review. Bounded to 2000 items per call. */
    public AutoLinkResult autoLink(TenantContext ctx, boolean dryRun) {
        requireTenantWrite(ctx);
        return tx.execute(ctx, () -> {
            repo.applyDecisions(ctx.tenantId(), now());
            int linked = 0, proposed = 0, review = 0, unchanged = 0;
            Set<String> taken = new HashSet<>();
            for (Link l : repo.unlinked(ctx.tenantId(), 2000)) {
                Type t = Type.ofKind(l.kind());
                List<Candidate> c = MasterCatalogue.rank(l.name(), entries(t), MAX_CANDIDATES);
                Action a = MasterCatalogue.action(c);
                if (a == Action.LINK) {
                    String mid = c.get(0).item().id();
                    if (!taken.add(mid) || repo.linkedTo(ctx.tenantId(), mid).isPresent()) { review++; continue; }
                    if (!dryRun) repo.setLink(ctx.tenantId(), l.itemId(), mid, "linked", now());
                    linked++;
                } else if (a == Action.NEW) {
                    if ("pending_review".equals(l.masterStatus())) { unchanged++; continue; }
                    if (!dryRun) proposeLocked(ctx, l, "auto-link: no master candidate");
                    proposed++;
                } else review++;
            }
            if (!dryRun) audit.record(ctx, null, "UPDATE_TARIFF", "catalogue", "Auto-linked catalogue to master: " + linked + " linked, " + proposed + " proposed, " + review + " to review");
            return new AutoLinkResult(dryRun, linked, proposed, review, unchanged);
        });
    }

    /**
     * Onboarding import with reconciliation. File columns: kind,name[,code,tariffCode,active]. Dry run: every row with its candidates and suggested action, nothing
     * written. Commit: the same plan with the caller's per-row decisions applied (link to a chosen master item, new = keep as an unmatched item and propose it,
     * skip); rows already in the catalogue are unchanged (idempotent: re-importing the same file creates nothing). All or nothing; audited.
     */
    public ReconcileResult reconcileImport(TenantContext ctx, String csv, String xlsxBase64, boolean dryRun, List<Decision> decisions) {
        requireTenantWrite(ctx);
        List<List<String>> table;
        try { table = SpreadsheetRows.read(csv, xlsxBase64); } catch (IllegalArgumentException e) { throw new RevenueException(Kind.INVALID, e.getMessage()); }
        List<String> h = table.get(0);
        int cKind = SpreadsheetRows.column(h, "kind", "type", "categorie", "category"), cName = SpreadsheetRows.column(h, "name", "nom", "designation", "libelle", "item"),
                cCode = SpreadsheetRows.column(h, "code", "ref", "reference"), cTariff = SpreadsheetRows.column(h, "tariffCode", "tarif", "tariff"), cActive = SpreadsheetRows.column(h, "active", "actif");
        if (cKind < 0 || cName < 0) throw new RevenueException(Kind.INVALID, "header must contain kind and name");
        Map<Integer, Decision> dec = new HashMap<>();
        if (decisions != null) {
            if (decisions.size() > SpreadsheetRows.MAX_ROWS) throw new RevenueException(Kind.INVALID, "too many decisions");
            for (Decision d : decisions) {
                if (d == null || d.action() == null || !Set.of("link", "new", "skip").contains(d.action())) throw new RevenueException(Kind.INVALID, "decision action must be link, new or skip");
                if ("link".equals(d.action()) && (d.masterItemId() == null || d.masterItemId().isBlank())) throw new RevenueException(Kind.INVALID, "row " + d.row() + ": masterItemId is required to link");
                dec.put(d.row(), d);
            }
        }
        return tx.execute(ctx, () -> {
            List<ReconcileRow> out = new ArrayList<>();
            int created = 0, linked = 0, proposed = 0, skipped = 0, rejected = 0;
            Set<String> mastersInFile = new HashSet<>();
            Set<String> keysInFile = new HashSet<>();
            for (int r = 1; r < table.size(); r++) {
                List<String> row = table.get(r);
                String kindCell = SpreadsheetRows.cell(row, cKind), name = SpreadsheetRows.cell(row, cName), code = SpreadsheetRows.cell(row, cCode), tariff = SpreadsheetRows.cell(row, cTariff), act = SpreadsheetRows.cell(row, cActive);
                Catalogue.Kind kind;
                try { kind = Catalogue.Kind.fromDb("drug".equalsIgnoreCase(kindCell) ? "medication" : kindCell == null ? "" : kindCell.trim()); } catch (IllegalArgumentException e) { kind = null; }
                if (kind == null || name == null || name.length() > 300 || (code != null && code.length() > 60)) {
                    String why = kind == null ? "invalid kind" : name == null ? "name is required" : "value too long";
                    if (!dryRun) throw new RevenueException(Kind.INVALID, "row " + r + ": " + why);
                    out.add(new ReconcileRow(r, kindCell, code, name, tariff, "skip", null, List.of(), null, "rejected", why));
                    rejected++;
                    continue;
                }
                Type t = Type.ofKind(kind.db());
                List<Candidate> cands = t == null ? List.of() : MasterCatalogue.rank(name, entries(t), MAX_CANDIDATES);
                Action suggested = t == null ? Action.NEW : MasterCatalogue.action(cands);
                Decision d = dec.get(r);
                String action = d != null ? d.action() : suggested.db();
                String masterId = "link".equals(action) ? (d != null ? d.masterItemId() : cands.get(0).item().id()) : null;
                if (!dryRun && "review".equals(action)) action = "new";   // not confirmed: kept as an unmatched item and proposed, never guessed
                boolean active = act == null || !act.trim().equalsIgnoreCase("false");
                if ("skip".equals(action)) { out.add(new ReconcileRow(r, kind.db(), code, name, tariff, action, null, cands, null, "unchanged", "skipped")); skipped++; continue; }
                Item master = null;
                if (masterId != null) {
                    master = repo.find(masterId, false).isPresent() ? resolve(masterId) : null;
                    if (master == null || master.type() != t) {
                        if (!dryRun) throw new RevenueException(Kind.INVALID, "row " + r + ": unknown master item for this kind");
                        out.add(new ReconcileRow(r, kind.db(), code, name, tariff, action, masterId, cands, null, "rejected", "unknown master item for this kind"));
                        rejected++;
                        continue;
                    }
                    masterId = master.id();
                    if (!mastersInFile.add(masterId)) {
                        out.add(new ReconcileRow(r, kind.db(), code, name, tariff, action, masterId, cands, null, "duplicate", "another row of this file is the same master item"));
                        skipped++;
                        continue;
                    }
                }
                String fileKey = kind.db() + "|" + (code != null ? "c:" + code.toLowerCase(Locale.ROOT) : "n:" + name.toLowerCase(Locale.ROOT));
                if (!keysInFile.add(fileKey)) {
                    out.add(new ReconcileRow(r, kind.db(), code, name, tariff, action, masterId, cands, null, "duplicate", "repeated row in this file"));
                    skipped++;
                    continue;
                }
                var already = masterId == null ? java.util.Optional.<Link>empty() : repo.linkedTo(ctx.tenantId(), masterId);
                if (already.isPresent()) { out.add(new ReconcileRow(r, kind.db(), code, name, tariff, action, masterId, cands, already.get().itemId(), "unchanged", "already in your catalogue")); continue; }
                var same = repo.sameItem(ctx.tenantId(), kind.db(), code, name);
                if (same.isPresent()) {
                    Link s = same.get();
                    if (masterId != null && s.masterItemId() == null) {
                        if (!dryRun) repo.setLink(ctx.tenantId(), s.itemId(), masterId, "linked", now());
                        out.add(new ReconcileRow(r, kind.db(), code, name, tariff, action, masterId, cands, s.itemId(), "link_existing", null));
                        linked++;
                    } else out.add(new ReconcileRow(r, kind.db(), code, name, tariff, action, masterId, cands, s.itemId(), "unchanged", "already in your catalogue"));
                    continue;
                }
                if (master != null) {
                    if (!dryRun) insertLinked(ctx, master, code, tariff, active);
                    linked++;
                    created++;
                } else {
                    if (!dryRun) {
                        Catalogue.Kind k = kind;
                        String c = code == null ? freeCode(ctx, kind, name) : code;
                        Instant now = now();
                        Catalogue.Item i = valid(() -> new Catalogue.Item(UUID.randomUUID().toString(), k, c, name, tariff, active, ctx.actorId(), now, now, 1));
                        catalogue.insert(ctx.tenantId(), i);
                        if (t != null) proposeLocked(ctx, repo.link(ctx.tenantId(), i.id(), true).orElseThrow(), "onboarding import");
                    }
                    created++;
                    if (t != null) proposed++;
                }
                out.add(new ReconcileRow(r, kind.db(), code, name, tariff, action, masterId, cands, null, "create", null));
            }
            if (!dryRun) audit.record(ctx, null, "IMPORT_DATA", "catalogue", "Onboarding catalogue import: " + created + " created, " + linked + " linked, " + proposed + " proposed, " + skipped + " skipped");
            return new ReconcileResult(dryRun, out, created, linked, proposed, skipped, rejected);
        });
    }
}
