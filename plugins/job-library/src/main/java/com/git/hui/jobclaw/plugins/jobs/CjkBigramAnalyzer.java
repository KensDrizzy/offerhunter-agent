package com.git.hui.jobclaw.plugins.jobs;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionIncrementAttribute;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 轻量级中英文混合分词器（CJK 二元切分 + ASCII 词项提取 + 驼峰子词展开）。
 * 保留 C++、C#、.NET 等带符号技术栈词项，无需外部词典包即可支持职位名称、技术栈标签与中文 JD 检索。
 *
 * // AI-GENERATED AIDEV-NOTE: CJK 二元切分并保留 C++/C#/.NET 词项，严守单调偏移量
 */
public final class CjkBigramAnalyzer extends Analyzer {

    @Override
    protected TokenStreamComponents createComponents(String fieldName) {
        return new TokenStreamComponents(new CjkBigramTokenizer());
    }

    /**
     * 将输入文本切分为词项列表，供构建查询与单测核验复用。
     */
    public List<String> tokenize(String fieldName, String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> terms = new ArrayList<>();
        try (var stream = tokenStream(fieldName, text)) {
            CharTermAttribute termAttr = stream.addAttribute(CharTermAttribute.class);
            stream.reset();
            while (stream.incrementToken()) {
                terms.add(termAttr.toString());
            }
            stream.end();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to tokenize text", e);
        }
        return terms;
    }

    private record SliceToken(String term, int startOffset, int endOffset, int posInc) {
    }

    static final class CjkBigramTokenizer extends Tokenizer {

        private final CharTermAttribute termAttr = addAttribute(CharTermAttribute.class);
        private final OffsetAttribute offsetAttr = addAttribute(OffsetAttribute.class);
        private final PositionIncrementAttribute posIncAttr = addAttribute(PositionIncrementAttribute.class);

        private List<SliceToken> tokens = List.of();
        private int cursor = 0;
        private int finalOffset = 0;

        @Override
        public boolean incrementToken() {
            clearAttributes();
            if (cursor >= tokens.size()) {
                return false;
            }
            SliceToken tok = tokens.get(cursor++);
            termAttr.setEmpty().append(tok.term());
            offsetAttr.setOffset(correctOffset(tok.startOffset()), correctOffset(tok.endOffset()));
            posIncAttr.setPositionIncrement(tok.posInc());
            return true;
        }

        @Override
        public void end() throws IOException {
            super.end();
            int endOff = correctOffset(finalOffset);
            offsetAttr.setOffset(endOff, endOff);
        }

        @Override
        public void reset() throws IOException {
            super.reset();
            String text = readAll(this.input);
            this.finalOffset = text.length();
            this.tokens = extractTokens(text);
            this.cursor = 0;
        }

        private static String readAll(Reader reader) throws IOException {
            StringBuilder sb = new StringBuilder();
            char[] buf = new char[1024];
            int n;
            while ((n = reader.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
            return sb.toString();
        }

        private static List<SliceToken> extractTokens(String text) {
            List<SliceToken> raw = new ArrayList<>();
            int len = text.length();
            int i = 0;
            while (i < len) {
                char ch = text.charAt(i);
                if (isCjk(ch)) {
                    int start = i;
                    while (i < len && isCjk(text.charAt(i))) {
                        i++;
                    }
                    int cjkLen = i - start;
                    if (cjkLen == 1) {
                        raw.add(new SliceToken(text.substring(start, i), start, i, 1));
                    } else {
                        for (int j = start; j < i - 1; j++) {
                            raw.add(new SliceToken(text.substring(j, j + 2), j, j + 2, 1));
                        }
                    }
                } else if (isDotTechStart(text, i)) {
                    int start = i;
                    i++; // 跳过前导 '.'
                    while (i < len && (isAsciiAlphaNum(text.charAt(i))
                            || text.charAt(i) == '+'
                            || text.charAt(i) == '#')) {
                        i++;
                    }
                    String word = text.substring(start, i);
                    raw.add(new SliceToken(word.toLowerCase(Locale.ROOT), start, i, 1));
                } else if (isAsciiAlphaNum(ch)) {
                    int start = i;
                    while (i < len && (isAsciiAlphaNum(text.charAt(i))
                            || ((text.charAt(i) == '+' || text.charAt(i) == '#') && i > start))) {
                        i++;
                    }
                    String word = text.substring(start, i);
                    String lower = word.toLowerCase(Locale.ROOT);
                    raw.add(new SliceToken(lower, start, i, 1));
                    emitCamelSubTokens(word, start, raw);
                } else {
                    i++;
                }
            }
            raw.sort(Comparator.comparingInt(SliceToken::startOffset)
                    .thenComparingInt(SliceToken::endOffset));
            List<SliceToken> normalized = new ArrayList<>(raw.size());
            int prevStart = -1;
            for (SliceToken tok : raw) {
                int posInc = (tok.startOffset() == prevStart) ? 0 : 1;
                normalized.add(new SliceToken(tok.term(), tok.startOffset(), tok.endOffset(), posInc));
                prevStart = tok.startOffset();
            }
            return normalized;
        }

        private static void emitCamelSubTokens(String word, int baseOffset, List<SliceToken> out) {
            if (word.length() < 4) {
                return;
            }
            List<int[]> parts = new ArrayList<>();
            int partStart = 0;
            for (int k = 1; k < word.length(); k++) {
                char prev = word.charAt(k - 1);
                char curr = word.charAt(k);
                if (Character.isLowerCase(prev) && Character.isUpperCase(curr)) {
                    parts.add(new int[]{partStart, k});
                    partStart = k;
                }
            }
            if (!parts.isEmpty()) {
                parts.add(new int[]{partStart, word.length()});
                for (int[] span : parts) {
                    if (span[1] - span[0] >= 2) {
                        String sub = word.substring(span[0], span[1]).toLowerCase(Locale.ROOT);
                        out.add(new SliceToken(
                                sub,
                                baseOffset + span[0],
                                baseOffset + span[1],
                                span[0] == 0 ? 0 : 1
                        ));
                    }
                }
            }
        }

        private static boolean isCjk(char ch) {
            Character.UnicodeScript script = Character.UnicodeScript.of(ch);
            return script == Character.UnicodeScript.HAN
                    || script == Character.UnicodeScript.HIRAGANA
                    || script == Character.UnicodeScript.KATAKANA
                    || script == Character.UnicodeScript.HANGUL;
        }

        private static boolean isDotTechStart(String text, int index) {
            int len = text.length();
            if (text.charAt(index) != '.' || index + 1 >= len || !isAsciiAlpha(text.charAt(index + 1))) {
                return false;
            }
            if (index == 0 || !isAsciiAlphaNum(text.charAt(index - 1))) {
                return true;
            }
            // 兼容 ASP.NET 等复合写法，将其中的 .NET 保留为独立技术栈词项
            return index + 4 <= len
                    && text.regionMatches(true, index, ".net", 0, 4)
                    && (index + 4 == len || !isAsciiAlphaNum(text.charAt(index + 4)));
        }

        private static boolean isAsciiAlpha(char ch) {
            return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
        }

        private static boolean isAsciiAlphaNum(char ch) {
            return isAsciiAlpha(ch) || (ch >= '0' && ch <= '9');
        }
    }
}
