package com.git.hui.jobclaw.plugins.jobs;

import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.IntPoint;
import org.apache.lucene.document.KnnFloatVectorField;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.FieldInfo;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.IndexableField;
import org.apache.lucene.index.LeafReaderContext;
import org.apache.lucene.index.Term;
import org.apache.lucene.index.VectorSimilarityFunction;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.BoostQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.KnnFloatVectorQuery;
import org.apache.lucene.search.MatchAllDocsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.SearcherFactory;
import org.apache.lucene.search.SearcherManager;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.search.similarities.BM25Similarity;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.model.Model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 基于 Apache Lucene 9.12.3 的本地持久化混合职位检索引擎。
 * 支持结构化硬条件过滤、带字段权重的 BM25 稀疏检索、可选 HNSW 稠密向量检索、RRF(k=60) 融合与多维精排。
 *
 * // AI-GENERATED AIDEV-NOTE: 结合布尔硬过滤、加权 BM25、可选 KnnFloatVectorField、RRF 与 Rerank
 */
public class HybridJobSearchEngine implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(HybridJobSearchEngine.class);

    public static final float BOOST_POSITION = 2.5f;
    public static final float BOOST_COMPANY_NAME = 2.0f;
    public static final float BOOST_TECH_TAGS = 2.0f;
    public static final float BOOST_ANNOUNCEMENT = 1.0f;
    public static final int CANDIDATE_POOL_SIZE = 50;

    private static final String F_OC_ID = "ocId";
    private static final String F_OC_ID_LONG = "ocIdLong";
    private static final String F_DRAFT_ID = "draftId";
    private static final String F_STATE = "state";
    private static final String F_COMPANY_NAME = "companyName";
    private static final String F_POSITION = "position";
    private static final String F_TECH_TAGS = "techTags";
    private static final String F_JOB_ANNOUNCEMENT = "jobAnnouncement";
    private static final String F_COMPANY_TYPE_EXACT = "companyType_exact";
    private static final String F_COMPANY_TYPE_STORED = "companyTypeStored";
    private static final String F_INDUSTRY_EXACT = "industry_exact";
    private static final String F_INDUSTRY_STORED = "industryStored";
    private static final String F_LOCATION_EXACT = "location_exact";
    private static final String F_LOCATION_STORED = "locationStored";
    private static final String F_EDUCATION_EXACT = "education_exact";
    private static final String F_EDUCATION_STORED = "educationStored";
    private static final String F_EXPERIENCE_EXACT = "experience_exact";
    private static final String F_EXPERIENCE_STORED = "experienceStored";
    private static final String F_RECRUIT_TYPE_EXACT = "recruitmentType_exact";
    private static final String F_RECRUIT_TYPE_STORED = "recruitmentTypeStored";
    private static final String F_RECRUIT_TARGET = "recruitmentTarget";
    private static final String F_DELIVERY_PROGRESS = "deliveryProgress";
    private static final String F_SALARY = "salaryStored";
    private static final String F_SALARY_MIN = "salaryMin";
    private static final String F_SALARY_MAX = "salaryMax";
    private static final String F_SALARY_MIN_STORED = "salaryMinStored";
    private static final String F_SALARY_MAX_STORED = "salaryMaxStored";
    private static final String F_DEADLINE = "deadline";
    private static final String F_RELATED_LINK = "relatedLink";
    private static final String F_REFERRAL_CODE = "internalReferralCode";
    private static final String F_REMARKS = "remarks";
    private static final String F_REMARKS_TEXT = "remarksText";
    private static final String F_COMPANY_TYPE_TEXT = "companyTypeText";
    private static final String F_LOCATION_TEXT = "locationText";
    private static final String F_LAST_UPDATED_MS = "lastUpdatedTimeMs";
    private static final String F_CREATE_TIME_MS = "createTimeMs";
    private static final String F_UPDATE_TIME_MS = "updateTimeMs";
    private static final String F_EMBEDDING = "embedding";

    private static final Pattern SALARY_K_PATTERN =
            Pattern.compile("(\\d{1,3})\\s*[kK千]?(?:\\s*[-~至到—]\\s*(\\d{1,3})\\s*[kK千]?)?");

    @FunctionalInterface
    public interface EmbeddingFunction {
        float[] embed(String userId, String text);
    }

    public record SearchResult(List<ScoredJob> hits, int totalCandidates, boolean vectorUsed) {
        public List<OcJobInfo> jobs() {
            return hits.stream().map(ScoredJob::job).toList();
        }
    }

    private final Path indexDir;
    private final CjkBigramAnalyzer analyzer;
    private final Directory directory;
    private final IndexWriter indexWriter;
    private final SearcherManager searcherManager;
    private final EmbeddingFunction embeddingFunction;
    private final JobReranker jobReranker;
    private final AtomicInteger vectorDimension = new AtomicInteger(0);
    private final AtomicLong maxIndexedOcId = new AtomicLong(0L);
    private final Object writeLock = new Object();

    public HybridJobSearchEngine(Path indexDir) throws IOException {
        this(indexDir, (EmbeddingFunction) null, new LocalMultiDimJobReranker());
    }

    public HybridJobSearchEngine(Path indexDir, ModelProviders modelProviders, JobReranker jobReranker) throws IOException {
        this(indexDir, buildModelProvidersEmbeddingFn(modelProviders), jobReranker);
    }

    public HybridJobSearchEngine(Path indexDir, EmbeddingModel embeddingModel, JobReranker jobReranker) throws IOException {
        this(indexDir, embeddingModel == null ? null : (userId, text) -> embeddingModel.embed(text), jobReranker);
    }

    public HybridJobSearchEngine(Path indexDir, EmbeddingFunction embeddingFunction, JobReranker jobReranker) throws IOException {
        this.indexDir = Objects.requireNonNull(indexDir, "indexDir must not be null").toAbsolutePath().normalize();
        Files.createDirectories(this.indexDir);
        this.analyzer = new CjkBigramAnalyzer();
        this.directory = FSDirectory.open(this.indexDir);
        IndexWriterConfig iwc = new IndexWriterConfig(this.analyzer);
        iwc.setSimilarity(new BM25Similarity());
        iwc.setOpenMode(IndexWriterConfig.OpenMode.CREATE_OR_APPEND);
        this.indexWriter = new IndexWriter(this.directory, iwc);
        this.indexWriter.commit();
        this.searcherManager = new SearcherManager(this.indexWriter, new SearcherFactory() {
            @Override
            public IndexSearcher newSearcher(org.apache.lucene.index.IndexReader reader,
                                             org.apache.lucene.index.IndexReader previousReader) {
                IndexSearcher searcher = new IndexSearcher(reader);
                searcher.setSimilarity(new BM25Similarity());
                return searcher;
            }
        });
        this.embeddingFunction = embeddingFunction;
        this.jobReranker = Objects.requireNonNullElseGet(jobReranker, LocalMultiDimJobReranker::new);
        detectExistingIndexMetadata();
    }

    public static EmbeddingFunction buildModelProvidersEmbeddingFn(ModelProviders modelProviders) {
        if (modelProviders == null) {
            return null;
        }
        return (userId, text) -> {
            if (text == null || text.isBlank()) {
                return null;
            }
            String targetUser = (userId == null || userId.isBlank()) ? ModelProviders.DEFAULT_PREFERENCE : userId;
            try {
                Model model = modelProviders.getModel(targetUser, ModelConfig.ModelType.EMBEDDING);
                if (model instanceof EmbeddingModel embeddingModel) {
                    return embeddingModel.embed(text);
                }
            } catch (Exception e) {
                log.debug("[HybridSearch] Embedding model unavailable for user={}, fallback to BM25: {}",
                        targetUser, e.getMessage());
            }
            return null;
        };
    }

    public Path getIndexDir() {
        return indexDir;
    }

    public CjkBigramAnalyzer getAnalyzer() {
        return analyzer;
    }

    public long getMaxIndexedOcId() {
        return maxIndexedOcId.get();
    }

    public int docCount() {
        IndexSearcher searcher = null;
        try {
            searcherManager.maybeRefresh();
            searcher = searcherManager.acquire();
            return searcher.getIndexReader().numDocs();
        } catch (IOException e) {
            return 0;
        } finally {
            releaseQuietly(searcher);
        }
    }

    public void indexJob(OcJobInfo job) {
        if (job == null || job.getId() == null) {
            return;
        }
        indexJobs(List.of(job));
    }

    public void indexJobs(Collection<? extends OcJobInfo> jobs) {
        if (jobs == null || jobs.isEmpty()) {
            return;
        }
        synchronized (writeLock) {
            try {
                for (OcJobInfo job : jobs) {
                    if (job == null || job.getId() == null) {
                        continue;
                    }
                    Integer state = job.getState();
                    if (state != null && state != 1) {
                        indexWriter.deleteDocuments(new Term(F_OC_ID, String.valueOf(job.getId())));
                        continue;
                    }
                    Document doc = toDocument(job);
                    indexWriter.updateDocument(new Term(F_OC_ID, String.valueOf(job.getId())), doc);
                    final long idVal = job.getId();
                    maxIndexedOcId.updateAndGet(cur -> Math.max(cur, idVal));
                }
                indexWriter.commit();
                searcherManager.maybeRefreshBlocking();
            } catch (IOException e) {
                throw new IllegalStateException("Failed to index jobs into Lucene", e);
            }
        }
    }

    public void deleteJob(Long ocId) {
        if (ocId == null) {
            return;
        }
        synchronized (writeLock) {
            try {
                indexWriter.deleteDocuments(new Term(F_OC_ID, String.valueOf(ocId)));
                indexWriter.commit();
                searcherManager.maybeRefreshBlocking();
            } catch (IOException e) {
                throw new IllegalStateException("Failed to delete job from Lucene: " + ocId, e);
            }
        }
    }

    public Optional<OcJobInfo> findById(Long ocId) {
        if (ocId == null) {
            return Optional.empty();
        }
        IndexSearcher searcher = null;
        try {
            searcherManager.maybeRefresh();
            searcher = searcherManager.acquire();
            TopDocs topDocs = searcher.search(new TermQuery(new Term(F_OC_ID, String.valueOf(ocId))), 1);
            if (topDocs.scoreDocs.length == 0) {
                return Optional.empty();
            }
            Document doc = searcher.storedFields().document(topDocs.scoreDocs[0].doc);
            return Optional.of(fromDocument(doc));
        } catch (IOException e) {
            log.warn("[HybridSearch] Failed to lookup ocId={}", ocId, e);
            return Optional.empty();
        } finally {
            releaseQuietly(searcher);
        }
    }

    public SearchResult search(JobSearchQuery query) {
        Objects.requireNonNull(query, "JobSearchQuery must not be null");
        IndexSearcher searcher = null;
        try {
            searcherManager.maybeRefresh();
            searcher = searcherManager.acquire();
            if (searcher.getIndexReader().numDocs() == 0) {
                return new SearchResult(List.of(), 0, false);
            }

            Query hardFilter = buildHardFilterQuery(query);
            Query bm25TextQuery = buildWeightedBm25Query(query);

            BooleanQuery.Builder sparseBuilder = new BooleanQuery.Builder();
            if (hardFilter != null) {
                sparseBuilder.add(hardFilter, BooleanClause.Occur.MUST);
            }
            if (bm25TextQuery != null) {
                sparseBuilder.add(bm25TextQuery, BooleanClause.Occur.MUST);
            } else if (hardFilter == null) {
                sparseBuilder.add(new MatchAllDocsQuery(), BooleanClause.Occur.MUST);
            }

            int poolSize = Math.max(CANDIDATE_POOL_SIZE, query.topN() * 3);
            TopDocs bm25TopDocs = searcher.search(sparseBuilder.build(), poolSize);

            Map<Long, OcJobInfo> loadedDocs = new HashMap<>();
            List<ReciprocalRankFusion.RankedHit> bm25Hits = new ArrayList<>(bm25TopDocs.scoreDocs.length);
            for (ScoreDoc sd : bm25TopDocs.scoreDocs) {
                Document doc = searcher.storedFields().document(sd.doc);
                OcJobInfo job = fromDocument(doc);
                loadedDocs.put(job.getId(), job);
                bm25Hits.add(new ReciprocalRankFusion.RankedHit(job.getId(), sd.score));
            }

            List<ReciprocalRankFusion.RankedHit> vectorHits = List.of();
            boolean vectorUsed = false;
            String semanticText = query.combinedSemanticQuery();
            if (!semanticText.isBlank() && embeddingFunction != null && hasVectorIndex(searcher)) {
                float[] queryVec = safeEmbed(query.userId(), semanticText);
                if (isValidVector(queryVec, vectorDimension.get())) {
                    try {
                        Query knnQuery = hardFilter != null
                                ? new KnnFloatVectorQuery(F_EMBEDDING, queryVec, poolSize, hardFilter)
                                : new KnnFloatVectorQuery(F_EMBEDDING, queryVec, poolSize);
                        TopDocs vecTopDocs = searcher.search(knnQuery, poolSize);
                        List<ReciprocalRankFusion.RankedHit> vHits = new ArrayList<>(vecTopDocs.scoreDocs.length);
                        for (ScoreDoc sd : vecTopDocs.scoreDocs) {
                            Document doc = searcher.storedFields().document(sd.doc);
                            OcJobInfo job = fromDocument(doc);
                            loadedDocs.putIfAbsent(job.getId(), job);
                            vHits.add(new ReciprocalRankFusion.RankedHit(job.getId(), sd.score));
                        }
                        vectorHits = vHits;
                        vectorUsed = true;
                    } catch (Exception vecEx) {
                        log.debug("[HybridSearch] Vector KNN query skipped due to error: {}", vecEx.getMessage());
                    }
                }
            }

            List<ReciprocalRankFusion.FusedHit> fused = ReciprocalRankFusion.fuse(
                    bm25Hits, vectorHits, ReciprocalRankFusion.DEFAULT_K);
            if (fused.isEmpty()) {
                return new SearchResult(List.of(), 0, vectorUsed);
            }

            List<ScoredJob> candidates = new ArrayList<>(fused.size());
            for (ReciprocalRankFusion.FusedHit f : fused) {
                OcJobInfo job = loadedDocs.get(f.ocId());
                if (job != null) {
                    candidates.add(new ScoredJob(job, f.rrfScore(), f.rrfScore(), f.bm25Rank(), f.vectorRank(), "rrf"));
                }
            }

            List<ScoredJob> reranked = jobReranker.rerank(query, candidates, query.topN());
            return new SearchResult(reranked, candidates.size(), vectorUsed);
        } catch (IOException e) {
            throw new IllegalStateException("Hybrid job search failed", e);
        } finally {
            releaseQuietly(searcher);
        }
    }

    private Query buildHardFilterQuery(JobSearchQuery q) {
        BooleanQuery.Builder filter = new BooleanQuery.Builder();
        boolean hasClause = false;

        filter.add(new TermQuery(new Term(F_STATE, "1")), BooleanClause.Occur.MUST);

        if (!q.locations().isEmpty()) {
            BooleanQuery.Builder locOr = new BooleanQuery.Builder();
            int count = 0;
            for (String loc : q.locations()) {
                for (String norm : expandLocationTokens(loc)) {
                    locOr.add(new TermQuery(new Term(F_LOCATION_EXACT, norm)), BooleanClause.Occur.SHOULD);
                    count++;
                }
            }
            if (count > 0) {
                locOr.setMinimumNumberShouldMatch(1);
                filter.add(locOr.build(), BooleanClause.Occur.MUST);
                hasClause = true;
            }
        }

        if (!q.companyTypes().isEmpty()) {
            BooleanQuery.Builder typeOr = new BooleanQuery.Builder();
            int count = 0;
            for (String ct : q.companyTypes()) {
                String norm = normalizeFacet(ct);
                if (!norm.isEmpty()) {
                    typeOr.add(new TermQuery(new Term(F_COMPANY_TYPE_EXACT, norm)), BooleanClause.Occur.SHOULD);
                    count++;
                }
            }
            if (count > 0) {
                typeOr.setMinimumNumberShouldMatch(1);
                filter.add(typeOr.build(), BooleanClause.Occur.MUST);
                hasClause = true;
            }
        }

        if (!q.industries().isEmpty()) {
            BooleanQuery.Builder indOr = new BooleanQuery.Builder();
            int count = 0;
            for (String ind : q.industries()) {
                for (String part : splitMultiValue(ind)) {
                    indOr.add(new TermQuery(new Term(F_INDUSTRY_EXACT, normalizeFacet(part))), BooleanClause.Occur.SHOULD);
                    count++;
                }
            }
            if (count > 0) {
                indOr.setMinimumNumberShouldMatch(1);
                filter.add(indOr.build(), BooleanClause.Occur.MUST);
                hasClause = true;
            }
        }

        if (!q.recruitmentTypes().isEmpty()) {
            BooleanQuery.Builder rtOr = new BooleanQuery.Builder();
            int count = 0;
            for (String rt : q.recruitmentTypes()) {
                for (String part : splitMultiValue(rt)) {
                    rtOr.add(new TermQuery(new Term(F_RECRUIT_TYPE_EXACT, normalizeFacet(part))), BooleanClause.Occur.SHOULD);
                    count++;
                }
            }
            if (count > 0) {
                rtOr.setMinimumNumberShouldMatch(1);
                filter.add(rtOr.build(), BooleanClause.Occur.MUST);
                hasClause = true;
            }
        }

        if (q.education() != null && !q.education().isBlank() && !"不限".equals(q.education().trim())) {
            String normEdu = normalizeEducation(q.education());
            if (!normEdu.isEmpty()) {
                filter.add(new TermQuery(new Term(F_EDUCATION_EXACT, normEdu)), BooleanClause.Occur.MUST);
                hasClause = true;
            }
        }

        if (q.minSalary() != null && q.minSalary() > 0) {
            filter.add(IntPoint.newRangeQuery(F_SALARY_MAX, q.minSalary(), Integer.MAX_VALUE), BooleanClause.Occur.MUST);
            hasClause = true;
        }

        if (q.maxSalary() != null && q.maxSalary() > 0) {
            filter.add(IntPoint.newRangeQuery(F_SALARY_MIN, 0, q.maxSalary()), BooleanClause.Occur.MUST);
            hasClause = true;
        }

        return hasClause ? filter.build() : new TermQuery(new Term(F_STATE, "1"));
    }

    private Query buildWeightedBm25Query(JobSearchQuery q) {
        String combined = q.combinedSemanticQuery();
        if (combined.isBlank()) {
            return null;
        }
        Set<String> terms = new LinkedHashSet<>(analyzer.tokenize(F_POSITION, combined));
        if (terms.isEmpty()) {
            return null;
        }

        BooleanQuery.Builder textBuilder = new BooleanQuery.Builder();
        for (String term : terms) {
            textBuilder.add(new BoostQuery(new TermQuery(new Term(F_POSITION, term)), BOOST_POSITION),
                    BooleanClause.Occur.SHOULD);
            textBuilder.add(new BoostQuery(new TermQuery(new Term(F_COMPANY_NAME, term)), BOOST_COMPANY_NAME),
                    BooleanClause.Occur.SHOULD);
            textBuilder.add(new BoostQuery(new TermQuery(new Term(F_TECH_TAGS, term)), BOOST_TECH_TAGS),
                    BooleanClause.Occur.SHOULD);
            textBuilder.add(new BoostQuery(new TermQuery(new Term(F_COMPANY_TYPE_TEXT, term)), 1.6f),
                    BooleanClause.Occur.SHOULD);
            textBuilder.add(new BoostQuery(new TermQuery(new Term(F_LOCATION_TEXT, term)), 1.4f),
                    BooleanClause.Occur.SHOULD);
            textBuilder.add(new BoostQuery(new TermQuery(new Term(F_REMARKS_TEXT, term)), 1.3f),
                    BooleanClause.Occur.SHOULD);
            textBuilder.add(new BoostQuery(new TermQuery(new Term(F_JOB_ANNOUNCEMENT, term)), BOOST_ANNOUNCEMENT),
                    BooleanClause.Occur.SHOULD);
            textBuilder.add(new BoostQuery(new TermQuery(new Term(F_RECRUIT_TARGET, term)), 1.2f),
                    BooleanClause.Occur.SHOULD);
        }
        textBuilder.setMinimumNumberShouldMatch(1);
        return textBuilder.build();
    }

    private Document toDocument(OcJobInfo job) {
        Document doc = new Document();
        doc.add(new StringField(F_OC_ID, String.valueOf(job.getId()), Field.Store.YES));
        doc.add(new StoredField(F_OC_ID_LONG, job.getId()));
        if (job.getDraftId() != null) {
            doc.add(new StoredField(F_DRAFT_ID, job.getDraftId()));
        }
        doc.add(new StringField(F_STATE, "1", Field.Store.YES));

        String companyName = safe(job.getCompanyName());
        String position = safe(job.getPosition());
        String techTags = safe(job.getTechTags());
        String announcement = safe(job.getJobAnnouncement());
        String recruitmentTarget = safe(job.getRecruitmentTarget());

        doc.add(new TextField(F_COMPANY_NAME, companyName, Field.Store.YES));
        doc.add(new TextField(F_POSITION, position, Field.Store.YES));
        doc.add(new TextField(F_TECH_TAGS, techTags, Field.Store.YES));
        doc.add(new TextField(F_JOB_ANNOUNCEMENT, announcement, Field.Store.YES));
        doc.add(new TextField(F_RECRUIT_TARGET, recruitmentTarget, Field.Store.YES));

        String companyType = safe(job.getCompanyType());
        doc.add(new StoredField(F_COMPANY_TYPE_STORED, companyType));
        doc.add(new TextField(F_COMPANY_TYPE_TEXT, companyType, Field.Store.NO));
        for (String token : splitMultiValue(companyType)) {
            doc.add(new StringField(F_COMPANY_TYPE_EXACT, normalizeFacet(token), Field.Store.NO));
        }

        String industry = safe(job.getCompanyIndustry());
        doc.add(new StoredField(F_INDUSTRY_STORED, industry));
        if (!industry.isEmpty()) {
            doc.add(new StringField(F_INDUSTRY_EXACT, normalizeFacet(industry), Field.Store.NO));
            for (String token : splitMultiValue(industry)) {
                doc.add(new StringField(F_INDUSTRY_EXACT, normalizeFacet(token), Field.Store.NO));
            }
        }

        String location = safe(job.getJobLocation());
        doc.add(new StoredField(F_LOCATION_STORED, location));
        doc.add(new TextField(F_LOCATION_TEXT, location, Field.Store.NO));
        for (String locToken : expandLocationTokens(location)) {
            doc.add(new StringField(F_LOCATION_EXACT, locToken, Field.Store.NO));
        }

        String education = safe(job.getEducation());
        doc.add(new StoredField(F_EDUCATION_STORED, education));
        String normEdu = normalizeEducation(education);
        if (!normEdu.isEmpty()) {
            doc.add(new StringField(F_EDUCATION_EXACT, normEdu, Field.Store.NO));
        }

        String experience = safe(job.getExperience());
        doc.add(new StoredField(F_EXPERIENCE_STORED, experience));
        if (!experience.isEmpty()) {
            doc.add(new StringField(F_EXPERIENCE_EXACT, normalizeFacet(experience), Field.Store.NO));
        }

        String recruitmentType = safe(job.getRecruitmentType());
        doc.add(new StoredField(F_RECRUIT_TYPE_STORED, recruitmentType));
        for (String token : splitMultiValue(recruitmentType)) {
            doc.add(new StringField(F_RECRUIT_TYPE_EXACT, normalizeFacet(token), Field.Store.NO));
        }

        String salaryStr = safe(job.getSalary());
        doc.add(new StoredField(F_SALARY, salaryStr));
        int[] salaryBounds = resolveSalaryBounds(job.getSalaryMin(), job.getSalaryMax(), salaryStr);
        if (salaryBounds != null) {
            doc.add(new IntPoint(F_SALARY_MIN, salaryBounds[0]));
            doc.add(new IntPoint(F_SALARY_MAX, salaryBounds[1]));
            doc.add(new StoredField(F_SALARY_MIN_STORED, salaryBounds[0]));
            doc.add(new StoredField(F_SALARY_MAX_STORED, salaryBounds[1]));
        }

        doc.add(new StoredField(F_DELIVERY_PROGRESS, safe(job.getDeliveryProgress())));
        doc.add(new StoredField(F_DEADLINE, safe(job.getDeadline())));
        doc.add(new StoredField(F_RELATED_LINK, safe(job.getRelatedLink())));
        doc.add(new StoredField(F_REFERRAL_CODE, safe(job.getInternalReferralCode())));
        String remarks = safe(job.getRemarks());
        doc.add(new StoredField(F_REMARKS, remarks));
        doc.add(new TextField(F_REMARKS_TEXT, remarks, Field.Store.NO));

        if (job.getLastUpdatedTime() != null) {
            doc.add(new StoredField(F_LAST_UPDATED_MS, job.getLastUpdatedTime().getTime()));
        }
        if (job.getCreateTime() != null) {
            doc.add(new StoredField(F_CREATE_TIME_MS, job.getCreateTime().getTime()));
        }
        if (job.getUpdateTime() != null) {
            doc.add(new StoredField(F_UPDATE_TIME_MS, job.getUpdateTime().getTime()));
        }

        if (embeddingFunction != null) {
            String embeddingText = buildEmbeddingSourceText(job);
            float[] vector = safeEmbed(ModelProviders.DEFAULT_PREFERENCE, embeddingText);
            if (vector != null && vector.length > 0 && hasNonZeroNorm(vector)) {
                int expectedDim = vectorDimension.compareAndSet(0, vector.length)
                        ? vector.length
                        : vectorDimension.get();
                if (vector.length == expectedDim) {
                    doc.add(new KnnFloatVectorField(F_EMBEDDING, vector, VectorSimilarityFunction.COSINE));
                }
            }
        }
        return doc;
    }

    private OcJobInfo fromDocument(Document doc) {
        Long id = getLong(doc, F_OC_ID_LONG);
        if (id == null) {
            String idStr = doc.get(F_OC_ID);
            id = idStr != null ? Long.parseLong(idStr) : null;
        }
        return new IndexedOcJobInfo(
                id,
                getLong(doc, F_DRAFT_ID),
                doc.get(F_COMPANY_NAME),
                doc.get(F_COMPANY_TYPE_STORED),
                doc.get(F_INDUSTRY_STORED),
                doc.get(F_LOCATION_STORED),
                doc.get(F_RECRUIT_TYPE_STORED),
                doc.get(F_RECRUIT_TARGET),
                doc.get(F_POSITION),
                doc.get(F_DELIVERY_PROGRESS),
                getDate(doc, F_LAST_UPDATED_MS),
                doc.get(F_DEADLINE),
                doc.get(F_RELATED_LINK),
                doc.get(F_JOB_ANNOUNCEMENT),
                doc.get(F_REFERRAL_CODE),
                doc.get(F_REMARKS),
                1,
                getDate(doc, F_CREATE_TIME_MS),
                getDate(doc, F_UPDATE_TIME_MS),
                doc.get(F_SALARY),
                getInt(doc, F_SALARY_MIN_STORED),
                getInt(doc, F_SALARY_MAX_STORED),
                doc.get(F_EDUCATION_STORED),
                doc.get(F_EXPERIENCE_STORED),
                doc.get(F_TECH_TAGS)
        );
    }

    private void detectExistingIndexMetadata() {
        IndexSearcher searcher = null;
        try {
            searcher = searcherManager.acquire();
            for (LeafReaderContext leaf : searcher.getIndexReader().leaves()) {
                FieldInfo fi = leaf.reader().getFieldInfos().fieldInfo(F_EMBEDDING);
                if (fi != null && fi.hasVectorValues() && fi.getVectorDimension() > 0) {
                    vectorDimension.compareAndSet(0, fi.getVectorDimension());
                    break;
                }
            }
        } catch (IOException e) {
            log.debug("[HybridSearch] Could not inspect existing index metadata: {}", e.getMessage());
        } finally {
            releaseQuietly(searcher);
        }
    }

    private boolean hasVectorIndex(IndexSearcher searcher) {
        if (vectorDimension.get() <= 0) {
            return false;
        }
        for (LeafReaderContext leaf : searcher.getIndexReader().leaves()) {
            FieldInfo fi = leaf.reader().getFieldInfos().fieldInfo(F_EMBEDDING);
            if (fi != null && fi.hasVectorValues()) {
                return true;
            }
        }
        return false;
    }

    private float[] safeEmbed(String userId, String text) {
        if (embeddingFunction == null || text == null || text.isBlank()) {
            return null;
        }
        try {
            return embeddingFunction.embed(userId, text);
        } catch (Exception e) {
            log.debug("[HybridSearch] Embedding call failed, fallback to BM25: {}", e.getMessage());
            return null;
        }
    }

    private static boolean isValidVector(float[] vec, int expectedDim) {
        return vec != null && vec.length > 0 && vec.length == expectedDim && hasNonZeroNorm(vec);
    }

    private static boolean hasNonZeroNorm(float[] vec) {
        double sumSq = 0.0d;
        for (float v : vec) {
            if (!Float.isFinite(v)) {
                return false;
            }
            sumSq += (double) v * v;
        }
        return sumSq > 1e-12d;
    }

    private static String buildEmbeddingSourceText(OcJobInfo job) {
        String announcement = safe(job.getJobAnnouncement());
        if (announcement.length() > 600) {
            announcement = announcement.substring(0, 600);
        }
        String remarks = safe(job.getRemarks());
        if (remarks.length() > 600) {
            remarks = remarks.substring(0, 600);
        }
        return String.join(" | ",
                safe(job.getCompanyName()),
                safe(job.getCompanyType()),
                safe(job.getPosition()),
                safe(job.getTechTags()),
                safe(job.getJobLocation()),
                safe(job.getEducation()),
                safe(job.getRecruitmentType()),
                safe(job.getRecruitmentTarget()),
                remarks,
                announcement);
    }

    static int[] resolveSalaryBounds(Integer salaryMin, Integer salaryMax, String salaryText) {
        if (salaryMin != null || salaryMax != null) {
            int min = salaryMin != null ? salaryMin : salaryMax;
            int max = salaryMax != null ? salaryMax : salaryMin;
            return new int[]{Math.min(min, max), Math.max(min, max)};
        }
        if (salaryText == null || salaryText.isBlank() || salaryText.contains("面议")) {
            return null;
        }
        Matcher matcher = SALARY_K_PATTERN.matcher(salaryText);
        if (matcher.find()) {
            int first = Integer.parseInt(matcher.group(1));
            int second = matcher.group(2) != null ? Integer.parseInt(matcher.group(2)) : first;
            return new int[]{Math.min(first, second), Math.max(first, second)};
        }
        return null;
    }

    static Set<String> expandLocationTokens(String locationText) {
        Set<String> tokens = new LinkedHashSet<>();
        if (locationText == null || locationText.isBlank()) {
            return tokens;
        }
        for (String part : locationText.split("[,，/、;；|\\-\\s]+")) {
            String t = part.trim().toLowerCase(Locale.ROOT);
            if (t.isEmpty()) {
                continue;
            }
            tokens.add(t);
            if (t.length() > 2 && (t.endsWith("市") || t.endsWith("省") || t.endsWith("区"))) {
                tokens.add(t.substring(0, t.length() - 1));
            }
        }
        return tokens;
    }

    static String normalizeEducation(String edu) {
        if (edu == null || edu.isBlank()) {
            return "";
        }
        String t = edu.trim();
        if (t.contains("博")) {
            return "博士";
        }
        if (t.contains("硕") || t.contains("研究生")) {
            return "硕士";
        }
        if (t.contains("本")) {
            return "本科";
        }
        if (t.contains("专")) {
            return "专科";
        }
        if (t.contains("不限")) {
            return "不限";
        }
        return t.toLowerCase(Locale.ROOT);
    }

    private static List<String> splitMultiValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String p : raw.split("[,，/、;；|\\s]+")) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    private static String normalizeFacet(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static Long getLong(Document doc, String field) {
        IndexableField f = doc.getField(field);
        return (f != null && f.numericValue() != null) ? f.numericValue().longValue() : null;
    }

    private static Integer getInt(Document doc, String field) {
        IndexableField f = doc.getField(field);
        return (f != null && f.numericValue() != null) ? f.numericValue().intValue() : null;
    }

    private static Date getDate(Document doc, String field) {
        Long ms = getLong(doc, field);
        return ms != null ? new Date(ms) : null;
    }

    private void releaseQuietly(IndexSearcher searcher) {
        if (searcher != null) {
            try {
                searcherManager.release(searcher);
            } catch (IOException ignored) {
            }
        }
    }

    @Override
    public void close() {
        synchronized (writeLock) {
            try {
                searcherManager.close();
            } catch (Exception e) {
                log.warn("Error closing Lucene SearcherManager", e);
            }
            try {
                indexWriter.close();
            } catch (Exception e) {
                log.warn("Error closing Lucene IndexWriter", e);
            }
            try {
                directory.close();
            } catch (Exception e) {
                log.warn("Error closing Lucene Directory", e);
            }
        }
    }

    record IndexedOcJobInfo(
            Long id,
            Long draftId,
            String companyName,
            String companyType,
            String companyIndustry,
            String jobLocation,
            String recruitmentType,
            String recruitmentTarget,
            String position,
            String deliveryProgress,
            Date lastUpdatedTime,
            String deadline,
            String relatedLink,
            String jobAnnouncement,
            String internalReferralCode,
            String remarks,
            Integer state,
            Date createTime,
            Date updateTime,
            String salary,
            Integer salaryMin,
            Integer salaryMax,
            String education,
            String experience,
            String techTags
    ) implements OcJobInfo {
        @Override public Long getId() { return id; }
        @Override public Long getDraftId() { return draftId; }
        @Override public String getCompanyName() { return companyName; }
        @Override public String getCompanyType() { return companyType; }
        @Override public String getCompanyIndustry() { return companyIndustry; }
        @Override public String getJobLocation() { return jobLocation; }
        @Override public String getRecruitmentType() { return recruitmentType; }
        @Override public String getRecruitmentTarget() { return recruitmentTarget; }
        @Override public String getPosition() { return position; }
        @Override public String getDeliveryProgress() { return deliveryProgress; }
        @Override public Date getLastUpdatedTime() { return lastUpdatedTime; }
        @Override public String getDeadline() { return deadline; }
        @Override public String getRelatedLink() { return relatedLink; }
        @Override public String getJobAnnouncement() { return jobAnnouncement; }
        @Override public String getInternalReferralCode() { return internalReferralCode; }
        @Override public String getRemarks() { return remarks; }
        @Override public Integer getState() { return state; }
        @Override public Date getCreateTime() { return createTime; }
        @Override public Date getUpdateTime() { return updateTime; }
        @Override public String getSalary() { return salary == null ? "" : salary; }
        @Override public Integer getSalaryMin() { return salaryMin; }
        @Override public Integer getSalaryMax() { return salaryMax; }
        @Override public String getEducation() { return education == null ? "" : education; }
        @Override public String getExperience() { return experience == null ? "" : experience; }
        @Override public String getTechTags() { return techTags == null ? "" : techTags; }
    }
}
