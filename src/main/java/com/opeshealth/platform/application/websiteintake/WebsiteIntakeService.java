package com.opeshealth.platform.application.websiteintake;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.platform.application.websiteintake.WebsiteInquiryRepository.Inquiry;
import com.opeshealth.platform.application.websiteintake.WebsiteIntakeException.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.dao.DuplicateKeyException;

/**
 * Public website form intake (contact, cloud SaaS consultation, on-premise proposal, custom-build scoping, facility sign-up request) and the operators'
 * queue. Unauthenticated writes, so every input is hostile: strict field validation (plain single-line text for names, plain text with at most
 * {@value #MAX_LINKS} links for the message, no control / bidi / private-use characters), a honeypot (a filled one is answered like a success and stored
 * nowhere), per-address and global rate limits with the shared {@link RateLimiter} (keyed by a salted hash of the client address; only that hash is
 * stored). Every submission is STORED FIRST; the e-mail to the sales inbox is dispatched only after the commit and can never fail the request.
 */
public class WebsiteIntakeService {
    public static final Set<String> OPERATOR_ROLES = Set.of("saas_admin", "platform_admin");
    public static final String NEW = "NEW", HANDLED = "HANDLED";
    public static final String SIGNUP = "signup_request";
    public static final Set<String> CONTACT_KINDS = Set.of("general_contact", "cloud_saas", "on_premise_perpetual", "custom_enterprise");
    public static final int MAX_LINKS = 3;
    private static final Set<String> KINDS = Set.of("general_contact", "cloud_saas", "on_premise_perpetual", "custom_enterprise", SIGNUP);
    private static final Pattern LINK = Pattern.compile("(?i)(https?://|ftp://|www\\.)");
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9 ()-]{6,20}$");
    private static final Pattern CODE = Pattern.compile("^[a-z0-9_-]{1,60}$");
    private static final Pattern ID = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");

    public record Limits(int perAddressPerHour, int globalPerHour) {
        public static Limits defaults() { return new Limits(5, 120); }
    }

    /** Who submitted, as the controller saw it. Never stored: only its salted hash is. */
    public record Submitter(String address) {}

    public record ContactInput(String fullName, String email, String organization, String facilityType, String message, String inquiryType, String estimatedBudgetXaf,
                               Integer bedCapacity, Integer siteCount, Boolean mobileAppRequired, String honeypot) {}

    public record SignupInput(String facilityType, String facilityName, String region, String town, String phone, String email, String licenceNumber, String adminName,
                              String adminEmail, String adminPhone, String planId, Boolean termsAccepted, String honeypot) {}

    public record Receipt(String referenceCode, Instant submittedAt, String email) {}

    public record Page(List<Inquiry> items, String nextCursor) {}

    private final WebsiteInquiryRepository repo;
    private final TenantScopedTransactions tx;
    private final AuditRecorder audit;
    private final InquiryNotifier notifier;
    private final Clock clock;
    private final byte[] salt;
    private final RateLimiter perAddress, global;
    /** At most one acknowledgement per submitter e-mail address per 10 minutes (keyed by a salted hash of the address). */
    private final RateLimiter ackPerEmail;
    private InquiryAcknowledger acknowledger = InquiryAcknowledger.NONE;
    private final SecureRandom random = new SecureRandom();

    public WebsiteIntakeService(WebsiteInquiryRepository repo, TenantScopedTransactions tx, AuditRecorder audit, InquiryNotifier notifier, Clock clock, String salt, Limits limits) {
        this.repo = Objects.requireNonNull(repo);
        this.tx = Objects.requireNonNull(tx);
        this.audit = Objects.requireNonNull(audit);
        this.notifier = Objects.requireNonNull(notifier);
        this.clock = Objects.requireNonNull(clock);
        if (salt == null || salt.length() < 16) throw new IllegalArgumentException("opes.website-intake.hash-salt must be at least 16 characters");
        this.salt = salt.getBytes(StandardCharsets.UTF_8);
        this.perAddress = new RateLimiter("website-intake-address", RateLimiter.Config.of(Math.max(1, limits.perAddressPerHour()), 3600), clock);
        this.global = new RateLimiter("website-intake-global", RateLimiter.Config.of(Math.max(1, limits.globalPerHour()), 3600), clock);
        this.ackPerEmail = new RateLimiter("website-intake-ack-email", RateLimiter.Config.of(1, 600), clock);
    }

    /** The submitter acknowledgement (docs/EMAILS.md); NONE unless wired. */
    public WebsiteIntakeService withAcknowledger(InquiryAcknowledger acknowledger) {
        this.acknowledger = Objects.requireNonNull(acknowledger);
        return this;
    }

    // ------------------------------------------------------------------------------------------------------------------------------- public

    public Receipt contact(ContactInput in, Submitter who) { return contact(in, who, "en"); }

    /** @param language the website page language ("en" / "fr"; anything else is "en"): the acknowledgement is written in it. */
    public Receipt contact(ContactInput in, Submitter who, String language) {
        if (in == null) throw new WebsiteIntakeException(Kind.INVALID, "request body is required");
        String kind = in.inquiryType() == null || in.inquiryType().isBlank() ? "general_contact" : in.inquiryType().strip();
        if (!CONTACT_KINDS.contains(kind)) throw new WebsiteIntakeException(Kind.INVALID, "inquiryType must be general_contact, cloud_saas, on_premise_perpetual or custom_enterprise");
        if (filled(in.honeypot())) return decoy(kind, in.email());
        String name = line(in.fullName(), "fullName", 2, 120, false);
        String email = email(in.email(), "email");
        String org = line(in.organization(), "organization", 1, 200, false);
        String facilityType = optionalLine(in.facilityType(), "facilityType", 60);
        String message = text(in.message(), "message", 0, 4000);
        Map<String, Object> details = new LinkedHashMap<>();
        String budget = optionalLine(in.estimatedBudgetXaf(), "estimatedBudgetXaf", 60);
        if (budget != null) details.put("estimatedBudgetXaf", budget);
        if (in.bedCapacity() != null) details.put("bedCapacity", range(in.bedCapacity(), "bedCapacity", 0, 100_000));
        if (in.siteCount() != null) details.put("siteCount", range(in.siteCount(), "siteCount", 0, 10_000));
        if (in.mobileAppRequired() != null) details.put("mobileAppRequired", in.mobileAppRequired());
        return store(kind, name, email, org, facilityType, message, details, who, language);
    }

    public Receipt signup(SignupInput in, Submitter who) { return signup(in, who, "en"); }

    public Receipt signup(SignupInput in, Submitter who, String language) {
        if (in == null) throw new WebsiteIntakeException(Kind.INVALID, "request body is required");
        if (filled(in.honeypot())) return decoy(SIGNUP, in.adminEmail());
        String facilityType = code(in.facilityType(), "facilityType", true);
        String facilityName = line(in.facilityName(), "facilityName", 3, 200, false);
        String region = line(in.region(), "region", 1, 60, false);
        String town = line(in.town(), "town", 1, 120, false);
        String phone = phone(in.phone(), "phone");
        String facilityEmail = email(in.email(), "email");
        String licence = line(in.licenceNumber(), "licenceNumber", 1, 80, false);
        String adminName = line(in.adminName(), "adminName", 3, 120, false);
        String adminEmail = email(in.adminEmail(), "adminEmail");
        String adminPhone = phone(in.adminPhone(), "adminPhone");
        String planId = code(in.planId(), "planId", false);
        if (!Boolean.TRUE.equals(in.termsAccepted())) throw new WebsiteIntakeException(Kind.INVALID, "termsAccepted must be true");
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("region", region);
        details.put("town", town);
        details.put("licenceNumber", licence);
        details.put("facilityPhone", phone);
        details.put("facilityEmail", facilityEmail);
        details.put("adminPhone", adminPhone);
        if (planId != null) details.put("planId", planId);
        details.put("termsAccepted", true);
        return store(SIGNUP, adminName, adminEmail, facilityName, facilityType, null, details, who, language);
    }

    static String language(String raw) { return raw != null && raw.strip().toLowerCase(Locale.ROOT).startsWith("fr") ? "fr" : "en"; }

    private Receipt store(String kind, String name, String email, String org, String facilityType, String message, Map<String, Object> details, Submitter who,
                          String rawLanguage) {
        String lang = language(rawLanguage);
        String hash = submitterHash(who);
        perAddress.acquireOrThrow(hash);
        global.acquireOrThrow("global");
        Instant now = now();
        Inquiry stored = null;
        for (int attempt = 0; stored == null; attempt++) {
            Inquiry i = new Inquiry(UUID.randomUUID().toString(), reference(kind, now), kind, name, email, org, facilityType, message, java.util.Collections.unmodifiableMap(new LinkedHashMap<>(details)), NEW, now,
                    null, null, "PENDING", 0, 1);
            try {
                repo.insert(i, hash);
                stored = i;
            } catch (DuplicateKeyException e) {
                if (attempt >= 4) throw e;   // a reference-code collision: draw another one
            }
        }
        try { notifier.dispatch(stored, lang); } catch (RuntimeException e) { /* after the commit: a notification problem never fails the stored submission */ }
        acknowledge(stored, lang);
        return new Receipt(stored.referenceCode(), now, email);
    }

    /**
     * The submitter acknowledgement: only to the (validated) address of a stored submission, at most once per address per 10 minutes (a limited one is
     * recorded LIMITED). After the commit; never fails the request.
     */
    private void acknowledge(Inquiry stored, String lang) {
        try {
            if (ackPerEmail.tryAcquire(addressKey(stored.email())) > 0) {
                repo.recordAcknowledgement(stored.id(), "LIMITED", 0, now());
                return;
            }
            acknowledger.acknowledge(stored, lang);
        } catch (RuntimeException e) { /* after the commit: an acknowledgement problem never fails the stored submission */ }
    }

    /** Honeypot: the same 202 shape with a fresh-looking reference, nothing stored, nothing sent, no limiter token spent. */
    private Receipt decoy(String kind, String email) {
        String e = email == null ? "" : email.strip();
        return new Receipt(reference(kind, now()), now(), e.length() > 254 || !EMAIL.matcher(e).matches() ? null : e);
    }

    // ------------------------------------------------------------------------------------------------------------------------------- operators

    public void requireOperator(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(OPERATOR_ROLES::contains)) throw new WebsiteIntakeException(Kind.FORBIDDEN, "role not permitted");
    }

    public Page list(TenantContext ctx, String status, String kind, String cursor, int limit) {
        requireOperator(ctx);
        String st = status == null || status.isBlank() ? NEW : status.strip().toUpperCase(Locale.ROOT);
        if (!st.equals(NEW) && !st.equals(HANDLED)) throw new WebsiteIntakeException(Kind.INVALID, "status must be NEW or HANDLED");
        String k = kind == null || kind.isBlank() ? null : kind.strip();
        if (k != null && !KINDS.contains(k)) throw new WebsiteIntakeException(Kind.INVALID, "unknown kind");
        int offset = 0;
        if (cursor != null && !cursor.isBlank()) {
            try { offset = Integer.parseInt(cursor); } catch (NumberFormatException e) { throw new WebsiteIntakeException(Kind.INVALID, "invalid cursor"); }
            if (offset < 0 || offset > 100_000) throw new WebsiteIntakeException(Kind.INVALID, "invalid cursor");
        }
        int n = Math.max(1, Math.min(limit, 200));
        final int from = offset;
        List<Inquiry> rows = tx.execute(ctx, () -> { repo.bindPlatformActor(ctx.actorId()); return repo.list(st, k, from, n + 1); });
        return new Page(rows.stream().limit(n).toList(), rows.size() > n ? Integer.toString(from + n) : null);
    }

    public Inquiry markHandled(TenantContext ctx, String id) {
        requireOperator(ctx);
        if (id == null || !ID.matcher(id).matches()) throw new WebsiteIntakeException(Kind.NOT_FOUND, "inquiry not found");
        return tx.execute(ctx, () -> {
            repo.bindPlatformActor(ctx.actorId());
            Inquiry i = repo.lock(id).orElseThrow(() -> new WebsiteIntakeException(Kind.NOT_FOUND, "inquiry not found"));
            if (HANDLED.equals(i.status())) throw new WebsiteIntakeException(Kind.CONFLICT, "inquiry is already handled");
            Instant at = now();
            if (!repo.markHandled(id, ctx.actorId(), at, i.version())) throw new WebsiteIntakeException(Kind.CONFLICT, "inquiry changed concurrently; reload and retry");
            audit.record(ctx, null, "HANDLE_WEBSITE_INQUIRY", id, "Website inquiry " + i.referenceCode() + " (" + i.kind() + ") marked handled");
            return new Inquiry(i.id(), i.referenceCode(), i.kind(), i.fullName(), i.email(), i.organization(), i.facilityType(), i.message(), i.details(), HANDLED,
                    i.createdAt(), ctx.actorId(), at, i.notifyStatus(), i.notifyAttempts(), i.version() + 1);
        });
    }

    // ------------------------------------------------------------------------------------------------------------------------------- validation

    private static boolean filled(String honeypot) { return honeypot != null && !honeypot.isEmpty(); }

    /** Single-line plain text: trimmed, {@code min..max} characters, no control / format characters, no link. */
    static String line(String raw, String f, int min, int max, boolean allowLinks) {
        if (raw == null) {
            if (min == 0) return null;
            throw new WebsiteIntakeException(Kind.INVALID, f + " is required");
        }
        String v = raw.strip();
        int len = v.codePointCount(0, v.length());
        if (len < min || len > max) throw new WebsiteIntakeException(Kind.INVALID, f + " must be " + min + " to " + max + " characters");
        if (v.codePoints().anyMatch(cp -> cp == '\n' || cp == '\t' || forbidden(cp))) throw new WebsiteIntakeException(Kind.INVALID, f + " contains characters that are not allowed");
        if (!allowLinks && LINK.matcher(v).find()) throw new WebsiteIntakeException(Kind.INVALID, f + " must not contain a link");
        return v;
    }

    static String optionalLine(String raw, String f, int max) {
        if (raw == null || raw.isBlank()) return null;
        return line(raw, f, 1, max, false);
    }

    /** Multi-line plain text: at most {@value #MAX_LINKS} links. Blank and absent are null when {@code min} is 0. */
    static String text(String raw, String f, int min, int max) {
        if (raw == null || raw.isBlank()) {
            if (min == 0) return null;
            throw new WebsiteIntakeException(Kind.INVALID, f + " is required");
        }
        String v = raw.replace("\r\n", "\n").replace('\r', '\n').strip();
        int len = v.codePointCount(0, v.length());
        if (len < min || len > max) throw new WebsiteIntakeException(Kind.INVALID, f + " must be at most " + max + " characters");
        if (v.codePoints().anyMatch(cp -> cp != '\n' && cp != '\t' && forbidden(cp))) throw new WebsiteIntakeException(Kind.INVALID, f + " contains characters that are not allowed");
        Matcher m = LINK.matcher(v);
        int links = 0;
        while (m.find()) links++;
        if (links > MAX_LINKS) throw new WebsiteIntakeException(Kind.INVALID, f + " must not contain more than " + MAX_LINKS + " links");
        return v;
    }

    static String email(String raw, String f) {
        if (raw == null || raw.isBlank()) throw new WebsiteIntakeException(Kind.INVALID, f + " is required");
        String e = raw.strip();
        if (e.length() > 254 || !EMAIL.matcher(e).matches()) throw new WebsiteIntakeException(Kind.INVALID, f + " is not a valid e-mail address");
        return e;
    }

    static String phone(String raw, String f) {
        if (raw == null || !PHONE.matcher(raw.strip()).matches()) throw new WebsiteIntakeException(Kind.INVALID, f + " is not a valid phone number");
        return raw.strip();
    }

    static String code(String raw, String f, boolean required) {
        if (raw == null || raw.isBlank()) {
            if (!required) return null;
            throw new WebsiteIntakeException(Kind.INVALID, f + " is required");
        }
        String v = raw.strip();
        if (!CODE.matcher(v).matches()) throw new WebsiteIntakeException(Kind.INVALID, f + " is not a known value");
        return v;
    }

    static int range(int v, String f, int min, int max) {
        if (v < min || v > max) throw new WebsiteIntakeException(Kind.INVALID, f + " must be between " + min + " and " + max);
        return v;
    }

    private static boolean forbidden(int cp) {
        int t = Character.getType(cp);
        return t == Character.CONTROL || t == Character.FORMAT || t == Character.PRIVATE_USE || t == Character.SURROGATE || t == Character.UNASSIGNED
                || t == Character.LINE_SEPARATOR || t == Character.PARAGRAPH_SEPARATOR;
    }

    // ------------------------------------------------------------------------------------------------------------------------------- helpers

    String reference(String kind, Instant at) {
        String prefix = switch (kind) {
            case "on_premise_perpetual" -> "ONP";
            case "custom_enterprise" -> "ENT";
            case SIGNUP -> "MED";
            default -> "INQ";
        };
        return prefix + "-" + at.atZone(ZoneOffset.UTC).getYear() + "-" + (100_000 + random.nextInt(900_000));
    }

    /** Salted SHA-256 (HMAC-SHA256 keyed by the salt) of the client address; lower-case hex. */
    String submitterHash(Submitter who) {
        String address = who == null || who.address() == null ? "" : who.address();
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salt, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("intake\u0000" + address).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    /** Salted hash of a (lower-cased) e-mail address: the acknowledgement limiter never keeps an address in memory. */
    String addressKey(String email) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(salt, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(("ack " + email.strip().toLowerCase(Locale.ROOT)).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
