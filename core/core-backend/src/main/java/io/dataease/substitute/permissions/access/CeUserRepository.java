package io.dataease.substitute.permissions.access;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface CeUserRepository extends JpaRepository<CeUser, Long> {
    Optional<CeUser> findByAccount(String account);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<CeUser> findForUpdateById(Long id);
}
