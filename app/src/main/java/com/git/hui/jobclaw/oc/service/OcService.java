package com.git.hui.jobclaw.oc.service;

import com.git.hui.jobclaw.constants.oc.OcStateEnum;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.oc.convert.OcConvert;
import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import com.git.hui.jobclaw.oc.dao.repository.OcDraftRepository;
import com.git.hui.jobclaw.oc.dao.repository.OcRepository;
import com.git.hui.jobclaw.oc.helper.OcStructuredParser;
import com.git.hui.jobclaw.util.DateUtil;
import com.git.hui.jobclaw.web.model.req.OcSaveReq;
import com.git.hui.jobclaw.web.model.req.OcSearchReq;
import com.git.hui.jobclaw.web.model.res.OcVo;
import io.micrometer.common.util.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 职位查询与检索共享服务实现
 *
 * @author YiHui
 * @date 2025/7/14
 */
@Slf4j
@Service
public class OcService implements IJobSearchService {
    private final OcDraftRepository draftRepository;
    private final OcRepository ocRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final List<Consumer<OcJobInfo>> publishListeners = new CopyOnWriteArrayList<>();

    @Autowired
    public OcService(OcDraftRepository repository,
                     OcRepository ocRepository,
                     ApplicationEventPublisher eventPublisher) {
        this.draftRepository = repository;
        this.ocRepository = ocRepository;
        this.eventPublisher = eventPublisher;
    }

    public void registerPublishListener(Consumer<OcJobInfo> listener) {
        if (listener != null) {
            this.publishListeners.add(listener);
        }
    }

    public List<OcVo> searchTodayOcList() {
        Date today = new Date(System.currentTimeMillis() / 86400_000 * 86400_000);
        List<OcInfoEntity> list = ocRepository.searchOcInfoEntitiesByCreateTimeAfterAndState(today, OcStateEnum.PUBLISHED.getValue());
        return OcConvert.toVoList(list);
    }

    public PageListVo<OcVo> searchOcList(OcSearchReq req) {
        if (req.getNotState() == null) {
            req.setNotState(OcStateEnum.DELETED.getValue());
        }
        req.autoInitPage();
        PageListVo<OcInfoEntity> list = ocRepository.findList(req);
        List<OcVo> voList = OcConvert.toVoList(list.getList());
        return PageListVo.of(voList, list.getTotal(), req.getPage(), req.getSize());
    }

    public OcVo detail(Long id) {
        OcInfoEntity entity = ocRepository.findById(id)
                .filter(e -> e.getState() != null && !e.getState().equals(OcStateEnum.DELETED.getValue()))
                .orElseThrow(() -> new BizException(StatusEnum.RECORDS_NOT_EXISTS, id));
        return OcConvert.toVo(entity);
    }

    public boolean updateOc(OcSaveReq req) {
        OcInfoEntity entity = ocRepository.findById(req.getId())
                .filter(e -> e.getState() != null && !e.getState().equals(OcStateEnum.DELETED.getValue()))
                .orElseThrow(() -> new BizException(StatusEnum.RECORDS_NOT_EXISTS, req.getId()));

        if (StringUtils.isNotBlank(req.getCompanyName())) {
            entity.setCompanyName(req.getCompanyName());
        }
        if (StringUtils.isNotBlank(req.getCompanyType())) {
            entity.setCompanyType(req.getCompanyType());
        }
        if (StringUtils.isNotBlank(req.getCompanyIndustry())) {
            entity.setCompanyIndustry(req.getCompanyIndustry());
        }
        if (StringUtils.isNotBlank(req.getJobLocation())) {
            entity.setJobLocation(req.getJobLocation());
        }
        if (StringUtils.isNotBlank(req.getRecruitmentType())) {
            entity.setRecruitmentType(req.getRecruitmentType());
        }
        if (StringUtils.isNotBlank(req.getRecruitmentTarget())) {
            entity.setRecruitmentTarget(req.getRecruitmentTarget());
        }
        if (StringUtils.isNotBlank(req.getPosition())) {
            entity.setPosition(req.getPosition());
        }
        if (req.getSalary() != null) {
            entity.setSalary(req.getSalary());
            OcStructuredParser.SalaryRange range = OcStructuredParser.parseSalaryRange(req.getSalary());
            entity.setSalaryMin(range.minK());
            entity.setSalaryMax(range.maxK());
        }
        if (req.getSalaryMin() != null) {
            entity.setSalaryMin(req.getSalaryMin());
        }
        if (req.getSalaryMax() != null) {
            entity.setSalaryMax(req.getSalaryMax());
        }
        if (req.getEducation() != null) {
            entity.setEducation(OcStructuredParser.normalizeEducation(req.getEducation(), entity.getRemarks()));
        }
        if (req.getExperience() != null) {
            entity.setExperience(OcStructuredParser.normalizeExperience(
                    req.getExperience(), entity.getRecruitmentType(), entity.getRemarks()));
        }
        if (req.getTechTags() != null) {
            entity.setTechTags(OcStructuredParser.extractTechTags(
                    entity.getPosition(), entity.getRemarks(), entity.getCompanyIndustry(), req.getTechTags()));
        } else {
            entity.setTechTags(OcStructuredParser.extractTechTags(
                    entity.getPosition(), entity.getRemarks(), entity.getCompanyIndustry(), entity.getTechTags()));
        }
        if (StringUtils.isNotBlank(req.getLastUpdatedTime())) {
            entity.setLastUpdatedTime(DateUtil.toDateOrNow(req.getLastUpdatedTime()));
        }
        if (StringUtils.isNotBlank(req.getDeadline())) {
            entity.setDeadline(req.getDeadline());
        }
        if (StringUtils.isNotBlank(req.getRelatedLink())) {
            entity.setRelatedLink(req.getRelatedLink());
        }
        if (StringUtils.isNotBlank(req.getJobAnnouncement())) {
            entity.setJobAnnouncement(req.getJobAnnouncement());
        }
        if (StringUtils.isNotBlank(req.getInternalReferralCode())) {
            entity.setInternalReferralCode(req.getInternalReferralCode());
        }
        if (StringUtils.isNotBlank(req.getRemarks())) {
            entity.setRemarks(req.getRemarks());
        }
        if (req.getState() != null) {
            entity.setState(req.getState());
        }
        entity.setUpdateTime(new Date());
        ocRepository.saveAndFlush(entity);
        if (OcStateEnum.PUBLISHED.getValue().equals(entity.getState())) {
            onJobPublished(entity);
        }
        return true;
    }

    public boolean updateState(Long id, OcStateEnum state) {
        OcInfoEntity entity = ocRepository.findById(id)
                .filter(e -> e.getState() != null && !e.getState().equals(OcStateEnum.DELETED.getValue()))
                .orElseThrow(() -> new BizException(StatusEnum.RECORDS_NOT_EXISTS, id));

        if (entity.getState().equals(state.getValue())) {
            return true;
        }
        entity.setState(state.getValue());
        entity.setUpdateTime(new Date());
        ocRepository.saveAndFlush(entity);
        if (state == OcStateEnum.PUBLISHED) {
            onJobPublished(entity);
        }
        return true;
    }

    public PageListVo<OcVo> recommendForUser(UserInterestRecommendReq req) {
        PageListVo<OcInfoEntity> list = ocRepository.recommend(req);
        List<OcVo> voList = OcConvert.toVoList(list.getList());
        return PageListVo.of(voList, list.getTotal(), req.getPage(), req.getSize());
    }

    @Override
    public PageListVo<OcJobInfo> recommend(UserInterestRecommendReq req) {
        PageListVo<OcInfoEntity> list = ocRepository.recommend(req);
        List<OcJobInfo> voList = new ArrayList<>(list.getList());
        return PageListVo.of(voList, list.getTotal(), req.getPage(), req.getSize());
    }

    @Override
    public Optional<OcJobInfo> getJobById(Long ocId) {
        if (ocId == null) {
            return Optional.empty();
        }
        return ocRepository.findById(ocId)
                .filter(e -> e.getState() != null && !e.getState().equals(OcStateEnum.DELETED.getValue()))
                .map(e -> e);
    }

    @Override
    public List<OcJobInfo> findIncrementalJobs(Long afterOcId, UserInterestRecommendReq filter, int limit) {
        List<OcInfoEntity> list = ocRepository.findIncrementalPublished(afterOcId, filter, limit);
        return new ArrayList<>(list);
    }

    @Override
    public List<OcJobInfo> listAllPublishedForIndex(int page, int size) {
        List<OcInfoEntity> list = ocRepository.listPublishedByPage(page, size);
        return new ArrayList<>(list);
    }

    @Override
    public void onJobPublished(OcJobInfo job) {
        if (job == null) {
            return;
        }
        for (Consumer<OcJobInfo> listener : publishListeners) {
            try {
                listener.accept(job);
            } catch (Exception e) {
                log.warn("职位发布监听器执行异常: ocId={}", job.getId(), e);
            }
        }
        if (eventPublisher != null) {
            try {
                eventPublisher.publishEvent(job);
            } catch (Exception e) {
                log.warn("职位发布事件广播异常: ocId={}", job.getId(), e);
            }
        }
    }
}
