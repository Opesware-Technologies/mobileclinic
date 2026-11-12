package com.opeshealth.mobileclinic.kernel;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, String> {
    List<OutboxEventEntity> findByDomainCodeOrderByOccurredAtDesc(String domainCode);
    List<OutboxEventEntity> findTop100ByOrderByOccurredAtDesc();
}
