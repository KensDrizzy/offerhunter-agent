package com.git.hui.jobclaw.user.service;

import com.git.hui.jobclaw.configs.service.CommonDictService;
import com.git.hui.jobclaw.constants.oc.OcConstants;
import com.git.hui.jobclaw.core.apis.PageReq;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;
import com.git.hui.jobclaw.gather.service.ai.OcAiModelContext;
import com.git.hui.jobclaw.user.convert.UserConvert;
import com.git.hui.jobclaw.user.dao.entity.UserInterestEntity;
import com.git.hui.jobclaw.user.dao.repository.UserInterestRepository;
import com.git.hui.jobclaw.user.model.UserInterestBo;
import com.git.hui.jobclaw.web.model.res.UserInterestVo;
import com.google.common.base.Splitter;
import io.micrometer.common.util.StringUtils;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * 用户订阅偏好服务
 *
 * @author YiHui
 * @date 2025/8/21
 */
@Service
public class UserInterestService {

    private final OcAiModelContext aiModelFacade;

    private final UserInterestRepository userInterestRepository;

    private final CommonDictService commonDictService;

    public UserInterestService(OcAiModelContext aiModelFacade,
                               UserInterestRepository userInterestRepository,
                               CommonDictService commonDictService) {
        this.aiModelFacade = aiModelFacade;
        this.userInterestRepository = userInterestRepository;
        this.commonDictService = commonDictService;
    }

    /**
     * 提交用户的偏好信息
     *
     * @param text 用户偏好描述
     */
    public void submitInterest(String text) {
        ChatClient chatClient = this.aiModelFacade.getMainChatClient();
        UserInterestBo userInterestBo = chatClient.prompt()
                .user("我现在是一个准备找工作的人，下面是我的个人信息，我希望从中提取出用于筛选招聘岗位的关键信息: \n" + text)
                .call().entity(UserInterestBo.class);
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        UserInterestEntity entity = userInterestRepository.findByUserId(userId);
        if (entity == null) {
            entity = new UserInterestEntity();
            entity.setUserId(userId);
            entity.setLastPushedOcId(0L);
            entity.setPushEnabled(1);
            entity.setCreateTime(new Date());
        }
        entity.setInterest(text)
                .setCompanyType(userInterestBo.companyType() == null ? "" : userInterestBo.companyType())
                .setCompanyIndustry(userInterestBo.companyIndustry() == null ? "" : userInterestBo.companyIndustry())
                .setJobLocation(userInterestBo.jobLocation() == null ? "" : userInterestBo.jobLocation())
                .setRecruitmentType(userInterestBo.recruitmentType() == null ? "" : userInterestBo.recruitmentType())
                .setRecruitmentTarget(userInterestBo.recruitmentTarget() == null ? "" : userInterestBo.recruitmentTarget())
                .setPosition(userInterestBo.position() == null ? "" : userInterestBo.position())
                .setUpdateTime(new Date());
        if (entity.getLastPushedOcId() == null) {
            entity.setLastPushedOcId(0L);
        }
        if (entity.getPushEnabled() == null) {
            entity.setPushEnabled(1);
        }

        formatUserInterest(entity);
        userInterestRepository.saveAndFlush(entity);
    }

    private void formatUserInterest(UserInterestEntity entity) {
        commonDictService.queryDictForOptional(OcConstants.APP, OcConstants.COMPANY_TYPE_KEY)
                .ifPresent(dict -> {
                    if (dict.items().stream().noneMatch(item ->
                            entity.getCompanyType().equals(item.value())
                                    || entity.getCompanyType().equals(item.intro()))) {
                        entity.setCompanyType("");
                    }
                });
        commonDictService.queryDictForOptional(OcConstants.APP, OcConstants.RECRUITMENT_TYPE_KEY)
                .ifPresent(dict -> {
                    if (dict.items().stream().noneMatch(item ->
                            entity.getRecruitmentType().equals(item.value())
                                    || entity.getRecruitmentType().equals(item.intro()))) {
                        entity.setRecruitmentType("");
                    }
                });
        commonDictService.queryDictForOptional(OcConstants.APP, OcConstants.RECRUITMENT_TARGET_KEY)
                .ifPresent(dict -> {
                    if (dict.items().stream().noneMatch(item ->
                            entity.getRecruitmentTarget().equals(item.value())
                                    || entity.getRecruitmentTarget().equals(item.intro()))) {
                        entity.setRecruitmentTarget("");
                    }
                });
        entity.setJobLocation(OcConstants.jobLocationFormat(entity.getJobLocation()));
        entity.setPosition(OcConstants.positionFormat(entity.getPosition()));
    }

    public UserInterestVo getUserInterest(Long userId) {
        UserInterestEntity entity = userInterestRepository.findByUserId(userId);
        return UserConvert.toInterestVo(entity);
    }

    public UserInterestRecommendReq buildInterestRecommendReq(PageReq page) {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        UserInterestEntity entity = userInterestRepository.findByUserId(userId);
        if (entity == null) {
            return null;
        }
        return toRecommendReq(entity, page);
    }

    public UserInterestRecommendReq toRecommendReq(UserInterestEntity entity, PageReq page) {
        if (entity == null) {
            return null;
        }
        UserInterestRecommendReq req = new UserInterestRecommendReq();
        if (page != null) {
            page.autoInitPage();
            req.setPage(page.getPage());
            req.setSize(page.getSize());
        } else {
            req.setPage(1);
            req.setSize(20);
        }

        if (StringUtils.isNotBlank(entity.getCompanyType())) {
            req.setCompanyTypeList(Splitter.on(",").omitEmptyStrings().splitToList(entity.getCompanyType()));
        }
        if (StringUtils.isNotBlank(entity.getCompanyIndustry())) {
            req.setCompanyIndustryList(Splitter.on(",").omitEmptyStrings().splitToList(entity.getCompanyIndustry()));
        }
        if (StringUtils.isNotBlank(entity.getJobLocation())) {
            req.setJobLocationList(Splitter.on(",").omitEmptyStrings().splitToList(entity.getJobLocation()));
        }
        if (StringUtils.isNotBlank(entity.getRecruitmentType())) {
            req.setRecruitmentTypeList(Splitter.on(",").omitEmptyStrings().splitToList(entity.getRecruitmentType()));
        }
        if (StringUtils.isNotBlank(entity.getRecruitmentTarget())) {
            req.setRecruitmentTarget(entity.getRecruitmentTarget());
        }
        if (StringUtils.isNotBlank(entity.getPosition())) {
            req.setPositionList(Splitter.on("/").omitEmptyStrings().splitToList(entity.getPosition()));
        }
        return req;
    }
}
