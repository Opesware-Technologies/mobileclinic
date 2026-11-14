package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.ChargePort;
import com.opeshealth.revenue_cycle.application.ChargePostingService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.platform.domain.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Adapter over revenue_cycle's PUBLIC application API only (ChargePostingService). */
public class RevenueChargePort implements ChargePort {
    private static final Logger LOG = LoggerFactory.getLogger(RevenueChargePort.class);
    private final ChargePostingService service;

    public RevenueChargePort(ChargePostingService service) { this.service = service; }

    @Override
    public Posted post(TenantContext ctx, Charge c) {
        try {
            var p = service.post(ctx, new ChargePostingService.ChargeRequest(c.patientId(), ChargePostingService.ChargeKind.valueOf(c.kind().name()), c.refs(), c.description(), c.quantity(), c.sourceKey()));
            return new Posted(p.invoiceId(), p.unpriced(), p.duplicate());
        } catch (RevenueException e) {
            // An unreadable/archived patient must not block every later hand-off of the tenant: log the key only (no PII) and skip this one charge.
            if (e.kind() == RevenueException.Kind.NOT_FOUND) {
                LOG.warn("charge skipped (patient not found) key={}", c.sourceKey());
                return new Posted(null, false, true);
            }
            throw new com.opeshealth.hospital_operations.application.OperationsException(switch (e.kind()) {
                case FORBIDDEN -> com.opeshealth.hospital_operations.application.OperationsException.Kind.FORBIDDEN;
                case FACILITY_FORBIDDEN -> com.opeshealth.hospital_operations.application.OperationsException.Kind.FACILITY_FORBIDDEN;
                case VERSION_CONFLICT -> com.opeshealth.hospital_operations.application.OperationsException.Kind.VERSION_CONFLICT;
                default -> com.opeshealth.hospital_operations.application.OperationsException.Kind.INVALID;
            }, e.getMessage());
        }
    }
}
