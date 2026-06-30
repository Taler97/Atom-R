package org.atom.api.spi;

/**
 * 治理指标采集 SPI 接口，用于向外部指标系统（Micrometer、OpenTelemetry Metrics 等）暴露 Atom 治理层的运行时指标。
 * <p>
 * Governance metrics collection SPI interface for exposing Atom governance layer runtime metrics
 * to external metrics systems (Micrometer, OpenTelemetry Metrics, etc.).
 * <p>
 * 实现可以是：
 * <ul>
 *   <li>NoopGovernanceMetrics —— 默认空实现，零依赖（atom-core 内置）</li>
 *   <li>MicrometerGovernanceMetrics —— 基于 Micrometer 的实现（atom-spring-boot-starter 内置）</li>
 *   <li>自定义实现 —— 用户可对接任意指标后端</li>
 * </ul>
 * <p>
 * Implementations can be:
 * <ul>
 *   <li>NoopGovernanceMetrics — default no-op implementation, zero dependency (built into atom-core)</li>
 *   <li>MicrometerGovernanceMetrics — Micrometer-based implementation (built into atom-spring-boot-starter)</li>
 *   <li>Custom implementation — users can integrate any metrics backend</li>
 * </ul>
 */
public interface GovernanceMetrics {

    /**
     * 注册一个 Gauge 指标（瞬时值），如活跃事务数、模块数、剩余配额。
     * <p>
     * Registers a Gauge metric (instantaneous value), e.g. active transaction count, module count, remaining quota.
     *
     * @param name     指标名称 / the metric name
     * @param supplier 指标值的提供者 / the supplier of the metric value
     * @param tags     指标标签键值对（如 "module", "xxx"）/ tag key-value pairs (e.g. "module", "xxx")
     */
    void gauge(String name, java.util.function.Supplier<Number> supplier, String... tags);

    /**
     * 注册一个 Counter 指标（单调递增计数器），如累计提交事务数、累计配额拒绝次数。
     * <p>
     * Registers a Counter metric (monotonically increasing counter), e.g. total committed transactions, total quota rejections.
     *
     * @param name  指标名称 / the metric name
     * @param tags  指标标签键值对 / tag key-value pairs
     * @return 可递增的计数器句柄 / an incrementable counter handle
     */
    Counter counter(String name, String... tags);

    /**
     * 注册一个 Timer 指标（耗时分布），如事务执行耗时、Agent 调用耗时。
     * <p>
     * Registers a Timer metric (duration distribution), e.g. transaction execution time, agent call latency.
     *
     * @param name  指标名称 / the metric name
     * @param tags  指标标签键值对 / tag key-value pairs
     * @return 可记录耗时的计时器句柄 / a timer handle for recording durations
     */
    Timer timer(String name, String... tags);

    /**
     * 计数器句柄，支持递增操作。
     * <p>
     * Counter handle supporting increment operations.
     */
    interface Counter {
        /**
         * 递增计数器。
         * <p>
         * Increments the counter.
         *
         * @param amount 递增量（必须非负）/ the increment amount (must be non-negative)
         * @param tags   动态标签键值对 / dynamic tag key-value pairs
         */
        void increment(long amount, String... tags);

        /**
         * 递增计数器 1。
         * <p>
         * Increments the counter by 1.
         *
         * @param tags 动态标签键值对 / dynamic tag key-value pairs
         */
        default void increment(String... tags) {
            increment(1, tags);
        }
    }

    /**
     * 计时器句柄，支持记录耗时。
     * <p>
     * Timer handle supporting duration recording.
     */
    interface Timer {
        /**
         * 记录一次耗时（纳秒）。
         * <p>
         * Records a duration in nanoseconds.
         *
         * @param nanos 耗时（纳秒）/ the duration in nanoseconds
         * @param tags  动态标签键值对 / dynamic tag key-value pairs
         */
        void record(long nanos, String... tags);
    }
}
