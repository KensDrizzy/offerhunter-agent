package com.git.hui.jobclaw.oc.dao.entity;

import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.experimental.Accessors;
import org.hibernate.annotations.DynamicUpdate;

import java.util.Date;

/**
 * 正式对外提供的招聘信息数据
 *
 * @author YiHui
 * @date 2025/7/14
 */
@Data
@Accessors(chain = true)
// 动态更新字段
@DynamicUpdate
@Entity(name = "oc_info")
@Table(name = "oc_info", indexes = {
        @Index(name = "idx_oc_info_edu_exp", columnList = "education, experience"),
        @Index(name = "idx_oc_info_salary", columnList = "salary_min, salary_max")
})
public class OcInfoEntity implements OcJobInfo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * 草稿数据
     */
    @Column(name = "draft_id")
    private Long draftId;

    /**
     * 采集源 ID。
     */
    @Column(name = "source_id")
    private Long sourceId;

    /**
     * 产出来源任务 ID。
     */
    @Column(name = "source_task_id")
    private Long sourceTaskId;

    /**
     * 执行来源：admin / agent / system。
     */
    @Column(name = "runner_type")
    private String runnerType;

    /**
     * 公司名称
     */
    @Column(name = "company_name")
    private String companyName;
    /**
     * 公司类型
     */
    @Column(name = "company_type")
    private String companyType;
    /**
     * 所属行业
     */
    @Column(name = "company_industry")
    private String companyIndustry;
    /**
     * 工作地点
     */
    @Column(name = "job_location")
    private String jobLocation;
    /**
     * 招聘类型
     */
    @Column(name = "recruitment_type")
    private String recruitmentType;
    /**
     * 招聘对象
     */
    @Column(name = "recruitment_target")
    private String recruitmentTarget;
    /**
     * 岗位
     */
    @Column(name = "position")
    private String position;
    /**
     * 投递进度
     */
    @Column(name = "delivery_progress")
    private String deliveryProgress;
    /**
     * 岗位更新时间
     */
    @Column(name = "last_updated_time")
    private Date lastUpdatedTime;
    /**
     * 投递截止
     */
    @Column(name = "deadline")
    private String deadline;
    /**
     * 相关链接
     */
    @Column(name = "related_link")
    private String relatedLink;
    /**
     * 招聘公告
     */
    @Column(name = "job_announcement")
    private String jobAnnouncement;
    /**
     * 内推码
     */
    @Column(name = "internal_referral_code")
    private String internalReferralCode;
    /**
     * 备注
     */
    @Column(name = "remarks")
    private String remarks;

    /**
     * 原始薪资描述（如 20k-35k*15、面议）
     */
    @Column(name = "salary", length = 128, nullable = false)
    private String salary = "";

    /**
     * 折算月薪下限（单位：千元/K）
     */
    @Column(name = "salary_min")
    private Integer salaryMin;

    /**
     * 折算月薪上限（单位：千元/K）
     */
    @Column(name = "salary_max")
    private Integer salaryMax;

    /**
     * 最低学历要求
     */
    @Column(name = "education", length = 64, nullable = false)
    private String education = "";

    /**
     * 工作经验要求
     */
    @Column(name = "experience", length = 64, nullable = false)
    private String experience = "";

    /**
     * 逗号分隔的标准化技能与岗位标签
     */
    @Column(name = "tech_tags", length = 512, nullable = false)
    private String techTags = "";

    @Override
    public String getSalary() {
        return salary == null ? "" : salary;
    }

    @Override
    public String getEducation() {
        return education == null ? "" : education;
    }

    @Override
    public String getExperience() {
        return experience == null ? "" : experience;
    }

    @Override
    public String getTechTags() {
        return techTags == null ? "" : techTags;
    }

    /**
     * 状态:
     * -1 删除
     * 0 隐藏
     * 1 已发布
     */
    @Column(name = "state")
    private Integer state;
    /**
     * 创建时间
     */
    @Column(name = "create_time")
    private Date createTime;
    /**
     * 更新时间
     */
    @Column(name = "update_time")
    private Date updateTime;

}
