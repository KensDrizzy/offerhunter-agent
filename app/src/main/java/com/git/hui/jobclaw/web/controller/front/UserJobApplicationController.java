package com.git.hui.jobclaw.web.controller.front;

import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.Permission;
import com.git.hui.jobclaw.core.apis.service.IJobApplicationService;
import com.git.hui.jobclaw.oc.service.UserJobApplicationService;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 多租户个人投递跟进看板管理接口
 */
@Permission(role = UserRoleEnum.NORMAL)
@RestController
@RequestMapping("/api/user/applications")
@CrossOrigin
public class UserJobApplicationController {

    private final UserJobApplicationService applicationService;

    public UserJobApplicationController(UserJobApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    public record ApplicationUpsertReq(
            Long ocId,
            String stage,
            Integer matchScore,
            String gapSummary,
            LocalDateTime nextActionTime,
            String notes
    ) {
    }

    public record ApplicationUpdateReq(
            String stage,
            Integer referralUsed,
            LocalDateTime nextActionTime,
            String notes
    ) {
    }

    @GetMapping
    public List<IJobApplicationService.ApplicationItem> list(
            @RequestParam(required = false) String stage) {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return applicationService.listUserApplications(userId, stage);
    }

    @PostMapping
    public IJobApplicationService.ApplicationItem upsert(@RequestBody ApplicationUpsertReq req) {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return applicationService.upsertApplication(
                userId,
                req.ocId(),
                req.stage(),
                req.matchScore(),
                req.gapSummary(),
                req.nextActionTime(),
                req.notes()
        );
    }

    @PutMapping("/{id}")
    public IJobApplicationService.ApplicationItem updateStage(
            @PathVariable Long id,
            @RequestBody ApplicationUpdateReq req) {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return applicationService.updateStageAndReminder(
                userId,
                id,
                req.stage(),
                req.referralUsed(),
                req.nextActionTime(),
                req.notes()
        );
    }

    @DeleteMapping("/{id}")
    public Boolean delete(@PathVariable Long id) {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return applicationService.removeApplication(userId, id);
    }
}
