package com.git.hui.jobclaw.user.dao.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.Data;
import lombok.experimental.Accessors;

import java.util.Date;

/**
 * 用户偏好
 *
 * @author YiHui
 * @date 2025/8/21
 */
@Data
@Accessors(chain = true)
@Entity(name = "user_interest")
public class UserInterestEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    /**
     * 兴趣
     */
    @Column(name = "interest")
    private String interest;
    /**
     * 公司类型
     */
    @Column(name = "company_type")
    private String companyType;

    /**
     * 公司行业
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
     * 最近一次推送的岗位ID游标
     */
    @Column(name = "last_pushed_oc_id", nullable = false)
    private Long lastPushedOcId = 0L;

    /**
     * 是否开启增量推送（1开启 / 0关闭）
     */
    @Column(name = "push_enabled", nullable = false)
    private Integer pushEnabled = 1;

    /**
     * 创建时间
     */
    @Column(name = "create_time")
    private Date createTime;


    @Column(name = "update_time")
    private Date updateTime;
}
