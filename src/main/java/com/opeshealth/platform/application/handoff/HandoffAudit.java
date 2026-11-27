package com.opeshealth.platform.application.handoff;

/**
 * Audit actions of "Continue on another device". The dedicated vocabulary (HANDOFF_PAIR_REQUEST, HANDOFF_PAIR_CLAIM, HANDOFF_PAIR_APPROVE, HANDOFF_PAIR_DENY,
 * HANDOFF_TRANSFER_SEND, HANDOFF_TRANSFER_ACCEPT, DEVICE_LINK_REVOKE, and HANDOFF_LEASE_TAKEOVER for the editing lease) is being added to the
 * audit_action_vocabulary constraint on feat/audit-trail. Until that lands each step is written with the closest EXISTING tenant-chain action
 * ({@link #fallback}) and its intended name leads the details ("HANDOFF_PAIR_REQUEST: ..."), so the entries are findable before and after.
 * SWAP when the vocabulary lands: make {@link #action()} return {@link #intended} (one line).
 */
public enum HandoffAudit {
    PAIR_REQUEST("HANDOFF_PAIR_REQUEST", "UPDATE_SYSTEM_CONFIG"),
    PAIR_CLAIM("HANDOFF_PAIR_CLAIM", "UPDATE_SYSTEM_CONFIG"),
    PAIR_APPROVE("HANDOFF_PAIR_APPROVE", "UPDATE_SYSTEM_CONFIG"),
    PAIR_DENY("HANDOFF_PAIR_DENY", "UPDATE_SYSTEM_CONFIG"),
    TRANSFER_SEND("HANDOFF_TRANSFER_SEND", "UPDATE_SYSTEM_CONFIG"),
    TRANSFER_ACCEPT("HANDOFF_TRANSFER_ACCEPT", "UPDATE_SYSTEM_CONFIG"),
    LINK_REVOKE("DEVICE_LINK_REVOKE", "LOGOUT"),
    LEASE_TAKEOVER("HANDOFF_LEASE_TAKEOVER", "UPDATE_SYSTEM_CONFIG");

    public final String intended;
    public final String fallback;

    HandoffAudit(String intended, String fallback) { this.intended = intended; this.fallback = fallback; }

    /** The action written today (the closest existing vocabulary entry). */
    public String action() { return fallback; }

    public String details(String text) { return intended + ": " + text; }
}
