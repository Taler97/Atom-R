package org.atom.spring.boot.health;

import org.atom.core.registry.ModuleRegistry;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;

/**
 * Atom 治理层健康检查指标。
 * <p>
 * Atom governance layer health check indicator.
 * <p>
 * 检查 Atom 核心组件（ModuleRegistry）的健康状态。
 * 当 ModuleRegistry 中无已注册模块时，标记为 UP 但附带警告信息。
 * <p>
 * Checks the health of Atom core components (ModuleRegistry).
 * When no modules are registered in ModuleRegistry, marks as UP with a warning.
 */
public class AtomHealthIndicator implements HealthIndicator {

    private final ModuleRegistry moduleRegistry;

    /**
     * 创建 AtomHealthIndicator 实例。
     * <p>
     * Creates an AtomHealthIndicator instance.
     *
     * @param moduleRegistry 模块注册中心 / the module registry
     */
    public AtomHealthIndicator(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public Health health() {
        int moduleCount = moduleRegistry.listModules().size();

        Health.Builder builder = Health.up();
        builder.withDetail("moduleCount", moduleCount);

        if (moduleCount == 0) {
            builder.withDetail("warning", "No modules registered");
        }

        return builder.build();
    }
}
