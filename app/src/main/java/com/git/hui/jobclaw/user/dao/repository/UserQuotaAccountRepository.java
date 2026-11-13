package com.git.hui.jobclaw.user.dao.repository;

import com.git.hui.jobclaw.user.dao.entity.UserQuotaAccountEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserQuotaAccountRepository extends JpaRepository<UserQuotaAccountEntity, Long> {

    Optional<UserQuotaAccountEntity> findByUserId(Long userId);
}
