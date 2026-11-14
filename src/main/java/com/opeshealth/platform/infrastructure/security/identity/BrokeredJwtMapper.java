package com.opeshealth.platform.infrastructure.security.identity;

import com.opeshealth.platform.application.identity.ExternalIdentity;
import com.opeshealth.platform.application.identity.IdentityClaimMapper;
import com.opeshealth.platform.domain.TenantContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Option C adapter: a JWT already verified by the Spring resource server (Keycloak, possibly brokering Firebase/Google) becomes an
 * {@link ExternalIdentity} and goes through an {@link IdentityClaimMapper}: SignedClaimMapper (claims decide) or MembershipClaimMapper
 * (the table decides; the token's tenant_id must then agree with it).
 */
public final class BrokeredJwtMapper {
    private final IdentityClaimMapper mapper;

    public BrokeredJwtMapper(IdentityClaimMapper mapper) { this.mapper = mapper; }

    public TenantContext toContext(Jwt jwt) {
        if (jwt.getIssuer() == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) throw new IllegalArgumentException("JWT has no issuer or subject");
        List<String> amr = jwt.getClaimAsStringList("amr");
        Map<String, Object> claims = new HashMap<>();
        jwt.getClaims().forEach((k, v) -> { if (v != null) claims.put(k, v); });
        return mapper.map(new ExternalIdentity(jwt.getIssuer().toString(), jwt.getSubject(), amr != null && (amr.contains("otp") || amr.contains("mfa")), claims));
    }
}
