package com.opeshealth;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * D570 guard for D521: facility scope is enforced in application code, not by RLS, so every idempotent-replay branch that returns a stored
 * resource must re-check facility access exactly like the service's read path. This test scans the production sources for replay branches
 * ({@code if (prior.isPresent())} blocks and {@code if (replay != null)} statements) and fails when a branch neither calls a facility check
 * nor is listed below with the reason it needs none. A new service that forgets the check therefore fails the build; a listed entry that no
 * longer exists fails too, so the list cannot go stale.
 */
class ReplayFacilityGuardTest {
    /** Calls that count as the facility re-check: the context check itself, a {@code requireFacility} helper, or a facility-checked loader. */
    private static final Pattern CHECK = Pattern.compile("canAccessFacility|requireFacility|\\bload\\w*\\(ctx|visible\\(ctx|outcomeOf\\(ctx");
    private static final Pattern BRANCH = Pattern.compile("if \\((prior\\.isPresent\\(\\)|replay != null)\\)\\s*");
    private static final Pattern FIND = Pattern.compile("\\.(find\\w*|\\w+)\\(ctx\\.tenantId\\(\\)");
    private static final Pattern CALL = Pattern.compile("return (\\w+)\\(");

    /** Replay branches that need no facility re-check, keyed Class:readMethod, each with its reason (D521, D570). */
    static final Map<String, String> NO_FACILITY = new TreeMap<>(Map.ofEntries(
            Map.entry("ResultLoopService:cover", "result covers are tenant-wide clinician-to-clinician delegations (no facility column); the replay is keyed to the same Idempotency-Key and request hash"),
            Map.entry("MobileShellService:findRequest", "privacy requests are the caller's own organisation-wide records (actor-filtered), no facility"),
            Map.entry("MobileShellService:?", "policy acceptance is the caller's own organisation-wide record (actor-filtered), no facility"),
            Map.entry("MyShiftsService:?", "My shifts replays reload the caller's own records (shift via the actor-filtered loader, own time-off and unavailable days, tenant-wide settings); swap replays go through visibleSwap (party or approver of the facility); the key hash includes the actor"),
            Map.entry("EmergencyCodeService:find", "emergency codes are a tenant-wide catalogue (no facility column); broadcast replays re-check facility access on the stored broadcast"),
            Map.entry("BreakGlassService:current", "break-glass settings and purpose codes are tenant-wide configuration, no facility"),
            Map.entry("W3GateService:find", "W3 record gates are tenant-wide settings (D1050), no facility"),
            Map.entry("AccessReviewService:attestation", "access-review attestations are tenant-wide governance records, no facility"),
            Map.entry("ESignatureService:find", "e-signature hash-chain records are tenant-wide, no facility"),
            Map.entry("ClaimService:find", "find() is the facility-checked loader (canAccessFacility inside)"),
            Map.entry("CreditNoteService:find", "find() is the facility-checked loader (canAccessFacility inside)"),
            Map.entry("ReferralService:find", "find() is the facility-checked loader (canAccessFacility inside)"),
            Map.entry("ReferralService:counterNote", "counterNote() calls the facility-checked find() on the referral first"),
            Map.entry("ReferralService:physician", "external physicians are tenant-wide directory data, no facility"),
            Map.entry("MedicationSafetyService:?", "medication-safety datasets are tenant-wide versioned reference data, no facility"),
            Map.entry("InteropPartnerService:get", "interop partner endpoints are tenant-wide admin settings (module 86), no facility"),
            Map.entry("ClinicalGateService:find", "clinical gates are tenant-wide settings (D1000), no facility"),
            Map.entry("AiGovernanceService:?", "AI decision records and monitoring entries are tenant-wide governance records (D1620), no facility"),
            Map.entry("RulePolicyService:find", "rule policies are tenant-wide versioned settings (D1200), no facility"),
            Map.entry("SensitiveReadAudit:?", "sensitive-read categories are tenant-wide settings (D1105), no facility"),
            Map.entry("CashService:findConvention", "insurer conventions are tenant-scoped, no facility"),
            Map.entry("CatalogueService:find", "revenue catalogue items are tenant-scoped, no facility"),
            Map.entry("EngagementService:findTemplate", "message templates are tenant-scoped, no facility"),
            Map.entry("FormService:detail", "governance form templates are tenant-scoped, no facility"),
            Map.entry("GatewayService:findNode", "integration gateway nodes are tenant-wide admin configuration (D1590), no facility"),
            Map.entry("GatewayService:findRun", "interop test runs belong to a tenant-wide gateway node (D1590), no facility"),
            Map.entry("GatewayService:find", "payment-gateway configuration is tenant-scoped, no facility"),
            Map.entry("GatewayService:findLog", "gateway logs are tenant-scoped, no facility"),
            Map.entry("GovernanceService:findChange", "governance change requests are tenant-scoped, no facility"),
            Map.entry("GovernanceService:findConcept", "terminology concepts are tenant-scoped, no facility"),
            Map.entry("GovernanceService:findRule", "governance rules are tenant-scoped, no facility"),
            Map.entry("InsuranceService:policy", "policy(ctx, id) is the facility-checked loader (canAccessFacility inside)"),
            Map.entry("JdbcIdempotencyKeys:?", "the idempotency store itself, returns no resource"),
            Map.entry("ModulesCService:findCatalogue", "module catalogue entries are tenant-scoped, no facility"),
            Map.entry("OncologyReferenceService:replay", "oncology TNM and CTCAE reference imports are tenant-wide admin settings (module 28), no facility"),
            Map.entry("PaediatricsService:replay", "paediatric growth and immunisation reference imports are tenant-wide admin settings (module 24), no facility"),
            Map.entry("PolicyService:find", "policy documents are tenant-wide controlled documents (module 77), no facility"),
            Map.entry("RegimenCatalogueService:find", "the regimen catalogue is tenant-scoped, no facility"),
            Map.entry("RegisterService:findItem", "register catalogue items are tenant-scoped, no facility"),
            Map.entry("RegistersService:findCatalogue", "register catalogue entries are tenant-scoped, no facility"),
            Map.entry("ResearchService:agreement", "agreement(ctx, facilityId, ...) calls requireFacility first"),
            Map.entry("ResearchService:ledgerEntry", "the request facility is checked before the replay and is part of the request hash"),
            Map.entry("ResearchService:pipeline", "research pipelines are tenant-scoped, no facility"),
            Map.entry("StaffService:findPayslip", "payslips: the read path has no facility check either, the replay mirrors it"),
            Map.entry("TariffLedgerService:findEntry", "journal entries are tenant-scoped, no facility"),
            Map.entry("TariffLedgerService:findTariff", "tariff prices are tenant-scoped, no facility"),
            Map.entry("TariffLedgerService:findChange", "tariff changes are tenant-scoped, no facility"),
            Map.entry("QueueService:?", "the facility check runs inside the replay loader (loadAllowed) before the branch returns; service points are tenant-wide config"),
            Map.entry("SchedulingService:?", "the facility check runs inside the replay loader (loadAllowed / facility(ctx, ...)) before the branch returns; visit types are tenant-wide config"),
            Map.entry("TerminologyCatalogService:?", "terminology catalogs (code systems, concept maps) are tenant-wide master data, no facility"),
            Map.entry("TenantFlagAdminService:?", "platform flag administration, no facility"),
            Map.entry("WebhookService:findSubscription", "webhook subscriptions are tenant-scoped, no facility"),
            Map.entry("WorkflowService:?", "the administer replay echoes the request and returns no stored data"),
            Map.entry("WorkspaceService:view", "setServices checks facilityAccess (canAccessFacility) before the replay; the facility id is part of the request hash")));

    record Branch(String key, boolean checked) {}

    static List<Branch> scan(Path root) throws IOException {
        List<Branch> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                String s = Files.readString(f);
                String cls = f.getFileName().toString().replace(".java", "");
                Matcher m = BRANCH.matcher(s);
                while (m.find()) {
                    int k = m.end();
                    String body = s.charAt(k) == '{' ? block(s, k) : s.substring(k, s.indexOf(';', k) + 1);
                    Matcher fm = FIND.matcher(body);
                    String read = fm.find() ? fm.group(1) : null;
                    if (read == null) { Matcher cm = CALL.matcher(body); read = cm.find() ? cm.group(1) : "?"; }
                    out.add(new Branch(cls + ":" + read, CHECK.matcher(body).find()));
                }
            }
        }
        return out;
    }

    private static String block(String s, int open) {
        int depth = 0;
        for (int j = open; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return s.substring(open, j + 1);
        }
        return s.substring(open);
    }

    @Test
    void everyReplayBranchReChecksFacilityAccessOrIsListedWithAReason() throws IOException {
        List<Branch> branches = scan(Path.of("src/main/java"));
        assertThat(branches.size()).as("the scan must see the replay branches").isGreaterThan(40);
        TreeSet<String> missing = new TreeSet<>();
        TreeSet<String> used = new TreeSet<>();
        for (Branch b : branches) {
            if (b.checked()) continue;
            if (NO_FACILITY.containsKey(b.key())) used.add(b.key());
            else missing.add(b.key());
        }
        assertThat(missing).as("replay branches that return a stored resource without re-checking facility access (D521): add the check, or list them with a reason").isEmpty();
        assertThat(new TreeSet<>(NO_FACILITY.keySet())).as("stale entries in NO_FACILITY").isEqualTo(used);
    }

    @Test
    void theGuardCatchesAReplayWithoutTheCheck() throws IOException {
        Path dir = Files.createTempDirectory("replay-guard");
        Files.writeString(dir.resolve("NewService.java"), """
                class NewService {
                    Object create(Ctx ctx) {
                        var prior = idem.find(ctx.tenantId(), key);
                        if (prior.isPresent()) {
                            return repo.findThing(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                        }
                        String replay = replay(ctx, key, m);
                        if (replay != null) { var r = repo.findOther(ctx.tenantId(), replay).orElseThrow(); requireFacility(ctx, r.facilityId()); return r; }
                        return null;
                    }
                }
                """);
        assertThat(scan(dir)).containsExactly(new Branch("NewService:findThing", false), new Branch("NewService:findOther", true));
    }
}
