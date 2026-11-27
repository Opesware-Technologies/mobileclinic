package com.opeshealth.platform.application.handoff;

/**
 * Audit actions of "Continue on another device" (governance vocabulary V60770 / V60810): HANDOFF_PAIR_REQUEST, HANDOFF_PAIR_CLAIM, HANDOFF_PAIR_APPROVE,
 * HANDOFF_PAIR_DENY, HANDOFF_TRANSFER_SEND, HANDOFF_TRANSFER_ACCEPT, DEVICE_LINK_REVOKE, and HANDOFF_LEASE_TAKEOVER for the editing lease.
 * Entries written before V60810 used the closest older action (UPDATE_SYSTEM_CONFIG, LOGOUT) with this name leading the details.
 */
public enum HandoffAudit {
    PAIR_REQUEST("HANDOFF_PAIR_REQUEST"),
    PAIR_CLAIM("HANDOFF_PAIR_CLAIM"),
    PAIR_APPROVE("HANDOFF_PAIR_APPROVE"),
    PAIR_DENY("HANDOFF_PAIR_DENY"),
    TRANSFER_SEND("HANDOFF_TRANSFER_SEND"),
    TRANSFER_ACCEPT("HANDOFF_TRANSFER_ACCEPT"),
    LINK_REVOKE("DEVICE_LINK_REVOKE"),
    LEASE_TAKEOVER("HANDOFF_LEASE_TAKEOVER");

    public final String action;

    HandoffAudit(String action) { this.action = action; }

    /** The audit action written for this step. */
    public String action() { return action; }

    public String details(String text) { return text; }
}
