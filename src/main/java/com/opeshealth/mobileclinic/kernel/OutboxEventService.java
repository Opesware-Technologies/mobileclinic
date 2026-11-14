package com.opeshealth.mobileclinic.kernel;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Transactional Outbox Service (Part 7.0)
 * Persists every DomainEvent in the relational database within the same transaction and dispatches to Spring event listeners.
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "opes.legacy.enabled", havingValue = "true", matchIfMissing = true)
@Service
public class OutboxEventService {

    private final OutboxEventRepository repository;
    private final ApplicationEventPublisher eventPublisher;

    public OutboxEventService(OutboxEventRepository repository, ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public OutboxEventEntity publish(DomainEvent event) {
        OutboxEventEntity saved = repository.save(new OutboxEventEntity(event));
        eventPublisher.publishEvent(event);
        return saved;
    }

    public List<OutboxEventEntity> getRecentEvents() {
        return repository.findTop100ByOrderByOccurredAtDesc();
    }

    public List<OutboxEventEntity> getEventsByDomain(String domainCode) {
        return repository.findByDomainCodeOrderByOccurredAtDesc(domainCode);
    }
}
