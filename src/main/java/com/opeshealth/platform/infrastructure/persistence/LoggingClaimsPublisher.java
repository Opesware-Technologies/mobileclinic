package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.ClaimsPublisher;

/** Default adapter: publishes nothing and says so (no identity provider credentials are available to this code). Logs only the subject id. */
public class LoggingClaimsPublisher implements ClaimsPublisher {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(LoggingClaimsPublisher.class);

    @Override
    public Result publish(ClaimSet claims) {
        LOG.warn("claims not published for subject {}: no claims publisher is configured (identity provider step is an owner action)", claims.subjectId());
        return new Result(false, "no claims publisher configured");
    }
}
