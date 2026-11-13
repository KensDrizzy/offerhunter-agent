@org.springframework.modulith.ApplicationModule(
        id = "agents",
        displayName = "LangGraph4J状态图与人工断点审批模块",
        type = org.springframework.modulith.ApplicationModule.Type.OPEN,
        allowedDependencies = {"configs", "oc", "gather", "jobfetch"}
)
package com.git.hui.jobclaw.agents;
