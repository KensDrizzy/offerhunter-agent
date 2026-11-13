package com.git.hui.jobclaw.web.controller.front;

import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.Permission;
import com.git.hui.jobclaw.core.quota.QuotaManager;
import com.git.hui.jobclaw.user.dao.entity.QuotaLedgerEntity;
import com.git.hui.jobclaw.user.service.JpaQuotaManager;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户算力配额余额与三阶段流水账单接口
 */
@Permission(role = UserRoleEnum.NORMAL)
@RestController
@RequestMapping("/api/user/quota")
@CrossOrigin
public class UserQuotaController {

    private final JpaQuotaManager quotaManager;

    public UserQuotaController(JpaQuotaManager quotaManager) {
        this.quotaManager = quotaManager;
    }

    @GetMapping("/balance")
    public QuotaManager.QuotaSnapshot balance() {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return quotaManager.queryBalance(String.valueOf(userId));
    }

    @GetMapping("/ledger")
    public PageListVo<QuotaLedgerEntity> ledger(@RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return quotaManager.listUserLedger(userId, page, size);
    }
}
