package com.git.hui.jobclaw.agents.interview;

import com.git.hui.jobclaw.plugins.plannotebook.PlanNotebook;
import com.git.hui.jobclaw.plugins.plannotebook.PlanNotebookAutoConfiguration;
import com.git.hui.jobclaw.plugins.plannotebook.PlanNotebookTool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.core.io.Resource;

import java.io.IOException;

/**
 * 状态化模拟面试 Agent 模块自动装配配置。
 */
@AutoConfiguration(after = PlanNotebookAutoConfiguration.class)
@ComponentScan(basePackageClasses = MockInterviewConfiguration.class)
public class MockInterviewConfiguration {

    @Bean
    @ConditionalOnMissingBean(PlanNotebook.class)
    public PlanNotebook mockInterviewFallbackPlanNotebook(
            @Value("${agent.workspace:workspace}") Resource workspace) throws IOException {
        return new PlanNotebook(workspace);
    }

    @Bean
    @ConditionalOnMissingBean(PlanNotebookTool.class)
    public PlanNotebookTool mockInterviewFallbackPlanNotebookTool(PlanNotebook planNotebook) {
        return new PlanNotebookTool(planNotebook);
    }
}
