package com.git.hui.jobclaw;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spring Modulith 模块边界与无环依赖架构守护单测
 */
class ModulithStructureTest {

    @Test
    void verifyModularArchitectureAndNoCyclicDependencies() {
        ApplicationModules modules = ApplicationModules.of(JobClawApplication.class);
        modules.verify();

        assertTrue(modules.getModuleByName("configs").isPresent(), "缺少 configs 模块声明");
        assertTrue(modules.getModuleByName("oc").isPresent(), "缺少 oc 模块声明");
        assertTrue(modules.getModuleByName("gather").isPresent(), "缺少 gather 模块声明");
        assertTrue(modules.getModuleByName("user").isPresent(), "缺少 user 模块声明");
        assertTrue(modules.getModuleByName("llm").isPresent(), "缺少 llm 模块声明");
        assertTrue(modules.getModuleByName("agents").isPresent(), "缺少 agents 模块声明");
    }
}
