package org.atom.core.metrics;

import java.util.function.Supplier;

import org.atom.api.spi.GovernanceMetrics;

/**
 * 空实现治理指标采集器，不采集任何指标，作为默认实现。
 * <p>
 * No-op governance metrics collector that does not collect any metrics, serving as the default implementation.
 * <p>
 * 当用户未提供 {@link GovernanceMetrics} 的自定义实现时，使用此实现以避免 NPE。
 * 所有方法均为空操作，零性能开销。
 * <p>
 * When the user does not provide a custom {@link GovernanceMetrics} implementation,
 * this implementation is used to avoid NPE. All methods are no-ops with zero performance overhead.
 */
public final class NoopGovernanceMetrics implements GovernanceMetrics {

    private static final NoopGovernanceMetrics INSTANCE = new NoopGovernanceMetrics();
    private static final Counter NOOP_COUNTER = new NoopCounter();
    private static final Timer NOOP_TIMER = new NoopTimer();

    /**
     * 获取单例实例。
     * <p>
     * Returns the singleton instance.
     *
     * @return 单例实例 / the singleton instance
     */
    public static NoopGovernanceMetrics instance() {
        return INSTANCE;
    }

    private NoopGovernanceMetrics() {
    }

    @Override
    public void gauge(String name, Supplier<Number> supplier, String... tags) {
        // no-op
    }

    @Override
    public Counter counter(String name, String... tags) {
        return NOOP_COUNTER;
    }

    @Override
    public Timer timer(String name, String... tags) {
        return NOOP_TIMER;
    }

    private static final class NoopCounter implements Counter {
        @Override
        public void increment(long amount, String... tags) {
            // no-op
        }
    }

    private static final class NoopTimer implements Timer {
        @Override
        public void record(long nanos, String... tags) {
            // no-op
        }
    }
}
