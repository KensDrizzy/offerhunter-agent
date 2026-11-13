@org.springframework.modulith.ApplicationModule(
        id = "gather",
        displayName = "多源职位智能采集模块",
        type = org.springframework.modulith.ApplicationModule.Type.OPEN,
        allowedDependencies = {"configs", "oc", "jobfetch"}
)
package com.git.hui.jobclaw.gather;
