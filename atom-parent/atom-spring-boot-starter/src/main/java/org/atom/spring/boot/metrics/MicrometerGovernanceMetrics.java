package org.atom.spring.boot.metrics;

import java.util.Arrays;
import java.util.function.Supplier;

import org.atom.api.spi.GovernanceMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;

/**
 * 基于 Micrometer 的治理指标采集器实现。
 * <p>
 * Micrometer-based governance metrics collector implementation.
 * <p>
 * 将 Atom 治理层的指标通过 Micrometer {@link MeterRegistry} 暴露给 Prometheus、Datadog、Grafana 等后端。
 * 当 Spring Boot Actuator 在类路径上时，自动装配此实现。
 * <p>
 * Exposes Atom governance layer metrics through Micrometer {@link MeterRegistry} to backends like
 * Prometheus, Datadog, Grafana, etc. Auto-configured when Spring Boot Actuator is on the classpath.
 */
public class MicrometerGovernanceMetrics implements GovernanceMetrics {

    private static final Logger log = LoggerFactory.getLogger(MicrometerGovernanceMetrics.class);

    private final MeterRegistry meterRegistry;

    /**
     * 创建 MicrometerGovernanceMetrics 实例。
     * <p>
     * Creates a MicrometerGovernanceMetrics instance.
     *
     * @param meterRegistry Micrometer 指标注册表 / the Micrometer meter registry
     */
    public MicrometerGovernanceMetrics(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    public void gauge(String name, Supplier<Number> supplier, String... tags) {
        try {
            meterRegistry.gauge(name, toTags(tags), supplier, s -> {
                Number value = s.get();
                return value != null ? value.doubleValue() : 0.0;
            });
        } catch (Exception e) {
            log.warn("Failed to register gauge '{}': {}", name, e.getMessage());
        }
    }

    @Override
    public Counter counter(String name, String... tags) {
        io.micrometer.core.instrument.Counter micrometerCounter =
                meterRegistry.counter(name, toTags(tags));
        return new MicrometerCounter(micrometerCounter);
    }

    @Override
    public Timer timer(String name, String... tags) {
        io.micrometer.core.instrument.Timer micrometerTimer =
                meterRegistry.timer(name, toTags(tags));
        return new MicrometerTimer(micrometerTimer);
    }

    /**
     * 将 String... tags 转换为 Micrometer Tags。
     * <p>
     * Converts String... tags to Micrometer Tags.
     * <p>
     * tags 格式为交替的 key-value 对，如 ("module", "xxx", "type", "memory")。
     * 如果 tags 长度为奇数，最后一个会被忽略。
     * <p>
     * Tags are alternating key-value pairs, e.g. ("module", "xxx", "type", "memory").
     * If the tags array has odd length, the last element is ignored.
     */
    private static Tags toTags(String... tags) {
        if (tags == null || tags.length == 0) {
            return Tags.empty();
        }
        Tags result = Tags.empty();
        for (int i = 0; i + 1 < tags.length; i += 2) {
            result = result.and(tags[i], tags[i + 1]);
        }
        return result;
    }

    private static final class MicrometerCounter implements Counter {
        private final io.micrometer.core.instrument.Counter delegate;

        MicrometerCounter(io.micrometer.core.instrument.Counter delegate) {
            this.delegate = delegate;
        }

        @Override
        public void increment(long amount, String... tags) {
            if (amount < 0) {
                log.warn("Counter increment with negative amount ({}) ignored", amount);
                return;
            }
            // Micrometer Counter 只支持无标签的 increment
            // 动态标签需要在注册时指定，这里使用预注册的 counter
            delegate.increment(amount);
        }
    }

    private static final class MicrometerTimer implements Timer {
        private final io.micrometer.core.instrument.Timer delegate;

        MicrometerTimer(io.micrometer.core.instrument.Timer delegate) {
            this.delegate = delegate;
        }

        @Override
        public void record(long nanos, String... tags) {
            if (nanos < 0) {
                log.warn("Timer record with negative nanos ({}) ignored", nanos);
                return;
            }
            delegate.record(java.time.Duration.ofNanos(nanos));
        }
    }
}
