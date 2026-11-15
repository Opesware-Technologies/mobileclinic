package com.opeshealth.platform.application.identity;

import com.opeshealth.platform.application.identity.IdentityDirectory.Membership;
import com.opeshealth.platform.application.identity.IdentityException.Reason;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Set;

/**
 * Tenant, facilities and roles from the server-side membership table ONLY (platform.user_memberships, D232 + V1230). Read on every call (no cache) so that disabling a user or
 * deprovisioning a tenant takes effect on the next request. Token claims are not an authority here: a {@code tenant_id} claim that
 * disagrees with the membership is refused, and a {@code mver} claim (backend token, option B) must match the current membership version.
 */
public final class MembershipClaimMapper implements IdentityClaimMapper {
    public static final String ACTIVE = "active";
    public static final String SUSPENDED = "suspended";
    private final IdentityDirectory directory;
    private final IdentityPolicy policy;

    public MembershipClaimMapper(IdentityDirectory directory, IdentityPolicy policy) {
        this.directory = directory;
        this.policy = policy;
    }

    @Override
    public TenantContext map(ExternalIdentity id) { return toContext(id, resolveActive(id)); }

    /**
     * Owner decision (D247 amended): a SUSPENDED user may still deliver the offline work queued on the device. This context is built
     * ONLY for the sync push route; every other route keeps refusing the user. Everything else still fails closed (unknown subject, any
     * other status, blocked tenant, tenant or version conflict). When the policy switch is off this is identical to {@link #map}.
     */
    public TenantContext mapForOfflinePush(ExternalIdentity id) { return toContext(id, resolve(id, policy.acceptSuspendedOfflineSync())); }

    /** Membership for issuing an exchange token (option B): a suspended user gets one so that the device can push; requests re-check. */
    public Membership resolveForExchange(ExternalIdentity id) { return resolve(id, policy.acceptSuspendedOfflineSync()); }

    /** The membership of a verified identity, or an exception: unknown subject, inactive user and blocked tenant all fail closed. */
    public Membership resolveActive(ExternalIdentity id) { return resolve(id, false); }

    private Membership resolve(ExternalIdentity id, boolean suspendedAllowed) {
        Membership m = directory.resolve(id.subject()).orElseThrow(() -> new IdentityException(Reason.NO_MEMBERSHIP));
        if (!ACTIVE.equals(m.status()) && !(suspendedAllowed && SUSPENDED.equals(m.status()))) throw new IdentityException(Reason.USER_INACTIVE);
        if (m.tenantId() == null || m.tenantId().isBlank()) throw new IdentityException(Reason.NO_MEMBERSHIP);
        if (m.tenantStatus() != null && policy.blockedTenantStatuses().contains(m.tenantStatus())) throw new IdentityException(Reason.TENANT_BLOCKED);
        Object claimedTenant = id.claims().get("tenant_id");
        if (claimedTenant != null && !m.tenantId().equals(claimedTenant)) throw new IdentityException(Reason.TENANT_CLAIM_CONFLICT);
        Object claimedVersion = id.claims().get("mver");
        if (claimedVersion != null && !(claimedVersion instanceof Number n && n.longValue() == m.version())) throw new IdentityException(Reason.STALE_MEMBERSHIP);
        return m;
    }

    private TenantContext toContext(ExternalIdentity id, Membership m) {
        Set<String> roles = policy.membershipRoles(m.tenantId(), m.loginRoles());
        boolean mfa = id.secondFactor() && IdentityPolicy.anyStaff(roles);
        return new TenantContext(m.tenantId(), m.facilityIds(), id.subject(), roles, mfa);
    }
}
