package com.git.hui.jobclaw.plugins.playwright;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitForSelectorState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.TimeoutException;

/**
 * 基于 BrowserContextPool 与 UrlSafetyValidator 的并发安全浏览器工具。
 * 废弃全局单 Page 与粗粒度 synchronized 锁，遇到 SSRF 违规、403/429 或验证码特征立即返回结构化降级结果。
 *
 * // AI-GENERATED AIDEV-NOTE: 每次调用借用独立无痕上下文并即用即毁，支持并发抓取且不绕过验证码
 */
public class PlaywrightBrowserTool implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(PlaywrightBrowserTool.class);

    private static final int MAX_TEXT_LENGTH = 10_000;

    private final BrowserContextPool contextPool;
    private final UrlSafetyValidator urlSafetyValidator;

    protected PlaywrightBrowserTool(boolean headless) {
        this(new UrlSafetyValidator(), headless,
                BrowserContextPool.DEFAULT_MAX_CONCURRENCY,
                BrowserContextPool.DEFAULT_TIMEOUT_MS);
    }

    public PlaywrightBrowserTool(UrlSafetyValidator validator,
                                 boolean headless,
                                 int maxConcurrency,
                                 long timeoutMs) {
        this.urlSafetyValidator = Objects.requireNonNull(validator, "UrlSafetyValidator must not be null");
        this.contextPool = new BrowserContextPool(
                headless,
                maxConcurrency,
                timeoutMs,
                timeoutMs,
                this.urlSafetyValidator
        );
    }

    public PlaywrightBrowserTool(BrowserContextPool contextPool) {
        this.contextPool = Objects.requireNonNull(contextPool, "BrowserContextPool must not be null");
        this.urlSafetyValidator = contextPool.getUrlSafetyValidator();
    }

    public BrowserContextPool getContextPool() {
        return contextPool;
    }

    /**
     * 结构化抓取目标页面，供业务侧或单测直接检查降级原因码。
     */
    public CrawlDegradedResult extractPage(String url) {
        UrlSafetyValidator.ValidationResult safety = urlSafetyValidator.validate(url);
        if (!safety.allowed()) {
            logger.warn("[Playwright] Blocked unsafe URL: {} ({})", url, safety.message());
            return CrawlDegradedResult.degraded(url, 0, "SSRF_BLOCKED", safety.message());
        }

        try (BrowserContextPool.PooledBrowserSession session = contextPool.borrow()) {
            Page page = session.page();
            Response response = page.navigate(
                    safety.normalizedUrl(),
                    new Page.NavigateOptions().setTimeout(contextPool.getPageTimeoutMs())
            );
            page.waitForLoadState(LoadState.DOMCONTENTLOADED,
                    new Page.WaitForLoadStateOptions().setTimeout(contextPool.getPageTimeoutMs()));

            if (!session.blockedRequests().isEmpty()) {
                String finalUrl = safePageUrl(page, safety.normalizedUrl());
                UrlSafetyValidator.ValidationResult finalCheck = urlSafetyValidator.validate(finalUrl);
                if (!finalCheck.allowed()) {
                    return CrawlDegradedResult.degraded(url, 0, "SSRF_REDIRECT_BLOCKED", finalCheck.message());
                }
            }

            int statusCode = response != null ? response.status() : 200;
            String title = safeTitle(page);
            String rawBody = safeInnerText(page, "body");

            CrawlDegradedResult evaluated = CrawlDegradedResult.evaluateResponse(
                    safety.normalizedUrl(), statusCode, title, rawBody);
            if (evaluated.degraded()) {
                return evaluated;
            }
            return CrawlDegradedResult.success(safety.normalizedUrl(), statusCode, title, truncate(rawBody));
        } catch (TimeoutException e) {
            return CrawlDegradedResult.degraded(url, 0, "POOL_BUSY_TIMEOUT", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return CrawlDegradedResult.degraded(url, 0, "INTERRUPTED", "浏览器提取被中断");
        } catch (Exception e) {
            if (e.getMessage() != null && e.getMessage().toLowerCase().contains("accessdenied")) {
                return CrawlDegradedResult.degraded(url, 0, "SSRF_REDIRECT_BLOCKED",
                        "页面跳转目标命中安全拦截策略");
            }
            logger.warn("[Playwright] Navigation failed for {}: {}", url, e.getMessage());
            return CrawlDegradedResult.degraded(url, 0, "NAVIGATION_ERROR",
                    "页面加载失败: " + e.getMessage());
        }
    }

    @Tool(description = "Navigate to a safe HTTP/HTTPS URL in an isolated browser context. Returns page title and content, or a structured degraded notice if blocked by SSRF rules or anti-bot checks.")
    public String navigateTo(
            @ToolParam(description = "The HTTP/HTTPS URL to navigate to") String url) {
        return extractPage(url).toToolOutput();
    }

    @Tool(description = "Extract text content from elements matching a CSS selector on the given URL using an isolated browser context.")
    public String getTextFromUrl(
            @ToolParam(description = "The HTTP/HTTPS URL to open") String url,
            @ToolParam(description = "CSS selector to extract text from (use 'body' for full page)") String selector) {
        UrlSafetyValidator.ValidationResult safety = urlSafetyValidator.validate(url);
        if (!safety.allowed()) {
            return CrawlDegradedResult.degraded(url, 0, "SSRF_BLOCKED", safety.message()).toToolOutput();
        }
        String targetSelector = (selector == null || selector.isBlank()) ? "body" : selector;
        try (BrowserContextPool.PooledBrowserSession session = contextPool.borrow()) {
            Page page = session.page();
            Response response = page.navigate(safety.normalizedUrl(),
                    new Page.NavigateOptions().setTimeout(contextPool.getPageTimeoutMs()));
            page.waitForLoadState(LoadState.DOMCONTENTLOADED,
                    new Page.WaitForLoadStateOptions().setTimeout(contextPool.getPageTimeoutMs()));
            int statusCode = response != null ? response.status() : 200;
            String title = safeTitle(page);
            String bodyText = safeInnerText(page, "body");
            CrawlDegradedResult check = CrawlDegradedResult.evaluateResponse(
                    safety.normalizedUrl(), statusCode, title, bodyText);
            if (check.degraded()) {
                return check.toToolOutput();
            }
            if (!"body".equalsIgnoreCase(targetSelector)) {
                page.waitForSelector(targetSelector, new Page.WaitForSelectorOptions()
                        .setState(WaitForSelectorState.ATTACHED)
                        .setTimeout(Math.min(5_000L, contextPool.getPageTimeoutMs())));
                return truncate(safeInnerText(page, targetSelector));
            }
            return truncate(bodyText);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return CrawlDegradedResult.degraded(url, 0, "INTERRUPTED", "浏览器提取被中断").toToolOutput();
        } catch (Exception e) {
            return CrawlDegradedResult.degraded(url, 0, "EXTRACTION_ERROR", e.getMessage()).toToolOutput();
        }
    }

    @Tool(description = "Take a full-page screenshot of a safe HTTP/HTTPS URL in an isolated browser context. Returns saved PNG file path.")
    public String takeScreenshotOfUrl(
            @ToolParam(description = "The HTTP/HTTPS URL to capture") String url) {
        UrlSafetyValidator.ValidationResult safety = urlSafetyValidator.validate(url);
        if (!safety.allowed()) {
            return CrawlDegradedResult.degraded(url, 0, "SSRF_BLOCKED", safety.message()).toToolOutput();
        }
        try (BrowserContextPool.PooledBrowserSession session = contextPool.borrow()) {
            Page page = session.page();
            Response response = page.navigate(safety.normalizedUrl(),
                    new Page.NavigateOptions().setTimeout(contextPool.getPageTimeoutMs()));
            page.waitForLoadState(LoadState.DOMCONTENTLOADED,
                    new Page.WaitForLoadStateOptions().setTimeout(contextPool.getPageTimeoutMs()));
            int statusCode = response != null ? response.status() : 200;
            CrawlDegradedResult check = CrawlDegradedResult.evaluateResponse(
                    safety.normalizedUrl(), statusCode, safeTitle(page), safeInnerText(page, "body"));
            if (check.degraded()) {
                return check.toToolOutput();
            }
            Path tempFile = Files.createTempFile("playwright-screenshot-", ".png");
            page.screenshot(new Page.ScreenshotOptions().setPath(tempFile).setFullPage(true));
            return "Screenshot saved to: " + tempFile.toAbsolutePath();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "Error taking screenshot: interrupted";
        } catch (Exception e) {
            return "Error taking screenshot: " + e.getMessage();
        }
    }

    @Override
    public void close() {
        contextPool.close();
    }

    private static String safeTitle(Page page) {
        try {
            return page.title();
        } catch (Exception e) {
            return "";
        }
    }

    private static String safeInnerText(Page page, String selector) {
        try {
            return page.innerText(selector);
        } catch (Exception e) {
            return "";
        }
    }

    private static String safePageUrl(Page page, String fallback) {
        try {
            String current = page.url();
            return (current == null || current.isBlank()) ? fallback : current;
        } catch (Exception e) {
            return fallback;
        }
    }

    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        if (text.length() <= MAX_TEXT_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_TEXT_LENGTH)
                + "\n\n[Content truncated - " + text.length() + " total characters]";
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {

        private boolean headless = true;
        private int maxConcurrency = BrowserContextPool.DEFAULT_MAX_CONCURRENCY;
        private long timeoutMs = BrowserContextPool.DEFAULT_TIMEOUT_MS;
        private UrlSafetyValidator validator = new UrlSafetyValidator();

        public Builder headless(boolean headless) {
            this.headless = headless;
            return this;
        }

        public Builder maxConcurrency(int maxConcurrency) {
            this.maxConcurrency = maxConcurrency;
            return this;
        }

        public Builder timeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
            return this;
        }

        public Builder urlSafetyValidator(UrlSafetyValidator validator) {
            this.validator = Objects.requireNonNull(validator);
            return this;
        }

        public PlaywrightBrowserTool build() {
            return new PlaywrightBrowserTool(validator, headless, maxConcurrency, timeoutMs);
        }
    }
}
