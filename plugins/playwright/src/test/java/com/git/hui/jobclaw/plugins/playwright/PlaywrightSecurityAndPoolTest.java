package com.git.hui.jobclaw.plugins.playwright;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.Route;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.InetAddress;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PlaywrightSecurityAndPoolTest {

    private UrlSafetyValidator createStubValidator() {
        Map<String, InetAddress[]> dnsTable = Map.ofEntries(
                Map.entry("jobs.example.com", new InetAddress[]{ip(93, 184, 216, 34)}),
                Map.entry("172-public.example.com", new InetAddress[]{ip(172, 32, 0, 10)}),
                Map.entry("loopback.evil.test", new InetAddress[]{ip(127, 0, 0, 1)}),
                Map.entry("loopback-high.evil.test", new InetAddress[]{ip(127, 25, 3, 9)}),
                Map.entry("priv10.evil.test", new InetAddress[]{ip(10, 12, 34, 56)}),
                Map.entry("priv172.evil.test", new InetAddress[]{ip(172, 20, 1, 5)}),
                Map.entry("priv192.evil.test", new InetAddress[]{ip(192, 168, 10, 8)}),
                Map.entry("aws-meta.evil.test", new InetAddress[]{ip(169, 254, 169, 254)}),
                Map.entry("ali-meta.evil.test", new InetAddress[]{ip(100, 100, 100, 200)}),
                Map.entry("rebind.evil.test", new InetAddress[]{ip(93, 184, 216, 34), ip(10, 0, 0, 2)})
        );
        return new UrlSafetyValidator(host -> {
            if (dnsTable.containsKey(host)) {
                return dnsTable.get(host);
            }
            return InetAddress.getAllByName(host);
        });
    }

    private static InetAddress ip(int a, int b, int c, int d) {
        try {
            return InetAddress.getByAddress(new byte[]{(byte) a, (byte) b, (byte) c, (byte) d});
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void blocksDisallowedProtocolsAndAllowsPublicHttpHttps() {
        UrlSafetyValidator validator = createStubValidator();

        assertThat(validator.validate("file:///etc/passwd").allowed()).isFalse();
        assertThat(validator.validate("ftp://jobs.example.com/offer.txt").allowed()).isFalse();
        assertThat(validator.validate("javascript:alert(1)").allowed()).isFalse();
        assertThat(validator.validate("data:text/html,<h1>hi</h1>").allowed()).isFalse();

        assertThat(validator.validate("https://jobs.example.com/campus/2026").allowed()).isTrue();
        assertThat(validator.validate("http://172-public.example.com/list").allowed()).isTrue();
    }

    @Test
    void blocksLoopbackPrivateLinkLocalCloudMetadataAndIpv6InternalRanges() throws Exception {
        UrlSafetyValidator validator = createStubValidator();

        assertThat(validator.validate("http://127.0.0.1:8087/actuator/env").allowed()).isFalse();
        assertThat(validator.validate("http://loopback-high.evil.test/").allowed()).isFalse();
        assertThat(validator.validate("http://localhost:8080/admin").allowed()).isFalse();
        assertThat(validator.validate("http://[::1]:8080/").allowed()).isFalse();

        assertThat(validator.validate("http://priv10.evil.test/").allowed()).isFalse();
        assertThat(validator.validate("http://priv172.evil.test/").allowed()).isFalse();
        assertThat(validator.validate("http://priv192.evil.test/").allowed()).isFalse();
        assertThat(validator.validate("http://rebind.evil.test/").allowed()).isFalse();

        assertThat(validator.validate("http://169.254.169.254/latest/meta-data/").allowed()).isFalse();
        assertThat(validator.validate("http://aws-meta.evil.test/latest/meta-data/").allowed()).isFalse();
        assertThat(validator.validate("http://ali-meta.evil.test/latest/meta-data/").allowed()).isFalse();

        InetAddress ipv6Ula = InetAddress.getByAddress(new byte[]{
                (byte) 0xfd, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1
        });
        assertThat(UrlSafetyValidator.inspectAddressViolation(ipv6Ula)).isNotNull();

        InetAddress nat64Metadata = InetAddress.getByAddress(new byte[]{
                0x00, 0x64, (byte) 0xff, (byte) 0x9b, 0, 0, 0, 0, 0, 0, 0, 0,
                (byte) 169, (byte) 254, (byte) 169, (byte) 254
        });
        assertThat(UrlSafetyValidator.inspectAddressViolation(nat64Metadata)).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void routeGuardAbortsUnsafeRedirectOrSubRequestAndResumesSafeRequest() {
        UrlSafetyValidator validator = createStubValidator();
        BrowserContext context = mock(BrowserContext.class);

        validator.installRouteGuard(context);

        ArgumentCaptor<Consumer<Route>> captor = ArgumentCaptor.forClass(Consumer.class);
        verify(context).route(eq("**/*"), captor.capture());
        Consumer<Route> handler = captor.getValue();

        Route unsafeRoute = mock(Route.class);
        Request unsafeReq = mock(Request.class);
        when(unsafeReq.url()).thenReturn("http://169.254.169.254/latest/meta-data/iam");
        when(unsafeRoute.request()).thenReturn(unsafeReq);
        handler.accept(unsafeRoute);
        verify(unsafeRoute).abort("accessdenied");
        verify(unsafeRoute, never()).resume();

        Route safeRoute = mock(Route.class);
        Request safeReq = mock(Request.class);
        when(safeReq.url()).thenReturn("https://jobs.example.com/api/positions");
        when(safeRoute.request()).thenReturn(safeReq);
        handler.accept(safeRoute);
        verify(safeRoute).resume();
        verify(safeRoute, never()).abort(any());
    }

    @Test
    void poolEnforcesConcurrencyLimitAndDestroysContextOnReturn() throws Exception {
        UrlSafetyValidator validator = createStubValidator();
        Browser mockBrowser = mock(Browser.class);
        when(mockBrowser.isConnected()).thenReturn(true);

        BrowserContext ctx1 = mock(BrowserContext.class);
        BrowserContext ctx2 = mock(BrowserContext.class);
        BrowserContext ctx3 = mock(BrowserContext.class);
        Page page1 = mock(Page.class);
        Page page2 = mock(Page.class);
        Page page3 = mock(Page.class);
        when(ctx1.newPage()).thenReturn(page1);
        when(ctx2.newPage()).thenReturn(page2);
        when(ctx3.newPage()).thenReturn(page3);
        when(mockBrowser.newContext(any())).thenReturn(ctx1, ctx2, ctx3);

        try (BrowserContextPool pool = new BrowserContextPool(
                true, 2, 120L, 5_000L, validator, () -> mockBrowser)) {

            BrowserContextPool.PooledBrowserSession s1 = pool.borrow();
            BrowserContextPool.PooledBrowserSession s2 = pool.borrow();
            assertThat(pool.getAvailablePermits()).isZero();

            assertThatThrownBy(pool::borrow)
                    .isInstanceOf(TimeoutException.class);

            s1.close();
            verify(page1, times(1)).close();
            verify(ctx1, times(1)).close();
            assertThat(pool.getAvailablePermits()).isEqualTo(1);

            try (BrowserContextPool.PooledBrowserSession s3 = pool.borrow()) {
                assertThat(s3.page()).isSameAs(page3);
            }
            verify(ctx3, times(1)).close();
            s2.close();
            assertThat(pool.getAvailablePermits()).isEqualTo(2);
        }
    }

    @Test
    void toolDegradesGracefullyOnSsrfHttp429AndAntiBotChallenge() {
        UrlSafetyValidator validator = createStubValidator();
        Browser mockBrowser = mock(Browser.class);
        when(mockBrowser.isConnected()).thenReturn(true);

        BrowserContext ctx1 = mock(BrowserContext.class);
        Page page1 = mock(Page.class);
        Response resp429 = mock(Response.class);
        when(resp429.status()).thenReturn(429);
        when(ctx1.newPage()).thenReturn(page1);
        when(page1.navigate(any(), any())).thenReturn(resp429);
        when(page1.title()).thenReturn("Too Many Requests");
        when(page1.innerText("body")).thenReturn("Rate limit exceeded");

        BrowserContext ctx2 = mock(BrowserContext.class);
        Page page2 = mock(Page.class);
        Response resp200 = mock(Response.class);
        when(resp200.status()).thenReturn(200);
        when(ctx2.newPage()).thenReturn(page2);
        when(page2.navigate(any(), any())).thenReturn(resp200);
        when(page2.title()).thenReturn("安全验证 - 请完成人机验证");
        when(page2.innerText("body")).thenReturn("请拖动滑块完成验证码校验");

        when(mockBrowser.newContext(any())).thenReturn(ctx1, ctx2);

        BrowserContextPool pool = new BrowserContextPool(
                true, 2, 1_000L, 5_000L, validator, () -> mockBrowser);
        try (PlaywrightBrowserTool tool = new PlaywrightBrowserTool(pool)) {
            CrawlDegradedResult ssrfBlocked = tool.extractPage("http://127.0.0.1:8087/admin");
            assertThat(ssrfBlocked.degraded()).isTrue();
            assertThat(ssrfBlocked.reasonCode()).isEqualTo("SSRF_BLOCKED");
            verify(mockBrowser, never()).newContext(any());

            CrawlDegradedResult rateLimited = tool.extractPage("https://jobs.example.com/detail/1");
            assertThat(rateLimited.degraded()).isTrue();
            assertThat(rateLimited.reasonCode()).isEqualTo("HTTP_429_RATE_LIMITED");

            CrawlDegradedResult challenge = tool.extractPage("https://jobs.example.com/detail/2");
            assertThat(challenge.degraded()).isTrue();
            assertThat(challenge.reasonCode()).isEqualTo("ANTI_BOT_CHALLENGE");
            assertThat(tool.navigateTo("http://169.254.169.254/latest")).contains("[CRAWL_DEGRADED]");
        }
    }
}
