
package com.git.hui.jobclaw.user.dao.repository;

import com.git.hui.jobclaw.user.dao.entity.UserInterestEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface UserInterestRepository extends JpaRepository<UserInterestEntity, Long>, JpaSpecificationExecutor<UserInterestEntity> {

    UserInterestEntity findByUserId(Long userId);

    List<UserInterestEntity> findByPushEnabled(Integer pushEnabled);

}
