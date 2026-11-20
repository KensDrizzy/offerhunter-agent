package com.git.hui.jobclaw.oc.service;

import com.git.hui.jobclaw.constants.oc.OcStateEnum;
import com.git.hui.jobclaw.core.apis.service.IJobApplicationService;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.core.tasks.TaskManager;
import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import com.git.hui.jobclaw.oc.dao.entity.UserJobApplicationEntity;
import com.git.hui.jobclaw.oc.dao.repository.OcRepository;
import com.git.hui.jobclaw.oc.dao.repository.UserJobApplicationRepository;
import io.micrometer.common.util.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 多租户个人投递看板与跟进服务实现
 */
@Slf4j
@Primary
@Service
public class UserJobApplicationService implements IJobApplicationService {

    public static final Set<String> VALID_STAGES = Set.of(
            "SAVED", "TO_APPLY", "APPLIED", "WRITTEN_TEST",
            "INTERVIEW_1", "INTERVIEW_2", "INTERVIEW_HR", "OFFER", "REJECTED"
    );

    private final UserJobApplicationRepository applicationRepository;
    private final OcRepository ocRepository;
    private final TaskManager taskManager;

    @Autowired
    public UserJobApplicationService(UserJobApplicationRepository applicationRepository,
                                     OcRepository ocRepository,
                                     @Autowired(required = false) TaskManager taskManager) {
        this.applicationRepository = applicationRepository;
        this.ocRepository = ocRepository;
        this.taskManager = taskManager;
    }

    // AI-GENERATED AIDEV-NOTE: 多租户投递看板幂等写入并在设置提醒时间时联动 TaskManager
    @Override
    @Transactional
    public ApplicationItem upsertApplication(Long userId,
                                             Long ocId,
                                             String stage,
                                             Integer matchScore,
                                             String gapSummary,
                                             LocalDateTime nextActionTime,
                                             String notes) {
        if (userId == null || ocId == null) {
            throw new BizException(StatusEnum.ILLEGAL_ARGUMENTS_MIXED, "userId 和 ocId 不能为空");
        }
        OcInfoEntity oc = ocRepository.findById(ocId)
                .filter(e -> e.getState() != null && !e.getState().equals(OcStateEnum.DELETED.getValue()))
                .orElseThrow(() -> new BizException(StatusEnum.RECORDS_NOT_EXISTS, ocId));

        Date now = new Date();
        UserJobApplicationEntity entity = applicationRepository.findByUserIdAndOcId(userId, ocId)
                .orElseGet(() -> new UserJobApplicationEntity()
                        .setUserId(userId)
                        .setOcId(ocId)
                        .setCreateTime(now));

        // AIDEV-NOTE: AI-GENERATED 匹配结果更新未指定阶段时，保留已有投递进度。
        String normalizedStage = StringUtils.isNotBlank(stage) ? normalizeStage(stage) : normalizeStage(entity.getStage());
        entity.setState(1);
        entity.setStage(normalizedStage);
        if (matchScore != null) {
            entity.setMatchScore(Math.max(0, Math.min(100, matchScore)));
        }
        if (gapSummary != null) {
            entity.setGapSummary(truncate(gapSummary, 1000));
        }
        if (notes != null) {
            entity.setNotes(truncate(notes, 2000));
        }
        if (nextActionTime != null) {
            entity.setNextActionTime(toDate(nextActionTime));
            String taskName = scheduleRemindIfPossible(userId, oc, normalizedStage, nextActionTime);
            entity.setRemindTaskId(taskName);
        }
        entity.setUpdateTime(now);
        applicationRepository.saveAndFlush(entity);
        return toItem(entity, oc);
    }

    @Override
    public List<ApplicationItem> listUserApplications(Long userId, String stage) {
        if (userId == null) {
            return List.of();
        }
        List<UserJobApplicationEntity> rows;
        if (StringUtils.isNotBlank(stage)) {
            rows = applicationRepository.findByUserIdAndStageAndStateOrderByUpdateTimeDesc(
                    userId, normalizeStage(stage), 1);
        } else {
            rows = applicationRepository.findByUserIdAndStateOrderByUpdateTimeDesc(userId, 1);
        }
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<Long> ocIds = rows.stream().map(UserJobApplicationEntity::getOcId).collect(Collectors.toSet());
        Map<Long, OcInfoEntity> ocMap = ocRepository.findAllById(ocIds).stream()
                .collect(Collectors.toMap(OcInfoEntity::getId, Function.identity(), (a, b) -> a));
        return rows.stream()
                .map(row -> toItem(row, ocMap.get(row.getOcId())))
                .collect(Collectors.toList());
    }

    @Transactional
    public ApplicationItem updateStageAndReminder(Long userId,
                                                  Long applicationId,
                                                  String stage,
                                                  Integer referralUsed,
                                                  LocalDateTime nextActionTime,
                                                  String notes) {
        UserJobApplicationEntity entity = applicationRepository.findByIdAndUserIdAndState(applicationId, userId, 1)
                .orElseThrow(() -> new BizException(StatusEnum.RECORDS_NOT_EXISTS, applicationId));
        OcInfoEntity oc = ocRepository.findById(entity.getOcId()).orElse(null);

        if (StringUtils.isNotBlank(stage)) {
            entity.setStage(normalizeStage(stage));
        }
        if (referralUsed != null) {
            entity.setReferralUsed(referralUsed > 0 ? 1 : 0);
        }
        if (notes != null) {
            entity.setNotes(truncate(notes, 2000));
        }
        if (nextActionTime != null) {
            entity.setNextActionTime(toDate(nextActionTime));
            String taskName = scheduleRemindIfPossible(userId, oc, entity.getStage(), nextActionTime);
            entity.setRemindTaskId(taskName);
        }
        entity.setUpdateTime(new Date());
        applicationRepository.saveAndFlush(entity);
        return toItem(entity, oc);
    }

    @Transactional
    public boolean removeApplication(Long userId, Long applicationId) {
        UserJobApplicationEntity entity = applicationRepository.findByIdAndUserIdAndState(applicationId, userId, 1)
                .orElse(null);
        if (entity == null) {
            return false;
        }
        entity.setState(-1);
        entity.setUpdateTime(new Date());
        applicationRepository.saveAndFlush(entity);
        return true;
    }

    private String scheduleRemindIfPossible(Long userId, OcInfoEntity oc, String stage, LocalDateTime nextActionTime) {
        String taskName = "job_remind_" + userId + "_" + (oc == null ? "0" : oc.getId()) + "_"
                + UUID.randomUUID().toString().substring(0, 8);
        if (taskManager != null) {
            try {
                String company = oc == null ? "目标企业" : oc.getCompanyName();
                String pos = oc == null ? "目标岗位" : oc.getPosition();
                String desc = String.format("投递跟进提醒：%s - %s（当前阶段：%s），请准时参加或复盘准备。", company, pos, stage);
                taskManager.schedule(nextActionTime, taskName, desc, String.valueOf(userId));
            } catch (Exception e) {
                log.warn("注册投递提醒定时任务异常: userId={}, taskName={}", userId, taskName, e);
            }
        }
        return taskName;
    }

    public static String normalizeStage(String stage) {
        if (StringUtils.isBlank(stage)) {
            return "SAVED";
        }
        String upper = stage.trim().toUpperCase();
        if (!VALID_STAGES.contains(upper)) {
            throw new BizException(StatusEnum.ILLEGAL_ARGUMENTS_MIXED, "不支持的投递阶段: " + stage);
        }
        return upper;
    }

    private ApplicationItem toItem(UserJobApplicationEntity entity, OcInfoEntity oc) {
        LocalDateTime nextTime = entity.getNextActionTime() == null
                ? null
                : LocalDateTime.ofInstant(entity.getNextActionTime().toInstant(), ZoneId.systemDefault());
        return new ApplicationItem(
                entity.getId(),
                entity.getUserId(),
                entity.getOcId(),
                oc == null ? "" : oc.getCompanyName(),
                oc == null ? "" : oc.getPosition(),
                entity.getStage(),
                entity.getMatchScore(),
                entity.getGapSummary(),
                nextTime,
                entity.getNotes()
        );
    }

    private static Date toDate(LocalDateTime ldt) {
        return Date.from(ldt.atZone(ZoneId.systemDefault()).toInstant());
    }

    private static String truncate(String s, int maxLen) {
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
