package com.git.hui.jobclaw.plugins.playwright;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Route;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 网页抓取目标地址安全校验器（防御 SSRF 与内网探测）。
 *
 * // AI-GENERATED AIDEV-NOTE: 校验 http/https 协议并拦截回环、私网、云元数据及跳转违规请求
 */
public class UrlSafetyValidator {

    private static final Logger log = LoggerFactory.getLogger(UrlSafetyValidator.class);

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");
    private static final Set<String> BLOCKED_HOST_SUFFIXES = Set.of(
            "localhost", ".localhost", ".local", ".internal", "metadata.google.internal"
    );

    @FunctionalInterface
    public interface DnsResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    public record ValidationResult(boolean allowed, String normalizedUrl, String reasonCode, String message) {
        public static ValidationResult ok(String normalizedUrl) {
            return new ValidationResult(true, normalizedUrl, "OK", "URL safety check passed");
        }

        public static ValidationResult deny(String url, String reasonCode, String message) {
            return new ValidationResult(false, url, reasonCode, message);
        }
    }

    private final DnsResolver dnsResolver;

    public UrlSafetyValidator() {
        this(InetAddress::getAllByName);
    }

    public UrlSafetyValidator(DnsResolver dnsResolver) {
        this.dnsResolver = Objects.requireNonNull(dnsResolver, "dnsResolver must not be null");
    }

    public ValidationResult validate(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return ValidationResult.deny(rawUrl, "EMPTY_URL", "目标 URL 不能为空");
        }

        String trimmed = rawUrl.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            return ValidationResult.deny(trimmed, "MALFORMED_URL", "URL 格式非法: " + e.getMessage());
        }

        String scheme = uri.getScheme();
        if (scheme == null || !ALLOWED_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT))) {
            return ValidationResult.deny(trimmed, "DISALLOWED_SCHEME",
                    "仅允许 http 或 https 协议，拒绝协议: " + scheme);
        }

        String host = extractHost(uri);
        if (host == null || host.isBlank()) {
            return ValidationResult.deny(trimmed, "MISSING_HOST", "URL 缺少有效主机名");
        }

        String normalizedHost = stripIpv6Brackets(host).toLowerCase(Locale.ROOT);
        if (isBlockedHostName(normalizedHost)) {
            return ValidationResult.deny(trimmed, "BLOCKED_HOST", "禁止访问内网或本地主机名: " + normalizedHost);
        }

        InetAddress[] addresses;
        try {
            addresses = dnsResolver.resolve(normalizedHost);
        } catch (UnknownHostException e) {
            return ValidationResult.deny(trimmed, "DNS_RESOLVE_FAILED", "域名无法解析: " + normalizedHost);
        } catch (Exception e) {
            return ValidationResult.deny(trimmed, "DNS_ERROR", "域名解析异常: " + e.getMessage());
        }

        if (addresses == null || addresses.length == 0) {
            return ValidationResult.deny(trimmed, "EMPTY_DNS_RESULT", "域名未解析到有效 IP: " + normalizedHost);
        }

        for (InetAddress address : addresses) {
            if (address == null) {
                return ValidationResult.deny(trimmed, "NULL_ADDRESS", "解析结果包含空地址");
            }
            String violation = inspectAddressViolation(address);
            if (violation != null) {
                return ValidationResult.deny(trimmed, "RESTRICTED_IP",
                        "目标地址命中受限网段 (" + address.getHostAddress() + "): " + violation);
            }
        }

        return ValidationResult.ok(trimmed);
    }

    public void installRouteGuard(BrowserContext context) {
        installRouteGuard(context, null);
    }

    public void installRouteGuard(BrowserContext context, Consumer<ValidationResult> onBlocked) {
        Objects.requireNonNull(context, "BrowserContext must not be null");
        context.route("**/*", (Route route) -> {
            String requestUrl = route.request().url();
            ValidationResult verdict = validate(requestUrl);
            if (!verdict.allowed()) {
                log.warn("[Playwright-SSRF] Aborting unsafe sub-request or redirect url={}, reason={}: {}",
                        requestUrl, verdict.reasonCode(), verdict.message());
                if (onBlocked != null) {
                    onBlocked.accept(verdict);
                }
                route.abort("accessdenied");
                return;
            }
            route.resume();
        });
    }

    public static String inspectAddressViolation(InetAddress address) {
        if (address instanceof Inet4Address ipv4) {
            return inspectIpv4Bytes(ipv4.getAddress());
        }
        if (address instanceof Inet6Address ipv6) {
            return inspectIpv6Address(ipv6);
        }
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return "受限本地或保留地址";
        }
        return null;
    }

    private static String inspectIpv4Bytes(byte[] b) {
        if (b == null || b.length != 4) {
            return "非法 IPv4 字节长度";
        }
        int b0 = b[0] & 0xFF;
        int b1 = b[1] & 0xFF;

        if (b0 == 0) {
            return "当前网络保留段 0.0.0.0/8";
        }
        if (b0 == 127) {
            return "回环地址段 127.0.0.0/8";
        }
        if (b0 == 10) {
            return "私有网段 10.0.0.0/8";
        }
        if (b0 == 172 && b1 >= 16 && b1 <= 31) {
            return "私有网段 172.16.0.0/12";
        }
        if (b0 == 192 && b1 == 168) {
            return "私有网段 192.168.0.0/16";
        }
        if (b0 == 169 && b1 == 254) {
            return "本地保留与云元数据网段 169.254.0.0/16";
        }
        if (b0 == 100 && b1 >= 64 && b1 <= 127) {
            return "运营商保留与云元数据网段 100.64.0.0/10";
        }
        if (b0 == 192 && b1 == 0 && (b[2] & 0xFF) == 0) {
            return "IETF 协议保留网段 192.0.0.0/24";
        }
        if (b0 >= 224) {
            return "组播或保留广播网段 224.0.0.0/3";
        }
        return null;
    }

    private static String inspectIpv6Address(Inet6Address ipv6) {
        byte[] bytes = ipv6.getAddress();
        if (ipv6.isLoopbackAddress()) {
            return "IPv6 回环地址 ::1";
        }
        if (ipv6.isAnyLocalAddress()) {
            return "IPv6 未指定地址 ::";
        }
        if (ipv6.isLinkLocalAddress()) {
            return "IPv6 本地保留地址 fe80::/10";
        }
        if (ipv6.isSiteLocalAddress()) {
            return "IPv6 站点本地地址 fec0::/10";
        }
        if (ipv6.isMulticastAddress()) {
            return "IPv6 组播地址 ff00::/8";
        }
        int b0 = bytes[0] & 0xFF;
        if ((b0 & 0xFE) == 0xFC) {
            return "IPv6 唯一本地私网 fc00::/7";
        }
        // Check IPv4-mapped (::ffff:w.x.y.z), IPv4-compatible (::w.x.y.z), or NAT64 (64:ff9b::w.x.y.z)
        if (isIpv4EmbeddedInIpv6(bytes)) {
            byte[] embeddedV4 = new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]};
            String v4Reason = inspectIpv4Bytes(embeddedV4);
            if (v4Reason != null) {
                return "内嵌 IPv4 受限地址: " + v4Reason;
            }
        }
        return null;
    }

    private static boolean isIpv4EmbeddedInIpv6(byte[] b) {
        if (b == null || b.length != 16) {
            return false;
        }
        boolean prefixZeros10 = true;
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) {
                prefixZeros10 = false;
                break;
            }
        }
        if (prefixZeros10) {
            int b10 = b[10] & 0xFF;
            int b11 = b[11] & 0xFF;
            if ((b10 == 0xFF && b11 == 0xFF) || (b10 == 0x00 && b11 == 0x00)) {
                return true;
            }
        }
        // NAT64 well-known prefix 64:ff9b::/96
        return (b[0] & 0xFF) == 0x00 && (b[1] & 0xFF) == 0x64
                && (b[2] & 0xFF) == 0xFF && (b[3] & 0xFF) == 0x9B
                && b[4] == 0 && b[5] == 0 && b[6] == 0 && b[7] == 0
                && b[8] == 0 && b[9] == 0 && b[10] == 0 && b[11] == 0;
    }

    private static String extractHost(URI uri) {
        if (uri.getHost() != null) {
            return uri.getHost();
        }
        String authority = uri.getRawAuthority();
        if (authority == null || authority.isBlank()) {
            return null;
        }
        int atIdx = authority.lastIndexOf('@');
        String hostPort = atIdx >= 0 ? authority.substring(atIdx + 1) : authority;
        if (hostPort.startsWith("[")) {
            int closeIdx = hostPort.indexOf(']');
            return closeIdx > 0 ? hostPort.substring(0, closeIdx + 1) : null;
        }
        int colonIdx = hostPort.indexOf(':');
        return colonIdx >= 0 ? hostPort.substring(0, colonIdx) : hostPort;
    }

    private static String stripIpv6Brackets(String host) {
        if (host.startsWith("[") && host.endsWith("]") && host.length() > 2) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    private static boolean isBlockedHostName(String host) {
        for (String suffix : BLOCKED_HOST_SUFFIXES) {
            if (suffix.startsWith(".")) {
                if (host.endsWith(suffix)) {
                    return true;
                }
            } else if (host.equals(suffix)) {
                return true;
            }
        }
        return false;
    }
}
