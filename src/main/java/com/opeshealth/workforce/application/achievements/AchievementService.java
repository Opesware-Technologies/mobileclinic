package com.opeshealth.workforce.application.achievements;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.achievements.OrganisationNames;
import com.opeshealth.platform.application.achievements.StaffWorkSource;
import com.opeshealth.platform.application.achievements.StaffWorkSource.Metric;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceEvents;
import com.opeshealth.workforce.application.achievements.AchievementMessages.Text;
import com.opeshealth.workforce.application.achievements.AchievementRepository.MetricCount;
import com.opeshealth.workforce.application.achievements.AchievementRepository.PublicShare;
import com.opeshealth.workforce.application.achievements.AchievementRepository.Share;
import com.opeshealth.workforce.application.achievements.AchievementRepository.StaffProfile;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * "My achievements" (mobile, flag api.mobile_practitioner checked by the controller): COUNTS of the work the caller recorded in a period, computed from
 * existing records attributed to the caller (actor columns) through each module's read-only {@link StaffWorkSource} port. Self only: no parameter names
 * another person; the actor is always the verified caller. Every staff role may read its own (admin sees every metric group).
 *
 * <p>Share snapshots freeze 1-6 chosen counts (+ display name, role/department labels, optional staff number and organisation name) under a signed
 * public code for the QR on the shared image; revocable by their owner. The public verification returns those snapshot fields only.
 */
public class AchievementService {
    public static final Set<String> STAFF_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer", "cashier", "accountant", "hr_payroll");
    static final List<String> GROUP_ORDER = List.of("triage_nurse", "ward_nurse", "clinician", "lab_technician", "pharmacist", "radiographer", "cashier", "accountant", "hr_payroll");
    public static final List<String> PERIODS = List.of("week", "month", "quarter", "year");
    /** The aggregate distinct-patients count, selectable on a share like any metric. */
    public static final String DISTINCT_PATIENTS = "patients.distinct";
    public static final String VERIFY_BASE = "https://medicabria.com/verify/achievement/";
    static final int STREAK_LOOKBACK_DAYS = 366;
    private static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    public record Period(String key, Instant from, Instant to, Instant previousFrom, Instant previousTo) {}
    public record MetricView(String key, String source, StaffWorkSource.Kind kind, List<String> roles, long count, long previousCount) {}
    public record Milestone(String kind, long threshold, boolean reachedInPeriod, Text message) {}
    public record Streak(int currentDays, int activeDaysInPeriod) {}
    public record Summary(Instant generatedAt, String zone, Period period, List<String> roles, StaffProfile staff, List<MetricView> metrics, long distinctPatients,
                         long previousDistinctPatients, long tasks, long previousTasks, Streak streak, List<Milestone> milestones, Text thankYou) {}
    public record ShareInput(String period, List<String> metricKeys, boolean includeStaffNumber, boolean includeOrganisation, String displayName) {}

    private final TenantScopedTransactions tx;
    private final AchievementRepository repo;
    private final List<StaffWorkSource> sources;
    private final OrganisationNames organisations;
    private final WorkforceEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ZoneId zone;
    private final byte[] codeSecret;
    private final SecureRandom random = new SecureRandom();

    public AchievementService(TenantScopedTransactions tx, AchievementRepository repo, List<StaffWorkSource> sources, OrganisationNames organisations, WorkforceEvents events,
                              IdempotencyKeys idempotency, AuditRecorder audit, Clock clock, ZoneId zone, String codeSecret) {
        this.tx = tx; this.repo = repo; this.sources = List.copyOf(sources); this.organisations = organisations; this.events = events; this.idempotency = idempotency;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock; this.zone = zone;
        if (codeSecret == null || codeSecret.length() < 16) throw new IllegalArgumentException("opes.achievements.code-secret must be at least 16 characters");
        this.codeSecret = codeSecret.getBytes(StandardCharsets.UTF_8);
    }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(STAFF_ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    // ---- summary --------------------------------------------------------------------------------------------------------------------

    /** The metric groups the caller sees: one per staff role held; admin sees every group. */
    static List<String> roleGroups(TenantContext ctx) {
        List<String> out = new ArrayList<>();
        for (String r : GROUP_ORDER) if (ctx.hasRole("admin") || ctx.hasRole(r)) out.add(r);
        return out;
    }

    private Map<StaffWorkSource, Set<String>> visible(List<String> groups) {
        Map<StaffWorkSource, Set<String>> out = new LinkedHashMap<>();
        for (StaffWorkSource s : sources) {
            Set<String> keys = new LinkedHashSet<>();
            for (Metric m : s.metrics()) if (m.roles().stream().anyMatch(groups::contains)) keys.add(m.key());
            if (!keys.isEmpty()) out.put(s, keys);
        }
        return out;
    }

    public Period period(String raw) {
        String p = raw == null || raw.isBlank() ? "month" : raw.strip();
        if (!PERIODS.contains(p)) throw new Failure(Kind.INVALID, "period must be week, month, quarter or year");
        ZonedDateTime now = ZonedDateTime.now(clock).withZoneSameInstant(zone);
        LocalDate today = now.toLocalDate();
        LocalDate start = switch (p) {
            case "week" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case "month" -> today.withDayOfMonth(1);
            case "quarter" -> LocalDate.of(today.getYear(), ((today.getMonthValue() - 1) / 3) * 3 + 1, 1);
            default -> today.withDayOfYear(1);
        };
        LocalDate prev = switch (p) {
            case "week" -> start.minusWeeks(1);
            case "month" -> start.minusMonths(1);
            case "quarter" -> start.minusMonths(3);
            default -> start.minusYears(1);
        };
        Instant from = start.atStartOfDay(zone).toInstant();
        // the current period runs to now (+1 µs so a record written this very instant is in it)
        return new Period(p, from, now.toInstant().plus(1, ChronoUnit.MICROS), prev.atStartOfDay(zone).toInstant(), from);
    }

    public Summary summary(TenantContext ctx, String periodRaw) {
        authorize(ctx);
        Period period = period(periodRaw);
        return tx.execute(ctx, () -> compute(ctx, period));
    }

    private Summary compute(TenantContext ctx, Period period) {
        List<String> groups = roleGroups(ctx);
        String t = ctx.tenantId(), me = ctx.actorId();
        Instant epoch = Instant.EPOCH;
        List<MetricView> metrics = new ArrayList<>();
        Set<String> patientsNow = new HashSet<>(), patientsPrev = new HashSet<>(), patientsBefore = new HashSet<>();
        Set<LocalDate> days = new HashSet<>();
        long tasks = 0, prevTasks = 0, tasksBefore = 0;
        Instant lookback = period.to().minus(STREAK_LOOKBACK_DAYS, ChronoUnit.DAYS);
        for (var e : visible(groups).entrySet()) {
            StaffWorkSource s = e.getKey();
            Set<String> keys = e.getValue();
            Map<String, Long> now = s.count(t, me, period.from(), period.to(), keys);
            Map<String, Long> prev = s.count(t, me, period.previousFrom(), period.previousTo(), keys);
            Set<String> actionKeys = new LinkedHashSet<>();
            for (Metric m : s.metrics()) {
                if (!keys.contains(m.key())) continue;
                long c = now.getOrDefault(m.key(), 0L), pc = prev.getOrDefault(m.key(), 0L);
                metrics.add(new MetricView(m.key(), m.source(), m.kind(), m.roles().stream().filter(groups::contains).sorted(Comparator.comparingInt(GROUP_ORDER::indexOf)).toList(), c, pc));
                if (m.kind() == StaffWorkSource.Kind.ACTION) { tasks += c; prevTasks += pc; actionKeys.add(m.key()); }
            }
            patientsNow.addAll(s.patients(t, me, period.from(), period.to(), keys));
            patientsPrev.addAll(s.patients(t, me, period.previousFrom(), period.previousTo(), keys));
            patientsBefore.addAll(s.patients(t, me, epoch, period.from(), keys));
            if (!actionKeys.isEmpty()) {
                for (long v : s.count(t, me, epoch, period.from(), actionKeys).values()) tasksBefore += v;
                days.addAll(s.activeDays(t, me, lookback, period.to(), zone, actionKeys));
            }
        }
        Set<String> patientsAll = new HashSet<>(patientsBefore);
        patientsAll.addAll(patientsNow);
        metrics.sort(Comparator.comparingInt((MetricView m) -> GROUP_ORDER.indexOf(m.roles().get(0))));
        StaffProfile staff = repo.profile(t, me).orElse(null);
        LocalDate today = period.to().atZone(zone).toLocalDate();
        LocalDate periodStart = period.from().atZone(zone).toLocalDate();
        int streak = streak(days, today);
        int streakAtStart = streak(days, periodStart.minusDays(1));
        int activeInPeriod = (int) days.stream().filter(d -> !d.isBefore(periodStart) && !d.isAfter(today)).count();
        List<Milestone> milestones = new ArrayList<>();
        milestones.addAll(milestones("patients", AchievementMessages.PATIENT_THRESHOLDS, patientsBefore.size(), patientsAll.size()));
        milestones.addAll(milestones("tasks", AchievementMessages.TASK_THRESHOLDS, tasksBefore, tasksBefore + tasks));
        milestones.addAll(milestones("streak", AchievementMessages.STREAK_THRESHOLDS, streakAtStart, streak));
        return new Summary(Instant.now(clock), zone.getId(), period, groups, staff, List.copyOf(metrics), patientsNow.size(), patientsPrev.size(), tasks, prevTasks,
                new Streak(streak, activeInPeriod), List.copyOf(milestones), AchievementMessages.thankYou(staff == null ? null : staff.displayName()));
    }

    /** Consecutive active days ending on {@code end}, or on the day before when nothing is recorded yet on {@code end}. */
    static int streak(Set<LocalDate> days, LocalDate end) {
        LocalDate d = days.contains(end) ? end : end.minusDays(1);
        int n = 0;
        while (days.contains(d)) { n++; d = d.minusDays(1); }
        return n;
    }

    /** The highest threshold reached (lifetime, or the current streak), flagged when it was crossed inside the period. */
    static List<Milestone> milestones(String kind, List<Long> thresholds, long before, long after) {
        Long best = null;
        for (long th : thresholds) if (after >= th) best = th;
        if (best == null) return List.of();
        return List.of(new Milestone(kind, best, before < best, AchievementMessages.milestone(kind, best)));
    }

    // ---- shares -------------------------------------------------------------------------------------------------------------------

    public Share createShare(TenantContext ctx, ShareInput in, String idempotencyKey) {
        authorize(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 200) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null) throw new Failure(Kind.INVALID, "body is required");
        if (in.metricKeys() == null || in.metricKeys().isEmpty() || in.metricKeys().size() > 6) throw new Failure(Kind.INVALID, "metricKeys must hold 1 to 6 metric keys");
        if (in.metricKeys().stream().anyMatch(k -> k == null || k.length() > 60)) throw new Failure(Kind.INVALID, "invalid metric key");
        if (new HashSet<>(in.metricKeys()).size() != in.metricKeys().size()) throw new Failure(Kind.INVALID, "metricKeys must not repeat");
        String fallbackName = in.displayName() == null ? null : in.displayName().strip();
        if (fallbackName != null && (fallbackName.isEmpty() || fallbackName.length() > 200)) throw new Failure(Kind.INVALID, "displayName must be 1 to 200 characters");
        Period period = period(in.period());
        String hash = IdempotencyKeys.sha256("achievement-share|" + period.key() + "|" + String.join(",", in.metricKeys()) + "|" + in.includeStaffNumber() + "|"
                + in.includeOrganisation() + "|" + fallbackName);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return load(ctx, prior.get().resultId());
            }
            Summary s = compute(ctx, period);
            Map<String, Long> byKey = new LinkedHashMap<>();
            for (MetricView m : s.metrics()) byKey.put(m.key(), m.count());
            byKey.put(DISTINCT_PATIENTS, s.distinctPatients());
            List<MetricCount> chosen = new ArrayList<>();
            for (String k : in.metricKeys()) {
                Long c = byKey.get(k);
                if (c == null) throw new Failure(Kind.INVALID, "unknown metric key, or not one of the caller's metrics: " + k);
                chosen.add(new MetricCount(k, c));
            }
            StaffProfile p = s.staff();
            String name = p != null ? p.displayName() : fallbackName;
            if (name == null || name.isBlank()) throw new Failure(Kind.UNPROCESSABLE, "no staff record is linked to this login; send displayName");
            Text message = s.milestones().stream().filter(Milestone::reachedInPeriod).reduce((a, b) -> b).map(Milestone::message).orElse(AchievementMessages.thankYou(name));
            String org = in.includeOrganisation() ? organisations.displayName(ctx.tenantId()).orElse(null) : null;
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Share share = new Share(UUID.randomUUID().toString(), newCode(), ctx.actorId(), name, p != null, p == null ? null : p.roleLabel(), p == null ? null : p.department(),
                    in.includeStaffNumber() && p != null ? p.staffNumber() : null, org, period.key(), period.from(), period.to(), zone.getId(), List.copyOf(chosen),
                    message.en(), message.fr(), now, null, 1);
            repo.insert(ctx.tenantId(), share);
            events.publish(ctx, null, share.id(), "achievement_share", "workforce.achievement_share.created", "{\"shareId\":\"" + share.id() + "\"}");
            audit.record(ctx, null, "GENERATE_DOCUMENT", share.id(), "Achievement share card created (" + period.key() + ", " + chosen.size() + " counts)");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, share.id());
            return share;
        });
    }

    public List<Share> shares(TenantContext ctx) {
        authorize(ctx);
        return tx.execute(ctx, () -> repo.listByOwner(ctx.tenantId(), ctx.actorId(), 50));
    }

    public Share revoke(TenantContext ctx, String id, String ifMatch) {
        authorize(ctx);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            Share s = load(ctx, id);
            if (s.revoked()) throw new Failure(Kind.STATE_CONFLICT, "share already revoked");
            if (s.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + s.version());
            Instant at = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            if (!repo.revoke(ctx.tenantId(), id, ctx.actorId(), at, v)) throw new Failure(Kind.VERSION_CONFLICT, "share changed concurrently");
            events.publish(ctx, null, id, "achievement_share", "workforce.achievement_share.revoked", "{\"shareId\":\"" + id + "\"}");
            audit.record(ctx, null, "GENERATE_DOCUMENT", id, "Achievement share card revoked");
            return load(ctx, id);
        });
    }

    /** The owner's own share; another person's share answers 404 exactly like a missing one. */
    private Share load(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "share not found");
        return repo.find(ctx.tenantId(), id).filter(s -> s.actorId().equals(ctx.actorId())).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "share not found"));
    }

    // ---- public verification ------------------------------------------------------------------------------------------------------

    /** Snapshot fields for a well-signed code, or empty (unknown, malformed and forged codes look the same). */
    public Optional<PublicShare> verifyPublic(String code) {
        if (code == null || code.length() > 40) return Optional.empty();
        String c = code.strip().toUpperCase(Locale.ROOT);
        if (!validCode(c)) return Optional.empty();
        return repo.verify(c);
    }

    String newCode() {
        byte[] b = new byte[10];
        random.nextBytes(b);
        String body = base32(b);
        return body + mac(body);
    }

    /** 16 random base32 characters + the first 4 of an HMAC-SHA256 over them (opes.achievements.code-secret): forged codes are refused before any lookup. */
    boolean validCode(String c) {
        if (c == null || !c.matches("[A-Z2-7]{20}")) return false;
        return MessageDigest.isEqual(mac(c.substring(0, 16)).getBytes(StandardCharsets.US_ASCII), c.substring(16).getBytes(StandardCharsets.US_ASCII));
    }

    private String mac(String body) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(codeSecret, "HmacSHA256"));
            return base32(m.doFinal(("achievement|" + body).getBytes(StandardCharsets.US_ASCII))).substring(0, 4);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    static String base32(byte[] in) {
        StringBuilder sb = new StringBuilder();
        int buf = 0, bits = 0;
        for (byte x : in) {
            buf = (buf << 8) | (x & 0xff); bits += 8;
            while (bits >= 5) { sb.append(B32.charAt((buf >> (bits - 5)) & 31)); bits -= 5; }
        }
        if (bits > 0) sb.append(B32.charAt((buf << (5 - bits)) & 31));
        return sb.toString();
    }

    public static String verificationUrl(String code) { return VERIFY_BASE + code; }

    static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header (version) is required");
        try { return Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
    }
}
