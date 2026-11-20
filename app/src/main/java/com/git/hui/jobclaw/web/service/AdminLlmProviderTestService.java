package com.git.hui.jobclaw.web.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.git.hui.jobclaw.web.model.res.AdminLlmProviderTestVo;
import com.git.hui.jobclaw.web.model.res.AdminLlmProviderVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admin 大模型供应商连通性测试。
 *
 * @author YiHui
 * @date 2026/6/26
 */
@Slf4j
@Service
public class AdminLlmProviderTestService {
    private static final String DEFAULT_COMPLETIONS_PATH = "/v1/chat/completions";
    private static final String DEFAULT_ANTHROPIC_MESSAGES_PATH = "/v1/messages";
    private static final String DEFAULT_GEMINI_BASE_URL = "https://generativelanguage.googleapis.com";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(4);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    private final ObjectMapper objectMapper = new ObjectMapper();

    public AdminLlmProviderTestVo test(String provider, AdminLlmProviderVo.ProviderConfigVo config, String apiKey) {
        long started = System.nanoTime();
        AdminLlmProviderVo.ModelConfigVo modelConfig = pickTestModel(config.getModels());
        String apiStyle = trim(config.getApiStyle()).toLowerCase(Locale.ROOT);
        String modelName = trim(modelConfig.getName());

        AdminLlmProviderTestVo vo = baseResult(provider, apiStyle, modelName, started);
        if (!isSupportedApiStyle(apiStyle)) {
            vo.setMessage("仅支持测试 OpenAI 兼容、Gemini 和 Anthropic 接口。");
            return vo;
        }

        if (!StringUtils.hasText(apiKey)) {
            vo.setMessage("请填写 API Key。");
            return vo;
        }
        if (!"gemini".equals(apiStyle) && !StringUtils.hasText(config.getBaseUrl())) {
            vo.setMessage("请填写 Base URL。");
            return vo;
        }
        if (!StringUtils.hasText(modelName)) {
            vo.setMessage("请配置测试模型。");
            return vo;
        }

        try {
            HttpRequest request = buildRequest(apiStyle, config, apiKey, modelName);
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            applyHttpResult(vo, response);
        } catch (Exception e) {
            log.warn("LLM provider connection test failed, provider={}, apiStyle={}, model={}", provider, apiStyle, modelName, e);
            TestHint hint = friendlyHint(e);
            vo.setStatus(hint.status());
            vo.setMessage(hint.message());
        }
        vo.setElapsedMs(elapsedMs(started));
        return vo;
    }

    private AdminLlmProviderVo.ModelConfigVo pickTestModel(List<AdminLlmProviderVo.ModelConfigVo> models) {
        if (models == null || models.isEmpty()) {
            return new AdminLlmProviderVo.ModelConfigVo();
        }
        return models.stream()
                .filter(model -> StringUtils.hasText(model.getName()) && "TEXT".equalsIgnoreCase(model.getType()))
                .findFirst()
                .orElseGet(() -> models.stream()
                        .filter(model -> StringUtils.hasText(model.getName()))
                        .findFirst()
                        .orElseGet(AdminLlmProviderVo.ModelConfigVo::new));
    }

    private boolean isSupportedApiStyle(String apiStyle) {
        return "openai".equals(apiStyle) || "gemini".equals(apiStyle) || "anthropic".equals(apiStyle);
    }

    private HttpRequest buildRequest(String apiStyle, AdminLlmProviderVo.ProviderConfigVo config, String apiKey, String modelName)
            throws JsonProcessingException {
        String baseUrl = StringUtils.hasText(config.getBaseUrl()) ? config.getBaseUrl() : DEFAULT_GEMINI_BASE_URL;
        String path = resolveCompletionsPath(apiStyle, config.getCompletionsPath(), modelName);
        HttpRequest.Builder builder = HttpRequest.newBuilder(buildEndpoint(baseUrl, path))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(buildBody(apiStyle, modelName), StandardCharsets.UTF_8));

        if ("anthropic".equals(apiStyle)) {
            builder.header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01");
        } else if ("gemini".equals(apiStyle)) {
            builder.header("x-goog-api-key", apiKey);
        } else {
            builder.header("Authorization", "Bearer " + apiKey);
        }
        return builder.build();
    }

    private String buildBody(String apiStyle, String modelName) throws JsonProcessingException {
        Map<String, Object> body = new LinkedHashMap<>();
        if ("gemini".equals(apiStyle)) {
            body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", "ping")))));
            body.put("generationConfig", Map.of("maxOutputTokens", 1));
            return objectMapper.writeValueAsString(body);
        }
        body.put("model", modelName);
        body.put("max_tokens", 1);
        body.put("messages", List.of(Map.of("role", "user", "content", "ping")));
        if (!"anthropic".equals(apiStyle)) {
            body.put("stream", false);
        }
        return objectMapper.writeValueAsString(body);
    }

    private URI buildEndpoint(String baseUrl, String path) {
        String normalizedBaseUrl = trim(baseUrl);
        String normalizedPath = trim(path);
        if (normalizedBaseUrl.endsWith("/") && normalizedPath.startsWith("/")) {
            return URI.create(normalizedBaseUrl.substring(0, normalizedBaseUrl.length() - 1) + normalizedPath);
        }
        if (!normalizedBaseUrl.endsWith("/") && !normalizedPath.startsWith("/")) {
            return URI.create(normalizedBaseUrl + "/" + normalizedPath);
        }
        return URI.create(normalizedBaseUrl + normalizedPath);
    }

    private String resolveCompletionsPath(String apiStyle, String completionsPath, String modelName) {
        String trimmed = trim(completionsPath);
        if ("anthropic".equals(apiStyle)) {
            if (!StringUtils.hasText(trimmed) || DEFAULT_COMPLETIONS_PATH.equals(trimmed)) {
                return DEFAULT_ANTHROPIC_MESSAGES_PATH;
            }
            return trimmed;
        }
        if ("gemini".equals(apiStyle)) {
            if (!StringUtils.hasText(trimmed) || DEFAULT_COMPLETIONS_PATH.equals(trimmed)) {
                return "/v1beta/models/" + modelName + ":generateContent";
            }
            return trimmed.replace("{model}", modelName);
        }
        return StringUtils.hasText(trimmed) ? trimmed : DEFAULT_COMPLETIONS_PATH;
    }

    private void applyHttpResult(AdminLlmProviderTestVo vo, HttpResponse<String> response) {
        int statusCode = response.statusCode();
        if (statusCode >= 200 && statusCode < 300) {
            vo.setSuccess(true);
            vo.setStatus("success");
            vo.setMessage("连接成功");
            return;
        }

        TestHint hint = friendlyHttpHint(statusCode, response.body());
        vo.setStatus(hint.status());
        vo.setMessage(hint.message());
    }

    private AdminLlmProviderTestVo baseResult(String provider, String apiStyle, String modelName, long started) {
        AdminLlmProviderTestVo vo = new AdminLlmProviderTestVo();
        vo.setSuccess(false);
        vo.setStatus("error");
        vo.setProvider(provider);
        vo.setApiStyle(apiStyle);
        vo.setModel(modelName);
        vo.setElapsedMs(elapsedMs(started));
        return vo;
    }

    private long elapsedMs(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }

    // AIDEV-NOTE: AI-GENERATED 保留错误原因与处置方式，限流不代表鉴权通过。
    private TestHint friendlyHint(Exception e) {
        String text = collectExceptionText(e).toLowerCase();
        if (e instanceof InterruptedException) {
            Thread.currentThread().interrupt();
            return error("测试已中断，请重试。");
        }
        if (e instanceof IllegalArgumentException) {
            return error("Base URL 格式错误，请检查协议和域名。");
        }
        if (e instanceof IOException && (e instanceof HttpTimeoutException || hasCause(e, HttpTimeoutException.class)
                || hasCause(e, ConnectException.class))) {
            return error("连接失败或超时，请检查 Base URL 和网络。");
        }
        if (text.contains("401") || text.contains("unauthorized") || text.contains("authentication")
                || text.contains("invalid api key") || text.contains("api key is invalid")
                || text.contains("incorrect api key")) {
            return error("API Key 无效或无模型权限。");
        }
        if (text.contains("403") || text.contains("forbidden") || text.contains("permission")) {
            return error("API Key 权限不足或账号不可用。");
        }
        if (text.contains("429") || text.contains("rate limit") || text.contains("too many requests")
                || text.contains("访问量过大") || text.contains("限流")) {
            return warning("模型限流或繁忙，请稍后重试。");
        }
        if (text.contains("404") || text.contains("not found") || text.contains("no static resource")) {
            return error("请检查 Base URL、接口路径和模型名。");
        }
        if (text.contains("unknownhost") || text.contains("connection refused") || text.contains("connect timed out")
                || text.contains("read timed out") || text.contains("timeout") || text.contains("sslhandshake")
                || hasCause(e, UnknownHostException.class) || hasCause(e, SocketTimeoutException.class)) {
            return error("Base URL 无法访问，请检查地址和网络。");
        }
        if (text.contains("model")) {
            return error("模型不可用或无权限，请检查模型配置。");
        }
        return error("供应商响应异常，请检查连接配置。");
    }

    private TestHint friendlyHttpHint(int statusCode, String body) {
        String responseBody = trimBody(body);
        if (statusCode == 401) {
            return error("401：API Key 无效或无模型权限。");
        }
        if (statusCode == 403) {
            return error("403：API Key 权限不足或账号不可用。");
        }
        if (statusCode == 404) {
            return error("404：请检查 Base URL、接口路径和模型名。");
        }
        if (statusCode == 429) {
            return warning("429：模型限流或繁忙，请稍后重试。");
        }
        if (statusCode >= 400 && statusCode < 500) {
            return error("连接失败：供应商返回 " + statusCode + "，请检查 API Key、Base URL 和模型名。" + responseBody);
        }
        if (statusCode >= 500) {
            return warning("已连到供应商，但供应商返回 " + statusCode + "，请稍后重试。" + responseBody);
        }
        return error("连接失败：供应商返回异常状态 " + statusCode + "。" + responseBody);
    }

    private String collectExceptionText(Throwable e) {
        StringBuilder builder = new StringBuilder();
        Throwable current = e;
        while (current != null) {
            builder.append(current.getClass().getSimpleName()).append(' ');
            if (StringUtils.hasText(current.getMessage())) {
                builder.append(current.getMessage()).append(' ');
            }
            current = current.getCause();
        }
        return builder.toString();
    }

    private boolean hasCause(Throwable e, Class<? extends Throwable> causeType) {
        Throwable current = e;
        while (current != null) {
            if (causeType.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private String trimBody(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        String trimmed = body.replaceAll("\\s+", " ").trim();
        if (trimmed.length() > 120) {
            trimmed = trimmed.substring(0, 120) + "...";
        }
        return " 返回：" + trimmed;
    }

    private TestHint warning(String message) {
        return new TestHint("warning", message);
    }

    private TestHint error(String message) {
        return new TestHint("error", message);
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private record TestHint(String status, String message) {
    }
}
