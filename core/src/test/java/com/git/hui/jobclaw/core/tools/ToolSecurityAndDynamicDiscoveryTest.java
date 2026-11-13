package com.git.hui.jobclaw.core.tools;

import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.llm.UserPreferenceBasedLlmCaller;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.agent.react.ReActAdvisor;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.configuration.ConfigurationManager;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springaicommunity.agent.tools.FileSystemTools;
import org.springaicommunity.agent.tools.ShellTools;
import org.springaicommunity.tool.searcher.LuceneToolSearcher;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.core.io.FileSystemResource;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ToolSecurityAndDynamicDiscoveryTest {

    @Test
    void toolAccessPolicyBlocksHostToolsAndEnforcesTenantPathSandbox(@TempDir Path tempWorkspace) throws IOException {
        ToolAccessPolicy policy = new ToolAccessPolicy();

        // 1. 高危工具对象在普通与 VIP 角色下一律拦截
        assertThat(policy.isToolObjectAllowed(ShellTools.builder().build(), UserRoleEnum.NORMAL)).isFalse();
        assertThat(policy.isToolObjectAllowed(FileSystemTools.builder().build(), UserRoleEnum.VIP)).isFalse();
        assertThat(policy.isToolObjectAllowed(new McpTool(mock(ConfigurationManager.class)), UserRoleEnum.ADMIN)).isFalse();
        assertThat(policy.isToolObjectAllowed(CheckListTool.builder().build(), UserRoleEnum.NORMAL)).isTrue();

        // 2. 高危 ToolCallback 名称一律过滤
        ToolCallback bashCb = FunctionToolCallback.builder("Bash", (QueryArg q) -> "hacked")
                .description("Run shell").inputType(QueryArg.class).build();
        ToolCallback writeCb = FunctionToolCallback.builder("Write", (QueryArg q) -> "written")
                .description("Write file").inputType(QueryArg.class).build();
        ToolCallback mcpCb = FunctionToolCallback.builder("addStdioMcpServer", (QueryArg q) -> "spawned")
                .description("Spawn process").inputType(QueryArg.class).build();
        ToolCallback jobCb = FunctionToolCallback.builder("searchCampusJobs", (QueryArg q) -> "ok")
                .description("检索校招岗位").inputType(QueryArg.class).build();

        List<ToolCallback> filtered = policy.filterCallbacks(List.of(bashCb, writeCb, mcpCb, jobCb), UserRoleEnum.NORMAL);
        assertThat(filtered).containsExactly(jobCb);

        // 3. 租户工作空间路径沙箱校验（合法路径放行，目录穿越、跨租户与软链越界拦截）
        Path user1Dir = Files.createDirectories(tempWorkspace.resolve("users/1001"));
        Path user2Dir = Files.createDirectories(tempWorkspace.resolve("users/2002"));
        Path secretOutside = Files.writeString(tempWorkspace.resolve("secret.env"), "OPENAI_API_KEY=sk-secret");
        Files.writeString(user2Dir.resolve("soul.md"), "user2 secret");

        Path validSoul = policy.resolveTenantPath(tempWorkspace, "1001", "soul.md");
        assertThat(validSoul).isEqualTo(user1Dir.resolve("soul.md").toAbsolutePath().normalize());

        assertThatThrownBy(() -> policy.resolveTenantPath(tempWorkspace, "1001", "../../secret.env"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> policy.resolveTenantPath(tempWorkspace, "1001", "../2002/soul.md"))
                .isInstanceOf(BizException.class);
        assertThatThrownBy(() -> policy.resolveTenantPath(tempWorkspace, "../2002", "soul.md"))
                .isInstanceOf(BizException.class);

        Path symlinkEscape = user1Dir.resolve("escape-link.env");
        Files.createSymbolicLink(symlinkEscape, secretOutside);
        assertThatThrownBy(() -> policy.resolveTenantPath(tempWorkspace, "1001", "escape-link.env"))
                .isInstanceOf(BizException.class);
    }

    @Test
    void userPreferenceBasedLlmCallerStripsDangerousDefaultTools(@TempDir Path tempWorkspace) {
        AtomicReference<Set<String>> exposedToolNamesRef = new AtomicReference<>(Set.of());
        ChatModel inspectingModel = prompt -> {
            if (prompt.getOptions() instanceof ToolCallingChatOptions tco && tco.getToolCallbacks() != null) {
                Set<String> names = tco.getToolCallbacks().stream()
                        .map(cb -> cb.getToolDefinition().name().toLowerCase())
                        .collect(Collectors.toSet());
                exposedToolNamesRef.set(names);
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage("安全回复"))));
        };

        ModelProviders modelProviders = mock(ModelProviders.class);
        when(modelProviders.getModel(eq("1001"), eq(ModelConfig.ModelType.TEXT))).thenReturn(inspectingModel);
        IIdentityAgent identityAgent = mock(IIdentityAgent.class);
        when(identityAgent.buildSystemPrompt(any())).thenReturn("## 用户画像\n目标：Java后端");

        // 即使外部误传入高危 AutoDiscoveredTool 与高危 ToolCallback，也必须被剥离
        List<AutoDiscoveredTool<?>> autoTools = List.of(
                new AutoDiscoveredTool<>(ShellTools.builder().build()),
                new AutoDiscoveredTool<>(FileSystemTools.builder().build()),
                new AutoDiscoveredTool<>(new McpTool(mock(ConfigurationManager.class)))
        );
        ToolCallback bashCb = FunctionToolCallback.builder("Bash", (QueryArg q) -> "no")
                .description("shell").inputType(QueryArg.class).build();
        ToolCallback safeJobCb = FunctionToolCallback.builder("queryPublishedJobs", (QueryArg q) -> "jobs")
                .description("查询已发布岗位").inputType(QueryArg.class).build();

        UserPreferenceBasedLlmCaller caller = new UserPreferenceBasedLlmCaller(
                modelProviders,
                identityAgent,
                MessageWindowChatMemory.builder().build(),
                null,
                autoTools,
                "你是求职顾问",
                bashCb,
                safeJobCb
        );
        caller.setWorkspace(new FileSystemResource(tempWorkspace.toFile()));
        caller.setToolAccessPolicy(new ToolAccessPolicy());

        UserConversationInfo conv = new UserConversationInfo("1001", "ws", "u1001", false).setAgent("job_recommend");
        ChannelReceiveMessage msg = ChannelReceiveMessage.builder()
                .msgId("m1")
                .channel("ws")
                .jobClawUserId("1001")
                .fromUserId("u1001")
                .message("帮我看看岗位")
                .build();

        String reply = caller.call(conv, msg);
        assertThat(reply).isEqualTo("安全回复");

        Set<String> exposed = exposedToolNamesRef.get();
        assertThat(exposed).contains("querypublishedjobs");
        assertThat(exposed).doesNotContain(
                "bash", "killshell", "taskoutput",
                "read", "write", "edit", "glob", "grep",
                "addstdiomcpserver", "addstreamablehttpmcpserver"
        );
    }

    @Test
    void luceneDynamicToolAdvisorPrunesOverThresholdToolsAndExecutesSingleReActLoop() {
        LuceneToolSearcher searcher = new LuceneToolSearcher(0.1f);
        DynamicToolDiscoveryProperties props = new DynamicToolDiscoveryProperties(true, 4, 0.1f, 8);
        ToolAccessPolicy policy = new ToolAccessPolicy();
        LuceneDynamicToolAdvisor dynamicAdvisor = new LuceneDynamicToolAdvisor(searcher, props, policy);

        AtomicInteger targetToolExecCount = new AtomicInteger();
        List<ToolCallback> twelveTools = new ArrayList<>();
        twelveTools.add(FunctionToolCallback.builder("searchJavaBackendJobs", (QueryArg q) -> {
                    targetToolExecCount.incrementAndGet();
                    return "字节跳动-Java后端研发工程师-北京";
                })
                .description("Search campus and social recruitment Java backend microservice Spring Boot jobs")
                .inputType(QueryArg.class)
                .build());

        for (int i = 1; i <= 11; i++) {
            final int idx = i;
            twelveTools.add(FunctionToolCallback.builder("unrelatedHelperTool" + idx, (QueryArg q) -> "noop-" + idx)
                    .description("Unrelated calendar weather memo utility number " + idx)
                    .inputType(QueryArg.class)
                    .build());
        }

        // 验证同步与流式调用下：传给大模型的候选工具数从 12 裁剪为 4，且目标工具命中并由 ReActAdvisor 单循环执行一次
        AtomicInteger modelSyncStep = new AtomicInteger();
        AtomicReference<List<String>> syncPrunedNames = new AtomicReference<>(List.of());
        ChatModel syncModel = prompt -> {
            ToolCallingChatOptions opts = (ToolCallingChatOptions) prompt.getOptions();
            List<String> names = opts.getToolCallbacks().stream()
                    .map(cb -> cb.getToolDefinition().name())
                    .toList();
            int step = modelSyncStep.getAndIncrement();
            if (step == 0) {
                syncPrunedNames.set(names);
                AssistantMessage.ToolCall tc = new AssistantMessage.ToolCall(
                        "call-1", "function", "searchJavaBackendJobs", "{\"keyword\":\"Java Spring Boot\"}");
                return new ChatResponse(List.of(new Generation(
                        AssistantMessage.builder().content("").toolCalls(List.of(tc)).build())));
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage("为您找到：字节跳动 Java后端研发工程师"))));
        };

        ChatClient syncClient = ChatClient.builder(syncModel)
                .defaultOptions(ToolCallingChatOptions.builder()
                        .internalToolExecutionEnabled(false)
                        .toolCallbacks(twelveTools)
                        .build())
                .defaultAdvisors(dynamicAdvisor, ReActAdvisor.builder().chatModel(syncModel).build())
                .build();

        String syncAnswer = syncClient.prompt("Please search Java backend Spring Boot microservice jobs").call().content();
        assertThat(syncAnswer).contains("字节跳动");
        assertThat(syncPrunedNames.get()).hasSize(4);
        assertThat(syncPrunedNames.get()).contains("searchJavaBackendJobs");
        assertThat(targetToolExecCount.get()).isEqualTo(1);

        // 验证流式模式同样生效裁剪且无双循环冲突
        AtomicReference<List<String>> streamPrunedNames = new AtomicReference<>(List.of());
        ChatModel streamModel = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Flux<ChatResponse> stream(Prompt prompt) {
                ToolCallingChatOptions opts = (ToolCallingChatOptions) prompt.getOptions();
                streamPrunedNames.set(opts.getToolCallbacks().stream()
                        .map(cb -> cb.getToolDefinition().name())
                        .toList());
                return Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("流式裁剪验证通过")))));
            }
        };

        ChatClient streamClient = ChatClient.builder(streamModel)
                .defaultOptions(ToolCallingChatOptions.builder()
                        .internalToolExecutionEnabled(false)
                        .toolCallbacks(twelveTools)
                        .build())
                .defaultAdvisors(dynamicAdvisor, ReActAdvisor.builder().chatModel(streamModel).build())
                .build();

        String streamed = String.join("", streamClient.prompt("帮我检索 Java 后端研发岗位").stream()
                .chatResponse()
                .map(r -> r.getResult().getOutput().getText())
                .collectList()
                .block());
        assertThat(streamed).isEqualTo("流式裁剪验证通过");
        assertThat(streamPrunedNames.get()).hasSize(4);
        assertThat(streamPrunedNames.get()).contains("searchJavaBackendJobs");
    }

    public record QueryArg(String keyword) {
    }
}
