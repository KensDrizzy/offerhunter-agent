package com.git.hui.jobclaw.eval;

import com.git.hui.jobclaw.agents.checkpoint.LangGraphCheckpointEntity;
import com.git.hui.jobclaw.agents.checkpoint.LangGraphCheckpointRepository;
import com.git.hui.jobclaw.agents.hitl.DraftHitlReviewEntity;
import com.git.hui.jobclaw.agents.hitl.DraftHitlReviewRepository;
import com.git.hui.jobclaw.constants.common.BaseStateEnum;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;
import com.git.hui.jobclaw.llm.dao.entity.LlmInvocationEntity;
import com.git.hui.jobclaw.llm.dao.entity.LlmRequestEntity;
import com.git.hui.jobclaw.llm.dao.repository.LlmInvocationRepository;
import com.git.hui.jobclaw.llm.dao.repository.LlmOverviewStats;
import com.git.hui.jobclaw.llm.dao.repository.LlmRequestRepository;
import com.git.hui.jobclaw.oc.dao.entity.OcDraftEntity;
import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import com.git.hui.jobclaw.oc.dao.entity.UserJobApplicationEntity;
import com.git.hui.jobclaw.oc.dao.repository.OcDraftRepository;
import com.git.hui.jobclaw.oc.dao.repository.OcRepository;
import com.git.hui.jobclaw.oc.dao.repository.UserJobApplicationRepository;
import com.git.hui.jobclaw.oc.mcp.token.McpApiTokenEntity;
import com.git.hui.jobclaw.oc.mcp.token.McpApiTokenRepository;
import com.git.hui.jobclaw.user.dao.entity.QuotaLedgerEntity;
import com.git.hui.jobclaw.user.dao.entity.RechargeEntity;
import com.git.hui.jobclaw.user.dao.entity.UserEntity;
import com.git.hui.jobclaw.user.dao.entity.UserQuotaAccountEntity;
import com.git.hui.jobclaw.user.dao.repository.QuotaLedgerRepository;
import com.git.hui.jobclaw.user.dao.repository.RechargeRepository;
import com.git.hui.jobclaw.user.dao.repository.UserQuotaAccountRepository;
import com.git.hui.jobclaw.user.dao.repository.UserRepository;
import com.git.hui.jobclaw.web.model.req.DraftSearchReq;
import com.git.hui.jobclaw.web.model.req.OcSearchReq;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.util.CollectionUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 零外部数据库依赖的 Spring Data JPA 内存契约桩工厂
 * AI-GENERATED AIDEV-NOTE: 基于 JDK 动态代理模拟乐观锁、唯一索引、事务回滚与多词 OR-LIKE 查询语义。
 */
final class InMemoryJpaRepositoryStubs {

    private InMemoryJpaRepositoryStubs() {
    }

    /**
     * 支持 PROPAGATION_REQUIRED / PROPAGATION_REQUIRES_NEW 与异常回滚补偿的轻量内存事务管理器
     */
    static final class InMemoryTransactionManager extends AbstractPlatformTransactionManager {

        private static final ThreadLocal<TxFrame> CURRENT_TX = new ThreadLocal<>();

        static void registerUndo(Runnable undoAction) {
            TxFrame frame = CURRENT_TX.get();
            if (frame != null && undoAction != null) {
                frame.undoActions.add(undoAction);
            }
        }

        @Override
        protected Object doGetTransaction() {
            return new TxObject(CURRENT_TX.get());
        }

        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return ((TxObject) transaction).frame != null;
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) throws TransactionException {
            TxFrame fresh = new TxFrame();
            ((TxObject) transaction).frame = fresh;
            CURRENT_TX.set(fresh);
        }

        @Override
        protected Object doSuspend(Object transaction) throws TransactionException {
            TxFrame prev = CURRENT_TX.get();
            CURRENT_TX.remove();
            ((TxObject) transaction).frame = null;
            return prev;
        }

        @Override
        protected void doResume(Object transaction, Object suspendedResources) throws TransactionException {
            CURRENT_TX.set((TxFrame) suspendedResources);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) throws TransactionException {
            TxObject txObj = (TxObject) status.getTransaction();
            if (txObj.frame != null) {
                txObj.frame.undoActions.clear();
            }
            CURRENT_TX.remove();
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) throws TransactionException {
            TxObject txObj = (TxObject) status.getTransaction();
            if (txObj.frame != null) {
                List<Runnable> actions = txObj.frame.undoActions;
                for (int i = actions.size() - 1; i >= 0; i--) {
                    actions.get(i).run();
                }
                actions.clear();
            }
            CURRENT_TX.remove();
        }

        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            TxObject txObj = (TxObject) transaction;
            if (CURRENT_TX.get() == txObj.frame) {
                CURRENT_TX.remove();
            }
        }

        private static final class TxFrame {
            private final List<Runnable> undoActions = new ArrayList<>();
        }

        private static final class TxObject {
            private TxFrame frame;

            private TxObject(TxFrame frame) {
                this.frame = frame;
            }
        }
    }

    static final class InMemoryTable<E, ID> {
        private final Class<E> entityType;
        private final Function<E, ID> idGetter;
        private final BiConsumer<E, ID> idSetter;
        private final Supplier<ID> idGenerator;
        private final Function<E, Long> versionGetter;
        private final BiConsumer<E, Long> versionSetter;
        private final List<Function<E, Object>> uniqueExtractors;
        private final Object lock = new Object();
        private final Map<ID, E> rows = new ConcurrentHashMap<>();

        InMemoryTable(Class<E> entityType,
                      Function<E, ID> idGetter,
                      BiConsumer<E, ID> idSetter,
                      Supplier<ID> idGenerator,
                      Function<E, Long> versionGetter,
                      BiConsumer<E, Long> versionSetter,
                      List<Function<E, Object>> uniqueExtractors) {
            this.entityType = entityType;
            this.idGetter = idGetter;
            this.idSetter = idSetter;
            this.idGenerator = idGenerator;
            this.versionGetter = versionGetter;
            this.versionSetter = versionSetter;
            this.uniqueExtractors = uniqueExtractors == null ? List.of() : List.copyOf(uniqueExtractors);
        }

        E copyOf(E src) {
            if (src == null) {
                return null;
            }
            try {
                E clone = entityType.getDeclaredConstructor().newInstance();
                ReflectionUtils.shallowCopyFieldState(src, clone);
                return clone;
            } catch (Exception e) {
                throw new IllegalStateException("克隆实体失败: " + entityType.getName(), e);
            }
        }

        E save(E entity) {
            Objects.requireNonNull(entity, "entity must not be null");
            synchronized (lock) {
                ID id = idGetter.apply(entity);
                for (Function<E, Object> extractor : uniqueExtractors) {
                    Object key = extractor.apply(entity);
                    if (key == null) {
                        continue;
                    }
                    for (Map.Entry<ID, E> entry : rows.entrySet()) {
                        if ((id == null || !Objects.equals(id, entry.getKey()))
                                && Objects.equals(key, extractor.apply(entry.getValue()))) {
                            throw new DataIntegrityViolationException(
                                    "Unique index violation on " + entityType.getSimpleName() + ": " + key);
                        }
                    }
                }

                if (id == null || !rows.containsKey(id)) {
                    if (id != null && versionGetter != null) {
                        throw new ObjectOptimisticLockingFailureException(entityType, id);
                    }
                    if (id == null) {
                        id = idGenerator.get();
                        idSetter.accept(entity, id);
                    }
                    if (versionGetter != null) {
                        Long initVer = versionGetter.apply(entity);
                        versionSetter.accept(entity, initVer == null ? 0L : initVer);
                    }
                    E stored = copyOf(entity);
                    rows.put(id, stored);
                    final ID insertedId = id;
                    InMemoryTransactionManager.registerUndo(() -> {
                        synchronized (lock) {
                            rows.remove(insertedId);
                        }
                    });
                    return copyOf(stored);
                }

                E prevSnapshot = copyOf(rows.get(id));
                if (versionGetter != null) {
                    Long expectedVer = versionGetter.apply(entity);
                    Long actualVer = versionGetter.apply(prevSnapshot);
                    if (!Objects.equals(expectedVer, actualVer)) {
                        throw new ObjectOptimisticLockingFailureException(entityType, id);
                    }
                    long nextVer = (actualVer == null ? 0L : actualVer) + 1L;
                    versionSetter.accept(entity, nextVer);
                }
                E nextSnapshot = copyOf(entity);
                rows.put(id, nextSnapshot);
                final ID updatedId = id;
                InMemoryTransactionManager.registerUndo(() -> {
                    synchronized (lock) {
                        rows.put(updatedId, prevSnapshot);
                    }
                });
                return copyOf(nextSnapshot);
            }
        }

        List<E> saveAll(Iterable<E> entities) {
            List<E> res = new ArrayList<>();
            if (entities != null) {
                for (E e : entities) {
                    res.add(save(e));
                }
            }
            return res;
        }

        Optional<E> findById(ID id) {
            if (id == null) {
                return Optional.empty();
            }
            synchronized (lock) {
                return Optional.ofNullable(copyOf(rows.get(id)));
            }
        }

        List<E> findAll() {
            synchronized (lock) {
                List<E> list = new ArrayList<>(rows.size());
                for (E val : rows.values()) {
                    list.add(copyOf(val));
                }
                return list;
            }
        }

        List<E> findAllById(Iterable<ID> ids) {
            if (ids == null) {
                return List.of();
            }
            synchronized (lock) {
                List<E> list = new ArrayList<>();
                for (ID id : ids) {
                    E e = rows.get(id);
                    if (e != null) {
                        list.add(copyOf(e));
                    }
                }
                return list;
            }
        }

        long count() {
            synchronized (lock) {
                return rows.size();
            }
        }

        void deleteById(ID id) {
            if (id == null) {
                return;
            }
            synchronized (lock) {
                E removed = rows.remove(id);
                if (removed != null) {
                    final E snap = copyOf(removed);
                    InMemoryTransactionManager.registerUndo(() -> {
                        synchronized (lock) {
                            rows.put(id, snap);
                        }
                    });
                }
            }
        }

        void deleteAll() {
            synchronized (lock) {
                if (rows.isEmpty()) {
                    return;
                }
                Map<ID, E> backup = new HashMap<>();
                rows.forEach((k, v) -> backup.put(k, copyOf(v)));
                rows.clear();
                InMemoryTransactionManager.registerUndo(() -> {
                    synchronized (lock) {
                        rows.clear();
                        rows.putAll(backup);
                    }
                });
            }
        }

        int updateMatching(Function<E, Boolean> predicate, BiConsumer<ID, E> mutator) {
            synchronized (lock) {
                Map<ID, E> beforeMap = new HashMap<>();
                int updated = 0;
                for (Map.Entry<ID, E> entry : rows.entrySet()) {
                    E current = entry.getValue();
                    if (Boolean.TRUE.equals(predicate.apply(current))) {
                        beforeMap.put(entry.getKey(), copyOf(current));
                        E edited = copyOf(current);
                        mutator.accept(entry.getKey(), edited);
                        rows.put(entry.getKey(), edited);
                        updated++;
                    }
                }
                if (!beforeMap.isEmpty()) {
                    InMemoryTransactionManager.registerUndo(() -> {
                        synchronized (lock) {
                            rows.putAll(beforeMap);
                        }
                    });
                }
                return updated;
            }
        }
    }

    private static Supplier<Long> longSeq() {
        AtomicLong seq = new AtomicLong(100L);
        return seq::incrementAndGet;
    }

    @SuppressWarnings("unchecked")
    private static <R, E, ID> R createProxy(Class<R> repoInterface,
                                            InMemoryTable<E, ID> table,
                                            BiFunction<Method, Object[], Object> customDispatcher) {
        InvocationHandler handler = (proxy, method, args) -> {
            String name = method.getName();
            Object[] safeArgs = args == null ? new Object[0] : args;

            if (method.getDeclaringClass() == Object.class) {
                return switch (name) {
                    case "equals" -> proxy == safeArgs[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> repoInterface.getSimpleName() + "$InMemoryStub";
                    default -> method.invoke(table, safeArgs);
                };
            }

            if (customDispatcher != null) {
                Object customResult = customDispatcher.apply(method, safeArgs);
                if (customResult != UNHANDLED) {
                    return customResult;
                }
            }

            return switch (name) {
                case "save", "saveAndFlush" -> table.save((E) safeArgs[0]);
                case "saveAll", "saveAllAndFlush" -> table.saveAll((Iterable<E>) safeArgs[0]);
                case "flush" -> null;
                case "findById" -> table.findById((ID) safeArgs[0]);
                case "existsById" -> table.findById((ID) safeArgs[0]).isPresent();
                case "findAll" -> {
                    List<E> all = table.findAll();
                    if (safeArgs.length == 1 && safeArgs[0] instanceof Pageable pageable) {
                        yield slicePage(all, pageable);
                    }
                    yield all;
                }
                case "findAllById" -> table.findAllById((Iterable<ID>) safeArgs[0]);
                case "count" -> table.count();
                case "deleteById" -> {
                    table.deleteById((ID) safeArgs[0]);
                    yield null;
                }
                case "delete" -> {
                    E entity = (E) safeArgs[0];
                    if (entity != null) {
                        table.deleteById(table.idGetter.apply(entity));
                    }
                    yield null;
                }
                case "deleteAll", "deleteAllInBatch" -> {
                    if (safeArgs.length == 0) {
                        table.deleteAll();
                    } else if (safeArgs[0] instanceof Iterable<?> it) {
                        for (Object o : it) {
                            table.deleteById(table.idGetter.apply((E) o));
                        }
                    }
                    yield null;
                }
                default -> throw new UnsupportedOperationException(
                        "Unhandled repository method: " + repoInterface.getSimpleName() + "#" + name);
            };
        };
        return (R) Proxy.newProxyInstance(repoInterface.getClassLoader(), new Class<?>[]{repoInterface}, handler);
    }

    private static final Object UNHANDLED = new Object();

    private static <T> Page<T> slicePage(List<T> fullOrderedList, Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return new PageImpl<>(fullOrderedList);
        }
        int start = (int) Math.min(fullOrderedList.size(), pageable.getOffset());
        int end = Math.min(fullOrderedList.size(), start + pageable.getPageSize());
        return new PageImpl<>(fullOrderedList.subList(start, end), pageable, fullOrderedList.size());
    }

    private static boolean containsLike(String field, String kw) {
        if (kw == null || kw.isEmpty()) {
            return true;
        }
        return field != null && field.contains(kw);
    }

    private static boolean anyLike(String field, Collection<String> keywords) {
        if (CollectionUtils.isEmpty(keywords)) {
            return true;
        }
        for (String kw : keywords) {
            if (field != null && kw != null && field.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesInterestFilter(OcInfoEntity e, UserInterestRecommendReq req) {
        if (req == null) {
            return true;
        }
        if (!anyLike(e.getCompanyType(), req.getCompanyTypeList())) {
            return false;
        }
        if (!anyLike(e.getCompanyIndustry(), req.getCompanyIndustryList())) {
            return false;
        }
        if (!anyLike(e.getJobLocation(), req.getJobLocationList())) {
            return false;
        }
        if (req.getRecruitmentTarget() != null && !req.getRecruitmentTarget().isEmpty()
                && !containsLike(e.getRecruitmentTarget(), req.getRecruitmentTarget())) {
            return false;
        }
        if (!anyLike(e.getRecruitmentType(), req.getRecruitmentTypeList())) {
            return false;
        }
        return anyLike(e.getPosition(), req.getPositionList());
    }

    static OcRepository createOcRepository() {
        InMemoryTable<OcInfoEntity, Long> table = new InMemoryTable<>(
                OcInfoEntity.class, OcInfoEntity::getId, OcInfoEntity::setId, longSeq(), null, null, List.of()
        );
        return createProxy(OcRepository.class, table, (method, args) -> switch (method.getName()) {
            case "existsBySourceIdIsNull" -> table.findAll().stream().anyMatch(e -> e.getSourceId() == null);
            case "findByDraftIdInAndStateNot" -> {
                @SuppressWarnings("unchecked")
                List<Long> draftIds = (List<Long>) args[0];
                Integer excludedState = (Integer) args[1];
                yield table.findAll().stream()
                        .filter(e -> e.getDraftId() != null && draftIds != null && draftIds.contains(e.getDraftId()))
                        .filter(e -> !Objects.equals(e.getState(), excludedState))
                        .toList();
            }
            case "recommend" -> {
                UserInterestRecommendReq req = (UserInterestRecommendReq) args[0];
                List<OcInfoEntity> matched = table.findAll().stream()
                        .filter(e -> Objects.equals(e.getState(), BaseStateEnum.NORMAL_STATE.getValue()))
                        .filter(e -> matchesInterestFilter(e, req))
                        .sorted(Comparator.comparing(OcInfoEntity::getId, Comparator.reverseOrder()))
                        .toList();
                int page = Math.max(1, req.getPage());
                int size = Math.max(1, req.getSize());
                int from = Math.min(matched.size(), (page - 1) * size);
                int to = Math.min(matched.size(), from + size);
                yield PageListVo.of(matched.subList(from, to), matched.size(), req.getPage(), req.getSize());
            }
            case "findIncrementalPublished" -> {
                Long afterOcId = (Long) args[0];
                UserInterestRecommendReq filter = (UserInterestRecommendReq) args[1];
                int limit = (Integer) args[2];
                long cursor = afterOcId == null ? 0L : afterOcId;
                int safeLimit = Math.max(1, Math.min(limit, 500));
                yield table.findAll().stream()
                        .filter(e -> e.getId() != null && e.getId() > cursor)
                        .filter(e -> Objects.equals(e.getState(), BaseStateEnum.NORMAL_STATE.getValue()))
                        .filter(e -> matchesInterestFilter(e, filter))
                        .sorted(Comparator.comparing(OcInfoEntity::getId))
                        .limit(safeLimit)
                        .toList();
            }
            case "listPublishedByPage" -> {
                int page = (Integer) args[0];
                int size = (Integer) args[1];
                int safePage = Math.max(0, page - 1);
                int safeSize = Math.max(1, Math.min(size, 1000));
                List<OcInfoEntity> published = table.findAll().stream()
                        .filter(e -> Objects.equals(e.getState(), BaseStateEnum.NORMAL_STATE.getValue()))
                        .sorted(Comparator.comparing(OcInfoEntity::getId))
                        .toList();
                int from = Math.min(published.size(), safePage * safeSize);
                int to = Math.min(published.size(), from + safeSize);
                yield published.subList(from, to);
            }
            case "findList" -> {
                OcSearchReq req = (OcSearchReq) args[0];
                List<OcInfoEntity> matched = table.findAll().stream()
                        .filter(e -> req.getId() == null || Objects.equals(e.getId(), req.getId()))
                        .filter(e -> req.getState() == null || Objects.equals(e.getState(), req.getState()))
                        .filter(e -> req.getNotState() == null || !Objects.equals(e.getState(), req.getNotState()))
                        .filter(e -> containsLike(e.getCompanyName(), req.getCompanyName()))
                        .filter(e -> containsLike(e.getJobLocation(), req.getJobLocation()))
                        .filter(e -> containsLike(e.getPosition(), req.getPosition()))
                        .sorted(Comparator.comparing(OcInfoEntity::getId, Comparator.reverseOrder()))
                        .toList();
                int page = Math.max(1, req.getPage());
                int size = Math.max(1, req.getSize());
                int from = Math.min(matched.size(), (page - 1) * size);
                int to = Math.min(matched.size(), from + size);
                yield PageListVo.of(matched.subList(from, to), matched.size(), page, size);
            }
            case "searchOcInfoEntitiesByCreateTimeAfterAndState" -> {
                Date after = (Date) args[0];
                Integer state = (Integer) args[1];
                yield table.findAll().stream()
                        .filter(e -> Objects.equals(e.getState(), state))
                        .filter(e -> e.getCreateTime() != null && after != null && e.getCreateTime().after(after))
                        .toList();
            }
            default -> UNHANDLED;
        });
    }

    static OcDraftRepository createOcDraftRepository() {
        InMemoryTable<OcDraftEntity, Long> table = new InMemoryTable<>(
                OcDraftEntity.class, OcDraftEntity::getId, OcDraftEntity::setId, longSeq(), null, null, List.of()
        );
        return createProxy(OcDraftRepository.class, table, (method, args) -> switch (method.getName()) {
            case "existsBySourceIdIsNull" -> table.findAll().stream().anyMatch(e -> e.getSourceId() == null);
            case "findByUniqueKey" -> {
                String companyName = (String) args[0];
                String jobLocation = (String) args[1];
                String lastUpdatedTime = (String) args[2];
                String position = (String) args[3];
                yield table.findAll().stream()
                        .filter(g -> Objects.equals(g.getCompanyName(), companyName))
                        .filter(g -> Objects.equals(g.getJobLocation(), jobLocation))
                        .filter(g -> Objects.equals(g.getLastUpdatedTime(), lastUpdatedTime))
                        .filter(g -> Objects.equals(g.getPosition(), position))
                        .filter(g -> !Objects.equals(g.getState(), -1))
                        .toList();
            }
            case "updateStateById" -> {
                Long id = (Long) args[0];
                Integer state = (Integer) args[1];
                yield table.updateMatching(g -> Objects.equals(g.getId(), id), (k, g) -> g.setState(state));
            }
            case "updateProcessAndStateByIds" -> {
                @SuppressWarnings("unchecked")
                List<Long> ids = (List<Long>) args[0];
                Integer process = (Integer) args[1];
                Integer state = (Integer) args[2];
                yield table.updateMatching(
                        g -> ids != null && ids.contains(g.getId()),
                        (k, g) -> {
                            g.setToProcess(process);
                            g.setState(state);
                        }
                );
            }
            case "findList" -> {
                DraftSearchReq req = (DraftSearchReq) args[0];
                List<Long> draftIds = req.parseDraftIds();
                List<OcDraftEntity> matched = table.findAll().stream()
                        .filter(g -> req.getId() == null || Objects.equals(g.getId(), req.getId()))
                        .filter(g -> draftIds.isEmpty() || draftIds.contains(g.getId()))
                        .filter(g -> req.getState() == null || Objects.equals(g.getState(), req.getState()))
                        .filter(g -> req.getNotState() == null || !Objects.equals(g.getState(), req.getNotState()))
                        .filter(g -> req.getToProcess() == null || Objects.equals(g.getToProcess(), req.getToProcess()))
                        .sorted(Comparator.comparing(OcDraftEntity::getId, Comparator.reverseOrder()))
                        .toList();
                int page = Math.max(1, req.getPage());
                int size = Math.max(1, req.getSize());
                int from = Math.min(matched.size(), (page - 1) * size);
                int to = Math.min(matched.size(), from + size);
                yield PageListVo.of(matched.subList(from, to), matched.size(), page, size);
            }
            default -> UNHANDLED;
        });
    }

    static UserJobApplicationRepository createUserJobApplicationRepository() {
        InMemoryTable<UserJobApplicationEntity, Long> table = new InMemoryTable<>(
                UserJobApplicationEntity.class,
                UserJobApplicationEntity::getId,
                UserJobApplicationEntity::setId,
                longSeq(),
                null,
                null,
                List.of(e -> e.getUserId() != null && e.getOcId() != null ? List.of(e.getUserId(), e.getOcId()) : null)
        );
        Comparator<UserJobApplicationEntity> updateDesc = Comparator
                .comparing(UserJobApplicationEntity::getUpdateTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(UserJobApplicationEntity::getId, Comparator.nullsLast(Comparator.reverseOrder()));

        return createProxy(UserJobApplicationRepository.class, table, (method, args) -> switch (method.getName()) {
            case "findByUserIdAndOcId" -> table.findAll().stream()
                    .filter(e -> Objects.equals(e.getUserId(), args[0]) && Objects.equals(e.getOcId(), args[1]))
                    .findFirst();
            case "findByUserIdAndStateOrderByUpdateTimeDesc" -> table.findAll().stream()
                    .filter(e -> Objects.equals(e.getUserId(), args[0]) && Objects.equals(e.getState(), args[1]))
                    .sorted(updateDesc)
                    .toList();
            case "findByUserIdAndStageAndStateOrderByUpdateTimeDesc" -> table.findAll().stream()
                    .filter(e -> Objects.equals(e.getUserId(), args[0])
                            && Objects.equals(e.getStage(), args[1])
                            && Objects.equals(e.getState(), args[2]))
                    .sorted(updateDesc)
                    .toList();
            case "findByIdAndUserIdAndState" -> table.findAll().stream()
                    .filter(e -> Objects.equals(e.getId(), args[0])
                            && Objects.equals(e.getUserId(), args[1])
                            && Objects.equals(e.getState(), args[2]))
                    .findFirst();
            default -> UNHANDLED;
        });
    }

    static McpApiTokenRepository createMcpApiTokenRepository() {
        InMemoryTable<McpApiTokenEntity, Long> table = new InMemoryTable<>(
                McpApiTokenEntity.class,
                McpApiTokenEntity::getId,
                McpApiTokenEntity::setId,
                longSeq(),
                null,
                null,
                List.of(McpApiTokenEntity::getTokenSha256)
        );
        return createProxy(McpApiTokenRepository.class, table, (method, args) -> switch (method.getName()) {
            case "findByTokenSha256AndState" -> table.findAll().stream()
                    .filter(e -> Objects.equals(e.getTokenSha256(), args[0]) && Objects.equals(e.getState(), args[1]))
                    .findFirst();
            case "findByUserIdAndStateOrderByCreateTimeDesc" -> table.findAll().stream()
                    .filter(e -> Objects.equals(e.getUserId(), args[0]) && Objects.equals(e.getState(), args[1]))
                    .sorted(Comparator.comparing(McpApiTokenEntity::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder())))
                    .toList();
            case "findByIdAndUserId" -> table.findAll().stream()
                    .filter(e -> Objects.equals(e.getId(), args[0]) && Objects.equals(e.getUserId(), args[1]))
                    .findFirst();
            default -> UNHANDLED;
        });
    }

    static UserQuotaAccountRepository createUserQuotaAccountRepository() {
        InMemoryTable<UserQuotaAccountEntity, Long> table = new InMemoryTable<>(
                UserQuotaAccountEntity.class,
                UserQuotaAccountEntity::getId,
                UserQuotaAccountEntity::setId,
                longSeq(),
                UserQuotaAccountEntity::getVersion,
                UserQuotaAccountEntity::setVersion,
                List.of(UserQuotaAccountEntity::getUserId)
        );
        return createProxy(UserQuotaAccountRepository.class, table, (method, args) -> {
            if ("findByUserId".equals(method.getName())) {
                return table.findAll().stream()
                        .filter(e -> Objects.equals(e.getUserId(), args[0]))
                        .findFirst();
            }
            return UNHANDLED;
        });
    }

    static QuotaLedgerRepository createQuotaLedgerRepository() {
        InMemoryTable<QuotaLedgerEntity, Long> table = new InMemoryTable<>(
                QuotaLedgerEntity.class,
                QuotaLedgerEntity::getId,
                QuotaLedgerEntity::setId,
                longSeq(),
                null,
                null,
                List.of(e -> e.getBizId() != null && e.getPhase() != null ? List.of(e.getBizId(), e.getPhase()) : null)
        );
        return createProxy(QuotaLedgerRepository.class, table, (method, args) -> switch (method.getName()) {
            case "findByBizIdAndPhase" -> table.findAll().stream()
                    .filter(e -> Objects.equals(e.getBizId(), args[0]) && Objects.equals(e.getPhase(), args[1]))
                    .findFirst();
            case "findByUserIdOrderByCreateTimeDesc" -> {
                Long userId = (Long) args[0];
                Pageable pageable = (Pageable) args[1];
                List<QuotaLedgerEntity> ordered = table.findAll().stream()
                        .filter(e -> Objects.equals(e.getUserId(), userId))
                        .sorted(Comparator.comparing(QuotaLedgerEntity::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(QuotaLedgerEntity::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                        .toList();
                yield slicePage(ordered, pageable);
            }
            default -> UNHANDLED;
        });
    }

    static RechargeRepository createRechargeRepository() {
        InMemoryTable<RechargeEntity, Long> table = new InMemoryTable<>(
                RechargeEntity.class, RechargeEntity::getId, RechargeEntity::setId, longSeq(), null, null, List.of()
        );
        return createProxy(RechargeRepository.class, table, (method, args) -> switch (method.getName()) {
            case "selectByIdForUpdate" -> table.findById((Long) args[0]).orElse(null);
            case "findByUserIdAndVipLevelAndStatusInOrderByIdDesc" -> {
                Long userId = (Long) args[0];
                Integer vipLevel = (Integer) args[1];
                @SuppressWarnings("unchecked")
                List<Integer> statuses = (List<Integer>) args[2];
                yield table.findAll().stream()
                        .filter(e -> Objects.equals(e.getUserId(), userId)
                                && Objects.equals(e.getVipLevel(), vipLevel)
                                && statuses != null && statuses.contains(e.getStatus()))
                        .sorted(Comparator.comparing(RechargeEntity::getId, Comparator.reverseOrder()))
                        .toList();
            }
            case "findByUserIdAndStatusInOrderByIdDesc" -> {
                Long userId = (Long) args[0];
                @SuppressWarnings("unchecked")
                List<Integer> statuses = (List<Integer>) args[1];
                yield table.findAll().stream()
                        .filter(e -> Objects.equals(e.getUserId(), userId)
                                && statuses != null && statuses.contains(e.getStatus()))
                        .sorted(Comparator.comparing(RechargeEntity::getId, Comparator.reverseOrder()))
                        .toList();
            }
            case "findByStatusAndPrePayExpireTimeBefore" -> {
                Integer status = (Integer) args[0];
                Date expireBefore = (Date) args[1];
                yield table.findAll().stream()
                        .filter(e -> Objects.equals(e.getStatus(), status)
                                && e.getPrePayExpireTime() != null
                                && expireBefore != null
                                && e.getPrePayExpireTime().before(expireBefore))
                        .toList();
            }
            default -> UNHANDLED;
        });
    }

    static LlmInvocationRepository createLlmInvocationRepository() {
        InMemoryTable<LlmInvocationEntity, String> table = new InMemoryTable<>(
                LlmInvocationEntity.class,
                LlmInvocationEntity::getId,
                LlmInvocationEntity::setId,
                () -> UUID.randomUUID().toString(),
                null,
                null,
                List.of()
        );
        return createProxy(LlmInvocationRepository.class, table, (method, args) -> {
            if ("aggregateOverview".equals(method.getName())) {
                String userId = (String) args[0];
                List<LlmInvocationEntity> matched = table.findAll().stream()
                        .filter(i -> userId == null || Objects.equals(i.getJobClawUserId(), userId))
                        .toList();
                long totalCalls = matched.size();
                long successCalls = matched.stream().filter(i -> "SUCCESS".equals(i.getOutcome())).count();
                long totalDurationMs = matched.stream().mapToLong(i -> i.getDurationMs() == null ? 0L : i.getDurationMs()).sum();
                long totalTokens = matched.stream().mapToLong(i -> i.getTotalTokens() == null ? 0L : i.getTotalTokens()).sum();
                BigDecimal totalCost = matched.stream()
                        .map(i -> i.getEstimatedCost() == null ? BigDecimal.ZERO : i.getEstimatedCost())
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                return new LlmOverviewStats(totalCalls, successCalls, totalDurationMs, totalTokens, totalCost);
            }
            return UNHANDLED;
        });
    }

    static LlmRequestRepository createLlmRequestRepository() {
        InMemoryTable<LlmRequestEntity, String> table = new InMemoryTable<>(
                LlmRequestEntity.class,
                LlmRequestEntity::getId,
                LlmRequestEntity::setId,
                () -> UUID.randomUUID().toString(),
                null,
                null,
                List.of()
        );
        return createProxy(LlmRequestRepository.class, table, (method, args) -> {
            if ("findByInvocationIdOrderByCreateTimeAsc".equals(method.getName())) {
                String invocationId = (String) args[0];
                return table.findAll().stream()
                        .filter(r -> Objects.equals(r.getInvocationId(), invocationId))
                        .sorted(Comparator.comparing(LlmRequestEntity::getCreateTime, Comparator.nullsLast(Comparator.naturalOrder())))
                        .toList();
            }
            return UNHANDLED;
        });
    }

    static UserRepository createUserRepository() {
        InMemoryTable<UserEntity, Long> table = new InMemoryTable<>(
                UserEntity.class, UserEntity::getId, UserEntity::setId, longSeq(), null, null, List.of()
        );
        return createProxy(UserRepository.class, table, (method, args) -> switch (method.getName()) {
            case "findByIdIn" -> {
                @SuppressWarnings("unchecked")
                List<Long> ids = (List<Long>) args[0];
                yield table.findAllById(ids);
            }
            case "findByWxId" -> table.findAll().stream()
                    .filter(u -> Objects.equals(u.getWxId(), args[0]))
                    .findFirst().orElse(null);
            case "findByLoginName" -> table.findAll().stream()
                    .filter(u -> Objects.equals(u.getLoginName(), args[0]))
                    .findFirst().orElse(null);
            default -> UNHANDLED;
        });
    }

    static LangGraphCheckpointRepository createLangGraphCheckpointRepository() {
        InMemoryTable<LangGraphCheckpointEntity, Long> table = new InMemoryTable<>(
                LangGraphCheckpointEntity.class,
                LangGraphCheckpointEntity::getId,
                LangGraphCheckpointEntity::setId,
                longSeq(),
                null,
                null,
                List.of(c -> c.getThreadId() != null && c.getCheckpointId() != null
                        ? List.of(c.getThreadId(), c.getCheckpointId()) : null)
        );
        return createProxy(LangGraphCheckpointRepository.class, table, (method, args) -> switch (method.getName()) {
            case "findByThreadIdAndReleasedOrderBySeqNoDesc" -> table.findAll().stream()
                    .filter(c -> Objects.equals(c.getThreadId(), args[0]) && Objects.equals(c.getReleased(), args[1]))
                    .sorted(Comparator.comparing(LangGraphCheckpointEntity::getSeqNo, Comparator.reverseOrder()))
                    .toList();
            case "findFirstByThreadIdAndReleasedOrderBySeqNoDesc" -> table.findAll().stream()
                    .filter(c -> Objects.equals(c.getThreadId(), args[0]) && Objects.equals(c.getReleased(), args[1]))
                    .max(Comparator.comparing(LangGraphCheckpointEntity::getSeqNo));
            case "findByThreadIdAndCheckpointIdAndReleased" -> table.findAll().stream()
                    .filter(c -> Objects.equals(c.getThreadId(), args[0])
                            && Objects.equals(c.getCheckpointId(), args[1])
                            && Objects.equals(c.getReleased(), args[2]))
                    .findFirst();
            case "findByThreadIdAndCheckpointId" -> table.findAll().stream()
                    .filter(c -> Objects.equals(c.getThreadId(), args[0])
                            && Objects.equals(c.getCheckpointId(), args[1]))
                    .findFirst();
            case "findMaxSeqNoByThreadId" -> table.findAll().stream()
                    .filter(c -> Objects.equals(c.getThreadId(), args[0]) && c.getSeqNo() != null)
                    .mapToLong(LangGraphCheckpointEntity::getSeqNo)
                    .max()
                    .orElse(0L);
            case "markReleasedByThreadId" -> table.updateMatching(
                    c -> Objects.equals(c.getThreadId(), args[0]) && Objects.equals(c.getReleased(), 0),
                    (k, c) -> c.setReleased(1)
            );
            default -> UNHANDLED;
        });
    }

    static DraftHitlReviewRepository createDraftHitlReviewRepository() {
        InMemoryTable<DraftHitlReviewEntity, Long> table = new InMemoryTable<>(
                DraftHitlReviewEntity.class,
                DraftHitlReviewEntity::getId,
                DraftHitlReviewEntity::setId,
                longSeq(),
                null,
                null,
                List.of(r -> r.getThreadId() != null && r.getCheckpointId() != null
                        ? List.of(r.getThreadId(), r.getCheckpointId()) : null)
        );
        Comparator<DraftHitlReviewEntity> createDesc = Comparator
                .comparing(DraftHitlReviewEntity::getCreateTime, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(DraftHitlReviewEntity::getId, Comparator.nullsLast(Comparator.reverseOrder()));

        return createProxy(DraftHitlReviewRepository.class, table, (method, args) -> switch (method.getName()) {
            case "findByReviewStatusOrderByCreateTimeDesc" -> {
                String status = (String) args[0];
                List<DraftHitlReviewEntity> list = table.findAll().stream()
                        .filter(r -> Objects.equals(r.getReviewStatus(), status))
                        .sorted(createDesc)
                        .toList();
                if (args.length == 2 && args[1] instanceof Pageable pageable) {
                    yield slicePage(list, pageable);
                }
                yield list;
            }
            case "findByThreadIdAndCheckpointId" -> table.findAll().stream()
                    .filter(r -> Objects.equals(r.getThreadId(), args[0]) && Objects.equals(r.getCheckpointId(), args[1]))
                    .findFirst();
            case "findFirstByThreadIdOrderByIdDesc" -> table.findAll().stream()
                    .filter(r -> Objects.equals(r.getThreadId(), args[0]))
                    .max(Comparator.comparing(DraftHitlReviewEntity::getId));
            default -> UNHANDLED;
        });
    }
}
