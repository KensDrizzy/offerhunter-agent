@org.springframework.modulith.ApplicationModule(
        id = "user",
        displayName = "多租户用户与会员支付及算力配额模块",
        type = org.springframework.modulith.ApplicationModule.Type.OPEN,
        allowedDependencies = {"configs", "gather"}
)
package com.git.hui.jobclaw.user;
