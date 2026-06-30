package org.atom.spring.boot.autoconfigure;

import org.atom.core.di.DependencyInjector;
import org.atom.core.isolation.DefaultClassLoaderProvider;
import org.atom.core.pipeline.BehaviorPolicyInterceptor;
import org.atom.core.pipeline.OpenTelemetryInterceptor;
import org.atom.core.pipeline.Pipeline;
import org.atom.core.pipeline.QuotaInterceptor;
import org.atom.core.quota.InMemoryQuotaStore;
import org.atom.core.registry.ModuleRegistry;
import org.atom.core.sandbox.BehaviorPolicy;
import org.atom.api.spi.GovernanceMetrics;
import org.atom.spring.boot.health.AtomHealthIndicator;
import org.atom.spring.boot.metrics.MicrometerGovernanceMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * Atom 框架 Spring Boot 自动配置类。
 * <p>
 * Spring Boot auto-configuration class for the Atom framework.
 * <p>
 * 自动注册核心组件，包括模块注册中心、依赖注入器、管道拦截器以及类加载器提供者。
 * 当 Micrometer 和 Actuator 在类路径上时，额外注册治理指标采集器和健康检查。
 * <p>
 * Automatically registers core components including module registry, dependency injector,
 * pipeline interceptors, and class loader provider.
 * When Micrometer and Actuator are on the classpath, additionally registers governance metrics
 * collector and health indicator.
 */
@Configuration
public class AtomAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AtomAutoConfiguration.class);

    /**
     * 创建模块注册中心 Bean，用于管理所有 Agent 模块的注册与发现。
     * <p>
     * Creates the module registry {@link Bean} for managing registration and discovery of all Agent modules.
     *
     * @return 模块注册中心实例 / module registry instance
     */
    @Bean
    @ConditionalOnMissingBean
    public ModuleRegistry moduleRegistry() {
        return new ModuleRegistry();
    }

    /**
     * 创建依赖注入器 Bean，用于向 Agent 模块注入依赖。
     * <p>
     * Creates the dependency injector {@link Bean} for injecting dependencies into Agent modules.
     *
     * @param registry 模块注册中心，用于解析依赖 / module registry used to resolve dependencies
     * @return 依赖注入器实例 / dependency injector instance
     */
    @Bean
    @ConditionalOnMissingBean
    public DependencyInjector dependencyInjector(ModuleRegistry registry) {
        return new DependencyInjector(registry);
    }

    /**
     * 创建默认管道 Bean，用于编排执行拦截器链。
     * <p>
     * Creates the default pipeline {@link Bean} for orchestrating the execution interceptor chain.
     *
     * @return 管道实例 / pipeline instance
     */
    @Bean
    @ConditionalOnMissingBean
    public Pipeline pipeline() {
        return new Pipeline();
    }

    /**
     * 创建配额拦截器 Bean（条件注入），用于限制 Skill 调用频次。
     * <p>
     * Creates the quota interceptor {@link Bean} (conditional) for rate-limiting Skill invocations.
     * <p>
     * 仅在配置项 {@code atom.quota.enabled=true} 时生效。
     * <p>
     * Only activated when the property {@code atom.quota.enabled=true}.
     *
     * @return 配额拦截器实例 / quota interceptor instance
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(value = "atom.quota.enabled", havingValue = "true", matchIfMissing = false)
    public QuotaInterceptor quotaInterceptor() {
        return new QuotaInterceptor(new InMemoryQuotaStore());
    }

    /**
     * 创建行为策略拦截器 Bean（条件注入），用于沙箱模式下限制危险操作。
     * <p>
     * Creates the behavior policy interceptor {@link Bean} (conditional) for restricting dangerous operations in sandbox mode.
     * <p>
     * 仅在配置项 {@code atom.sandbox.enabled=true} 时生效。
     * <p>
     * Only activated when the property {@code atom.sandbox.enabled=true}.
     *
     * @return 行为策略拦截器实例 / behavior policy interceptor instance
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(value = "atom.sandbox.enabled", havingValue = "true", matchIfMissing = false)
    public BehaviorPolicyInterceptor behaviorPolicyInterceptor() {
        BehaviorPolicy policy = new BehaviorPolicy(false, java.util.Set.of(), java.util.Set.of());
        return new BehaviorPolicyInterceptor(policy);
    }

    /**
     * 创建 OpenTelemetry 拦截器 Bean（条件注入），用于链路追踪与监控。
     * <p>
     * Creates the OpenTelemetry interceptor {@link Bean} (conditional) for distributed tracing and monitoring.
     * <p>
     * 仅在配置项 {@code atom.otel.enabled=true} 时生效。
     * <p>
     * Only activated when the property {@code atom.otel.enabled=true}.
     *
     * @return OpenTelemetry 拦截器实例 / OpenTelemetry interceptor instance
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(value = "atom.otel.enabled", havingValue = "true", matchIfMissing = false)
    public OpenTelemetryInterceptor openTelemetryInterceptor() {
        return new OpenTelemetryInterceptor();
    }

    /**
     * 创建默认类加载器提供者 Bean，用于 Agent 模块的类隔离加载。
     * <p>
     * Creates the default class loader provider {@link Bean} for isolated class loading of Agent modules.
     *
     * @return 默认类加载器提供者实例 / default class loader provider instance
     */
    @Bean
    @ConditionalOnMissingBean
    public DefaultClassLoaderProvider classLoaderProvider() {
        return new DefaultClassLoaderProvider();
    }

    /**
     * 创建基于 Micrometer 的治理指标采集器 Bean（条件注入）。
     * <p>
     * Creates a Micrometer-based governance metrics collector {@link Bean} (conditional).
     * <p>
     * 仅当 Micrometer {@link MeterRegistry} 在类路径上且用户未自定义 {@link GovernanceMetrics} 时生效。
     * <p>
     * Only activated when Micrometer {@link MeterRegistry} is on the classpath and the user
     * has not provided a custom {@link GovernanceMetrics}.
     *
     * @param meterRegistry Micrometer 指标注册表 / the Micrometer meter registry
     * @return Micrometer 治理指标采集器实例 / the Micrometer governance metrics collector instance
     */
    @Bean
    @ConditionalOnMissingBean(GovernanceMetrics.class)
    @ConditionalOnClass(MeterRegistry.class)
    public GovernanceMetrics governanceMetrics(MeterRegistry meterRegistry) {
        log.info("Atom: MicrometerGovernanceMetrics created with MeterRegistry [{}]",
                meterRegistry.getClass().getSimpleName());
        return new MicrometerGovernanceMetrics(meterRegistry);
    }

    /**
     * 创建 Atom 健康检查指标 Bean（条件注入）。
     * <p>
     * Creates an Atom health indicator {@link Bean} (conditional).
     * <p>
     * 仅当 Spring Boot Actuator 在类路径上时生效。
     * <p>
     * Only activated when Spring Boot Actuator is on the classpath.
     *
     * @param moduleRegistry 模块注册中心 / the module registry
     * @return Atom 健康检查指标实例 / the Atom health indicator instance
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnClass(name = "org.springframework.boot.actuate.health.HealthIndicator")
    public AtomHealthIndicator atomHealthIndicator(ModuleRegistry moduleRegistry) {
        log.info("Atom: AtomHealthIndicator created");
        return new AtomHealthIndicator(moduleRegistry);
    }
}
