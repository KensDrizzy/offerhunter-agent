package com.git.hui.jobclaw.oc.convert;

import com.git.hui.jobclaw.oc.dao.entity.OcDraftEntity;
import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import com.git.hui.jobclaw.oc.helper.OcStructuredParser;
import com.git.hui.jobclaw.util.DateUtil;
import com.git.hui.jobclaw.web.model.res.OcVo;
import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 转换类
 *
 * @author YiHui
 * @date 2025/7/14
 */
public class OcConvert {

    public static OcInfoEntity toOc(OcDraftEntity draft) {
        String rawSalary = OcStructuredParser.truncate(StringUtils.defaultString(draft.getSalary()), 128);
        OcStructuredParser.SalaryRange salaryRange = OcStructuredParser.parseSalaryRange(rawSalary);
        String education = OcStructuredParser.normalizeEducation(draft.getEducation(), draft.getRemarks());
        String experience = OcStructuredParser.normalizeExperience(
                draft.getExperience(), draft.getRecruitmentType(), draft.getRecruitmentTarget());
        String techTags = OcStructuredParser.extractTechTags(
                draft.getPosition(), draft.getRemarks(), draft.getCompanyIndustry(), null);

        return new OcInfoEntity()
                .setDraftId(draft.getId())
                .setSourceId(draft.getSourceId())
                .setSourceTaskId(draft.getSourceTaskId())
                .setRunnerType(StringUtils.defaultString(draft.getRunnerType()))
                .setCompanyName(StringUtils.defaultString(draft.getCompanyName()))
                .setCompanyType(StringUtils.defaultString(draft.getCompanyType()))
                .setCompanyIndustry(StringUtils.defaultString(draft.getCompanyIndustry()))
                .setJobLocation(StringUtils.defaultString(draft.getJobLocation()))
                .setRecruitmentType(StringUtils.defaultString(draft.getRecruitmentType()))
                .setRecruitmentTarget(StringUtils.defaultString(draft.getRecruitmentTarget()))
                .setPosition(StringUtils.defaultString(draft.getPosition()))
                .setDeliveryProgress(StringUtils.defaultString(draft.getDeliveryProgress()))
                // 日期转时间
                .setLastUpdatedTime(DateUtil.toDateOrNow(draft.getLastUpdatedTime()))
                .setDeadline(StringUtils.defaultString(draft.getDeadline()))
                .setRelatedLink(StringUtils.defaultString(draft.getRelatedLink()))
                .setJobAnnouncement(StringUtils.defaultString(draft.getJobAnnouncement()))
                .setInternalReferralCode(StringUtils.defaultString(draft.getInternalReferralCode()))
                .setRemarks(StringUtils.defaultString(draft.getRemarks()))
                .setSalary(rawSalary)
                .setSalaryMin(salaryRange.minK())
                .setSalaryMax(salaryRange.maxK())
                .setEducation(education)
                .setExperience(experience)
                .setTechTags(techTags)
                .setState(draft.getState())
                .setCreateTime(draft.getCreateTime() != null ? draft.getCreateTime() : new Date())
                .setUpdateTime(new Date());
    }

    public static OcVo toVo(OcInfoEntity entity) {
        return new OcVo()
                .setId(entity.getId())
                .setDraftId(entity.getDraftId())
                .setSourceId(entity.getSourceId())
                .setSourceTaskId(entity.getSourceTaskId())
                .setRunnerType(entity.getRunnerType())
                .setCompanyName(entity.getCompanyName())
                .setCompanyType(entity.getCompanyType())
                .setCompanyIndustry(entity.getCompanyIndustry())
                .setJobLocation(entity.getJobLocation())
                .setRecruitmentType(entity.getRecruitmentType())
                .setRecruitmentTarget(entity.getRecruitmentTarget())
                .setPosition(entity.getPosition())
                .setDeliveryProgress(entity.getDeliveryProgress())
                .setLastUpdatedTime(entity.getLastUpdatedTime() == null ? "" : DateUtil.time2date(entity.getLastUpdatedTime().getTime()))
                .setDeadline(entity.getDeadline())
                .setRelatedLink(entity.getRelatedLink())
                .setJobAnnouncement(entity.getJobAnnouncement())
                .setInternalReferralCode(entity.getInternalReferralCode())
                .setRemarks(entity.getRemarks())
                .setSalary(entity.getSalary())
                .setSalaryMin(entity.getSalaryMin())
                .setSalaryMax(entity.getSalaryMax())
                .setEducation(entity.getEducation())
                .setExperience(entity.getExperience())
                .setTechTags(entity.getTechTags())
                .setState(entity.getState())
                .setCreateTime(entity.getCreateTime() == null ? 0L : entity.getCreateTime().getTime())
                .setUpdateTime(entity.getUpdateTime() == null ? 0L : entity.getUpdateTime().getTime());
    }

    public static List<OcVo> toVoList(List<OcInfoEntity> list) {
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        return list.stream().map(OcConvert::toVo).collect(Collectors.toList());
    }
}
