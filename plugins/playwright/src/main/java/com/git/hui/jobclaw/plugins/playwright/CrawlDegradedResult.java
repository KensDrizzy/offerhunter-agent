package com.git.hui.jobclaw.plugins.playwright;

import java.util.List;
import java.util.Locale;

/**
 * 网页抓取结果与反爬降级结构化契约。
 * 识别 403/429 状态码或人机验证特征词时直接返回降级提示，不执行任何绕过或等待破解动作。
 *
 * // AI-GENERATED AIDEV-NOTE: 遇到 403/429 或验证码特征立即返回结构化降级。
 */
public record CrawlDegradedResult(
        boolean degraded,
        String url,
        int statusCode,
        String reasonCode,
        String message,
        String title,
        String content
) {

    private static final List<String> CHALLENGE_KEYWORDS = List.of(
            "验证码",
            "安全验证",
            "人机验证",
            "滑动验证",
            "请完成验证",
            "访问过于频繁",
            "verify you are human",
            "enable javascript and cookies to continue",
            "cloudflare",
            "cf-turnstile",
            "g-recaptcha",
            "h-captcha",
            "captcha"
    );

    public static CrawlDegradedResult success(String url, int statusCode, String title, String content) {
        return new CrawlDegradedResult(false, url, statusCode, "OK", "抓取成功",
                title == null ? "" : title, content == null ? "" : content);
    }

    public static CrawlDegradedResult degraded(String url, int statusCode, String reasonCode, String message) {
        return new CrawlDegradedResult(true, url, statusCode, reasonCode, message, "", "");
    }

    /**
     * 检查 HTTP 状态码与页面文本是否命中反爬拦截或验证码挑战。
     */
    public static CrawlDegradedResult evaluateResponse(String url, int statusCode, String title, String bodyText) {
        if (statusCode == 403) {
            return degraded(url, statusCode, "HTTP_403_FORBIDDEN",
                    "目标站点返回 403 访问受限，已停止抓取，请改由用户直接粘贴招聘公告文本");
        }
        if (statusCode == 429) {
            return degraded(url, statusCode, "HTTP_429_RATE_LIMITED",
                    "目标站点返回 429 频次限制，已停止抓取，请稍后再试或直接粘贴招聘公告文本");
        }
        if (containsChallengeSignature(title, bodyText)) {
            return degraded(url, statusCode, "ANTI_BOT_CHALLENGE",
                    "检测到目标站点启用人机验证拦截，已立即停止抓取，请引导用户粘贴职位正文或上传截图");
        }
        if (statusCode >= 400) {
            return degraded(url, statusCode, "HTTP_ERROR_" + statusCode,
                    "目标页面返回异常状态码: " + statusCode);
        }
        return success(url, statusCode, title, bodyText);
    }

    public static boolean containsChallengeSignature(String title, String bodyText) {
        String combined = ((title == null ? "" : title) + "\n" + (bodyText == null ? "" : bodyText))
                .toLowerCase(Locale.ROOT);
        if (combined.isBlank()) {
            return false;
        }
        // Short challenge pages typically have < 1500 chars dominated by verification prompts
        boolean shortPage = combined.length() <= 2000;
        for (String keyword : CHALLENGE_KEYWORDS) {
            if (combined.contains(keyword)) {
                if (shortPage || title != null && title.toLowerCase(Locale.ROOT).contains(keyword)) {
                    return true;
                }
            }
        }
        return false;
    }

    public String toToolOutput() {
        if (degraded) {
            return "[CRAWL_DEGRADED]\n"
                    + "reasonCode: " + reasonCode + "\n"
                    + "statusCode: " + statusCode + "\n"
                    + "url: " + url + "\n"
                    + "message: " + message;
        }
        return "Title: " + title + "\n\nContent:\n" + content;
    }
}
