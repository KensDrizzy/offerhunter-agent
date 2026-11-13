package com.git.hui.jobclaw.configs.service;

import com.git.hui.jobclaw.configs.dao.entity.GlobalEnvConfigEntity;
import com.git.hui.jobclaw.configs.dao.repository.GlobalEnvConfigRepository;
import com.git.hui.jobclaw.core.configuration.EnvConfigRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 全局环境配置服务
 *
 * @author YiHui
 * @date 2026/4/9
 */
@Slf4j
@Service
public class GlobalEnvConfigService implements EnvConfigRepository<GlobalEnvConfigEntity> {

    @Autowired
    private GlobalEnvConfigRepository configRepository;

    @Override
    public List<GlobalEnvConfigEntity> findByEnabledOrderByCreateTimeAsc(Integer enabled) {
        return configRepository.findByEnabledOrderByCreateTimeAsc(enabled);
    }

    public void deleteByConfigKeyPrefix(String configKeyPrefix) {
        configRepository.deleteByConfigKeyStartingWith(configKeyPrefix);
    }

    public List<GlobalEnvConfigEntity> findByConfigKeyPrefix(String configKeyPrefix) {
        return configRepository.findByConfigKeyStartingWith(configKeyPrefix);
    }

    /**
     * 保存或更新配置（统一使用 MySQL ON DUPLICATE KEY UPDATE 幂等写入）
     *
     * @param configKey   配置键
     * @param configValue 配置值
     * @param configType  配置类型
     * @param configDesc  配置描述
     */
    @Override
    public void saveOrUpdateConfig(String configKey, String configValue, String configType, String configDesc) {
        try {
            configRepository.saveOrUpdateConfig(configKey, configValue, configType, configDesc);
        } catch (Exception e) {
            log.error("Failed to save or update config: {}", configKey, e);
            throw new RuntimeException("保存配置失败: " + e.getMessage(), e);
        }
    }
}
