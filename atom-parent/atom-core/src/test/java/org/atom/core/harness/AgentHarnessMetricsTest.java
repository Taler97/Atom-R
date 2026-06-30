package org.atom.core.harness;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import org.atom.api.context.SkillContext;
import org.atom.api.spi.GovernanceMetrics;
import org.atom.api.spi.MemoryProvider;
import org.atom.core.pipeline.Pipeline;
import org.atom.core.tx.UnitOfWorkManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AgentHarness 治理指标埋点测试。
 * <p>
 * 使用自定义 RecordingGovernanceMetrics 捕获指标调用，验证埋点行为符合规格契约。
 * <p>
 * Tests AgentHarness governance metrics instrumentation using a custom RecordingGovernanceMetrics
 * to capture metric calls and verify instrumentation behavior matches specification contracts.
 */
class AgentHarnessMetricsTest {

    private RecordingMetrics metrics;
    private Pipeline pipeline;
    private Map<String, Object> state;
    private MemoryProvider<Map<String, Object>> memoryProvider;

    @BeforeEach
    void setUp() {
        metrics = new RecordingMetrics();
        pipeline = new Pipeline();
        state = new ConcurrentHashMap<>();
        state.put("initial", "value");
        memoryProvider = createTestMemory(state);
    }

    @AfterEach
    void tearDown() {
        UnitOfWorkManager.clear();
    }

    // ========== 规格: 成功执行时 committed 计数 +1 ==========

    @Test
    void execute_success_incrementsCommittedCounter() {
        AgentHarness harness = new AgentHarness(null, pipeline, null,
                List.of(memoryProvider), metrics);

        harness.execute("s1", "hello", () -> "ok");

        assertThat(metrics.counterIncrements.get("atom.agent.calls")).isEqualTo(1);
        assertThat(metrics.counterIncrements.get("atom.tx.committed")).isEqualTo(1);
        assertThat(metrics.counterIncrements).doesNotContainKey("atom.tx.rolled_back");
        assertThat(metrics.counterIncrements).doesNotContainKey("atom.agent.failures");
        assertThat(metrics.timerRecords.get("atom.tx.duration")).hasSize(1);
    }

    // ========== 规格: 失败执行时 rolled_back 计数 +1 ==========

    @Test
    void execute_failure_incrementsRolledBackCounter() {
        AgentHarness harness = new AgentHarness(null, pipeline, null,
                List.of(memoryProvider), metrics);

        harness.execute("s1", "hello", () -> {
            memoryProvider.getState().put("key", "val");
            throw new RuntimeException("fail");
        });

        assertThat(metrics.counterIncrements.get("atom.agent.calls")).isEqualTo(1);
        assertThat(metrics.counterIncrements.get("atom.agent.failures")).isEqualTo(1);
        assertThat(metrics.counterIncrements.get("atom.tx.rolled_back")).isEqualTo(1);
        assertThat(metrics.counterIncrements).doesNotContainKey("atom.tx.committed");
        // 失败路径也应该记录耗时
        assertThat(metrics.timerRecords.get("atom.tx.duration")).hasSize(1);
    }

    // ========== 规格: 无 MemoryProvider 时不计事务指标 ==========

    @Test
    void execute_noMemoryProviders_doesNotCountTransactionMetrics() {
        AgentHarness harness = new AgentHarness(null, pipeline, null,
                List.of(), metrics);

        harness.execute("s1", "hello", () -> "ok");

        assertThat(metrics.counterIncrements.get("atom.agent.calls")).isEqualTo(1);
        assertThat(metrics.counterIncrements).doesNotContainKey("atom.tx.committed");
        assertThat(metrics.counterIncrements).doesNotContainKey("atom.tx.rolled_back");
        // 无事务路径也应记录耗时
        assertThat(metrics.timerRecords.get("atom.tx.duration")).hasSize(1);
    }

    // ========== 规格: preHandle 拒绝时不计事务指标 ==========

    @Test
    void execute_preHandleRejected_doesNotCountTransactionMetrics() {
        pipeline = new Pipeline();
        pipeline.addInterceptor(new org.atom.core.pipeline.Interceptor() {
            @Override
            public boolean preHandle(String skillName, Object input, SkillContext context) {
                return false;
            }
        });

        AgentHarness harness = new AgentHarness(null, pipeline, null,
                List.of(memoryProvider), metrics);

        harness.execute("s1", "hello", () -> "should not reach");

        assertThat(metrics.counterIncrements.get("atom.agent.calls")).isEqualTo(1);
        assertThat(metrics.counterIncrements).doesNotContainKey("atom.tx.committed");
        assertThat(metrics.counterIncrements).doesNotContainKey("atom.tx.rolled_back");
        assertThat(metrics.timerRecords).doesNotContainKey("atom.tx.duration");
    }

    // ========== 规格: 活跃事务数在执行期间 > 0，执行后归 0 ==========

    @Test
    void activeTransactionCount_isPositiveDuringExecution_zeroAfter() throws Exception {
        AgentHarness harness = new AgentHarness(null, pipeline, null,
                List.of(memoryProvider), metrics);

        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch outside = new CountDownLatch(1);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            executor.submit(() -> {
                harness.execute("s1", "hello", () -> {
                    // 在事务执行期间检查活跃事务数
                    inside.countDown();
                    try {
                        outside.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    return "ok";
                });
                return null;
            });

            assertThat(inside.await(5, TimeUnit.SECONDS)).isTrue();
            // 执行期间活跃事务数应为 1
            assertThat(harness.getActiveTransactionCount()).isEqualTo(1);

            outside.countDown();
            executor.shutdown();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

            // 执行完成后活跃事务数应归 0
            assertThat(harness.getActiveTransactionCount()).isZero();
        } finally {
            executor.shutdownNow();
        }
    }

    // ========== 规格: 并发执行时活跃事务数不超过线程数 ==========

    @Test
    void concurrentExecute_activeTransactionCountNeverExceedsThreadCount() throws Exception {
        AgentHarness harness = new AgentHarness(null, pipeline, null,
                List.of(memoryProvider), metrics);

        int threadCount = 20;
        CountDownLatch allStarted = new CountDownLatch(threadCount);
        CountDownLatch releaseAll = new CountDownLatch(1);
        CopyOnWriteArrayList<Integer> observedCounts = new CopyOnWriteArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threadCount; i++) {
                executor.submit(() -> {
                    harness.execute("s" + Thread.currentThread().threadId(), "input", () -> {
                        allStarted.countDown();
                        releaseAll.await(10, TimeUnit.SECONDS);
                        return "ok";
                    });
                    return null;
                });
            }

            assertThat(allStarted.await(10, TimeUnit.SECONDS)).isTrue();
            // 所有线程都在事务中，活跃事务数应等于线程数
            observedCounts.add(harness.getActiveTransactionCount());

            releaseAll.countDown();
        }

        // 活跃事务数应等于线程数（所有线程都在事务中时观测）
        assertThat(observedCounts).hasSize(1);
        assertThat(observedCounts.get(0)).isEqualTo(threadCount);
        // 执行完成后归零
        assertThat(harness.getActiveTransactionCount()).isZero();
    }

    // ========== 规格: 构造时注册 Gauge ==========

    @Test
    void constructor_registersActiveTransactionGauge() {
        new AgentHarness(null, pipeline, null, List.of(memoryProvider), metrics);

        assertThat(metrics.registeredGauges).containsKey("atom.tx.active");
    }

    // ========== 规格: 构造时注册所有 Counter 和 Timer ==========

    @Test
    void constructor_registersAllCountersAndTimers() {
        new AgentHarness(null, pipeline, null, List.of(memoryProvider), metrics);

        assertThat(metrics.registeredCounters)
                .containsExactlyInAnyOrder(
                        "atom.agent.calls",
                        "atom.agent.failures",
                        "atom.tx.committed",
                        "atom.tx.rolled_back");
        assertThat(metrics.registeredTimers)
                .containsExactly("atom.tx.duration");
    }

    // ========== 辅助类和方法 ==========

    @SuppressWarnings("unchecked")
    private static MemoryProvider<Map<String, Object>> createTestMemory(Map<String, Object> state) {
        return new MemoryProvider<>() {
            @Override
            public Map<String, Object> snapshot() {
                return new java.util.LinkedHashMap<>(state);
            }

            @Override
            public void applyChanges(String jsonPatch) {
            }

            @Override
            public void revertChanges(Map<String, Object> snapshot) {
                state.clear();
                state.putAll(snapshot);
            }

            @Override
            public Map<String, Object> getState() {
                return state;
            }
        };
    }

    /**
     * 记录所有指标调用的 GovernanceMetrics 实现。
     * <p>
     * Records all metric calls for verification in tests.
     */
    private static final class RecordingMetrics implements GovernanceMetrics {
        final Map<String, Long> counterIncrements = new ConcurrentHashMap<>();
        final Map<String, CopyOnWriteArrayList<Long>> timerRecords = new ConcurrentHashMap<>();
        final Map<String, Supplier<Number>> registeredGauges = new ConcurrentHashMap<>();
        final CopyOnWriteArrayList<String> registeredCounters = new CopyOnWriteArrayList<>();
        final CopyOnWriteArrayList<String> registeredTimers = new CopyOnWriteArrayList<>();

        @Override
        public void gauge(String name, Supplier<Number> supplier, String... tags) {
            registeredGauges.put(name, supplier);
        }

        @Override
        public Counter counter(String name, String... tags) {
            registeredCounters.add(name);
            return (amount, t) -> counterIncrements.merge(name, amount, Long::sum);
        }

        @Override
        public Timer timer(String name, String... tags) {
            registeredTimers.add(name);
            return (nanos, t) -> timerRecords.computeIfAbsent(name, k -> new CopyOnWriteArrayList<>()).add(nanos);
        }
    }
}
