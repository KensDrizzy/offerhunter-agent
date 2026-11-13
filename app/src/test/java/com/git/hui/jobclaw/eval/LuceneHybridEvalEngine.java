package com.git.hui.jobclaw.eval;

import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.IntPoint;
import org.apache.lucene.document.KnnFloatVectorField;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.index.VectorSimilarityFunction;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.KnnFloatVectorQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.search.similarities.BM25Similarity;
import org.apache.lucene.store.ByteBuffersDirectory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 基于 Lucene 9.12.3 的离线混合检索评测引擎（CJK 二元分词 BM25 + HNSW 向量 + RRF + 多维重排）
 */
public final class LuceneHybridEvalEngine implements AutoCloseable {

    private static final int VECTOR_DIM = 32;
    private static final int RRF_K = 60;

    private static final List<List<String>> SEMANTIC_CONCEPTS = List.of(
            List.of("agent", "智能体", "百炼", "spring ai", "langgraph", "mcp", "react", "工作流"),
            List.of("rag", "知识库", "检索增强", "问答", "投顾", "知识图谱"),
            List.of("lucene", "bm25", "hnsw", "向量", "倒排", "搜索", "检索", "rrf", "rerank", "重排", "ndcg"),
            List.of("支付", "清结算", "清算", "账本", "额度", "预占", "冲正", "乐观锁", "超扣", "银联", "微信支付"),
            List.of("电商", "秒杀", "库存", "交易", "订单", "高并发", "幂等"),
            List.of("银行", "国企", "央企", "央国企", "事业单位", "稳定", "双休", "编制", "长三角"),
            List.of("kubernetes", "docker", "云原生", "容器", "服务网格", "istio", "调度", "paas"),
            List.of("cuda", "vllm", "tensorrt", "推理", "算子", "显存", "kv cache", "加速"),
            List.of("react", "next.js", "typescript", "tailwindcss", "前端", "工作台", "流式", "卡片"),
            List.of("安全", "护栏", "提示词注入", "越狱", "幻觉", "ssrf", "攻防"),
            List.of("游戏", "c++", "战斗服", "帧同步", "多人在线", "端游"),
            List.of("视觉", "slam", "无人机", "边缘", "双目", "计算机视觉", "多模态", "pytorch", "深度学习"),
            List.of("modulith", "模块化", "ddd", "领域驱动", "liquibase", "架构治理"),
            List.of("playwright", "浏览器", "采集", "反爬", "并发池", "无头"),
            List.of("jobrunr", "定时任务", "分布式调度", "物流", "运筹"),
            List.of("车载", "座舱", "语音", "情景记忆", "长期记忆", "多轮对话"),
            List.of("opentelemetry", "micrometer", "可观测", "监控", "span", "追踪", "成本"),
            List.of("电力", "电网", "netty", "websocket", "能源"),
            List.of("教育", "模拟", "追问", "星火"),
            List.of("上海", "杭州", "苏州", "南京", "长三角"),
            List.of("北京"),
            List.of("深圳"),
            List.of("合肥"),
            List.of("博士", "科研", "预训练", "研究员"),
            List.of("硕士", "校招", "秋招", "春招", "应届"),
            List.of("实习", "暑期"),
            List.of("社招", "架构师", "资深", "专家"),
            List.of("java", "spring boot", "spring cloud", "mysql", "redis"),
            List.of("go", "kafka", "rocketmq", "消息队列", "中间件")
    );

    private final ByteBuffersDirectory directory = new ByteBuffersDirectory();
    private final Analyzer analyzer = new CjkBigramWordAnalyzer();
    private final Map<Long, OcInfoEntity> jobStore = new LinkedHashMap<>();
    private DirectoryReader reader;
    private IndexSearcher searcher;

    // AI-GENERATED AIDEV-NOTE: 同库写入 BM25 多字段词项、IntPoint 薪资范围与 KnnFloatVectorField 向量
    public void buildIndex(List<OcInfoEntity> jobs) throws IOException {
        IndexWriterConfig config = new IndexWriterConfig(analyzer);
        config.setSimilarity(new BM25Similarity());
        config.setOpenMode(IndexWriterConfig.OpenMode.CREATE);
        try (IndexWriter writer = new IndexWriter(directory, config)) {
            for (OcInfoEntity job : jobs) {
                jobStore.put(job.getId(), job);
                Document doc = new Document();
                doc.add(new StoredField("id", job.getId()));
                doc.add(new StringField("id_str", String.valueOf(job.getId()), Field.Store.NO));
                doc.add(new TextField("companyName", safe(job.getCompanyName()), Field.Store.NO));
                doc.add(new TextField("companyType", safe(job.getCompanyType()), Field.Store.NO));
                doc.add(new TextField("jobLocation", safe(job.getJobLocation()), Field.Store.NO));
                doc.add(new StringField("education", safe(job.getEducation()), Field.Store.NO));
                doc.add(new TextField("position", safe(job.getPosition()), Field.Store.NO));
                doc.add(new TextField("techTags", safe(job.getTechTags()), Field.Store.NO));
                doc.add(new TextField("remarks", safe(job.getRemarks()), Field.Store.NO));
                int salaryMax = job.getSalaryMax() != null ? job.getSalaryMax() : 999;
                doc.add(new IntPoint("salaryMax", salaryMax));
                float[] vec = embedText(job.getCompanyName() + " " + job.getCompanyType() + " "
                        + job.getJobLocation() + " " + job.getEducation() + " "
                        + job.getRecruitmentType() + " " + job.getPosition() + " "
                        + job.getTechTags() + " " + job.getRemarks());
                doc.add(new KnnFloatVectorField("embedding", vec, VectorSimilarityFunction.COSINE));
                writer.addDocument(doc);
            }
            writer.commit();
        }
        this.reader = DirectoryReader.open(directory);
        this.searcher = new IndexSearcher(this.reader);
        this.searcher.setSimilarity(new BM25Similarity());
    }

    // AI-GENERATED AIDEV-NOTE: 执行结构化过滤 + BM25 召回 + HNSW 向量召回 + RRF(k=60) + 多维特征重排
    public List<Long> search(String queryText, String location, Integer minSalary, String education, int topK) throws IOException {
        Query filterQuery = buildHardFilter(location, minSalary, education);

        List<String> terms = tokenizeQuery(queryText);
        BooleanQuery.Builder bm25Builder = new BooleanQuery.Builder();
        for (String term : terms) {
            bm25Builder.add(new BoostQuery(new TermQuery(new Term("position", term)), 3.2f), BooleanClause.Occur.SHOULD);
            bm25Builder.add(new BoostQuery(new TermQuery(new Term("techTags", term)), 2.8f), BooleanClause.Occur.SHOULD);
            bm25Builder.add(new BoostQuery(new TermQuery(new Term("companyName", term)), 2.2f), BooleanClause.Occur.SHOULD);
            bm25Builder.add(new BoostQuery(new TermQuery(new Term("companyType", term)), 1.8f), BooleanClause.Occur.SHOULD);
            bm25Builder.add(new BoostQuery(new TermQuery(new Term("remarks", term)), 1.5f), BooleanClause.Occur.SHOULD);
            bm25Builder.add(new BoostQuery(new TermQuery(new Term("jobLocation", term)), 1.5f), BooleanClause.Occur.SHOULD);
        }
        BooleanQuery lexicalPart = bm25Builder.build();
        BooleanQuery.Builder finalBm25 = new BooleanQuery.Builder();
        if (!lexicalPart.clauses().isEmpty()) {
            finalBm25.add(lexicalPart, BooleanClause.Occur.MUST);
        }
        if (filterQuery != null) {
            finalBm25.add(filterQuery, BooleanClause.Occur.FILTER);
        }
        List<Long> bm25Ids = extractDocIds(searcher.search(finalBm25.build(), 20));

        float[] qVec = embedText(queryText + " " + safe(location) + " " + safe(education));
        Query knnQuery = (filterQuery == null)
                ? new KnnFloatVectorQuery("embedding", qVec, 20)
                : new KnnFloatVectorQuery("embedding", qVec, 20, filterQuery);
        List<Long> knnIds = extractDocIds(searcher.search(knnQuery, 20));

        List<Long> fusedCandidates = EvalMetricsCalculator.reciprocalRankFusion(List.of(bm25Ids, knnIds), RRF_K, 20);
        return rerank(queryText, terms, qVec, fusedCandidates, topK);
    }

    private Query buildHardFilter(String location, Integer minSalary, String education) {
        BooleanQuery.Builder filter = new BooleanQuery.Builder();
        boolean hasClause = false;
        if (location != null && !location.isBlank()) {
            List<String> locTokens = tokenizeQuery(location);
            for (String token : locTokens) {
                filter.add(new TermQuery(new Term("jobLocation", token)), BooleanClause.Occur.MUST);
                hasClause = true;
            }
        }
        if (minSalary != null && minSalary > 0) {
            filter.add(IntPoint.newRangeQuery("salaryMax", minSalary, Integer.MAX_VALUE), BooleanClause.Occur.MUST);
            hasClause = true;
        }
        if (education != null && !education.isBlank()) {
            filter.add(new TermQuery(new Term("education", education.trim())), BooleanClause.Occur.MUST);
            hasClause = true;
        }
        return hasClause ? filter.build() : null;
    }

    private List<Long> rerank(String queryText, List<String> terms, float[] qVec, List<Long> candidates, int topK) {
        String lowerQuery = queryText.toLowerCase(Locale.ROOT);
        record ScoredCandidate(Long id, double score) {}
        List<ScoredCandidate> scored = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            Long id = candidates.get(i);
            OcInfoEntity job = jobStore.get(id);
            if (job == null) {
                continue;
            }
            double rrfBase = 1.0 / (RRF_K + i + 1.0) * 60.0;
            String fullText = (safe(job.getCompanyName()) + " " + safe(job.getCompanyType()) + " "
                    + safe(job.getPosition()) + " " + safe(job.getTechTags()) + " " + safe(job.getRemarks()))
                    .toLowerCase(Locale.ROOT);
            long hitTerms = terms.stream().filter(fullText::contains).count();
            double coverage = terms.isEmpty() ? 0.0 : (double) hitTerms / terms.size();
            float[] docVec = embedText(fullText + " " + safe(job.getJobLocation()) + " " + safe(job.getEducation()));
            double cosine = cosine(qVec, docVec);
            double tagBonus = 0.0;
            for (String tag : safe(job.getTechTags()).toLowerCase(Locale.ROOT).split(",")) {
                String trimmed = tag.trim();
                if (!trimmed.isEmpty() && lowerQuery.contains(trimmed)) {
                    tagBonus += 0.18;
                }
            }
            scored.add(new ScoredCandidate(id, rrfBase + coverage * 1.4 + cosine * 1.2 + tagBonus));
        }
        scored.sort(Comparator.comparingDouble(ScoredCandidate::score).reversed());
        return scored.stream().limit(topK).map(ScoredCandidate::id).toList();
    }

    private List<Long> extractDocIds(TopDocs topDocs) throws IOException {
        List<Long> ids = new ArrayList<>(topDocs.scoreDocs.length);
        for (ScoreDoc sd : topDocs.scoreDocs) {
            Document doc = searcher.storedFields().document(sd.doc);
            ids.add(doc.getField("id").numericValue().longValue());
        }
        return ids;
    }

    private float[] embedText(String text) {
        float[] vec = new float[VECTOR_DIM];
        String normalized = safe(text).toLowerCase(Locale.ROOT);
        for (int i = 0; i < SEMANTIC_CONCEPTS.size() && i < VECTOR_DIM - 1; i++) {
            int hits = 0;
            for (String kw : SEMANTIC_CONCEPTS.get(i)) {
                if (normalized.contains(kw)) {
                    hits++;
                }
            }
            if (hits > 0) {
                vec[i] = (float) (1.0 + Math.log1p(hits));
            }
        }
        vec[VECTOR_DIM - 1] = 0.05f;
        double norm = 0.0;
        for (float v : vec) {
            norm += v * v;
        }
        norm = Math.sqrt(norm);
        for (int i = 0; i < vec.length; i++) {
            vec[i] = (float) (vec[i] / norm);
        }
        return vec;
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
        }
        return dot;
    }

    static List<String> tokenizeQuery(String text) {
        Set<String> tokens = new LinkedHashSet<>();
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String s = text.toLowerCase(Locale.ROOT);
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (isAsciiWordChar(c)) {
                int start = i;
                while (i < s.length() && isAsciiWordChar(s.charAt(i))) {
                    i++;
                }
                tokens.add(s.substring(start, i));
            } else if (isCjk(c)) {
                if (i + 1 < s.length() && isCjk(s.charAt(i + 1))) {
                    tokens.add(s.substring(i, i + 2));
                } else {
                    tokens.add(String.valueOf(c));
                }
                i++;
            } else {
                i++;
            }
        }
        return List.copyOf(tokens);
    }

    private static boolean isAsciiWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '+' || c == '.';
    }

    private static boolean isCjk(char c) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A;
    }

    private static String safe(String val) {
        return val == null ? "" : val;
    }

    @Override
    public void close() throws IOException {
        if (reader != null) {
            reader.close();
        }
        directory.close();
    }

    private static final class CjkBigramWordAnalyzer extends Analyzer {
        @Override
        protected TokenStreamComponents createComponents(String fieldName) {
            return new TokenStreamComponents(new CjkBigramTokenizer());
        }
    }

    private static final class CjkBigramTokenizer extends Tokenizer {
        private final CharTermAttribute termAttr = addAttribute(CharTermAttribute.class);
        private List<String> buffer = List.of();
        private int cursor = 0;

        @Override
        public boolean incrementToken() throws IOException {
            clearAttributes();
            if (cursor == 0 && buffer.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                char[] tmp = new char[256];
                int len;
                while ((len = input.read(tmp)) != -1) {
                    sb.append(tmp, 0, len);
                }
                buffer = tokenizeQuery(sb.toString());
            }
            if (cursor >= buffer.size()) {
                return false;
            }
            String token = buffer.get(cursor++);
            termAttr.append(token);
            return true;
        }

        @Override
        public void reset() throws IOException {
            super.reset();
            buffer = List.of();
            cursor = 0;
        }
    }
}
