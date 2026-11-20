package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.StaffProfileRepository;
import com.opeshealth.workforce.application.StaffProfileService;
import com.opeshealth.workforce.application.StaffProfileService.AdminInput;
import com.opeshealth.workforce.application.StaffProfileService.SelfInput;
import com.opeshealth.workforce.application.StaffProfileService.View;
import com.opeshealth.workforce.application.PhotoSanitizer;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.StaffProfile.Education;
import com.opeshealth.workforce.domain.StaffProfile.Work;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Staff IDs and staff profiles (feat/staff-id-profile). Role is checked first on every route, then If-Match / Idempotency-Key, then the body (read only after the gate).
 * Full profiles go to the person and HR/admin; colleagues get the professional card (DOB and licence number null).
 */
@RestController
@RequestMapping("/api/v1/workforce")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class StaffProfilesController extends WorkforceApi {
    private final StaffProfileService service;

    public StaffProfilesController(StaffProfileService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    public record EducationDto(String degree, String institution, Integer year) {}
    public record WorkDto(String employer, String role, String from, String to) {}
    public record ProfileView(String employeeId, String staffId, String fullName, String title, String department, String staffRoleCode, String facilityId, String specialty, boolean hasPhoto,
                              boolean full, String dateOfBirth, String licenseNumber, String licenseIssuingBody, String licenseExpiresOn, String about, Integer yearsOfExperience,
                              List<String> languages, List<EducationDto> education, List<WorkDto> workHistory, Long version) {}
    public record CardPage(List<ProfileView> items) {}
    public record SelfRequest(String about, List<EducationDto> education, List<WorkDto> workHistory, List<String> languages, Integer yearsOfExperience) {}
    public record AdminRequest(String department, String specialty, String dateOfBirth, String licenseNumber, String licenseIssuingBody, String licenseExpiresOn, String staffRoleCode) {}
    public record AssignmentView(String staffId, String fromDepartment, String toDepartment, String fromRoleCode, String toRoleCode, String changedAt, String changedBy) {}
    public record AssignmentList(List<AssignmentView> items) {}
    public record PrefixView(String roleCode, String prefix, boolean custom, long version) {}
    public record PrefixList(List<PrefixView> items, String fallbackPrefix) {}
    public record PrefixRequest(String prefix) {}
    public record SettingsView(Integer licenseReminderDays, long version) {}
    public record SettingsRequest(Integer licenseReminderDays) {}

    static ProfileView view(View v) {
        var p = v.person();
        var pr = v.profile();
        if (!v.full()) {
            return new ProfileView(p.employeeId(), p.staffId(), p.fullName(), p.title(), p.department(), p.staffRoleCode(), p.facilityId(), pr.specialty(), pr.hasPhoto(), false,
                    null, null, null, null, null, null, null, null, null, null);
        }
        return new ProfileView(p.employeeId(), p.staffId(), p.fullName(), p.title(), p.department(), p.staffRoleCode(), p.facilityId(), pr.specialty(), pr.hasPhoto(), true,
                pr.dateOfBirth() == null ? null : pr.dateOfBirth().toString(), p.licenseNumber(), pr.licenseIssuingBody(), p.licenseExpiresOn() == null ? null : p.licenseExpiresOn().toString(), pr.about(),
                pr.yearsOfExperience(), pr.languages(), pr.education().stream().map(e -> new EducationDto(e.degree(), e.institution(), e.year())).toList(),
                pr.workHistory().stream().map(w -> new WorkDto(w.employer(), w.role(), w.from(), w.to())).toList(), pr.version());
    }

    private static ResponseEntity<ProfileView> tagged(View v) {
        var b = ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if (v.full()) b = b.eTag("\"" + v.profile().version() + "\"");
        return b.body(view(v));
    }

    // ---- own profile ---------------------------------------------------------------------------------------------------------------------
    @GetMapping("/staff-profiles/me")
    public ResponseEntity<ProfileView> me() {
        var ctx = gate();
        StaffProfileService.requireStaff(ctx);
        return tagged(service.me(ctx));
    }

    @PutMapping("/staff-profiles/me")
    public ResponseEntity<ProfileView> updateMe(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                @RequestBody(required = false) String raw) {
        var ctx = gate();
        StaffProfileService.requireStaff(ctx);
        long v = version(ifMatch);
        SelfRequest in = read(raw, SelfRequest.class);
        var input = new SelfInput(in.about(), in.education() == null ? null : in.education().stream().map(e -> e == null ? null : new Education(e.degree(), e.institution(), e.year())).toList(),
                in.workHistory() == null ? null : in.workHistory().stream().map(w -> w == null ? null : new Work(w.employer(), w.role(), w.from(), w.to())).toList(), in.languages(), in.yearsOfExperience());
        return tagged(service.updateSelf(ctx, v, input, blankToNull(key)));
    }

    @PutMapping("/staff-profiles/me/photo")
    public ResponseEntity<ProfileView> putMyPhoto(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestHeader(value = "Idempotency-Key", required = false) String key, HttpServletRequest req) {
        var ctx = gate();
        StaffProfileService.requireStaff(ctx);
        long v = version(ifMatch);
        return tagged(service.putPhoto(ctx, null, v, req.getContentType(), body(req), blankToNull(key)));
    }

    @GetMapping("/staff-profiles/me/photo")
    public ResponseEntity<byte[]> myPhoto() {
        var ctx = gate();
        StaffProfileService.requireStaff(ctx);
        return photoOf(ctx, service.ownEmployeeId(ctx));
    }

    // ---- colleagues --------------------------------------------------------------------------------------------------------------------------
    @GetMapping("/staff-profiles")
    public CardPage cards(@RequestParam(required = false) String q, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        StaffProfileService.requireStaff(ctx);
        return new CardPage(service.cards(ctx, q, limit).stream().map(StaffProfilesController::view).toList());
    }

    @GetMapping("/staff-profiles/{employeeId}")
    public ResponseEntity<ProfileView> get(@PathVariable String employeeId) {
        var ctx = gate();
        StaffProfileService.requireStaff(ctx);
        return tagged(service.get(ctx, employeeId));
    }

    @GetMapping("/staff-profiles/{employeeId}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable String employeeId) {
        var ctx = gate();
        StaffProfileService.requireStaff(ctx);
        return photoOf(ctx, employeeId);
    }

    private ResponseEntity<byte[]> photoOf(TenantContext ctx, String employeeId) {
        StaffProfileRepository.Photo p = service.photo(ctx, employeeId).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "no photo"));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(p.contentType())).cacheControl(CacheControl.noStore().cachePrivate()).eTag("\"" + p.sha256() + "\"")
                .header("X-Content-Type-Options", "nosniff").header("Content-Disposition", "inline").body(p.bytes());
    }

    // ---- HR/admin ------------------------------------------------------------------------------------------------------------------------------
    @PutMapping("/staff-profiles/{employeeId}/admin")
    public ResponseEntity<ProfileView> updateAdmin(@PathVariable String employeeId, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                                   @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate(StaffProfileService.HR_ROLES);
        long v = version(ifMatch);
        AdminRequest in = read(raw, AdminRequest.class);
        var input = new AdminInput(in.department(), in.specialty(), date(in.dateOfBirth(), "dateOfBirth"), in.licenseNumber(), in.licenseIssuingBody(), date(in.licenseExpiresOn(), "licenseExpiresOn"), in.staffRoleCode());
        return tagged(service.updateAdmin(ctx, employeeId, v, input, blankToNull(key)));
    }

    @PutMapping("/staff-profiles/{employeeId}/photo")
    public ResponseEntity<ProfileView> putPhoto(@PathVariable String employeeId, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String key, HttpServletRequest req) {
        var ctx = gate(StaffProfileService.HR_ROLES);
        long v = version(ifMatch);
        return tagged(service.putPhoto(ctx, employeeId, v, req.getContentType(), body(req), blankToNull(key)));
    }

    @GetMapping("/staff-profiles/{employeeId}/assignment-history")
    public AssignmentList history(@PathVariable String employeeId) {
        var ctx = gate(StaffProfileService.HR_ROLES);
        return new AssignmentList(service.history(ctx, employeeId).stream().map(a -> new AssignmentView(a.staffId(), a.fromDepartment(), a.toDepartment(), a.fromRoleCode(), a.toRoleCode(),
                a.changedAt().toString(), a.changedBy())).toList());
    }

    @GetMapping("/staff-id-prefixes")
    public PrefixList prefixes() {
        var ctx = gate(StaffProfileService.HR_ROLES);
        return prefixList(service.prefixes(ctx));
    }

    /** Applies to staff IDs issued from now on; issued IDs never change. If-Match: the role's prefix version from the list (0 = built-in default). */
    @PutMapping("/staff-id-prefixes/{roleCode}")
    public ResponseEntity<PrefixList> setPrefix(@PathVariable String roleCode, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate(StaffProfileService.HR_ROLES);
        long v = version(ifMatch);
        PrefixRequest in = read(raw, PrefixRequest.class);
        PrefixList out = prefixList(service.setPrefix(ctx, roleCode, in.prefix(), v, blankToNull(key)));
        long now = out.items().stream().filter(p -> p.roleCode().equals(roleCode)).mapToLong(PrefixView::version).findFirst().orElse(0);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag("\"" + now + "\"").body(out);
    }

    private static PrefixList prefixList(List<StaffProfileRepository.Prefix> l) {
        return new PrefixList(l.stream().map(p -> new PrefixView(p.roleCode(), p.prefix(), p.custom(), p.version())).toList(), StaffProfileService.FALLBACK_PREFIX);
    }

    @GetMapping("/staff-profile-settings")
    public ResponseEntity<SettingsView> settings() {
        var ctx = gate(StaffProfileService.HR_ROLES);
        return settingsView(service.reminderSettings(ctx));
    }

    /** If-Match: the settings version (0 while never configured); Idempotency-Key optional. */
    @PutMapping("/staff-profile-settings")
    public ResponseEntity<SettingsView> saveSettings(@RequestHeader(value = "If-Match", required = false) String ifMatch,
                                                     @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate(StaffProfileService.HR_ROLES);
        long v = version(ifMatch);
        SettingsRequest in = read(raw, SettingsRequest.class);
        return settingsView(service.setReminderDays(ctx, in.licenseReminderDays(), v, blankToNull(key)));
    }

    private static ResponseEntity<SettingsView> settingsView(StaffProfileRepository.ReminderSettings r) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).eTag("\"" + r.version() + "\"").body(new SettingsView(r.days(), r.version()));
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------------------------------------
    private static long version(String h) {
        if (h == null || h.isBlank()) throw new WorkforceException(Kind.INVALID, "If-Match header is required");
        try { return Long.parseLong(h.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new WorkforceException(Kind.INVALID, "invalid If-Match"); }
    }

    private static String blankToNull(String k) { return k == null || k.isBlank() ? null : k; }

    /** Reads at most 2 MB + 1 byte AFTER the role gate. */
    private static byte[] body(HttpServletRequest req) {
        try (InputStream in = req.getInputStream()) {
            byte[] b = in.readNBytes(PhotoSanitizer.MAX_BYTES + 1);
            if (b.length > PhotoSanitizer.MAX_BYTES) throw new WorkforceException(Kind.INVALID, "the photo is larger than 2 MB");
            return b;
        } catch (IOException e) { throw new WorkforceException(Kind.INVALID, "the photo could not be read"); }
    }
}
