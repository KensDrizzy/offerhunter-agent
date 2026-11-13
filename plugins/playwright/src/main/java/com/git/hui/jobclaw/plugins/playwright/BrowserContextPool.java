package com.git.hui.jobclaw.plugins.playwright;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * 基于 Semaphore 的有界无痕 BrowserContext 并发池。
 * 每次借出独立的无痕 BrowserContext 与 Page，挂载 SSRF 路由守卫，用完即毁。
 *
 * // AI-GENERATED AIDEV-NOTE: Semaphore 控制最大并发上下文数，每次提取独立 Context 防串页并自动销毁
 */
public class BrowserContextPool implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BrowserContextPool.class);

    public static final int DEFAULT_MAX_CONCURRENCY = 4;
    public static final long DEFAULT_TIMEOUT_MS = 15_000L;
    private static final String DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    private final int maxConcurrency;
    private final long acquireTimeoutMs;
    private final long pageTimeoutMs;
    private final boolean headless;
    private final UrlSafetyValidator urlSafetyValidator;
    private final Semaphore semaphore;
    private final Supplier<Browser> customBrowserSupplier;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final Object browserInitLock = new Object();

    private volatile Playwright playwright;
    private volatile Browser browser;

    public BrowserContextPool(boolean headless,
                              int maxConcurrency,
                              long acquireTimeoutMs,
                              long pageTimeoutMs,
                              UrlSafetyValidator urlSafetyValidator) {
        this(headless, maxConcurrency, acquireTimeoutMs, pageTimeoutMs, urlSafetyValidator, null);
    }

    public BrowserContextPool(boolean headless,
                              int maxConcurrency,
                              long acquireTimeoutMs,
                              long pageTimeoutMs,
                              UrlSafetyValidator urlSafetyValidator,
                              Supplier<Browser> customBrowserSupplier) {
        if (maxConcurrency <= 0) {
            throw new IllegalArgumentException("maxConcurrency must be positive");
        }
        if (acquireTimeoutMs <= 0 || pageTimeoutMs <= 0) {
            throw new IllegalArgumentException("Timeouts must be positive");
        }
        this.headless = headless;
        this.maxConcurrency = maxConcurrency;
        this.acquireTimeoutMs = acquireTimeoutMs;
        this.pageTimeoutMs = pageTimeoutMs;
        this.urlSafetyValidator = Objects.requireNonNull(urlSafetyValidator, "urlSafetyValidator must not be null");
        this.semaphore = new Semaphore(maxConcurrency, true);
        this.customBrowserSupplier = customBrowserSupplier;
    }

    public int getMaxConcurrency() {
        return maxConcurrency;
    }

    public int getAvailablePermits() {
        return semaphore.availablePermits();
    }

    public long getPageTimeoutMs() {
        return pageTimeoutMs;
    }

    public UrlSafetyValidator getUrlSafetyValidator() {
        return urlSafetyValidator;
    }

    public PooledBrowserSession borrow() throws TimeoutException, InterruptedException {
        if (closed.get()) {
            throw new IllegalStateException("BrowserContextPool has been closed");
        }
        boolean acquired = semaphore.tryAcquire(acquireTimeoutMs, TimeUnit.MILLISECONDS);
        if (!acquired) {
            throw new TimeoutException("等待可用浏览器上下文超时 (" + acquireTimeoutMs + "ms)");
        }

        BrowserContext context = null;
        Page page = null;
        try {
            Browser activeBrowser = ensureBrowser();
            context = activeBrowser.newContext(new Browser.NewContextOptions()
                    .setUserAgent(DEFAULT_USER_AGENT));
            context.setDefaultTimeout(pageTimeoutMs);
            context.setDefaultNavigationTimeout(pageTimeoutMs);
            CopyOnWriteArrayList<UrlSafetyValidator.ValidationResult> blockedRequests = new CopyOnWriteArrayList<>();
            urlSafetyValidator.installRouteGuard(context, blockedRequests::add);
            page = context.newPage();
            page.setDefaultTimeout(pageTimeoutMs);
            page.setDefaultNavigationTimeout(pageTimeoutMs);
            return new PooledBrowserSession(context, page, blockedRequests, semaphore);
        } catch (RuntimeException | Error e) {
            safeClosePage(page);
            safeCloseContext(context);
            semaphore.release();
            throw e;
        }
    }

    private Browser ensureBrowser() {
        Browser current = this.browser;
        if (current != null && current.isConnected()) {
            return current;
        }
        synchronized (browserInitLock) {
            if (closed.get()) {
                throw new IllegalStateException("BrowserContextPool has been closed");
            }
            if (this.browser != null && this.browser.isConnected()) {
                return this.browser;
            }
            if (customBrowserSupplier != null) {
                this.browser = Objects.requireNonNull(customBrowserSupplier.get(), "Supplied Browser must not be null");
                return this.browser;
            }
            if (this.playwright == null) {
                log.info("Initializing Playwright runtime (maxConcurrency={})...", maxConcurrency);
                this.playwright = Playwright.create();
            }
            this.browser = launchChromium(this.playwright);
            return this.browser;
        }
    }

    private Browser launchChromium(Playwright pw) {
        try {
            return pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(headless));
        } catch (PlaywrightException e) {
            if (e.getMessage() != null && e.getMessage().contains("Executable doesn't exist")) {
                log.info("Chromium executable missing, invoking Playwright CLI install...");
                try {
                    com.microsoft.playwright.CLI.main(new String[]{"install", "chromium"});
                } catch (Exception installEx) {
                    throw new IllegalStateException("Failed to install Chromium: " + installEx.getMessage(), installEx);
                }
                return pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(headless));
            }
            throw e;
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        synchronized (browserInitLock) {
            if (browser != null) {
                try {
                    if (browser.isConnected()) {
                        browser.close();
                    }
                } catch (Exception e) {
                    log.warn("Error closing Playwright Browser", e);
                } finally {
                    browser = null;
                }
            }
            if (playwright != null) {
                try {
                    playwright.close();
                } catch (Exception e) {
                    log.warn("Error closing Playwright instance", e);
                } finally {
                    playwright = null;
                }
            }
        }
    }

    private static void safeClosePage(Page page) {
        if (page != null) {
            try {
                if (!page.isClosed()) {
                    page.close();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static void safeCloseContext(BrowserContext context) {
        if (context != null) {
            try {
                context.close();
            } catch (Exception ignored) {
            }
        }
    }

    public static final class PooledBrowserSession implements AutoCloseable {
        private final BrowserContext context;
        private final Page page;
        private final CopyOnWriteArrayList<UrlSafetyValidator.ValidationResult> blockedRequests;
        private final Semaphore semaphore;
        private final AtomicBoolean released = new AtomicBoolean(false);

        PooledBrowserSession(BrowserContext context,
                             Page page,
                             CopyOnWriteArrayList<UrlSafetyValidator.ValidationResult> blockedRequests,
                             Semaphore semaphore) {
            this.context = context;
            this.page = page;
            this.blockedRequests = blockedRequests;
            this.semaphore = semaphore;
        }

        public BrowserContext context() {
            return context;
        }

        public Page page() {
            return page;
        }

        public CopyOnWriteArrayList<UrlSafetyValidator.ValidationResult> blockedRequests() {
            return blockedRequests;
        }

        @Override
        public void close() {
            if (!released.compareAndSet(false, true)) {
                return;
            }
            try {
                safeClosePage(page);
                safeCloseContext(context);
            } finally {
                semaphore.release();
            }
        }
    }
}
