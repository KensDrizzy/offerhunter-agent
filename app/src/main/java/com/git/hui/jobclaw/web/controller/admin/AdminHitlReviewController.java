package com.git.hui.jobclaw.web.controller.admin;

import com.git.hui.jobclaw.agents.AgentExecutor;
import com.git.hui.jobclaw.agents.OcAgentState;
import com.git.hui.jobclaw.agents.hitl.DraftHitlReviewEntity;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.Permission;
import com.git.hui.jobclaw.oc.convert.OcConvert;
import com.git.hui.jobclaw.web.model.req.DraftOcUpdateReq;
import com.git.hui.jobclaw.web.model.res.OcVo;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 后台人工断点审批（HITL）管理接口
 */
@Permission(role = UserRoleEnum.ADMIN)
@RestController
@RequestMapping("/api/admin/hitl")
@CrossOrigin
public class AdminHitlReviewController {

    private final AgentExecutor agentExecutor;

    public AdminHitlReviewController(AgentExecutor agentExecutor) {
        this.agentExecutor = agentExecutor;
    }

    public record HitlApproveReq(
            List<DraftOcUpdateReq> draftUpdates,
            List<Long> approvedDraftIds,
            String comment
    ) {
    }

    public record HitlRejectReq(String comment) {
    }

    public record HitlApproveRes(
            Long reviewId,
            int publishedCount,
            List<OcVo> publishedJobs
    ) {
    }

    @GetMapping("/pending")
    public PageListVo<DraftHitlReviewEntity> listPending(@RequestParam(defaultValue = "1") int page,
                                                         @RequestParam(defaultValue = "20") int size) {
        return agentExecutor.listPendingReviews(page, size);
    }

    @PostMapping("/{id}/approve")
    public HitlApproveRes approve(@PathVariable Long id,
                                  @RequestBody(required = false) HitlApproveReq req) {
        Long reviewerId = ReqInfoContext.getReqInfo().getUserId();
        OcAgentState resumed = agentExecutor.approveHitlReview(
                id,
                reviewerId,
                req == null ? List.of() : req.draftUpdates(),
                req == null ? List.of() : req.approvedDraftIds(),
                req == null ? null : req.comment()
        );
        List<OcVo> publishedVos = OcConvert.toVoList(resumed.getPublishRecords());
        return new HitlApproveRes(id, publishedVos.size(), publishedVos);
    }

    @PostMapping("/{id}/reject")
    public DraftHitlReviewEntity reject(@PathVariable Long id,
                                        @RequestBody(required = false) HitlRejectReq req) {
        Long reviewerId = ReqInfoContext.getReqInfo().getUserId();
        return agentExecutor.rejectHitlReview(id, reviewerId, req == null ? null : req.comment());
    }
}
