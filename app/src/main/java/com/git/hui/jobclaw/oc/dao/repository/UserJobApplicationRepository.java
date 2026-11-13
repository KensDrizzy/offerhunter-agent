package com.git.hui.jobclaw.oc.dao.repository;

import com.git.hui.jobclaw.oc.dao.entity.UserJobApplicationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface UserJobApplicationRepository extends JpaRepository<UserJobApplicationEntity, Long>, JpaSpecificationExecutor<UserJobApplicationEntity> {

    Optional<UserJobApplicationEntity> findByUserIdAndOcId(Long userId, Long ocId);

    List<UserJobApplicationEntity> findByUserIdAndStateOrderByUpdateTimeDesc(Long userId, Integer state);

    List<UserJobApplicationEntity> findByUserIdAndStageAndStateOrderByUpdateTimeDesc(Long userId, String stage, Integer state);

    Optional<UserJobApplicationEntity> findByIdAndUserIdAndState(Long id, Long userId, Integer state);
}
