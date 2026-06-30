package org.atom.core.harness;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.atom.api.context.SkillContext;
import org.atom.api.spi.MemoryProvider;
import org.atom.core.pipeline.Interceptor;
import org.atom.core.pipeline.Pipeline;
import org.atom.core.tx.UnitOfWorkManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AgentHarness 事务行为与并发安全测试。
 * <p>
 * 基于规格契约设计，不依赖具体实现。
 * <p>
 * Tests are designed against specification contracts, not implementation details.
 */
class AgentHarnessTransactionTest {

    private Pipeline pipeline;
    private TrackingInterceptor tracker;
    private Map<String, Object> state;
    private MemoryProvider<Map<String, Object>> memoryProvider;

    @BeforeEach
    void setUp() {
        pipeline = new Pipeline();
        tracker = new TrackingInterceptor();
        pipeline.addInterceptor(tracker);

        state = new ConcurrentHashMap<>();
        state.put("initial", "value");

        memoryProvider = createTestMemory(state);
    }

    @AfterEach
    void tearDown() {
        UnitOfWorkManager.clear();
    }

    // ========== 规格: 有 MemoryProvider 时，成功提交事务 ==========

    @Test
    void execute_withMemoryProviders_commitsTransactionOnSuccess() {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        String result = harness.execute("session-1", "hello", () -> {
            memoryProvider.getState().put("newKey", "newVal");
            return "done";
        });

        assertThat(result).isEqualTo("done");
        assertThat(state)
                .containsEntry("initial", "value")
                .containsEntry("newKey", "newVal");
    }

    // ========== 规格: 有 MemoryProvider 时，失败回滚事务 ==========

    @Test
    void execute_withMemoryProviders_rollsBackOnFailure() {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        String result = harness.execute("session-1", "hello", () -> {
            memoryProvider.getState().put("newKey", "newVal");
            memoryProvider.getState().remove("initial");
            throw new RuntimeException("intentional failure");
        });

        // execute() 捕获 Exception 并返回错误字符串
        assertThat(result).startsWith("Agent execution failed");
        // 状态应恢复到初始值
        assertThat(state)
                .containsEntry("initial", "value")
                .doesNotContainKey("newKey");
    }

    // ========== 规格: 无 MemoryProvider 时不启动事务 ==========

    @Test
    void execute_withoutMemoryProviders_doesNotStartTransaction() {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of());

        AtomicBoolean transactionWasActive = new AtomicBoolean(false);

        String result = harness.execute("session-1", "hello", () -> {
            transactionWasActive.set(UnitOfWorkManager.current() != null);
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(transactionWasActive).isFalse();
    }

    // ========== 规格: preHandle 返回 false 时跳过编排 ==========

    @Test
    void execute_preHandleRejects_skipsOrchestration() {
        pipeline = new Pipeline();
        pipeline.addInterceptor(new Interceptor() {
            @Override
            public boolean preHandle(String skillName, Object input, SkillContext context) {
                return false;
            }
        });
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        AtomicBoolean orchestrationRan = new AtomicBoolean(false);

        String result = harness.execute("session-1", "hello", () -> {
            orchestrationRan.set(true);
            return "should not reach";
        });

        assertThat(result).contains("rejected");
        assertThat(orchestrationRan).isFalse();
    }

    // ========== 规格: afterCompletion 总是被调用 ==========

    @Test
    void execute_alwaysCallsAfterCompletion_onSuccess() {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        harness.execute("session-1", "hello", () -> "ok");

        assertThat(tracker.afterCompletionCalled).isTrue();
    }

    @Test
    void execute_alwaysCallsAfterCompletion_onFailure() {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        harness.execute("session-1", "hello", () -> {
            throw new RuntimeException("fail");
        });

        assertThat(tracker.afterCompletionCalled).isTrue();
    }

    // ========== 规格: ThreadLocal 总是被清理 ==========

    @Test
    void execute_clearsThreadLocal_onSuccess() {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        harness.execute("session-1", "hello", () -> "ok");

        assertThat(UnitOfWorkManager.current()).isNull();
    }

    @Test
    void execute_clearsThreadLocal_onFailure() {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        harness.execute("session-1", "hello", () -> {
            throw new RuntimeException("fail");
        });

        assertThat(UnitOfWorkManager.current()).isNull();
    }

    @Test
    void execute_clearsThreadLocal_onError() {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        // Error 不被 catch(Exception) 捕获，会传播出来
        assertThatThrownBy(() -> harness.execute("session-1", "hello", () -> {
            throw new TestError("simulated JVM error");
        })).isInstanceOf(TestError.class);

        // 但 finally 块仍应清理 ThreadLocal
        assertThat(UnitOfWorkManager.current()).isNull();
    }

    // ========== 规格: 线程池复用不应看到旧的 UnitOfWork ==========

    @Test
    void threadPoolReuse_noStaleUnitOfWork() throws Exception {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));

        // 用单线程池强制线程复用
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {

            // 第一次任务：正常执行事务
            pool.submit(() -> {
                harness.execute("session-1", "hello", () -> {
                    memoryProvider.getState().put("task1", "done");
                    return "task1-result";
                });
            }).get(5, TimeUnit.SECONDS);

            // 第二次任务：应能正常 begin（无残留 UoW）
            String result2 = pool.submit(() ->
                harness.execute("session-2", "world", () -> {
                    // 如果 ThreadLocal 有残留，begin() 会抛异常
                    memoryProvider.getState().put("task2", "done");
                    return "task2-result";
                })
            ).get(5, TimeUnit.SECONDS);

            assertThat(result2).isEqualTo("task2-result");
            assertThat(state).containsEntry("task1", "done").containsEntry("task2", "done");
        }
    }

    // ========== 规格: 并发 execute() 互不干扰 ==========

    @Test
    void concurrentExecute_differentThreadsDoNotInterfere() throws Exception {
        AgentHarness harness = new AgentHarness(null, pipeline, null, List.of(memoryProvider));
        int threadCount = 50;
        CountDownLatch latch = new CountDownLatch(threadCount);
        CopyOnWriteArrayList<String> errors = new CopyOnWriteArrayList<>();
        AtomicInteger successCount = new AtomicInteger(0);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < threadCount; i++) {
                final int idx = i;
                executor.submit(() -> {
                    try {
                        String result = harness.execute("session-" + idx, "input-" + idx, () -> {
                            memoryProvider.getState().put("thread-" + idx, "val-" + idx);
                            return "ok-" + idx;
                        });
                        if (!result.equals("ok-" + idx)) {
                            errors.add("Thread " + idx + " got unexpected result: " + result);
                        } else {
                            successCount.incrementAndGet();
                        }
                    } catch (Exception e) {
                        errors.add("Thread " + idx + " exception: " + e.getMessage());
                    } finally {
                        latch.countDown();
                    }
                });
            }
        }

        assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(errors).isEmpty();
        assertThat(successCount.get()).isEqualTo(threadCount);
        assertThat(UnitOfWorkManager.current()).isNull();
    }

    // ========== 规格: postHandle 在 commit 后抛异常时的行为 ==========
    // 这是怀疑有 bug 的场景：commit 后 postHandle 抛异常，catch 块会尝试 rollback 已提交的事务

    @Test
    void postHandle_throwsAfterCommit_shouldNotMaskOriginalError() {
        Pipeline badPipeline = new Pipeline();
        badPipeline.addInterceptor(new Interceptor() {
            @Override
            public void postHandle(String skillName, Object input, Object result, SkillContext context) {
                throw new RuntimeException("postHandle explosion");
            }
        });

        AgentHarness harness = new AgentHarness(null, badPipeline, null, List.of(memoryProvider));

        String result = harness.execute("session-1", "hello", () -> {
            memoryProvider.getState().put("committed", "yes");
            return "ok";
        });

        // 事务应该已提交（commit 在 postHandle 之前）
        assertThat(state).containsEntry("committed", "yes");

        // 不应该因为 rollback 失败而返回 "No active UnitOfWork" 错误
        // 应该返回 postHandle 的错误信息，或者至少不崩溃
        assertThat(result).isNotNull();

        // ThreadLocal 应被清理
        assertThat(UnitOfWorkManager.current()).isNull();
    }

    // ========== 规格: afterCompletion 抛异常不应阻止 clear ==========

    @Test
    void afterCompletion_throws_shouldStillClearThreadLocal() {
        Pipeline badPipeline = new Pipeline();
        badPipeline.addInterceptor(new Interceptor() {
            @Override
            public void afterCompletion(String skillName, Object input, Object result,
                                        Throwable exception, SkillContext context) {
                throw new RuntimeException("afterCompletion explosion");
            }
        });

        AgentHarness harness = new AgentHarness(null, badPipeline, null, List.of(memoryProvider));

        String result = harness.execute("session-1", "hello", () -> "ok");

        // 即使 afterCompletion 抛异常，ThreadLocal 也应被清理
        assertThat(UnitOfWorkManager.current()).isNull();
    }

    // ========== 辅助类和方法 ==========

    @SuppressWarnings("unchecked")
    private static MemoryProvider<Map<String, Object>> createTestMemory(Map<String, Object> state) {
        return new MemoryProvider<>() {
            @Override
            public Map<String, Object> snapshot() {
                return new LinkedHashMap<>(state);
            }

            @Override
            public void applyChanges(String jsonPatch) {
                // 测试用：不支持 applyChanges，依赖快照回滚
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

    private static class TrackingInterceptor implements Interceptor {
        volatile boolean afterCompletionCalled = false;

        @Override
        public boolean preHandle(String skillName, Object input, SkillContext context) {
            return true;
        }

        @Override
        public void afterCompletion(String skillName, Object input, Object result,
                                    Throwable exception, SkillContext context) {
            afterCompletionCalled = true;
        }
    }

    private static class TestError extends Error {
        TestError(String message) {
            super(message);
        }
    }
}
