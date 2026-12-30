package io.dataease.substitute.permissions.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CeAuditRepository extends JpaRepository<CeAudit, Long> {
    List<CeAudit> findFirst200ByOrderByTimeDescIdDesc();
}
