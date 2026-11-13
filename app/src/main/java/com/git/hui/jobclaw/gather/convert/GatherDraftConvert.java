package com.git.hui.jobclaw.gather.convert;

import com.git.hui.jobclaw.gather.model.GatherOcDraftBo;
import com.git.hui.jobclaw.oc.convert.DraftConvert;
import com.git.hui.jobclaw.oc.dao.entity.OcDraftEntity;
import org.springframework.util.CollectionUtils;

import java.util.Collections;
import java.util.List;

/**
 * 采集结果转职位草稿转换器（单向依赖 gather -> oc）
 */
public final class GatherDraftConvert {

    private GatherDraftConvert() {
    }

    public static OcDraftEntity convert(GatherOcDraftBo bo) {
        return new OcDraftEntity()
                .setCompanyName(bo.companyName())
                .setCompanyType(bo.companyType())
                .setCompanyIndustry(bo.companyIndustry())
                .setJobLocation(bo.jobLocation())
                .setRecruitmentType(bo.recruitmentType())
                .setRecruitmentTarget(bo.requirementTarget())
                .setPosition(bo.position())
                .setDeliveryProgress(bo.deliveryProgress())
                .setLastUpdatedTime(DraftConvert.normalizeUpdatedDate(bo.lastUpdatedTime()))
                .setDeadline(bo.deadline())
                .setRelatedLink(bo.relatedLink())
                .setJobAnnouncement(bo.jobAnnouncement())
                .setInternalReferralCode(bo.internalReferralCode())
                .setRemarks(bo.remarks())
                .setSalary(bo.salary())
                .setEducation(bo.education())
                .setExperience(bo.experience());
    }

    public static List<OcDraftEntity> convert(List<GatherOcDraftBo> bos) {
        if (CollectionUtils.isEmpty(bos)) {
            return Collections.emptyList();
        }
        return bos.stream().map(GatherDraftConvert::convert).toList();
    }
}
