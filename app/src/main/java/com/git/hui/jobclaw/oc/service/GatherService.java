package com.git.hui.jobclaw.oc.service;

import com.git.hui.jobclaw.agents.jobfetch.service.JobInfoPersistService;
import com.git.hui.jobclaw.agents.jobfetch.service.model.FetchedDraftEntity;
import com.git.hui.jobclaw.agents.jobfetch.service.model.FetchedJobInfo;
import com.git.hui.jobclaw.constants.gather.GatherRunnerTypes;
import com.git.hui.jobclaw.constants.oc.DraftProcessEnum;
import com.git.hui.jobclaw.constants.oc.DraftStateEnum;
import com.git.hui.jobclaw.constants.oc.OcStateEnum;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.oc.convert.DraftConvert;
import com.git.hui.jobclaw.oc.dao.entity.OcDraftEntity;
import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import com.git.hui.jobclaw.oc.dao.repository.OcDraftRepository;
import com.git.hui.jobclaw.oc.dao.repository.OcRepository;
import com.git.hui.jobclaw.oc.helper.OcInfoTransfer;
import com.git.hui.jobclaw.web.model.req.DraftOcUpdateReq;
import com.git.hui.jobclaw.web.model.req.DraftSearchReq;
import com.git.hui.jobclaw.web.model.res.GatherVo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 职位草稿与入库服务
 *
 * @author YiHui
 * @date 2025/7/18
 */
@Slf4j
@Service
public class GatherService implements JobInfoPersistService {

    private final OcDraftRepository draftRepository;
    private final OcRepository ocRepository;
    private final OcInfoTransfer ocInfoTransfer;
    private final OcService ocService;

    @Autowired
    public GatherService(OcDraftRepository repository,
                         OcRepository ocRepository,
                         OcInfoTransfer ocInfoTransfer,
                         OcService ocService) {
        this.draftRepository = repository;
        this.ocRepository = ocRepository;
        this.ocInfoTransfer = ocInfoTransfer;
        this.ocService = ocService;
    }

    public PageListVo<OcDraftEntity> searchDraftList(DraftSearchReq req) {
        if (req.getState() == null) {
            req.setNotState(OcStateEnum.DELETED.getValue());
        }
        req.autoInitPage();
        return draftRepository.findList(req);
    }

    @Override
    public List<FetchedDraftEntity> listToBePublished(int size) {
        DraftSearchReq req = new DraftSearchReq();
        req.setPage(1);
        req.setSize(size);
        req.setState(DraftStateEnum.DRAFT.getValue());
        req.setToProcess(DraftProcessEnum.UNPROCESS.getValue());
        PageListVo<OcDraftEntity> res = draftRepository.findList(req);
        return new ArrayList<>(res.getList());
    }

    @Override
    public boolean updateDraft(long id, FetchedJobInfo jobInfo) {
        OcDraftEntity entity = draftRepository.findById(id).orElse(null);
        if (entity != null) {
            if (!StringUtils.isBlank(jobInfo.getCompanyName())) {
                entity.setCompanyName(jobInfo.getCompanyName());
            }
            if (!StringUtils.isBlank(jobInfo.getCompanyType())) {
                entity.setCompanyType(jobInfo.getCompanyType());
            }
            if (!StringUtils.isBlank(jobInfo.getCompanyIndustry())) {
                entity.setCompanyIndustry(jobInfo.getCompanyIndustry());
            }
            if (!StringUtils.isBlank(jobInfo.getJobLocation())) {
                entity.setJobLocation(jobInfo.getJobLocation());
            }
            if (!StringUtils.isBlank(jobInfo.getRecruitmentType())) {
                entity.setRecruitmentType(jobInfo.getRecruitmentType());
            }
            if (!StringUtils.isBlank(jobInfo.getRecruitmentTarget())) {
                entity.setRecruitmentTarget(jobInfo.getRecruitmentTarget());
            }
            if (!StringUtils.isBlank(jobInfo.getPosition())) {
                entity.setPosition(jobInfo.getPosition());
            }
            if (!StringUtils.isBlank(jobInfo.getSalary())) {
                entity.setSalary(jobInfo.getSalary());
            }
            if (!StringUtils.isBlank(jobInfo.getEducation())) {
                entity.setEducation(jobInfo.getEducation());
            }
            if (!StringUtils.isBlank(jobInfo.getExperience())) {
                entity.setExperience(jobInfo.getExperience());
            }
            if (!StringUtils.isBlank(jobInfo.getDeliveryProgress())) {
                entity.setDeliveryProgress(jobInfo.getDeliveryProgress());
            }
            if (!StringUtils.isBlank(jobInfo.getLastUpdatedTime())) {
                entity.setLastUpdatedTime(jobInfo.getLastUpdatedTime());
            }
            if (!StringUtils.isBlank(jobInfo.getDeadline())) {
                entity.setDeadline(jobInfo.getDeadline());
            }
            if (!StringUtils.isBlank(jobInfo.getRelatedLink())) {
                entity.setRelatedLink(jobInfo.getRelatedLink());
            }
            if (!StringUtils.isBlank(jobInfo.getJobAnnouncement())) {
                entity.setJobAnnouncement(jobInfo.getJobAnnouncement());
            }
            if (!StringUtils.isBlank(jobInfo.getInternalReferralCode())) {
                entity.setInternalReferralCode(jobInfo.getInternalReferralCode());
            }
            if (!StringUtils.isBlank(jobInfo.getRemarks())) {
                entity.setRemarks(jobInfo.getRemarks());
            }

            entity.setUpdateTime(new Date());
            entity.autoInitVal();
            draftRepository.save(entity);
            return true;
        }
        return false;
    }

    @Override
    public SaveRes save(List<FetchedJobInfo> jobInfos) {
        if (jobInfos == null || jobInfos.isEmpty()) {
            return new SaveRes(0, 0);
        }
        List<OcDraftEntity> draftList = jobInfos.stream().map(DraftConvert::covert).collect(Collectors.toList());
        GatherVo vo = saveDraftDataList(draftList);
        return new SaveRes(vo.getInsertList().size(), vo.getUpdateList().size());
    }

    @Override
    @Transactional
    public int publishDrafts(List<Long> draftIds) {
        if (draftIds == null || draftIds.isEmpty()) {
            return 0;
        }
        List<OcInfoEntity> published = moveToOc(draftIds);
        return published.size();
    }

    public GatherVo saveDraftDataList(List<OcDraftEntity> dataList) {
        return saveDraftDataList(dataList, null, null, GatherRunnerTypes.ADMIN);
    }

    public GatherVo saveDraftDataList(List<OcDraftEntity> dataList, Long sourceId, Long taskId, String runnerType) {
        dataList = removeSameDraftItem(dataList);

        List<OcDraftEntity> insertList = new ArrayList<>();
        List<OcDraftEntity> updateList = new ArrayList<>();
        List<OcDraftEntity> unchangedList = new ArrayList<>();
        for (OcDraftEntity data : dataList) {
            List<OcDraftEntity> existingRecords = draftRepository.findByUniqueKey(
                    data.getCompanyName(),
                    data.getJobLocation(),
                    data.getLastUpdatedTime(),
                    data.getPosition()
            );

            if (existingRecords.isEmpty()) {
                data.setToProcess(DraftProcessEnum.UNPROCESS.getValue());
                data.setState(DraftStateEnum.DRAFT.getValue());
                data.setCreateTime(new Date());
                data.setUpdateTime(new Date());
                attachDraftContext(data, sourceId, taskId, runnerType);
                data.autoInitVal();
                draftRepository.save(data);
                insertList.add(data);
            } else {
                for (OcDraftEntity existing : existingRecords) {
                    data.autoInitVal();
                    existing.autoInitVal();
                    if (!isDraftChanged(existing, data)) {
                        attachDraftContext(existing, sourceId, taskId, runnerType);
                        if (sourceId != null || taskId != null) {
                            draftRepository.save(existing);
                        }
                        unchangedList.add(existing);
                        continue;
                    }
                    data.setId(existing.getId());
                    data.setState(existing.getState());
                    data.setToProcess(DraftProcessEnum.UNPROCESS.getValue());
                    data.setCreateTime(existing.getCreateTime());
                    data.setUpdateTime(new Date());
                    attachDraftContext(data, sourceId, taskId, runnerType);
                    data.autoInitVal();
                    draftRepository.save(data);
                    updateList.add(data);
                }
            }
        }
        draftRepository.flush();
        return new GatherVo().setInsertList(insertList).setUpdateList(updateList).setUnchangedList(unchangedList);
    }

    private void attachDraftContext(OcDraftEntity draft, Long sourceId, Long taskId, String runnerType) {
        if (sourceId != null) {
            draft.setSourceId(sourceId);
        }
        if (taskId != null) {
            draft.setSourceTaskId(taskId);
        }
        draft.setRunnerType(GatherRunnerTypes.normalize(runnerType));
    }

    private boolean isDraftChanged(OcDraftEntity existing, OcDraftEntity next) {
        return !Objects.equals(existing.getCompanyName(), next.getCompanyName())
                || !Objects.equals(existing.getCompanyType(), next.getCompanyType())
                || !Objects.equals(existing.getCompanyIndustry(), next.getCompanyIndustry())
                || !Objects.equals(existing.getJobLocation(), next.getJobLocation())
                || !Objects.equals(existing.getRecruitmentType(), next.getRecruitmentType())
                || !Objects.equals(existing.getRecruitmentTarget(), next.getRecruitmentTarget())
                || !Objects.equals(existing.getPosition(), next.getPosition())
                || !Objects.equals(existing.getDeliveryProgress(), next.getDeliveryProgress())
                || !Objects.equals(existing.getLastUpdatedTime(), next.getLastUpdatedTime())
                || !Objects.equals(existing.getDeadline(), next.getDeadline())
                || !Objects.equals(existing.getRelatedLink(), next.getRelatedLink())
                || !Objects.equals(existing.getJobAnnouncement(), next.getJobAnnouncement())
                || !Objects.equals(existing.getInternalReferralCode(), next.getInternalReferralCode())
                || !Objects.equals(existing.getRemarks(), next.getRemarks())
                || !Objects.equals(existing.getSalary(), next.getSalary())
                || !Objects.equals(existing.getEducation(), next.getEducation())
                || !Objects.equals(existing.getExperience(), next.getExperience());
    }

    private List<OcDraftEntity> removeSameDraftItem(List<OcDraftEntity> dataList) {
        List<OcDraftEntity> list = new ArrayList<>(dataList.size());
        Set<String> sets = new HashSet<>(dataList.size());
        for (OcDraftEntity item : dataList) {
            String key = item.getCompanyName() + item.getJobLocation() + item.getLastUpdatedTime() + item.getPosition();
            if (sets.contains(key)) {
                continue;
            }
            sets.add(key);
            list.add(item);
        }
        return list;
    }

    @Transactional
    public boolean deleteDraft(Long draftId) {
        return draftRepository.updateStateById(draftId, DraftStateEnum.DELETED.getValue()) > 0;
    }

    public boolean updateDraft(DraftOcUpdateReq req) {
        OcDraftEntity draft = draftRepository.findById(req.getId()).orElse(null);
        if (draft == null) {
            draft = new OcDraftEntity();
            BeanUtils.copyProperties(req, draft, nullPropertyNames(req));
            draft.setCreateTime(new Date());
            draft.setToProcess(DraftProcessEnum.UNPROCESS.getValue());
        } else {
            BeanUtils.copyProperties(req, draft, nullPropertyNames(req));
            draft.setToProcess(DraftProcessEnum.UNPROCESS.getValue());
        }
        draft.setUpdateTime(new Date());
        draft.autoInitVal();
        draftRepository.saveAndFlush(draft);
        return true;
    }

    private static String[] nullPropertyNames(Object source) {
        org.springframework.beans.BeanWrapper src = new org.springframework.beans.BeanWrapperImpl(source);
        java.beans.PropertyDescriptor[] pds = src.getPropertyDescriptors();
        Set<String> emptyNames = new HashSet<>();
        for (java.beans.PropertyDescriptor pd : pds) {
            Object srcValue = src.getPropertyValue(pd.getName());
            if (srcValue == null) {
                emptyNames.add(pd.getName());
            }
        }
        return emptyNames.toArray(new String[0]);
    }

    // AI-GENERATED AIDEV-NOTE: 草稿转正式入库时同步标准化结构字段并触发索引发布钩子
    @Transactional
    public List<OcInfoEntity> moveToOc(List<Long> draftIds) {
        List<OcDraftEntity> draftData = draftRepository.findAllById(draftIds);
        if (draftData.isEmpty()) {
            return List.of();
        }

        List<OcInfoEntity> ocDatas = ocRepository.findByDraftIdInAndStateNot(draftIds, OcStateEnum.DELETED.getValue());
        Map<Long, OcInfoEntity> ocMap = ocDatas.stream().collect(Collectors.toMap(OcInfoEntity::getDraftId, v -> v, (a, b) -> a));

        List<OcInfoEntity> insertList = new ArrayList<>();
        List<OcInfoEntity> updateList = new ArrayList<>();
        draftData.forEach(draft -> {
            OcInfoEntity ocEntity = ocInfoTransfer.autoFormatDraftInfo(draft);
            ocEntity.setState(OcStateEnum.PUBLISHED.getValue());
            if (ocMap.containsKey(draft.getId())) {
                OcInfoEntity old = ocMap.get(draft.getId());
                ocEntity.setId(old.getId());
                ocEntity.setCreateTime(old.getCreateTime() != null ? old.getCreateTime() : new Date());
                updateList.add(ocEntity);
            } else {
                insertList.add(ocEntity);
            }
        });

        ocRepository.saveAll(insertList);
        ocRepository.saveAll(updateList);
        ocRepository.flush();

        draftRepository.updateProcessAndStateByIds(draftIds, DraftProcessEnum.PROCEED.getValue(), DraftStateEnum.PUBLISHED.getValue());
        draftRepository.flush();

        List<OcInfoEntity> published = new ArrayList<>(insertList.size() + updateList.size());
        published.addAll(insertList);
        published.addAll(updateList);
        if (ocService != null) {
            for (OcInfoEntity job : published) {
                ocService.onJobPublished(job);
            }
        }
        return published;
    }
}
