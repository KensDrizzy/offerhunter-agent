package com.git.hui.jobclaw.oc.dao.repository;

import com.git.hui.jobclaw.constants.common.BaseStateEnum;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;
import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import com.git.hui.jobclaw.web.model.req.OcSearchReq;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public interface OcRepository extends JpaRepository<OcInfoEntity, Long>, JpaSpecificationExecutor<OcInfoEntity> {

    boolean existsBySourceIdIsNull();

    List<OcInfoEntity> findByDraftIdInAndStateNot(List<Long> draftIds, Integer state);

    @Modifying(clearAutomatically = true)
    @Query(value = """
            update oc_info g
            set g.sourceId = :sourceId, g.sourceTaskId = :sourceTaskId, g.runnerType = :runnerType
            where g.draftId in (:draftIds)
            and (g.sourceId is null or g.sourceTaskId is null or g.runnerType is null or g.runnerType = '')
            """)
    int updateSourceContextByDraftIds(
            @Param("draftIds") List<Long> draftIds,
            @Param("sourceId") Long sourceId,
            @Param("sourceTaskId") Long sourceTaskId,
            @Param("runnerType") String runnerType
    );

    @Modifying(clearAutomatically = true)
    @Query(value = "update oc_info g set g.sourceId = :targetSourceId where g.sourceId = :sourceId")
    int moveSourceContext(@Param("sourceId") Long sourceId, @Param("targetSourceId") Long targetSourceId);

    default PageListVo<OcInfoEntity> findList(OcSearchReq req) {
        Specification<OcInfoEntity> spec = (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (req.getId() != null) {
                predicates.add(criteriaBuilder.equal(root.get("id"), req.getId()));
            }
            if (req.getSourceId() != null) {
                predicates.add(criteriaBuilder.equal(root.get("sourceId"), req.getSourceId()));
            }
            if (req.getSourceTaskId() != null) {
                predicates.add(criteriaBuilder.equal(root.get("sourceTaskId"), req.getSourceTaskId()));
            }
            if (req.getRunnerType() != null && !req.getRunnerType().isEmpty()) {
                predicates.add(criteriaBuilder.equal(root.get("runnerType"), req.getRunnerType()));
            }
            if (req.getCompanyName() != null && !req.getCompanyName().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("companyName"), "%" + req.getCompanyName() + "%"));
            }
            if (req.getCompanyType() != null && !req.getCompanyType().isEmpty()) {
                predicates.add(criteriaBuilder.equal(root.get("companyType"), req.getCompanyType()));
            }
            if (req.getCompanyIndustry() != null && !req.getCompanyIndustry().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("companyIndustry"), "%" + req.getCompanyIndustry() + "%"));
            }
            if (req.getJobLocation() != null && !req.getJobLocation().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("jobLocation"), "%" + req.getJobLocation() + "%"));
            }
            if (req.getRecruitmentType() != null && !req.getRecruitmentType().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("recruitmentType"), "%" + req.getRecruitmentType() + "%"));
            }
            if (req.getRecruitmentTypeExcept() != null && !req.getRecruitmentTypeExcept().isEmpty()) {
                predicates.add(criteriaBuilder.notLike(root.get("recruitmentType"), "%" + req.getRecruitmentTypeExcept() + "%"));
            }
            if (req.getRecruitmentTarget() != null && !req.getRecruitmentTarget().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("recruitmentTarget"), "%" + req.getRecruitmentTarget() + "%"));
            }
            if (req.getPosition() != null && !req.getPosition().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("position"), "%" + req.getPosition() + "%"));
            }
            if (req.getEducation() != null && !req.getEducation().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("education"), "%" + req.getEducation() + "%"));
            }
            if (req.getExperience() != null && !req.getExperience().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("experience"), "%" + req.getExperience() + "%"));
            }
            if (req.getSalaryMin() != null) {
                predicates.add(criteriaBuilder.greaterThanOrEqualTo(root.get("salaryMax"), req.getSalaryMin()));
            }
            if (req.getSalaryMax() != null) {
                predicates.add(criteriaBuilder.lessThanOrEqualTo(root.get("salaryMin"), req.getSalaryMax()));
            }
            if (req.getTechTag() != null && !req.getTechTag().isEmpty()) {
                predicates.add(criteriaBuilder.like(root.get("techTags"), "%" + req.getTechTag() + "%"));
            }
            if (req.getDeliveryProgress() != null && !req.getDeliveryProgress().isEmpty()) {
                predicates.add(criteriaBuilder.equal(root.get("deliveryProgress"), req.getDeliveryProgress()));
            }
            if (req.getLastUpdatedTimeAfter() != null) {
                predicates.add(criteriaBuilder.greaterThanOrEqualTo(root.get("lastUpdatedTime"), req.getLastUpdatedTimeAfter()));
            }
            if (req.getLastUpdatedTimeBefore() != null) {
                predicates.add(criteriaBuilder.lessThanOrEqualTo(root.get("lastUpdatedTime"), req.getLastUpdatedTimeBefore()));
            }
            if (req.getState() != null) {
                predicates.add(criteriaBuilder.equal(root.get("state"), req.getState()));
            }
            if (req.getNotState() != null) {
                predicates.add(criteriaBuilder.notEqual(root.get("state"), req.getNotState()));
            }
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };

        Page<OcInfoEntity> ans = findAll(spec,
                PageRequest.of(req.getPage() - 1, req.getSize())
                        .withSort(Sort.by(Sort.Order.desc("id")))
        );
        return PageListVo.of(ans.getContent(), ans.getTotalElements(), req.getPage(), req.getSize());
    }

    default PageListVo<OcInfoEntity> recommend(UserInterestRecommendReq req) {
        Specification<OcInfoEntity> spec = (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = buildInterestPredicates(req, root, criteriaBuilder);
            predicates.add(criteriaBuilder.equal(root.get("state"), BaseStateEnum.NORMAL_STATE.getValue()));
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };

        Page<OcInfoEntity> ans = findAll(spec,
                PageRequest.of(Math.max(0, req.getPage() - 1), Math.max(1, req.getSize()))
                        .withSort(Sort.by(Sort.Order.desc("id")))
        );
        return PageListVo.of(ans.getContent(), ans.getTotalElements(), req.getPage(), req.getSize());
    }

    default List<OcInfoEntity> findIncrementalPublished(Long afterOcId, UserInterestRecommendReq filter, int limit) {
        long cursor = afterOcId == null ? 0L : afterOcId;
        int safeLimit = Math.max(1, Math.min(limit, 500));
        Specification<OcInfoEntity> spec = (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = buildInterestPredicates(filter, root, criteriaBuilder);
            predicates.add(criteriaBuilder.greaterThan(root.get("id"), cursor));
            predicates.add(criteriaBuilder.equal(root.get("state"), BaseStateEnum.NORMAL_STATE.getValue()));
            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };
        return findAll(spec, PageRequest.of(0, safeLimit, Sort.by(Sort.Order.asc("id")))).getContent();
    }

    default List<OcInfoEntity> listPublishedByPage(int page, int size) {
        int safePage = Math.max(0, page - 1);
        int safeSize = Math.max(1, Math.min(size, 1000));
        Specification<OcInfoEntity> spec = (root, query, criteriaBuilder) ->
                criteriaBuilder.equal(root.get("state"), BaseStateEnum.NORMAL_STATE.getValue());
        return findAll(spec, PageRequest.of(safePage, safeSize, Sort.by(Sort.Order.asc("id")))).getContent();
    }

    private static List<Predicate> buildInterestPredicates(
            UserInterestRecommendReq req, Root<OcInfoEntity> root, CriteriaBuilder criteriaBuilder) {
        List<Predicate> predicates = new ArrayList<>();
        if (req == null) {
            return predicates;
        }
        if (!CollectionUtils.isEmpty(req.getCompanyTypeList())) {
            List<Predicate> subQuery = new ArrayList<>();
            for (String companyType : req.getCompanyTypeList()) {
                subQuery.add(criteriaBuilder.like(root.get("companyType"), "%" + companyType + "%"));
            }
            predicates.add(criteriaBuilder.or(subQuery.toArray(new Predicate[0])));
        }
        if (!CollectionUtils.isEmpty(req.getCompanyIndustryList())) {
            List<Predicate> subQuery = new ArrayList<>();
            for (String companyIndustry : req.getCompanyIndustryList()) {
                subQuery.add(criteriaBuilder.like(root.get("companyIndustry"), "%" + companyIndustry + "%"));
            }
            predicates.add(criteriaBuilder.or(subQuery.toArray(new Predicate[0])));
        }
        if (!CollectionUtils.isEmpty(req.getJobLocationList())) {
            List<Predicate> subQuery = new ArrayList<>();
            for (String jobLocation : req.getJobLocationList()) {
                subQuery.add(criteriaBuilder.like(root.get("jobLocation"), "%" + jobLocation + "%"));
            }
            predicates.add(criteriaBuilder.or(subQuery.toArray(new Predicate[0])));
        }
        if (req.getRecruitmentTarget() != null && !req.getRecruitmentTarget().isEmpty()) {
            predicates.add(criteriaBuilder.like(root.get("recruitmentTarget"), "%" + req.getRecruitmentTarget() + "%"));
        }
        if (!CollectionUtils.isEmpty(req.getRecruitmentTypeList())) {
            List<Predicate> subQuery = new ArrayList<>();
            for (String recruitmentType : req.getRecruitmentTypeList()) {
                subQuery.add(criteriaBuilder.like(root.get("recruitmentType"), "%" + recruitmentType + "%"));
            }
            predicates.add(criteriaBuilder.or(subQuery.toArray(new Predicate[0])));
        }
        if (!CollectionUtils.isEmpty(req.getPositionList())) {
            List<Predicate> subQuery = new ArrayList<>();
            for (String position : req.getPositionList()) {
                subQuery.add(criteriaBuilder.like(root.get("position"), "%" + position + "%"));
            }
            predicates.add(criteriaBuilder.or(subQuery.toArray(new Predicate[0])));
        }
        return predicates;
    }

    List<OcInfoEntity> searchOcInfoEntitiesByCreateTimeAfterAndState(Date createTime, Integer state);
}
