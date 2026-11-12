package com.opeshealth.mobileclinic.kernel;

import jakarta.persistence.*;
import java.time.Instant;

/**
 * Transactional Outbox Entity (Part 7.0)
 * Guarantees at-least-once delivery of domain events across bounded contexts without distributed locks.
 */
@Entity
@Table(name = "opes_transactional_outbox")
public class OutboxEventEntity {

    @Id
    @Column(name = "event_id", length = 64)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 120)
    private String eventType;

    @Column(name = "domain_code", nullable = false, length = 16)
    private String domainCode;

    @Column(name = "aggregate_type", nullable = false, length = 80)
    private String aggregateType;

    @Column(name = "aggregate_id", nullable = false, length = 120)
    private String aggregateId;

    @Column(name = "tenant_id", nullable = false, length = 80)
    private String tenantId;

    @Column(name = "actor_name", length = 160)
    private String actorName;

    @Column(name = "payload_json", columnDefinition = "TEXT")
    private String payloadJson;

    @Column(name = "status", nullable = false, length = 32)
    private String status = "PUBLISHED";

    @Column(name = "occurred_at", nullable = false, length = 64)
    private String occurredAt = Instant.now().toString();

    public OutboxEventEntity() {}

    public OutboxEventEntity(DomainEvent event) {
        this.eventId = event.eventId();
        this.eventType = event.eventType();
        this.domainCode = event.domainCode();
        this.aggregateType = event.aggregateType();
        this.aggregateId = event.aggregateId();
        this.tenantId = event.tenantId();
        this.actorName = event.actorName();
        this.payloadJson = event.payloadJson();
        this.status = "PUBLISHED";
        this.occurredAt = event.occurredAt();
    }

    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getDomainCode() { return domainCode; }
    public void setDomainCode(String domainCode) { this.domainCode = domainCode; }
    public String getAggregateType() { return aggregateType; }
    public void setAggregateType(String aggregateType) { this.aggregateType = aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public void setAggregateId(String aggregateId) { this.aggregateId = aggregateId; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getActorName() { return actorName; }
    public void setActorName(String actorName) { this.actorName = actorName; }
    public String getPayloadJson() { return payloadJson; }
    public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getOccurredAt() { return occurredAt; }
    public void setOccurredAt(String occurredAt) { this.occurredAt = occurredAt; }
}
