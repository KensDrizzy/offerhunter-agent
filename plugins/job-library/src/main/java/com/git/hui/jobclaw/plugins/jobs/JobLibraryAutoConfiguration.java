package com.git.hui.jobclaw.plugins.jobs;

import com.git.hui.jobclaw.core.apis.service.ICommonDictService;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.git.hui.jobclaw.core.tools.AutoDiscoveredTool;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.file.Path;

@AutoConfiguration
public class JobLibraryAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public JobReranker jobReranker(
            @Value("${jobclaw.search.rerank.bailian.api-key:}") String bailianApiKey,
            @Value("${jobclaw.search.rerank.bailian.endpoint:}") String bailianEndpoint,
            @Value("${jobclaw.search.rerank.bailian.model:gte-rerank}") String bailianModel) {
        LocalMultiDimJobReranker localReranker = new LocalMultiDimJobReranker();
        if (bailianApiKey != null && !bailianApiKey.isBlank()) {
            return new BailianRemoteJobReranker(bailianApiKey, bailianEndpoint, bailianModel, localReranker);
        }
        return localReranker;
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public HybridJobSearchEngine hybridJobSearchEngine(
            @Value("${agent.workspace:workspace}") Resource workspaceResource,
            ObjectProvider<ModelProviders> modelProvidersProvider,
            JobReranker jobReranker) throws IOException {
        Path indexDir = resolveWorkspacePath(workspaceResource).resolve("lucene").resolve("jobs");
        return new HybridJobSearchEngine(indexDir, modelProvidersProvider.getIfAvailable(), jobReranker);
    }

    @Bean
    @ConditionalOnMissingBean
    public JobIndexSynchronizer jobIndexSynchronizer(
            HybridJobSearchEngine hybridJobSearchEngine,
            ObjectProvider<IJobSearchService> jobSearchServiceProvider) {
        return new JobIndexSynchronizer(hybridJobSearchEngine, jobSearchServiceProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    public JobLibraryTool jobLibraryTool(
            HybridJobSearchEngine hybridJobSearchEngine,
            JobIndexSynchronizer jobIndexSynchronizer,
            ObjectProvider<IJobSearchService> jobSearchServiceProvider,
            ObjectProvider<ICommonDictService> commonDictServiceProvider) {
        return new JobLibraryTool(
                hybridJobSearchEngine,
                jobIndexSynchronizer,
                jobSearchServiceProvider.getIfAvailable(),
                commonDictServiceProvider.getIfAvailable()
        );
    }

    @Bean
    @ConditionalOnMissingBean(name = "autoDiscoveredJobLibraryTool")
    public AutoDiscoveredTool<JobLibraryTool> autoDiscoveredJobLibraryTool(JobLibraryTool jobLibraryTool) {
        return new AutoDiscoveredTool<>(jobLibraryTool);
    }

    static Path resolveWorkspacePath(Resource workspaceResource) {
        if (workspaceResource != null) {
            try {
                if (workspaceResource.isFile()) {
                    return workspaceResource.getFile().toPath().toAbsolutePath().normalize();
                }
            } catch (IOException ignored) {
            }
        }
        return Path.of("workspace").toAbsolutePath().normalize();
    }
}
