package com.git.hui.jobclaw.agents.impl;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.git.hui.jobclaw.agents.OcAgentState;
import com.git.hui.jobclaw.configs.service.CommonDictService;
import com.git.hui.jobclaw.constants.oc.OcConstants;
import com.git.hui.jobclaw.oc.dao.entity.OcDraftEntity;
import com.git.hui.jobclaw.oc.dao.repository.OcDraftRepository;
import com.git.hui.jobclaw.oc.helper.OcStructuredParser;
import com.git.hui.jobclaw.web.model.res.CommonDictVo;
import com.git.hui.jobclaw.web.model.res.GatherVo;
import com.google.common.base.Function;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 草稿数据清洗与置信度评估 Agent
 *
 * @author YiHui
 * @date 2025/8/13
 */
@Slf4j
@Service
public class DraftWasherAgent extends BaseAgent {
    public static final String AGENT_NAME = "draft_washer";
    public static final int AUTO_PUBLISH_CONFIDENCE_THRESHOLD = 80;

    private final CommonDictService commonDictService;
    private final OcDraftRepository ocDraftRepository;

    @Autowired
    public DraftWasherAgent(CommonDictService commonDictService, OcDraftRepository ocDraftRepository) {
        this.commonDictService = commonDictService;
        this.ocDraftRepository = ocDraftRepository;
    }

    @Override
    public String agentName() {
        return AGENT_NAME;
    }

    // AI-GENERATED AIDEV-NOTE: 标准化结构字段并计算批次置信度供 HITL 断点分流
    public Map<String, Object> apply(OcAgentState ocAgentState) {
        GatherVo vo = ocAgentState.getGather();
        printAgentStartLog(vo);

        List<OcDraftEntity> candidates = new ArrayList<>();
        if (vo != null && !CollectionUtils.isEmpty(vo.getInsertList())) {
            candidates.addAll(vo.getInsertList());
        }
        if (vo != null && !CollectionUtils.isEmpty(vo.getUpdateList())) {
            candidates.addAll(vo.getUpdateList());
        }

        if (candidates.isEmpty()) {
            Map<String, Object> empty = new HashMap<>();
            empty.put(OcAgentState.WASHER, new WasherRecords(List.of(), List.of(), 0, true, ""));
            printAgentEndLog(empty);
            return empty;
        }

        List<Long> cleanIds = new ArrayList<>();
        List<Long> candidateIds = new ArrayList<>();
        Set<String> riskReasons = new LinkedHashSet<>();
        int minConfidence = 100;
        boolean allLinksValid = true;

        for (OcDraftEntity item : candidates) {
            if (item.getId() != null) {
                candidateIds.add(item.getId());
            }
            WashEval eval = evaluateAndNormalizeDraft(item);
            minConfidence = Math.min(minConfidence, eval.score());
            if (!eval.linkValid()) {
                allLinksValid = false;
            }
            if (!eval.reasons().isEmpty()) {
                riskReasons.addAll(eval.reasons());
            }
            if (eval.score() >= AUTO_PUBLISH_CONFIDENCE_THRESHOLD && eval.linkValid() && item.getId() != null) {
                cleanIds.add(item.getId());
            }
        }
        if (ocDraftRepository != null) {
            ocDraftRepository.flush();
        }

        String mergedReason = String.join("；", riskReasons);
        WasherRecords washerRecords = new WasherRecords(
                cleanIds,
                candidateIds,
                minConfidence,
                allLinksValid,
                mergedReason
        );
        Map<String, Object> map = new HashMap<>();
        map.put(OcAgentState.WASHER, washerRecords);
        printAgentEndLog(map);
        return map;
    }

    public record WasherRecords(
            List<Long> ids,
            List<Long> candidateIds,
            int confidenceScore,
            boolean allLinksValid,
            String riskReason
    ) {
        public WasherRecords {
            ids = ids == null ? List.of() : List.copyOf(ids);
            candidateIds = candidateIds == null ? ids : List.copyOf(candidateIds);
            riskReason = riskReason == null ? "" : riskReason;
        }

        public WasherRecords(List<Long> ids) {
            this(ids, ids, 100, true, "");
        }

        @JsonCreator
        public static WasherRecords fromJson(
                @JsonProperty("ids") List<Long> ids,
                @JsonProperty("candidateIds") List<Long> candidateIds,
                @JsonProperty("confidenceScore") Integer confidenceScore,
                @JsonProperty("allLinksValid") Boolean allLinksValid,
                @JsonProperty("riskReason") String riskReason
        ) {
            return new WasherRecords(
                    ids,
                    candidateIds,
                    confidenceScore == null ? 100 : confidenceScore,
                    allLinksValid == null || allLinksValid,
                    riskReason
            );
        }
    }

    private record WashEval(int score, boolean linkValid, List<String> reasons) {
    }

    private WashEval evaluateAndNormalizeDraft(OcDraftEntity draft) {
        int score = 0;
        List<String> reasons = new ArrayList<>();

        // 标准化结构属性：薪资、学历、经验、技术标签
        String normalizedSalary = draft.getSalary() == null ? "" : draft.getSalary().trim();
        draft.setSalary(normalizedSalary);
        OcStructuredParser.SalaryRange salaryRange = OcStructuredParser.parseSalaryRange(normalizedSalary);
        String normalizedEdu = OcStructuredParser.normalizeEducation(draft.getEducation(), draft.getRemarks());
        String normalizedExp = OcStructuredParser.normalizeExperience(
                draft.getExperience(), draft.getRecruitmentType(), draft.getRemarks());
        String techTags = OcStructuredParser.extractTechTags(
                draft.getPosition(), draft.getRemarks(), draft.getCompanyIndustry(), null);
        draft.setEducation(normalizedEdu);
        draft.setExperience(normalizedExp);
        draft.setUpdateTime(new Date());

        if (StringUtils.isNotBlank(draft.getCompanyName())) {
            score += 20;
        } else {
            reasons.add("缺失公司名称");
        }

        if (StringUtils.isNotBlank(draft.getPosition())) {
            score += 20;
        } else {
            reasons.add("缺失岗位名称");
        }

        if (formatCompanyType(draft)) {
            score += 10;
        } else {
            reasons.add("公司性质未命中标准字典");
        }

        if (formatRecruitmentType(draft)) {
            score += 10;
        } else {
            reasons.add("招聘类型未命中标准字典");
        }

        if (formatRecruitmentTarget(draft)) {
            score += 10;
        } else {
            reasons.add("毕业届别未命中标准字典");
        }

        String checkedRelatedLink = OcConstants.urlCheck(draft.getRelatedLink());
        String checkedAnnounceLink = OcConstants.urlCheck(draft.getJobAnnouncement());
        boolean linkValid = StringUtils.isNotBlank(checkedRelatedLink) || StringUtils.isNotBlank(checkedAnnounceLink);
        if (linkValid) {
            if (StringUtils.isNotBlank(checkedRelatedLink)) {
                draft.setRelatedLink(checkedRelatedLink);
            }
            if (StringUtils.isNotBlank(checkedAnnounceLink)) {
                draft.setJobAnnouncement(checkedAnnounceLink);
            }
            score += 20;
        } else {
            reasons.add("缺少有效投递链接");
        }

        if (StringUtils.isNotBlank(draft.getJobLocation())) {
            score += 5;
        }
        if (salaryRange.minK() != null || StringUtils.isNotBlank(normalizedEdu) || StringUtils.isNotBlank(techTags)) {
            score += 5;
        }
        if (!linkValid) {
            score = Math.min(score, AUTO_PUBLISH_CONFIDENCE_THRESHOLD - 5);
        }

        if (ocDraftRepository != null) {
            ocDraftRepository.save(draft);
        }
        return new WashEval(Math.min(100, score), linkValid, reasons);
    }

    private static final Map<String, String> COMPANY_TYPE = Map.of("私企", "民企", "民企", "私企");

    private boolean formatCompanyType(OcDraftEntity draft) {
        if (commonDictService == null || StringUtils.isBlank(draft.getCompanyType())) {
            return false;
        }
        CommonDictVo dict = commonDictService.queryDict(OcConstants.APP, OcConstants.COMPANY_TYPE_KEY);
        if (dict == null) {
            return true;
        }
        if (dict.items().stream()
                .anyMatch(item -> draft.getCompanyType().equals(item.value()) || draft.getCompanyType().equals(item.intro()))) {
            return true;
        }
        return autoTrans(dict, draft, COMPANY_TYPE, draft::getCompanyType, draft::setCompanyType, this::formatCompanyType);
    }

    private static final Map<String, String> RECRUITMEN_TYPE = Map.of("实习", "暑期实习", "暑假实习", "暑期实习");
    private static final Pattern YEAR_PATTERN = Pattern.compile("(20\\d{2})");

    private boolean formatRecruitmentType(OcDraftEntity draft) {
        if (commonDictService == null || StringUtils.isBlank(draft.getRecruitmentType())) {
            return false;
        }
        CommonDictVo dict = commonDictService.queryDict(OcConstants.APP, OcConstants.RECRUITMENT_TYPE_KEY);
        if (dict == null) {
            return true;
        }
        if (dict.items().stream()
                .anyMatch(item -> draft.getRecruitmentType().equals(item.value()) || draft.getRecruitmentType().equals(item.intro()))) {
            return true;
        }
        return autoTrans(dict, draft, RECRUITMEN_TYPE, draft::getRecruitmentType, draft::setRecruitmentType, this::formatRecruitmentType);
    }

    private boolean formatRecruitmentTarget(OcDraftEntity draft) {
        if (commonDictService == null || StringUtils.isBlank(draft.getRecruitmentTarget())) {
            return false;
        }
        CommonDictVo dict = commonDictService.queryDict(OcConstants.APP, OcConstants.RECRUITMENT_TARGET_KEY);
        if (dict == null) {
            return true;
        }

        boolean normalized = normalizeFallRecruitmentTarget(draft);
        if (dict.items().stream()
                .anyMatch(item -> draft.getRecruitmentTarget().equals(item.value()) || draft.getRecruitmentTarget().equals(item.intro()))) {
            if (normalized && ocDraftRepository != null) {
                ocDraftRepository.save(draft);
            }
            return true;
        }

        String currentTarget = draft.getRecruitmentTarget();
        if (currentTarget.contains("届")) {
            currentTarget = currentTarget.replace("届", "年");
        }
        if (!currentTarget.contains("毕业生")) {
            currentTarget = currentTarget + "毕业生";
        }
        if (currentTarget.equals(draft.getRecruitmentTarget())) {
            return false;
        }
        draft.setRecruitmentTarget(currentTarget);
        boolean matched = dict.items().stream()
                .anyMatch(item -> draft.getRecruitmentTarget().equals(item.value()) || draft.getRecruitmentTarget().equals(item.intro()));
        if (matched && ocDraftRepository != null) {
            ocDraftRepository.save(draft);
        }
        return matched;
    }

    private boolean normalizeFallRecruitmentTarget(OcDraftEntity draft) {
        if (StringUtils.isBlank(draft.getRecruitmentType()) || !draft.getRecruitmentType().contains("秋招")) {
            return false;
        }
        Matcher matcher = YEAR_PATTERN.matcher(StringUtils.defaultString(draft.getLastUpdatedTime()));
        if (!matcher.find()) {
            return false;
        }
        String recruitYear = matcher.group(1);
        String nextGraduateYear = String.valueOf(Integer.parseInt(recruitYear) + 1);
        String target = draft.getRecruitmentTarget();
        String normalized = target
                .replace(recruitYear + "届毕业生", nextGraduateYear + "年毕业生")
                .replace(recruitYear + "届", nextGraduateYear + "年毕业生")
                .replace(recruitYear + "年毕业生", nextGraduateYear + "年毕业生");
        if (target.equals(normalized)) {
            return false;
        }
        draft.setRecruitmentTarget(normalized);
        return true;
    }

    private boolean autoTrans(CommonDictVo companyTypes, OcDraftEntity draft, Map<String, String> map,
                              Supplier<String> field,
                              Consumer<String> setField,
                              Function<OcDraftEntity, Boolean> func) {
        boolean needToTrans = companyTypes.items().stream()
                .anyMatch(item -> map.containsKey(item.key()) || map.containsKey(item.intro()) || map.containsKey(item.value()));
        if (!needToTrans) {
            return false;
        }
        boolean ans = false;
        String trans = map.get(field.get());
        if (trans != null) {
            setField.accept(trans);
            ans = Boolean.TRUE.equals(func.apply(draft));
        }
        if (ans && ocDraftRepository != null) {
            ocDraftRepository.save(draft);
        }
        return ans;
    }
}
