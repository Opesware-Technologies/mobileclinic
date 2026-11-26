package com.opeshealth.sandbox.application;

import com.opeshealth.master_catalogue.application.MasterCatalogueService;
import com.opeshealth.master_catalogue.domain.MasterCatalogue;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Action;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Fields;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Indexed;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Item;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Status;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Type;
import com.opeshealth.platform.domain.TenantContext;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills the platform master catalogue from the institutional reference data of the synthetic clinical seed (src/main/resources/seed/clinical: Cameroon drug list,
 * lab tests, imaging procedures, services) plus curated FR/EN names and brands (seed/master/synonyms.csv), then auto-links the existing catalogue items of the
 * given tenants with the master catalogue's own matching engine. Everything goes through {@link MasterCatalogueService}: the master import (platform_admin
 * context; an identity that already exists only gains its new synonyms, so a re-run creates nothing) and the tenant auto-link (clinic admin context; only
 * high-confidence matches are linked, nothing is ever linked twice). The dry run writes nothing and prints what would happen.
 */
public class MasterCatalogueSeeder {
    public static final String ACTOR = "system:master-catalogue-seed";

    /** One master row as the import would read it. */
    public record Row(Type type, Fields fields) {}

    public record LinkPlan(int tenantItems, int linked, int review, int unmatched) {}

    public record Result(boolean dryRun, int rows, Map<Type, Integer> rowsByType, MasterCatalogueService.ImportMasterResult seed, LinkPlan plan,
                         Map<String, MasterCatalogueService.AutoLinkResult> links) {}

    private final MasterCatalogueService svc;

    public MasterCatalogueSeeder(MasterCatalogueService svc) { this.svc = svc; }

    public static TenantContext platformContext(String tenantId) { return new TenantContext(tenantId, Set.of("*"), ACTOR, Set.of(MasterCatalogueService.PLATFORM_ROLE), true); }

    public static TenantContext tenantAdminContext(String tenantId) { return new TenantContext(tenantId, Set.of("*"), ACTOR, Set.of("admin"), true); }

    /** Seeds the master (as the platform owner of {@code platformTenant}) and auto-links each of {@code linkTenants}. */
    public Result run(String platformTenant, List<String> linkTenants, boolean dryRun) {
        List<Row> rows = rows();
        Map<Type, Integer> byType = new EnumMap<>(Type.class);
        rows.forEach(r -> byType.merge(r.type(), 1, Integer::sum));
        var seed = svc.importMaster(platformContext(platformTenant), csv(rows), null, dryRun);
        Map<String, MasterCatalogueService.AutoLinkResult> links = new LinkedHashMap<>();
        for (String t : linkTenants) links.put(t, svc.autoLink(tenantAdminContext(t), dryRun));
        return new Result(dryRun, rows.size(), byType, seed, plan(rows), links);
    }

    public static String describe(Result r) {
        StringBuilder b = new StringBuilder(r.dryRun() ? "DRY RUN (nothing written) " : "APPLIED ");
        b.append("master rows=").append(r.rows()).append(' ').append(r.rowsByType());
        var s = r.seed();
        b.append(" | master import: created=").append(s.created()).append(" synonymsAdded=").append(s.synonymsAdded()).append(" alreadyPresent=").append(s.duplicates()).append(" rejected=").append(s.rejected());
        s.rejects().stream().limit(10).forEach(x -> b.append(" [row ").append(x.row()).append(": ").append(x.reason()).append(']'));
        var p = r.plan();
        b.append(" | offline link plan for the seeded clinic items: items=").append(p.tenantItems()).append(" link=").append(p.linked()).append(" review=").append(p.review()).append(" unmatched=").append(p.unmatched());
        r.links().forEach((t, l) -> b.append(" | tenant ").append(t).append(" auto-link: linked=").append(l.linked()).append(" proposed=").append(l.proposed()).append(" review=").append(l.review()).append(" unchanged=").append(l.unchanged()));
        return b.toString();
    }

    // ---------------------------------------------------------------------------------------------------------------------------------- rows
    /** Every master row derived from the seed files (drug identities may repeat: the import folds them into one entry). */
    public static List<Row> rows() {
        Map<String, List<String>> syn = synonyms();
        List<Row> out = new ArrayList<>();
        for (var d : ClinicalSeedData.drugs()) {
            List<String> s = new ArrayList<>(syn.getOrDefault(d.inn(), List.of()));
            parenthetical(d.inn(), true).ifPresent(s::add);
            out.add(new Row(Type.DRUG, new Fields(d.inn(), d.strength(), d.form(), d.route(), d.atc(), null, null, null, null, null, null, lower(d.stockCategory()), s)));
        }
        for (var t : ClinicalSeedData.labTests()) {
            List<String> s = new ArrayList<>(syn.getOrDefault(t.code(), List.of()));
            parenthetical(t.name(), false).ifPresent(s::add);
            var single = t.params().size() == 1 ? t.params().get(0) : null;
            String unit = single == null || single.unit().isBlank() ? null : single.unit();
            String range = single == null || single.low().isBlank() || single.high().isBlank() ? null : single.low() + "-" + single.high() + (unit == null ? "" : " " + unit);
            out.add(new Row(Type.LAB_TEST, new Fields(t.name(), null, null, null, null, null, lower(t.specimen()), unit, range, null, null, lower(t.category()), s)));
        }
        for (var i : ClinicalSeedData.imaging()) {
            List<String> s = syn.getOrDefault(i.code(), List.of());
            if ("PROCEDURE".equals(i.type())) out.add(new Row(Type.SERVICE, new Fields(i.name(), null, null, null, null, null, null, null, null, null, null, "procedure", s)));
            else out.add(new Row(Type.IMAGING, new Fields(i.name(), null, null, null, null, null, null, null, null, i.type(), i.bodyPart(), "imaging", s)));
        }
        for (String[] sv : ClinicalSeedJourneys.SERVICES) {
            if (!"service".equals(sv[0])) continue;   // beds have no master type
            out.add(new Row(Type.SERVICE, new Fields(sv[2], null, null, null, null, null, null, null, null, null, null, sv[3], syn.getOrDefault(sv[1], List.of()))));
        }
        return out;
    }

    /** The catalogue item names the clinical seeder created (kind, name), i.e. what the link step will find in the test clinic. */
    public static List<String[]> seededTenantItems() {
        List<String[]> out = new ArrayList<>();
        for (var t : ClinicalSeedData.labTests()) out.add(new String[] {"lab_test", t.name()});
        for (var i : ClinicalSeedData.imaging()) out.add(new String[] {"PROCEDURE".equals(i.type()) ? "service" : "imaging", i.name()});
        for (var d : ClinicalSeedData.drugs()) out.add(new String[] {"medication", d.displayName()});
        for (String[] sv : ClinicalSeedJourneys.SERVICES) if ("service".equals(sv[0])) out.add(new String[] {"service", sv[2]});
        return out;
    }

    private static final Pattern PAREN = Pattern.compile("\\(([^()]+)\\)");
    private static final Pattern ABBREV = Pattern.compile(".*[A-Z].*[A-Z].*");

    /** "Full blood count (FBC)" -> "FBC"; drugs: "Ascorbic acid (vitamin C)" -> "vitamin C". Descriptive qualifiers ("(dipstick)", "(PA)") are not names. */
    private static java.util.Optional<String> parenthetical(String name, boolean drug) {
        Matcher m = PAREN.matcher(name);
        if (!m.find()) return java.util.Optional.empty();
        String inner = m.group(1).trim();
        boolean ok = drug ? inner.toLowerCase(Locale.ROOT).startsWith("vitamin") || inner.equals("adrenaline") : ABBREV.matcher(inner).matches() && inner.length() >= 3 && !inner.contains(" ");
        return ok ? java.util.Optional.of(inner) : java.util.Optional.empty();
    }

    private static String lower(String s) { return s == null || s.isBlank() ? null : s.trim().toLowerCase(Locale.ROOT).replace('_', ' '); }

    static Map<String, List<String>> synonyms() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        var in = MasterCatalogueSeeder.class.getClassLoader().getResourceAsStream("seed/master/synonyms.csv");
        if (in == null) throw new IllegalStateException("seed/master/synonyms.csv missing");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            r.readLine();
            for (String line; (line = r.readLine()) != null; ) {
                int c = line.indexOf(',');
                if (c <= 0) continue;
                out.put(line.substring(0, c).trim(), List.of(line.substring(c + 1).split("\\|")).stream().map(String::trim).filter(x -> !x.isEmpty()).toList());
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    /** The rows as the master import CSV (every cell quoted). */
    public static String csv(List<Row> rows) {
        StringBuilder b = new StringBuilder("type,name,strength,form,route,atc,specimen,unit,referenceRange,modality,bodyPart,category,synonyms\n");
        for (Row r : rows) {
            Fields f = r.fields();
            String[] cells = {r.type().db(), f.name(), f.strength(), f.form(), f.route(), f.atcCode(), f.specimen(), f.unit(), f.referenceRange(), f.modality(), f.bodyPart(), f.category(), String.join("|", f.synonyms())};
            for (int i = 0; i < cells.length; i++) {
                if (i > 0) b.append(',');
                b.append('"').append(cells[i] == null ? "" : cells[i].replace("\"", "\"\"")).append('"');
            }
            b.append('\n');
        }
        return b.toString();
    }

    // ---------------------------------------------------------------------------------------------------------------------------------- offline plan
    /** What the auto-link would do for the seeded clinic items once these rows are the master list (pure: no database). */
    public static LinkPlan plan(List<Row> rows) {
        Map<Type, Map<String, Item>> master = new EnumMap<>(Type.class);
        Instant t0 = Instant.EPOCH;
        for (Row r : rows) {
            var byKey = master.computeIfAbsent(r.type(), k -> new LinkedHashMap<>());
            String key = MasterCatalogue.key(r.type(), r.fields());
            Item have = byKey.get(key);
            if (have == null) byKey.put(key, new Item(key, r.type(), r.fields(), Status.ACTIVE, null, 1, ACTOR, t0, ACTOR, t0));
            else {
                List<String> more = new ArrayList<>(r.fields().synonyms());
                if (!r.fields().name().equalsIgnoreCase(have.name())) more.add(r.fields().name());
                byKey.put(key, new Item(key, r.type(), have.fields().withSynonyms(more), Status.ACTIVE, null, 1, ACTOR, t0, ACTOR, t0));
            }
        }
        Map<Type, List<Indexed>> idx = new EnumMap<>(Type.class);
        master.forEach((t, m) -> idx.put(t, m.values().stream().map(Indexed::of).toList()));
        int linked = 0, review = 0, unmatched = 0;
        Set<String> taken = new HashSet<>();
        var items = seededTenantItems();
        for (String[] it : items) {
            Type t = Type.ofKind(it[0]);
            var c = MasterCatalogue.rank(it[1], idx.getOrDefault(t, List.of()), MasterCatalogueService.MAX_CANDIDATES);
            Action a = MasterCatalogue.action(c);
            if (a == Action.LINK && taken.add(c.get(0).item().id())) linked++;
            else if (a == Action.NEW) unmatched++;
            else review++;
        }
        return new LinkPlan(items.size(), linked, review, unmatched);
    }
}
