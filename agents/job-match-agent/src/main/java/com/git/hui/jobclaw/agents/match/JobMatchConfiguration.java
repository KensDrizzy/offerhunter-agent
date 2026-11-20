package com.git.hui.jobclaw.agents.match;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * 岗位匹配度诊断 Agent 模块自动装配配置。
 */
@AutoConfiguration
@ComponentScan(basePackageClasses = JobMatchConfiguration.class)
public class JobMatchConfiguration {
}
