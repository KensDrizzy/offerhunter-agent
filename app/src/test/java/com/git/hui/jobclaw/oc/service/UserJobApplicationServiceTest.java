package com.git.hui.jobclaw.oc.service;

import com.git.hui.jobclaw.core.tasks.TaskManager;
import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import com.git.hui.jobclaw.oc.dao.entity.UserJobApplicationEntity;
import com.git.hui.jobclaw.oc.dao.repository.OcRepository;
import com.git.hui.jobclaw.oc.dao.repository.UserJobApplicationRepository;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class UserJobApplicationServiceTest {
    @Test
    void updatingDiagnosisPreservesStageNotesAndReminder() {
        // AIDEV-NOTE: AI-GENERATED 真实匹配写回曾重置已投递记录并隐式创建提醒。
        var applications = mock(UserJobApplicationRepository.class);
        var jobs = mock(OcRepository.class);
        var tasks = mock(TaskManager.class);
        var service = new UserJobApplicationService(applications, jobs, tasks);
        var reminder = new Date();
        var existing = new UserJobApplicationEntity().setId(2L).setUserId(2L).setOcId(1L)
                .setStage("APPLIED").setNotes("已投递，保留备注").setNextActionTime(reminder).setRemindTaskId("existing-reminder");
        when(jobs.findById(1L)).thenReturn(Optional.of(new OcInfoEntity().setId(1L).setState(1)));
        when(applications.findByUserIdAndOcId(2L, 1L)).thenReturn(Optional.of(existing));

        var result = service.upsertApplication(2L, 1L, null, 90, "缺少实测数据", null, null);

        assertThat(result.stage()).isEqualTo("APPLIED");
        assertThat(result.notes()).isEqualTo("已投递，保留备注");
        assertThat(result.matchScore()).isEqualTo(90);
        assertThat(existing.getNextActionTime()).isEqualTo(reminder);
        assertThat(existing.getRemindTaskId()).isEqualTo("existing-reminder");
        verifyNoInteractions(tasks);
    }

    @Test
    void newDiagnosisDefaultsToSavedWithoutCreatingReminder() {
        var applications = mock(UserJobApplicationRepository.class);
        var jobs = mock(OcRepository.class);
        var tasks = mock(TaskManager.class);
        when(jobs.findById(1L)).thenReturn(Optional.of(new OcInfoEntity().setId(1L).setState(1)));
        when(applications.findByUserIdAndOcId(2L, 1L)).thenReturn(Optional.empty());

        var result = new UserJobApplicationService(applications, jobs, tasks)
                .upsertApplication(2L, 1L, null, 90, "缺少实测数据", null, null);

        assertThat(result.stage()).isEqualTo("SAVED");
        assertThat(result.notes()).isEmpty();
        assertThat(result.nextActionTime()).isNull();
        verifyNoInteractions(tasks);
    }
}
