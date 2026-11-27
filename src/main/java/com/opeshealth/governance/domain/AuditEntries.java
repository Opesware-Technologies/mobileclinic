package com.opeshealth.governance.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Set;

/**
 * Audit trail value types. The action vocabularies are copied verbatim from TypeScript ({@code AuditAction}, {@code PlatformGlobalAuditEntry.actionType}).
 * The tamper-evident hash chain is a new safeguard: {@code entryHash = SHA-256(prevHash "\n" canonical(entry))}.
 */
public final class AuditEntries {
    private AuditEntries() {}

    public static final String GENESIS_HASH = "0".repeat(64);
    public static final int MAX_DETAILS = 1000;

    public enum Chain { TENANT, PLATFORM;
        public String db() { return name().toLowerCase(); }
        public static Chain fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Status { SUCCESS, FAILURE;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** TypeScript AuditAction, verbatim, plus the server-only actions below. The database CHECK is the last rebuild, governance V60810 (the union of every branch). */
    public static final Set<String> TENANT_ACTIONS = Set.of(
            "LOGIN", "LOGOUT", "CREATE_PATIENT", "UPDATE_PATIENT", "DELETE_PATIENT", "GENERATE_DOCUMENT", "CREATE_ENCOUNTER", "CREATE_TRIAGE",
            "EXPORT_DATA", "IMPORT_DATA", "UPDATE_SYSTEM_CONFIG", "RESTOCK_INVENTORY", "DISPENSE_INVENTORY", "VERIFY_INSURANCE", "ENROLL_INSURANCE",
            "BOOK_RESOURCE", "CREATE_SHIFT", "CREATE_LAB_ORDER", "UPDATE_LAB_ORDER", "DELETE_LAB_ORDER", "CREATE_INVOICE", "RECORD_PAYMENT",
            "UPDATE_FACILITY", "CREATE_STAFF", "UPDATE_STAFF", "DELETE_STAFF", "UPDATE_TARIFF", "UPDATE_RBAC", "CREATE_TENANT", "UPDATE_TENANT",
            "DELETE_TENANT", "IMPERSONATE_TENANT", "ISSUE_PRISE_EN_CHARGE", "CREATE_PAYER_CONVENTION", "OPEN_CASHIER_SHIFT", "CLOSE_CASHIER_SHIFT",
            "GENERATE_PAYSLIP", "DECLARE_CNPS_DIPE", "CREATE_FORM_VERSION", "SUBMIT_VERSIONED_FORM", "UPDATE_WORKFLOW_RULE", "ADD_TERMINOLOGY_CONCEPT",
            "DISPATCH_NOTIFICATION_TEMPLATE", "CREATE_CHANGE_REQUEST",
            // V60260 (owner decision 2026-11-18): sync recovery (retry once / discard a rejected offline operation); not in the TypeScript list
            "RETRY_SYNC_OPERATION", "DISCARD_SYNC_OPERATION",
            // V60411 (owner decision 2026-11-19): payroll maker-checker workflow; not in the TypeScript list
            "SUBMIT_PAYSLIP", "APPROVE_PAYSLIP", "REJECT_PAYSLIP", "PAY_PAYSLIP",
            "CREATE_PAYROLL_RUN", "SUBMIT_PAYROLL_RUN", "APPROVE_PAYROLL_RUN", "REJECT_PAYROLL_RUN", "PAY_PAYROLL_RUN", "ADD_PAYROLL_ADJUSTMENT", "REMOVE_PAYROLL_ADJUSTMENT",
            // V60591: staff self-service on the roster (My shifts); not in the TypeScript list
            "CLOCK_IN_SHIFT", "CLOCK_OUT_SHIFT", "REQUEST_SHIFT_SWAP", "RESPOND_SHIFT_SWAP", "APPROVE_SHIFT_SWAP", "REJECT_SHIFT_SWAP", "CANCEL_SHIFT_SWAP",
            "REQUEST_TIME_OFF", "DECIDE_TIME_OFF", "CANCEL_TIME_OFF", "RECORD_UNAVAILABILITY", "WITHDRAW_UNAVAILABILITY",
            // V60672: NFC patient health ID tags (issue, revoke, every resolve); not in the TypeScript list
            "ISSUE_HEALTH_ID_TAG", "REVOKE_HEALTH_ID_TAG", "NFC_RESOLVE",
            // V60721: public article feedback moderation by a platform operator (approve / reject a reader comment); not in the TypeScript list
            "APPROVE_ARTICLE_COMMENT", "REJECT_ARTICLE_COMMENT",
            // V60721: public website form intake marked handled by a platform operator; not in the TypeScript list
            "HANDLE_WEBSITE_INQUIRY",
            // V60770 (audit trail upgrade): Health Chats, disclosure log, emergency access, results/worklist, sign-in, devices, emergency codes, handoff
            "CHAT_CREATE", "CHAT_SEND", "CHAT_ACK", "CHAT_HIDE", "CHAT_MEMBER_ADD", "CHAT_ESCALATE", "CHAT_SAVE_TO_CHART", "CHAT_SHARE_PATIENT_DATA",
            "CHAT_DISCLOSURE_RESOLVE", "CHAT_SCREENSHOT_DETECTED", "BREAK_GLASS_ACCESS", "RESULT_ACK", "WORKLIST_START", "WORKLIST_COMPLETE", "WORKLIST_REASSIGN",
            "LOGIN_FAILED", "ACCOUNT_LOCKED", "TOKEN_REUSE_DETECTED", "DEVICE_REGISTER", "DEVICE_REMOVE", "SESSION_SWITCH_USER", "EMERGENCY_BROADCAST", "EMERGENCY_ACK",
            "HANDOFF_PAIR_REQUEST", "HANDOFF_PAIR_CLAIM", "HANDOFF_PAIR_APPROVE", "HANDOFF_PAIR_DENY", "HANDOFF_TRANSFER_SEND", "HANDOFF_TRANSFER_ACCEPT", "DEVICE_LINK_REVOKE", "HANDOFF_LEASE_TAKEOVER");

    /** Actions whose successful entry must state a purpose (structured {@code purpose} column, hashed). */
    public static final Set<String> PURPOSE_REQUIRED = Set.of("BREAK_GLASS_ACCESS");

    /** Hash versions: 1 = the original canonical form (every entry written before V60772); 2 = v1 plus the structured fields. */
    public static final int HASH_V1 = 1, HASH_V2 = 2;

    /**
     * Structured, PHI-free context of an entry (V60772). {@code beforeJson}/{@code afterJson}: changed fields only, ids and codes (validated by the service);
     * {@code purpose}: the stated reason (break-glass); device/app/client time as reported by the client. All optional.
     */
    public record Extra(String beforeJson, String afterJson, String purpose, String deviceId, String appVersion, Instant clientTime) {
        public static final Extra NONE = new Extra(null, null, null, null, null, null);
        public boolean empty() { return beforeJson == null && afterJson == null && purpose == null && deviceId == null && appVersion == null && clientTime == null; }
    }

    /** TypeScript PlatformGlobalAuditEntry.actionType, verbatim. */
    public static final Set<String> PLATFORM_ACTIONS = Set.of(
            "FACILITY_PROVISIONED", "CONFIG_UPDATED", "ADMIN_LOGIN", "SUBSCRIPTION_CHANGE", "STATUS_TOGGLED", "CLINICAL_ACCESS", "SCHEMA_MIGRATION",
            "DISPENSATION_AUDIT");

    public static class AuditValidationException extends RuntimeException {
        public AuditValidationException(String m) { super(m); }
    }

    public record Entry(String id, Chain chain, long seq, Instant occurredAt, String facilityId, String facilityName, String actorId, String actorRoles, String action,
                        String entityId, String details, Status status, String ipAddress, String prevHash, String entryHash, String legacyId, String legacyActorName,
                        int hashVersion, Extra extra) {
        /** Version-1 entry (no structured fields). */
        public Entry(String id, Chain chain, long seq, Instant occurredAt, String facilityId, String facilityName, String actorId, String actorRoles, String action,
                     String entityId, String details, Status status, String ipAddress, String prevHash, String entryHash, String legacyId, String legacyActorName) {
            this(id, chain, seq, occurredAt, facilityId, facilityName, actorId, actorRoles, action, entityId, details, status, ipAddress, prevHash, entryHash, legacyId, legacyActorName, HASH_V1, Extra.NONE);
        }

        /** A live entry (no legacy origin). */
        public Entry(String id, Chain chain, long seq, Instant occurredAt, String facilityId, String facilityName, String actorId, String actorRoles, String action,
                     String entityId, String details, Status status, String ipAddress, String prevHash, String entryHash) {
            this(id, chain, seq, occurredAt, facilityId, facilityName, actorId, actorRoles, action, entityId, details, status, ipAddress, prevHash, entryHash, null, null);
        }

        public Entry {
            if (id == null || chain == null || occurredAt == null || status == null || prevHash == null || entryHash == null) throw new AuditValidationException("incomplete audit entry");
            if (actorId == null || actorId.isBlank()) throw new AuditValidationException("actor is required");
            if (!(chain == Chain.TENANT ? TENANT_ACTIONS : PLATFORM_ACTIONS).contains(action)) throw new AuditValidationException("unknown audit action");
            if (details == null || details.isBlank()) throw new AuditValidationException("details is required");
            if (details.length() > MAX_DETAILS) throw new AuditValidationException("details is limited to " + MAX_DETAILS + " characters");
            if (entityId != null && entityId.length() > 200) throw new AuditValidationException("entityId is too long");
            if (legacyId != null && (legacyId.isBlank() || legacyId.length() > 120)) throw new AuditValidationException("legacy id is invalid");
            if (legacyActorName != null && legacyId == null) throw new AuditValidationException("a legacy actor name needs a legacy id");
            if (legacyActorName != null && legacyActorName.length() > 200) throw new AuditValidationException("legacy actor name is too long");
            if (extra == null) extra = Extra.NONE;
            if (hashVersion != HASH_V1 && hashVersion != HASH_V2) throw new AuditValidationException("unknown hash version");
            if (hashVersion == HASH_V1 && !extra.empty()) throw new AuditValidationException("structured fields need hash version 2");
            if (status == Status.SUCCESS && PURPOSE_REQUIRED.contains(action) && (extra.purpose() == null || extra.purpose().isBlank())) throw new AuditValidationException("a purpose is required for " + action);
            if (extra.purpose() != null && extra.purpose().length() > 500) throw new AuditValidationException("purpose is limited to 500 characters");
            for (String j : new String[] {extra.beforeJson(), extra.afterJson()}) if (j != null && j.length() > 4000) throw new AuditValidationException("structured change is limited to 4000 characters");
            if (extra.deviceId() != null && !extra.deviceId().matches("[A-Za-z0-9._:-]{1,128}")) throw new AuditValidationException("invalid device id");
            if (extra.appVersion() != null && !extra.appVersion().matches("[A-Za-z0-9.+_-]{1,40}")) throw new AuditValidationException("invalid app version");
        }

        /** True for an entry imported from the legacy (TypeScript) export, D212. */
        public boolean legacy() { return legacyId != null; }

        /** The hash this entry must carry given its own content and {@code prevHash}. */
        public String expectedHash() { return hash(prevHash, this); }
    }

    /**
     * Length-prefixed, so no field value can shift into a neighbour (field-injection safe). Legacy-imported entries (D212) append a {@code |legacy} marker and their
     * two legacy fields; live entries produce exactly the original v1 text, so every hash written before the import columns existed is unchanged.
     */
    static String canonical(Entry e) {
        StringBuilder b = new StringBuilder("v1");
        for (String f : new String[] {e.chain().db(), Long.toString(e.seq()), e.id(), micros(e.occurredAt()), e.facilityId(), e.facilityName(), e.actorId(), e.actorRoles(), e.action(),
                e.entityId(), e.details(), e.status().db(), e.ipAddress()}) {
            b.append('|');
            if (f == null) b.append('-'); else b.append(f.length()).append(':').append(f);
        }
        if (e.legacyId() != null) {
            b.append("|legacy");
            for (String f : new String[] {e.legacyId(), e.legacyActorName()}) {
                b.append('|');
                if (f == null) b.append('-'); else b.append(f.length()).append(':').append(f);
            }
        }
        if (e.hashVersion() == HASH_V2) {
            Extra x = e.extra();
            b.append("|v2");
            for (String f : new String[] {x.beforeJson(), x.afterJson(), x.purpose(), x.deviceId(), x.appVersion(), x.clientTime() == null ? null : micros(x.clientTime())}) {
                b.append('|');
                if (f == null) b.append('-'); else b.append(f.length()).append(':').append(f);
            }
        }
        return b.toString();
    }

    private static String micros(Instant i) { return Long.toString(i.getEpochSecond() * 1_000_000L + i.getNano() / 1000); }

    public static String hash(String prevHash, Entry e) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((prevHash + "\n" + canonical(e)).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Builds an entry with its hash computed from {@code prevHash}. */
    public static Entry seal(String id, Chain chain, long seq, Instant at, String facilityId, String facilityName, String actorId, String actorRoles, String action, String entityId,
                             String details, Status status, String ip, String prevHash) {
        return seal(id, chain, seq, at, facilityId, facilityName, actorId, actorRoles, action, entityId, details, status, ip, prevHash, null, null);
    }

    /** As {@link #seal(String, Chain, long, Instant, String, String, String, String, String, String, String, Status, String, String)} with the legacy origin fields (D212). */
    public static Entry seal(String id, Chain chain, long seq, Instant at, String facilityId, String facilityName, String actorId, String actorRoles, String action, String entityId,
                             String details, Status status, String ip, String prevHash, String legacyId, String legacyActorName) {
        Entry draft = new Entry(id, chain, seq, at, facilityId, facilityName, actorId, actorRoles, action, entityId, details, status, ip, prevHash, "0".repeat(64), legacyId, legacyActorName);
        return new Entry(id, chain, seq, at, facilityId, facilityName, actorId, actorRoles, action, entityId, details, status, ip, prevHash, hash(prevHash, draft), legacyId, legacyActorName);
    }

    /** A live version-2 entry: every structured field is part of the hash. */
    public static Entry sealV2(String id, Chain chain, long seq, Instant at, String facilityId, String facilityName, String actorId, String actorRoles, String action, String entityId,
                               String details, Status status, String ip, String prevHash, Extra extra) {
        Entry draft = new Entry(id, chain, seq, at, facilityId, facilityName, actorId, actorRoles, action, entityId, details, status, ip, prevHash, "0".repeat(64), null, null, HASH_V2, extra);
        return new Entry(id, chain, seq, at, facilityId, facilityName, actorId, actorRoles, action, entityId, details, status, ip, prevHash, hash(prevHash, draft), null, null, HASH_V2, extra);
    }

    public record Verification(boolean intact, long entries, Long firstBrokenSeq, String reason) {}
}
