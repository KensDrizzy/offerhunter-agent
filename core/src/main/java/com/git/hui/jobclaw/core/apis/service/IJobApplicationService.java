package com.git.hui.jobclaw.core.apis.service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 多租户个人投递看板与跟进服务契约
 */
public interface IJobApplicationService {

    record ApplicationItem(
            Long id,
            Long userId,
            Long ocId,
            String companyName,
            String position,
            String stage,
            Integer matchScore,
            String gapSummary,
            LocalDateTime nextActionTime,
            String notes
    ) {
    }

    ApplicationItem upsertApplication(
            Long userId,
            Long ocId,
            String stage,
            Integer matchScore,
            String gapSummary,
            LocalDateTime nextActionTime,
            String notes
    );

    List<ApplicationItem> listUserApplications(Long userId, String stage);
}
