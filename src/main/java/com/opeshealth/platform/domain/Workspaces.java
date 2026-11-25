package com.opeshealth.platform.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Pure workspace rules (services-based workspaces, owner decision): workspace = common services + the facility's enabled services, intersected with the
 * caller's roles. It only decides what the apps SHOW; it never blocks an API call (module flags and RBAC stay the enforcement). The catalogue is data
 * (platform.workspace_*, V60703); this class only evaluates it.
 */
public final class Workspaces {
    private Workspaces() {}

    public static final List<String> FACILITY_TYPES = List.of("hospital", "health_centre", "clinic", "pharmacy", "laboratory", "imaging_centre", "diagnostic_centre");
    public static final String DEFAULT_TYPE = "hospital";
    /** Priority used to pick the role whose home order / landing applies when a caller holds several. */
    public static final List<String> ROLE_PRIORITY = List.of("clinician", "triage_nurse", "ward_nurse", "pharmacist", "pharmacy_assistant", "lab_technician", "radiographer", "cashier",
            "admin", "accountant", "hr_payroll", "saas_admin", "research_officer");

    public record Service(String key, boolean common, int sortOrder, String labelEn, String labelFr, List<String> modules, List<String> webScreens) {}
    public record Item(String kind, String key, List<String> services, List<String> roles, String route, int sortOrder) {}
    public record Profile(String facilityType, String labelEn, String labelFr, List<String> defaultServices, List<String> extraWebScreens,
                          Map<String, String> landing, Map<String, List<String>> homeOrder) {}
    public record Override(Set<String> hiddenItems, Map<String, String> landing, Map<String, List<String>> homeOrder) {
        public static final Override NONE = new Override(Set.of(), Map.of(), Map.of());
    }
    public record Catalogue(int version, List<Service> services, List<Item> items, Map<String, Profile> profiles) {}

    public record Entry(String id, String route) {}
    public record Web(List<String> screens, String landing) {}
    public record Mobile(List<String> tabs, List<String> screens, List<String> queues) {}
    public record Workspace(String facilityId, String facilityType, List<String> services, List<String> commonServices, List<String> roles, List<String> modules,
                            Web web, Mobile mobile, List<Entry> home, List<Entry> quickActions, int catalogueVersion) {}

    /** Mirrors src/platform/facilityTypes.ts facilityTypeOfTenant (+ 'Diagnostic Centre') and SQL platform.facility_type_of_category. */
    public static String typeOfCategory(String category, String name) {
        String c = category == null ? "" : category;
        if (Pattern.compile("pharmac", Pattern.CASE_INSENSITIVE).matcher(c).find()) return "pharmacy";
        if (Pattern.compile("diagnostic", Pattern.CASE_INSENSITIVE).matcher(c).find()) return "diagnostic_centre";
        if (Pattern.compile("imaging|imagerie", Pattern.CASE_INSENSITIVE).matcher(c).find()) return "imaging_centre";
        if (Pattern.compile("laborato", Pattern.CASE_INSENSITIVE).matcher(c).find()) return "laboratory";
        if (c.trim().equalsIgnoreCase("clinic")) return "clinic";
        if (Pattern.compile("\\bCSI\\b|\\bCMA\\b|health centre|centre de santé", Pattern.CASE_INSENSITIVE).matcher(c + " " + (name == null ? "" : name)).find()) return "health_centre";
        return DEFAULT_TYPE;
    }

    public static String normalizeType(String t) { return t != null && FACILITY_TYPES.contains(t) ? t : DEFAULT_TYPE; }

    public static List<String> optionalServiceKeys(Catalogue c) { return c.services().stream().filter(s -> !s.common()).map(Service::key).toList(); }

    /** Enabled optional services: NULL (never configured) = every optional service, so nothing is hidden. Unknown keys are dropped. */
    public static List<String> enabled(Catalogue c, List<String> stored) {
        List<String> all = optionalServiceKeys(c);
        if (stored == null) return all;
        return all.stream().filter(stored::contains).toList();
    }

    public static Workspace resolve(Catalogue c, String facilityId, String storedType, List<String> storedServices, Set<String> callerRoles, Override ov) {
        String type = normalizeType(storedType);
        Profile p = c.profiles().getOrDefault(type, new Profile(type, type, type, List.of(), List.of(), Map.of(), Map.of()));
        Override o = ov == null ? Override.NONE : ov;
        List<Service> sorted = c.services().stream().sorted(Comparator.comparingInt(Service::sortOrder)).toList();
        List<String> optional = enabled(c, storedServices);
        Set<String> on = new LinkedHashSet<>();
        List<String> common = new ArrayList<>();
        for (Service s : sorted) if (s.common()) { common.add(s.key()); on.add(s.key()); }
        on.addAll(optional);
        List<String> roles = ROLE_PRIORITY.stream().filter(callerRoles::contains).toList();
        String primary = roles.isEmpty() ? null : roles.get(0);

        LinkedHashSet<String> modules = new LinkedHashSet<>();
        LinkedHashSet<String> web = new LinkedHashSet<>();
        for (Service s : sorted) if (on.contains(s.key())) { modules.addAll(s.modules()); web.addAll(s.webScreens()); }
        web.addAll(p.extraWebScreens());

        Map<String, List<Item>> byKind = new HashMap<>();
        for (Item i : c.items()) {
            if (o.hiddenItems().contains(i.kind() + ":" + i.key())) continue;
            boolean svc = i.services().isEmpty() || i.services().stream().anyMatch(on::contains);
            boolean role = i.roles().isEmpty() ? !roles.isEmpty() : i.roles().stream().anyMatch(callerRoles::contains);
            if (svc && role) byKind.computeIfAbsent(i.kind(), k -> new ArrayList<>()).add(i);
        }
        byKind.values().forEach(l -> l.sort(Comparator.comparingInt(Item::sortOrder)));
        List<String> screens = keys(byKind.get("mobile_screen"));
        List<String> queues = keys(byKind.get("mobile_queue"));

        List<Item> home = new ArrayList<>(byKind.getOrDefault("home_section", List.of()));
        List<String> order = primary == null ? null : o.homeOrder().getOrDefault(primary, p.homeOrder().get(primary));
        if (order != null) home.sort(Comparator.comparingInt(i -> { int x = order.indexOf(i.key()); return x < 0 ? 1000 + i.sortOrder() : x; }));

        List<String> tabs = new ArrayList<>(List.of("home"));
        if (screens.contains("patients") || screens.contains("patientLookup")) tabs.add("patients");
        if (screens.stream().anyMatch(Set.of("queue", "emar", "labWorklist", "pharmacyQueue", "worklist")::contains)) tabs.add("tasks");
        if (screens.contains("inbox")) tabs.add("inbox");
        tabs.add("more");

        String landing = primary == null ? null : o.landing().getOrDefault(primary, p.landing().get(primary));
        return new Workspace(facilityId, type, optional, common, roles, List.copyOf(modules), new Web(List.copyOf(web), landing),
                new Mobile(tabs, screens, queues), entries(home), entries(byKind.get("quick_action")), c.version());
    }

    private static List<String> keys(List<Item> l) { return l == null ? List.of() : l.stream().map(Item::key).toList(); }
    private static List<Entry> entries(List<Item> l) { return l == null ? List.of() : l.stream().map(i -> new Entry(i.key(), i.route())).toList(); }

    /** Strong validator over the resolved content (quoted, for ETag / If-None-Match). */
    public static String etag(Workspace w) {
        String s = String.join("|", w.facilityId(), w.facilityType(), String.valueOf(w.services()), String.valueOf(w.roles()), String.valueOf(w.modules()), String.valueOf(w.web()),
                String.valueOf(w.mobile()), String.valueOf(w.home()), String.valueOf(w.quickActions()), String.valueOf(w.catalogueVersion()));
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(h, 0, 16) + "\"";
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public static boolean ifNoneMatch(String header, String etag) {
        if (header == null || header.isBlank()) return false;
        for (String t : header.split(",")) { String v = t.trim(); if (v.startsWith("W/")) v = v.substring(2); if (v.equals(etag) || v.equals("*")) return true; }
        return false;
    }
}
