package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.StaffProfileRepository.Assignment;
import com.opeshealth.workforce.application.StaffProfileRepository.Person;
import com.opeshealth.workforce.application.StaffProfileRepository.Prefix;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.Staff;
import com.opeshealth.workforce.domain.StaffProfile;
import com.opeshealth.workforce.domain.StaffProfile.Education;
import com.opeshealth.workforce.domain.StaffProfile.Profile;
import com.opeshealth.workforce.domain.StaffProfile.Work;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Staff IDs and professional profiles. Visibility (minimum necessary): the person and HR/admin see the full profile (date of birth and licence number included); a colleague
 * whose facility scope covers the person's facility sees only the professional card (name, photo, department, specialty, staff ID). Staff edit their own about, education,
 * work history, languages, years of experience and photo; HR/admin edit department, specialty, date of birth, licence and the role code. The staff ID is never editable.
 * Every write takes If-Match (profile version), is audited (UPDATE_STAFF, ids only) and is replay-safe with an optional Idempotency-Key.
 */
public class StaffProfileService {
    /** HR/admin: full profiles of anyone in their facility scope, admin fields, prefixes, reminder window, history. */
    public static final Set<String> HR_ROLES = StaffService.ROLES;
    /** Every staff login role: own profile and colleagues' cards. */
    public static final Set<String> STAFF_ROLES = PayConfigService.SELF_ROLES;

    /** Built-in prefixes; the database function workforce.default_staff_id_prefix is authoritative and identical. */
    public static final Map<String, String> DEFAULT_PREFIXES;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("pharmacist", "PHARM"); m.put("nurse", "NURS"); m.put("triage_nurse", "NURS"); m.put("ward_nurse", "NURS"); m.put("clinician", "DOC"); m.put("lab_technician", "LAB"); m.put("radiographer", "RAD");
        m.put("cashier", "CASH"); m.put("accountant", "ACC"); m.put("hr_payroll", "HR"); m.put("admin", "ADM");
        DEFAULT_PREFIXES = java.util.Collections.unmodifiableMap(m);
    }
    public static final String FALLBACK_PREFIX = "STF";

    public record SelfInput(String about, List<Education> education, List<Work> workHistory, List<String> languages, Integer yearsOfExperience) {}
    public record AdminInput(String department, String specialty, LocalDate dateOfBirth, String licenseNumber, String licenseIssuingBody, LocalDate licenseExpiresOn, String staffRoleCode) {}
    /** Full = self or HR/admin; otherwise card fields only (the rest null). */
    public record View(Person person, Profile profile, boolean full) {}

    private final TenantScopedTransactions tx;
    private final StaffProfileRepository repo;
    private final IdempotencyKeys idem;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public StaffProfileService(TenantScopedTransactions tx, StaffProfileRepository repo, IdempotencyKeys idem, Clock clock) {
        this.tx = tx; this.repo = repo; this.idem = idem; this.clock = clock;
    }

    public StaffProfileService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    // ---- gates (called by the controller BEFORE any header or body is read) ------------------------------------------------------------
    public static void requireStaff(TenantContext ctx) { role(ctx, STAFF_ROLES); }
    public static void requireHr(TenantContext ctx) { role(ctx, HR_ROLES); }
    public static boolean isHr(TenantContext ctx) { return ctx.roles().stream().anyMatch(HR_ROLES::contains); }

    // ---- reads ------------------------------------------------------------------------------------------------------------------------------
    public View me(TenantContext ctx) {
        requireStaff(ctx);
        return tx.execute(ctx, () -> full(ctx, ownId(ctx)));
    }

    public View get(TenantContext ctx, String employeeId) {
        requireStaff(ctx);
        return tx.execute(ctx, () -> {
            Person p = visible(ctx, employeeId);
            boolean full = isHr(ctx) || self(ctx, employeeId);
            if (full) return full(ctx, employeeId);
            return new View(p, current(ctx, employeeId), false);
        });
    }

    /** Colleague directory (cards only): search by name or staff ID inside the caller's facility scope. */
    public List<View> cards(TenantContext ctx, String q, int limit) {
        requireStaff(ctx);
        String query = q == null || q.isBlank() ? null : q.trim();
        if (query != null && query.length() > 80) throw new WorkforceException(Kind.INVALID, "q is at most 80 characters");
        return tx.execute(ctx, () -> {
            List<View> out = new ArrayList<>();
            for (Person p : repo.people(ctx.tenantId(), query, ctx.allowedFacilityIds(), Math.max(1, Math.min(limit, 100))))
                out.add(new View(p, current(ctx, p.employeeId()), false));
            return out;
        });
    }

    public Optional<StaffProfileRepository.Photo> photo(TenantContext ctx, String employeeId) {
        requireStaff(ctx);
        return tx.execute(ctx, () -> { visible(ctx, employeeId); return repo.photo(ctx.tenantId(), employeeId); });
    }

    public String ownEmployeeId(TenantContext ctx) {
        requireStaff(ctx);
        return tx.execute(ctx, () -> ownId(ctx));
    }

    public List<Assignment> history(TenantContext ctx, String employeeId) {
        requireHr(ctx);
        return tx.execute(ctx, () -> { load(ctx, employeeId, false); return repo.history(ctx.tenantId(), employeeId); });
    }

    // ---- writes -----------------------------------------------------------------------------------------------------------------------------
    public View updateSelf(TenantContext ctx, long expectedVersion, SelfInput in, String key) {
        requireStaff(ctx);
        if (in == null) throw new WorkforceException(Kind.INVALID, "a JSON body is required");
        return tx.execute(ctx, () -> {
            String id = ownId(ctx);
            String material = "profile-self|" + id + "|" + expectedVersion + "|" + in;
            if (replay(ctx, key, material)) return full(ctx, id);
            Person p = load(ctx, id, true);
            requireActive(p);
            Profile before = current(ctx, id);
            if (before.version() != expectedVersion) throw new WorkforceException(Kind.VERSION_CONFLICT, "profile version is " + before.version() + ", not " + expectedVersion);
            Profile after = valid(() -> new Profile(id, before.dateOfBirth(), StaffProfile.text(in.about(), "about", StaffProfile.ABOUT_MAX), before.specialty(), before.licenseIssuingBody(),
                    StaffProfile.years(in.yearsOfExperience()), StaffProfile.languages(in.languages()), StaffProfile.education(in.education(), year()), StaffProfile.workHistory(in.workHistory(), YearMonth.now(clock.withZone(ZoneOffset.UTC))),
                    before.hasPhoto(), before.version(), null));
            save(ctx, after, expectedVersion);
            audit.record(ctx, p.facilityId(), "UPDATE_STAFF", id, "Updated own staff profile " + p.staffId());
            remember(ctx, key, material, id);
            return full(ctx, id);
        });
    }

    public View updateAdmin(TenantContext ctx, String employeeId, long expectedVersion, AdminInput in, String key) {
        requireHr(ctx);
        if (in == null) throw new WorkforceException(Kind.INVALID, "a JSON body is required");
        String dept = in.department() == null ? null : valid(() -> Staff.Department.fromDbChecked(in.department())).db();
        if (in.staffRoleCode() != null && !in.staffRoleCode().matches("^[a-z][a-z0-9_]{1,38}$")) throw new WorkforceException(Kind.INVALID, "invalid staffRoleCode");
        return tx.execute(ctx, () -> {
            String material = "profile-admin|" + employeeId + "|" + expectedVersion + "|" + in;
            if (replay(ctx, key, material)) return full(ctx, employeeId);
            Person p = load(ctx, employeeId, true);
            requireActive(p);
            Profile before = current(ctx, employeeId);
            if (before.version() != expectedVersion) throw new WorkforceException(Kind.VERSION_CONFLICT, "profile version is " + before.version() + ", not " + expectedVersion);
            String licence = valid(() -> StaffProfile.text(in.licenseNumber(), "licence number", 80));
            Profile after = valid(() -> new Profile(employeeId, StaffProfile.dateOfBirth(in.dateOfBirth(), LocalDate.now(clock)), before.about(), StaffProfile.text(in.specialty(), "specialty", 120),
                    StaffProfile.text(in.licenseIssuingBody(), "licence issuing body", 200), before.yearsOfExperience(), before.languages(), before.education(), before.workHistory(), before.hasPhoto(), before.version(), null));
            if (!repo.saveHrFields(ctx.tenantId(), employeeId, p.version(), dept, licence, in.licenseExpiresOn(), in.staffRoleCode()))
                throw new WorkforceException(Kind.VERSION_CONFLICT, "staff record changed concurrently");
            save(ctx, after, expectedVersion);
            String change = dept != null && !dept.equals(p.department()) ? " (department changed; staff ID " + p.staffId() + " kept)" : "";
            audit.record(ctx, p.facilityId(), "UPDATE_STAFF", employeeId, "HR updated staff profile " + p.staffId() + change);
            remember(ctx, key, material, employeeId);
            return full(ctx, employeeId);
        });
    }

    /** Own photo (employeeId null) or, for HR/admin, anyone's in scope. */
    public View putPhoto(TenantContext ctx, String employeeId, long expectedVersion, String contentType, byte[] bytes, String key) {
        requireStaff(ctx);
        // authorisation (self or HR/admin, in facility scope) BEFORE the image is decoded: untrusted bytes are never parsed for a caller who may not change it
        tx.execute(ctx, () -> {
            String target = employeeId == null ? ownId(ctx) : employeeId;
            if (!self(ctx, target) && !isHr(ctx)) throw new WorkforceException(Kind.FORBIDDEN, "only the person or HR/admin can change this photo");
            load(ctx, target, false);
            return null;
        });
        PhotoSanitizer.Clean clean;
        try { clean = PhotoSanitizer.sanitize(contentType, bytes); } catch (PhotoSanitizer.PhotoRejected e) { throw new WorkforceException(Kind.INVALID, e.getMessage()); }
        String sha = IdempotencyKeys.sha256(java.util.HexFormat.of().formatHex(clean.bytes()));
        return tx.execute(ctx, () -> {
            String id = employeeId == null ? ownId(ctx) : employeeId;
            if (!self(ctx, id) && !isHr(ctx)) throw new WorkforceException(Kind.FORBIDDEN, "only the person or HR/admin can change this photo");
            String material = "profile-photo|" + id + "|" + expectedVersion + "|" + sha;
            if (replay(ctx, key, material)) return full(ctx, id);
            Person p = load(ctx, id, true);
            requireActive(p);
            Profile before = current(ctx, id);
            if (before.version() != expectedVersion) throw new WorkforceException(Kind.VERSION_CONFLICT, "profile version is " + before.version() + ", not " + expectedVersion);
            Instant now = now();
            repo.savePhoto(ctx.tenantId(), id, new StaffProfileRepository.Photo(clean.contentType(), clean.bytes(), sha, now), ctx.actorId());
            save(ctx, new Profile(id, before.dateOfBirth(), before.about(), before.specialty(), before.licenseIssuingBody(), before.yearsOfExperience(), before.languages(), before.education(), before.workHistory(),
                    true, before.version(), null), expectedVersion);
            audit.record(ctx, p.facilityId(), "UPDATE_STAFF", id, "Updated profile photo of " + p.staffId());
            remember(ctx, key, material, id);
            return full(ctx, id);
        });
    }

    // ---- staff ID prefixes and licence reminders (HR/admin) ------------------------------------------------------------------------------------
    public List<Prefix> prefixes(TenantContext ctx) {
        requireHr(ctx);
        return tx.execute(ctx, () -> {
            Map<String, Prefix> m = new LinkedHashMap<>();
            DEFAULT_PREFIXES.forEach((k, v) -> m.put(k, new Prefix(k, v, false, 0)));
            for (Prefix p : repo.customPrefixes(ctx.tenantId())) m.put(p.roleCode(), p);
            return List.copyOf(m.values());
        });
    }

    /** Applies to staff IDs issued FROM NOW ON; IDs already issued never change. If-Match = the role's prefix version (0 while it is the built-in default). */
    public List<Prefix> setPrefix(TenantContext ctx, String roleCode, String prefix, long expectedVersion, String key) {
        requireHr(ctx);
        if (roleCode == null || !roleCode.matches("^[a-z][a-z0-9_]{1,38}$")) throw new WorkforceException(Kind.INVALID, "invalid role code");
        if (prefix == null || !prefix.matches("^[A-Z]{2,6}$")) throw new WorkforceException(Kind.INVALID, "prefix must be 2 to 6 capital letters");
        String material = "staff-id-prefix|" + roleCode + "|" + prefix + "|" + expectedVersion;
        tx.execute(ctx, () -> {
            if (replay(ctx, key, material)) return null;
            if (!repo.savePrefix(ctx.tenantId(), roleCode, prefix, expectedVersion, ctx.actorId(), now()))
                throw new WorkforceException(Kind.VERSION_CONFLICT, "the prefix of " + roleCode + " changed; reload and retry");
            audit.record(ctx, null, "UPDATE_STAFF", roleCode, "Set staff ID prefix " + prefix + " for role " + roleCode);
            remember(ctx, key, material, roleCode);
            return null;
        });
        return prefixes(ctx);
    }

    public StaffProfileRepository.ReminderSettings reminderSettings(TenantContext ctx) {
        requireHr(ctx);
        return tx.execute(ctx, () -> repo.reminderSettings(ctx.tenantId()));
    }

    public StaffProfileRepository.ReminderSettings setReminderDays(TenantContext ctx, Integer days, long expectedVersion, String key) {
        requireHr(ctx);
        if (days == null || days < 1 || days > 365) throw new WorkforceException(Kind.INVALID, "licenseReminderDays must be between 1 and 365");
        String material = "staff-profile-settings|" + days + "|" + expectedVersion;
        return tx.execute(ctx, () -> {
            if (replay(ctx, key, material)) return repo.reminderSettings(ctx.tenantId());
            if (!repo.saveReminderDays(ctx.tenantId(), days, expectedVersion, ctx.actorId(), now()))
                throw new WorkforceException(Kind.VERSION_CONFLICT, "the settings changed; reload and retry");
            audit.record(ctx, null, "UPDATE_STAFF", "staff-profile-settings", "Set licence reminder window to " + days + " days");
            remember(ctx, key, material, "staff-profile-settings");
            return repo.reminderSettings(ctx.tenantId());
        });
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------------------------
    private View full(TenantContext ctx, String id) {
        Person p = load(ctx, id, false);
        Profile pr = current(ctx, id);
        return new View(p, pr, true);
    }

    private Profile current(TenantContext ctx, String id) { return repo.profile(ctx.tenantId(), id, false).orElse(Profile.empty(id)); }

    private void save(TenantContext ctx, Profile p, long expected) {
        if (!repo.saveProfile(ctx.tenantId(), p, expected, ctx.actorId(), now())) throw new WorkforceException(Kind.VERSION_CONFLICT, "profile changed concurrently");
    }

    private String ownId(TenantContext ctx) {
        return repo.employeeIdOfSubject(ctx.tenantId(), ctx.actorId()).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "no staff record is linked to this login"));
    }

    private boolean self(TenantContext ctx, String employeeId) { return repo.employeeIdOfSubject(ctx.tenantId(), ctx.actorId()).map(employeeId::equals).orElse(false); }

    /** 404 (never 403) for a person outside the caller's facility scope or offboarded (for non-HR): existence is not disclosed. */
    private Person visible(TenantContext ctx, String id) {
        Person p = repo.person(ctx.tenantId(), id, false).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "staff member not found"));
        boolean self = self(ctx, id);
        if (!self && p.facilityId() != null && !ctx.canAccessFacility(p.facilityId())) throw new WorkforceException(Kind.NOT_FOUND, "staff member not found");
        if (!self && !isHr(ctx) && "offboarded".equals(p.status())) throw new WorkforceException(Kind.NOT_FOUND, "staff member not found");
        return p;
    }

    private Person load(TenantContext ctx, String id, boolean forUpdate) {
        Person p = repo.person(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "staff member not found"));
        if (p.facilityId() != null && !ctx.canAccessFacility(p.facilityId()) && !self(ctx, id)) throw new WorkforceException(Kind.NOT_FOUND, "staff member not found");
        return p;
    }

    private static void requireActive(Person p) {
        if ("offboarded".equals(p.status())) throw new WorkforceException(Kind.STATE_CONFLICT, "an offboarded record cannot be changed");
    }

    private boolean replay(TenantContext ctx, String key, String material) {
        if (key == null || idem == null) return false;
        var prior = idem.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return false;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new WorkforceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return true;
    }

    private void remember(TenantContext ctx, String key, String material, String id) {
        if (key != null && idem != null) idem.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), id);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try { return s.get(); }
        catch (StaffProfile.ProfileValidationException | Staff.StaffValidationException | IllegalArgumentException e) { throw new WorkforceException(Kind.INVALID, e.getMessage()); }
    }

    private static void role(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
    }

    private int year() { return LocalDate.now(clock).getYear(); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
