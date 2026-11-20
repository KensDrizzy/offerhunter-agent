package com.git.hui.jobclaw.core.agent.memory;

import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.memory.archive.SessionSummarizer;
import com.git.hui.jobclaw.core.agent.memory.episodic.FileSystemEpisodicMemory;
import com.git.hui.jobclaw.core.monitor.GenAiTracingSupport;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

class RuntimeAdvisorWiringTest {
    // AIDEV-NOTE: AI-GENERATED 通过容器装配，覆盖直接 new 无法发现的构造器歧义。
    @Test
    void createsBudgetAndTracingComponentsWithoutDefaultConstructors() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(ContextWindowProperties.class, ContextWindowProperties::new);
            context.registerBean(IIdentityAgent.class, () -> mock(IIdentityAgent.class));
            context.registerBean(SessionSummarizer.class, () -> mock(SessionSummarizer.class));
            context.registerBean(FileSystemEpisodicMemory.class, () -> mock(FileSystemEpisodicMemory.class));
            context.register(ContextBudgetAdvisor.class, GenAiTracingSupport.class);
            context.refresh();
            assertEquals(ContextBudgetAdvisor.DEFAULT_ORDER, context.getBean(ContextBudgetAdvisor.class).getOrder());
            assertSame(ObservationRegistry.NOOP, context.getBean(GenAiTracingSupport.class).getObservationRegistry());
        }
    }
}
