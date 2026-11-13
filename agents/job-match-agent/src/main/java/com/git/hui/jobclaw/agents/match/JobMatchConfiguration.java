package com.git.hui.jobclaw.agents.match;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.ComponentScan;

/**
 * 人岗匹配智能体模块自动装配配置。
 */
@AutoConfiguration
@ComponentScan(basePackageClasses = JobMatchConfiguration.class)
public class JobMatchConfiguration {
}
