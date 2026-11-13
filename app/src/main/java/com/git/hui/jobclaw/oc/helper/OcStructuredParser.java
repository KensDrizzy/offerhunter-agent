package com.git.hui.jobclaw.oc.helper;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 职位结构化字段（薪资区间、学历、经验、技能标签）解析工具
 * AI-GENERATED AIDEV-NOTE: 统一在清洗与入库阶段折算月薪 K 值与标准化标签，支撑硬过滤与混合检索。
 */
public final class OcStructuredParser {

    private static final Pattern K_RANGE_PATTERN = Pattern.compile(
            "(?i)(\\d{1,3}(?:\\.\\d+)?)\\s*[kK千]?\\s*[-~至到]\\s*(\\d{1,3}(?:\\.\\d+)?)\\s*[kK千]");
    private static final Pattern W_YEAR_RANGE_PATTERN = Pattern.compile(
            "(?i)(\\d{1,3}(?:\\.\\d+)?)\\s*[wW万]?\\s*[-~至到]\\s*(\\d{1,3}(?:\\.\\d+)?)\\s*[wW万](?:/年|每年|年薪)?");
    private static final Pattern RAW_MONTH_RANGE_PATTERN = Pattern.compile(
            "(\\d{4,6})\\s*[-~至到]\\s*(\\d{4,6})\\s*(?:元)?(?:/月|每月)?");
    private static final Pattern DAY_RANGE_PATTERN = Pattern.compile(
            "(\\d{2,4})\\s*[-~至到]\\s*(\\d{2,4})\\s*元?\\s*[/每]天");
    private static final Pattern SINGLE_K_PATTERN = Pattern.compile("(?i)(\\d{1,3}(?:\\.\\d+)?)\\s*[kK千]");

    private static final Map<String, List<String>> CANONICAL_TECH_TAGS = new LinkedHashMap<>();

    static {
        CANONICAL_TECH_TAGS.put("Java", List.of("java", "jvm", "jdk"));
        CANONICAL_TECH_TAGS.put("Spring Boot", List.of("spring boot", "springboot"));
        CANONICAL_TECH_TAGS.put("Spring Cloud", List.of("spring cloud", "springcloud"));
        CANONICAL_TECH_TAGS.put("Spring AI", List.of("spring ai", "springai"));
        CANONICAL_TECH_TAGS.put("LangGraph4J", List.of("langgraph4j", "langgraph"));
        CANONICAL_TECH_TAGS.put("Golang", List.of("golang", "go开发", "go工程师", "go语言"));
        CANONICAL_TECH_TAGS.put("Python", List.of("python", "fastapi", "django", "pytorch"));
        CANONICAL_TECH_TAGS.put("C++", List.of("c++", "cpp"));
        CANONICAL_TECH_TAGS.put("Rust", List.of("rust"));
        CANONICAL_TECH_TAGS.put("TypeScript", List.of("typescript", "ts"));
        CANONICAL_TECH_TAGS.put("React", List.of("react", "next.js", "nextjs"));
        CANONICAL_TECH_TAGS.put("Vue", List.of("vue", "nuxt"));
        CANONICAL_TECH_TAGS.put("MySQL", List.of("mysql", "postgresql", "数据库"));
        CANONICAL_TECH_TAGS.put("Redis", List.of("redis"));
        CANONICAL_TECH_TAGS.put("Kafka", List.of("kafka", "rocketmq", "消息队列"));
        CANONICAL_TECH_TAGS.put("Lucene", List.of("lucene", "elasticsearch", "检索"));
        CANONICAL_TECH_TAGS.put("Kubernetes", List.of("kubernetes", "k8s", "docker", "云原生"));
        CANONICAL_TECH_TAGS.put("大模型", List.of("大模型", "llm", "gpt", "deepseek", "aigc"));
        CANONICAL_TECH_TAGS.put("Agent", List.of("agent", "智能体", "multi-agent", "mcp", "rag"));
        CANONICAL_TECH_TAGS.put("算法", List.of("算法", "机器学习", "深度学习", "nlp", "搜广推", "cv"));
        CANONICAL_TECH_TAGS.put("大数据", List.of("大数据", "数据开发", "flink", "spark", "数仓"));
        CANONICAL_TECH_TAGS.put("后端", List.of("后端", "服务端", "后台开发", "软件开发", "研发工程师"));
        CANONICAL_TECH_TAGS.put("前端", List.of("前端", "web开发", "h5"));
        CANONICAL_TECH_TAGS.put("客户端", List.of("android", "安卓", "ios", "鸿蒙", "客户端"));
        CANONICAL_TECH_TAGS.put("测试", List.of("测试", "测开", "qa"));
        CANONICAL_TECH_TAGS.put("运维", List.of("运维", "sre", "devops"));
        CANONICAL_TECH_TAGS.put("嵌入式", List.of("嵌入式", "单片机", "硬件", "fpga", "芯片"));
        CANONICAL_TECH_TAGS.put("产品经理", List.of("产品经理", "ai产品", "产品策划"));
    }

    private OcStructuredParser() {
    }

    public record SalaryRange(Integer minK, Integer maxK) {
    }

    public static SalaryRange parseSalaryRange(String rawSalary) {
        if (StringUtils.isBlank(rawSalary)) {
            return new SalaryRange(null, null);
        }
        String text = rawSalary.trim();
        if (text.contains("面议") || text.contains("待定") || text.contains("保密")) {
            return new SalaryRange(null, null);
        }

        Matcher kMatcher = K_RANGE_PATTERN.matcher(text);
        if (kMatcher.find()) {
            int min = Math.round(Float.parseFloat(kMatcher.group(1)));
            int max = Math.round(Float.parseFloat(kMatcher.group(2)));
            return ordered(min, max);
        }

        Matcher wMatcher = W_YEAR_RANGE_PATTERN.matcher(text);
        if (wMatcher.find()) {
            float minW = Float.parseFloat(wMatcher.group(1));
            float maxW = Float.parseFloat(wMatcher.group(2));
            // 若带“/月”则按万元/月折算 K，否则默认按年薪万元折算月薪 K
            if (text.contains("/月") || text.contains("每月")) {
                return ordered(Math.round(minW * 10), Math.round(maxW * 10));
            }
            return ordered(Math.max(1, Math.round(minW * 10 / 12f)), Math.max(1, Math.round(maxW * 10 / 12f)));
        }

        Matcher dayMatcher = DAY_RANGE_PATTERN.matcher(text);
        if (dayMatcher.find()) {
            int minDay = Integer.parseInt(dayMatcher.group(1));
            int maxDay = Integer.parseInt(dayMatcher.group(2));
            int minK = Math.max(1, Math.round(minDay * 22f / 1000f));
            int maxK = Math.max(minK, Math.round(maxDay * 22f / 1000f));
            return ordered(minK, maxK);
        }

        Matcher rawMonthMatcher = RAW_MONTH_RANGE_PATTERN.matcher(text);
        if (rawMonthMatcher.find()) {
            int min = Math.round(Integer.parseInt(rawMonthMatcher.group(1)) / 1000f);
            int max = Math.round(Integer.parseInt(rawMonthMatcher.group(2)) / 1000f);
            return ordered(min, max);
        }

        Matcher singleKMatcher = SINGLE_K_PATTERN.matcher(text);
        if (singleKMatcher.find()) {
            int val = Math.round(Float.parseFloat(singleKMatcher.group(1)));
            return new SalaryRange(val, val);
        }

        return new SalaryRange(null, null);
    }

    private static SalaryRange ordered(int a, int b) {
        return a <= b ? new SalaryRange(a, b) : new SalaryRange(b, a);
    }

    public static String normalizeEducation(String rawEducation, String remarks) {
        String source = StringUtils.isNotBlank(rawEducation) ? rawEducation.trim() : StringUtils.defaultString(remarks);
        if (StringUtils.isBlank(source)) {
            return "";
        }
        if (source.contains("博士")) {
            return "博士";
        }
        if (source.contains("硕士") || source.contains("研究生")) {
            return "硕士";
        }
        if (source.contains("本科") || source.contains("学士")) {
            return "本科";
        }
        if (source.contains("大专") || source.contains("专科")) {
            return "专科";
        }
        if (source.contains("不限")) {
            return "不限";
        }
        if (StringUtils.isNotBlank(rawEducation)) {
            return truncate(rawEducation.trim(), 64);
        }
        return "";
    }

    public static String normalizeExperience(String rawExperience, String recruitmentType, String recruitmentTarget) {
        if (StringUtils.isNotBlank(rawExperience)) {
            String exp = rawExperience.trim();
            if (exp.contains("实习") || exp.contains("在校")) {
                return "实习";
            }
            if (exp.contains("应届") || exp.contains("校招") || exp.contains("毕业生")) {
                return "应届";
            }
            return truncate(exp, 64);
        }
        String type = StringUtils.defaultString(recruitmentType);
        String target = StringUtils.defaultString(recruitmentTarget);
        if (type.contains("实习")) {
            return "实习";
        }
        if (type.contains("秋招") || type.contains("春招") || type.contains("校招") || target.contains("毕业生")) {
            return "应届";
        }
        if (type.contains("社招")) {
            return "社招经验";
        }
        return "";
    }

    public static String extractTechTags(String position, String remarks, String industry, String existingTags) {
        Set<String> tags = new LinkedHashSet<>();
        if (StringUtils.isNotBlank(existingTags)) {
            for (String item : existingTags.split("[,，;/\\s]+")) {
                if (StringUtils.isNotBlank(item)) {
                    tags.add(item.trim());
                }
            }
        }
        String combined = (StringUtils.defaultString(position) + " "
                + StringUtils.defaultString(remarks) + " "
                + StringUtils.defaultString(industry)).toLowerCase(Locale.ROOT);
        for (Map.Entry<String, List<String>> entry : CANONICAL_TECH_TAGS.entrySet()) {
            for (String alias : entry.getValue()) {
                if (combined.contains(alias)) {
                    tags.add(entry.getKey());
                    break;
                }
            }
        }
        if (tags.isEmpty() && StringUtils.isNotBlank(position)) {
            for (String token : position.split("[/、,，;；|]+")) {
                String trimmed = token.trim();
                if (!trimmed.isEmpty() && trimmed.length() <= 24) {
                    tags.add(trimmed);
                }
                if (tags.size() >= 5) {
                    break;
                }
            }
        }
        List<String> result = new ArrayList<>(tags);
        return truncate(String.join(",", result), 512);
    }

    public static String truncate(String val, int maxLen) {
        if (val == null) {
            return "";
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
