package com.git.hui.jobclaw.plugins.jobs;

import java.util.List;

/**
 * 职位混合检索查询条件契约。
 */
public record JobSearchQuery(
        String userId,
        String queryText,
        List<String> positions,
        List<String> techSkills,
        List<String> locations,
        List<String> companyTypes,
        List<String> industries,
        List<String> recruitmentTypes,
        String recruitmentTarget,
        String education,
        String experience,
        Integer minSalary,
        Integer maxSalary,
        int topN
) {

    public JobSearchQuery {
        positions = positions == null ? List.of() : List.copyOf(positions);
        techSkills = techSkills == null ? List.of() : List.copyOf(techSkills);
        locations = locations == null ? List.of() : List.copyOf(locations);
        companyTypes = companyTypes == null ? List.of() : List.copyOf(companyTypes);
        industries = industries == null ? List.of() : List.copyOf(industries);
        recruitmentTypes = recruitmentTypes == null ? List.of() : List.copyOf(recruitmentTypes);
        if (topN <= 0) {
            topN = 10;
        }
    }

    public String combinedSemanticQuery() {
        StringBuilder sb = new StringBuilder();
        if (queryText != null && !queryText.isBlank()) {
            sb.append(queryText.trim()).append(' ');
        }
        if (!positions.isEmpty()) {
            sb.append(String.join(" ", positions)).append(' ');
        }
        if (!techSkills.isEmpty()) {
            sb.append(String.join(" ", techSkills)).append(' ');
        }
        if (recruitmentTarget != null && !recruitmentTarget.isBlank()) {
            sb.append(recruitmentTarget.trim()).append(' ');
        }
        if (experience != null && !experience.isBlank()) {
            sb.append(experience.trim()).append(' ');
        }
        return sb.toString().trim();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String userId = "total";
        private String queryText;
        private List<String> positions = List.of();
        private List<String> techSkills = List.of();
        private List<String> locations = List.of();
        private List<String> companyTypes = List.of();
        private List<String> industries = List.of();
        private List<String> recruitmentTypes = List.of();
        private String recruitmentTarget;
        private String education;
        private String experience;
        private Integer minSalary;
        private Integer maxSalary;
        private int topN = 10;

        public Builder userId(String userId) {
            this.userId = userId;
            return this;
        }

        public Builder queryText(String queryText) {
            this.queryText = queryText;
            return this;
        }

        public Builder positions(List<String> positions) {
            this.positions = positions == null ? List.of() : positions;
            return this;
        }

        public Builder techSkills(List<String> techSkills) {
            this.techSkills = techSkills == null ? List.of() : techSkills;
            return this;
        }

        public Builder locations(List<String> locations) {
            this.locations = locations == null ? List.of() : locations;
            return this;
        }

        public Builder companyTypes(List<String> companyTypes) {
            this.companyTypes = companyTypes == null ? List.of() : companyTypes;
            return this;
        }

        public Builder industries(List<String> industries) {
            this.industries = industries == null ? List.of() : industries;
            return this;
        }

        public Builder recruitmentTypes(List<String> recruitmentTypes) {
            this.recruitmentTypes = recruitmentTypes == null ? List.of() : recruitmentTypes;
            return this;
        }

        public Builder recruitmentTarget(String recruitmentTarget) {
            this.recruitmentTarget = recruitmentTarget;
            return this;
        }

        public Builder education(String education) {
            this.education = education;
            return this;
        }

        public Builder experience(String experience) {
            this.experience = experience;
            return this;
        }

        public Builder minSalary(Integer minSalary) {
            this.minSalary = minSalary;
            return this;
        }

        public Builder maxSalary(Integer maxSalary) {
            this.maxSalary = maxSalary;
            return this;
        }

        public Builder topN(int topN) {
            this.topN = topN;
            return this;
        }

        public JobSearchQuery build() {
            return new JobSearchQuery(
                    userId, queryText, positions, techSkills, locations,
                    companyTypes, industries, recruitmentTypes, recruitmentTarget,
                    education, experience, minSalary, maxSalary, topN
            );
        }
    }
}
