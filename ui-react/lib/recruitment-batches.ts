interface RecruitmentBatch {
  value: string
  label: string
  graduationYear: string
  recruitmentType: string
}

// AI-GENERATED AIDEV-NOTE: 上架批次显式配置，届别与类型独立，不根据日期推算。
export const RECRUITMENT_BATCHES: RecruitmentBatch[] = [
  { value: "2027-spring", label: "27 届春招", graduationYear: "2027", recruitmentType: "春招" },
  { value: "2028-summer", label: "28 届暑期实习", graduationYear: "2028", recruitmentType: "暑期实习" },
]
