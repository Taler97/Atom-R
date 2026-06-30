package org.atom.core.integration;

import java.util.LinkedHashMap;
import java.util.Map;

import org.atom.api.context.SkillContext;
import org.atom.api.exception.SkillException;
import org.atom.api.exception.UnitOfWorkException;
import org.atom.api.spi.MemoryProvider;
import org.atom.api.spi.SkillRoutine;
import org.atom.core.context.SkillContextImpl;
import org.atom.core.pipeline.Interceptor;
import org.atom.core.pipeline.Pipeline;
import org.atom.core.registry.ModuleRegistry;
import org.atom.core.tx.UnitOfWorkManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AtomIntegrationTest {

    private ModuleRegistry registry;
    private Pipeline pipeline;
    private Map<String, Object> state;
    private MemoryProvider<Map<String, Object>> memory;

    @BeforeEach
    void setUp() {
        registry = new ModuleRegistry();
        pipeline = new Pipeline();
        state = new LinkedHashMap<>();
        state.put("initial", "value");

        memory = new MemoryProvider<>() {
            private final Map<String, Object> data = new LinkedHashMap<>(state);

            @Override
            public Map<String, Object> snapshot() {
                return new LinkedHashMap<>(data);
            }

            @Override
            public void applyChanges(String jsonPatch) {
                // In this test, we accept but don't process JSON Patch
                // (real implementations would parse and apply it)
            }

            @Override
            public void revertChanges(Map<String, Object> snapshot) {
                data.clear();
                data.putAll(snapshot);
            }

            @Override
            public Map<String, Object> getState() {
                return data;
            }
        };
    }

    @AfterEach
    void tearDown() {
        UnitOfWorkManager.clear();
    }

    @Test
    void shouldExecuteSkillWithTransactionCommit() throws Exception {
        SkillRoutine<String, String> skill = (input, ctx) -> {
            MemoryProvider<Map<String, Object>> mem = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "test-memory");
            mem.getState().put("step", "committed");
            return "done";
        };

        Map<String, MemoryProvider<?>> memories = Map.of("test-memory", memory);
        Map<String, MemoryProvider<?>> uowMemories = new LinkedHashMap<>(memories);

        UnitOfWorkManager.begin(uowMemories);
        SkillContextImpl ctx = new SkillContextImpl(uowMemories, Map.of());
        String result = skill.execute("input", ctx);
        UnitOfWorkManager.commit();

        assertThat(result).isEqualTo("done");
        Map<String, Object> finalState = memory.getState();
        assertThat(finalState)
                .containsEntry("initial", "value")
                .containsEntry("step", "committed");
    }

    @Test
    void shouldRollbackStateOnSkillException() {
        SkillRoutine<String, String> skill = (input, ctx) -> {
            MemoryProvider<Map<String, Object>> mem = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "test-memory");
            mem.getState().put("temporary", "should-not-persist");
            mem.getState().remove("initial");
            throw new SkillException("intentional failure");
        };

        Map<String, MemoryProvider<?>> memories = Map.of("test-memory", memory);
        Map<String, MemoryProvider<?>> uowMemories = new LinkedHashMap<>(memories);

        assertThatThrownBy(() -> {
            try {
                UnitOfWorkManager.begin(uowMemories);
                SkillContextImpl ctx = new SkillContextImpl(uowMemories, Map.of());
                skill.execute("input", ctx);
                UnitOfWorkManager.commit();
            } catch (SkillException e) {
                UnitOfWorkManager.rollback();
                throw e;
            }
        }).isInstanceOf(SkillException.class);

        Map<String, Object> finalState = memory.getState();
        assertThat(finalState)
                .containsEntry("initial", "value")
                .doesNotContainKey("temporary");
    }

    @Test
    void pipelineShouldExecutePreAndPostHandleAroundSkill() throws Exception {
        RecordingInterceptor interceptor = new RecordingInterceptor();
        pipeline.addInterceptor(interceptor);

        SkillRoutine<String, String> skill = (input, ctx) -> {
            interceptor.record("skill-executed");
            return "ok";
        };

        SkillContext dummyCtx = new SkillContextImpl(Map.of(), Map.of());

        boolean proceed = pipeline.preHandle("test-skill", "input", dummyCtx);
        assertThat(proceed).isTrue();

        String result = skill.execute("input", dummyCtx);

        pipeline.postHandle("test-skill", "input", result, dummyCtx);
        pipeline.afterCompletion("test-skill", "input", result, null, dummyCtx);

        assertThat(result).isEqualTo("ok");
        assertThat(interceptor.actions)
                .containsExactly("pre-handle", "skill-executed", "post-handle", "after-completion");
    }

    @Test
    void multipleInterceptorsShouldExecuteInCorrectOrder() throws Exception {
        RecordingInterceptor first = new RecordingInterceptor("first");
        RecordingInterceptor second = new RecordingInterceptor("second");
        pipeline.addInterceptor(first);
        pipeline.addInterceptor(second);

        SkillRoutine<String, String> skill = (input, ctx) -> {
            first.record("skill");
            second.record("skill");
            return "ok";
        };

        SkillContext dummyCtx = new SkillContextImpl(Map.of(), Map.of());

        pipeline.preHandle("test", "input", dummyCtx);
        skill.execute("input", dummyCtx);
        pipeline.postHandle("test", "input", "ok", dummyCtx);
        pipeline.afterCompletion("test", "input", "ok", null, dummyCtx);

        // preHandle: first → second (order added)
        // postHandle: second → first (reverse)
        // afterCompletion: second → first (reverse)
        assertThat(first.actions).containsExactly(
                "first-pre-handle",
                "first-skill",
                "first-post-handle",
                "first-after-completion");
        assertThat(second.actions).containsExactly(
                "second-pre-handle",
                "second-skill",
                "second-post-handle",
                "second-after-completion");
    }

    @Test
    void preHandleShouldBlockExecutionWhenInterceptorReturnsFalse() {
        BlockAllInterceptor blocker = new BlockAllInterceptor();
        pipeline.addInterceptor(blocker);

        RecordingInterceptor after = new RecordingInterceptor("after");
        pipeline.addInterceptor(after);

        SkillContext dummyCtx = new SkillContextImpl(Map.of(), Map.of());
        boolean proceed = pipeline.preHandle("test", "input", dummyCtx);

        assertThat(proceed).isFalse();
        assertThat(after.preHandleCalled).isFalse();
    }

    @Test
    void afterCompletionShouldRunForAllInterceptorsEvenWhenOneFails() {
        RecordingInterceptor first = new RecordingInterceptor("first");
        FailingAfterCompletionInterceptor failer = new FailingAfterCompletionInterceptor();
        RecordingInterceptor last = new RecordingInterceptor("last");

        pipeline.addInterceptor(first);
        pipeline.addInterceptor(failer);
        pipeline.addInterceptor(last);

        SkillContext dummyCtx = new SkillContextImpl(Map.of(), Map.of());

        // This should complete without throwing, even though failer throws in afterCompletion
        pipeline.afterCompletion("test", "input", null, null, dummyCtx);

        // All interceptors' afterCompletion should have been called
        assertThat(first.afterCompletionCalled).isTrue();
        assertThat(last.afterCompletionCalled).isTrue();
    }

    @Test
    void shouldSupportMultipleMemoryProvidersInOneTransaction() throws Exception {
        Map<String, Object> stateA = new LinkedHashMap<>(Map.of("keyA", "valA"));
        Map<String, Object> stateB = new LinkedHashMap<>(Map.of("keyB", "valB"));

        MemoryProvider<Map<String, Object>> memA = createSimpleMemory(stateA);
        MemoryProvider<Map<String, Object>> memB = createSimpleMemory(stateB);

        SkillRoutine<String, String> skill = (input, ctx) -> {
            MemoryProvider<Map<String, Object>> a = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "memA");
            MemoryProvider<Map<String, Object>> b = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "memB");
            a.getState().put("modified", "yesA");
            b.getState().put("modified", "yesB");
            return "multi-mem-ok";
        };

        Map<String, MemoryProvider<?>> memories = new LinkedHashMap<>();
        memories.put("memA", memA);
        memories.put("memB", memB);

        UnitOfWorkManager.begin(memories);
        SkillContextImpl ctx = new SkillContextImpl(memories, Map.of());
        String result = skill.execute("input", ctx);
        UnitOfWorkManager.commit();

        assertThat(result).isEqualTo("multi-mem-ok");
        assertThat(memA.getState()).containsEntry("modified", "yesA");
        assertThat(memB.getState()).containsEntry("modified", "yesB");
    }

    @Test
    void shouldRollbackMultipleMemoriesOnException() {
        Map<String, Object> stateA = new LinkedHashMap<>(Map.of("keyA", "valA"));
        Map<String, Object> stateB = new LinkedHashMap<>(Map.of("keyB", "valB"));

        MemoryProvider<Map<String, Object>> memA = createSimpleMemory(stateA);
        MemoryProvider<Map<String, Object>> memB = createSimpleMemory(stateB);

        SkillRoutine<String, String> skill = (input, ctx) -> {
            MemoryProvider<Map<String, Object>> a = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "memA");
            a.getState().put("modified", "yesA");
            MemoryProvider<Map<String, Object>> b = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "memB");
            b.getState().put("modified", "yesB");
            throw new SkillException("rollback both");
        };

        Map<String, MemoryProvider<?>> memories = new LinkedHashMap<>();
        memories.put("memA", memA);
        memories.put("memB", memB);

        assertThatThrownBy(() -> {
            try {
                UnitOfWorkManager.begin(memories);
                SkillContextImpl ctx = new SkillContextImpl(memories, Map.of());
                skill.execute("input", ctx);
                UnitOfWorkManager.commit();
            } catch (SkillException e) {
                UnitOfWorkManager.rollback();
                throw e;
            }
        }).isInstanceOf(SkillException.class);

        assertThat(stateA)
                .doesNotContainKey("modified")
                .containsEntry("keyA", "valA");
        assertThat(stateB)
                .doesNotContainKey("modified")
                .containsEntry("keyB", "valB");
    }

    private static MemoryProvider<Map<String, Object>> createSimpleMemory(Map<String, Object> initialState) {
        Map<String, Object> data = new LinkedHashMap<>(initialState);
        return new MemoryProvider<>() {
            @Override
            public Map<String, Object> snapshot() {
                return new LinkedHashMap<>(data);
            }

            @Override
            public void applyChanges(String jsonPatch) {
            }

            @Override
            public void revertChanges(Map<String, Object> snapshot) {
                data.clear();
                data.putAll(snapshot);
            }

            @Override
            public Map<String, Object> getState() {
                return data;
            }
        };
    }

    // ===== 测试辅助拦截器 (Test helper interceptors) =====

    static class RecordingInterceptor implements Interceptor {
        final String name;
        final java.util.List<String> actions = new java.util.ArrayList<>();
        boolean preHandleCalled;
        boolean postHandleCalled;
        boolean afterCompletionCalled;

        RecordingInterceptor() {
            this.name = "";
        }

        RecordingInterceptor(String name) {
            this.name = name;
        }

        void record(String action) {
            actions.add(name.isEmpty() ? action : name + "-" + action);
        }

        @Override
        public boolean preHandle(String skillName, Object input, SkillContext context) {
            preHandleCalled = true;
            record("pre-handle");
            return true;
        }

        @Override
        public void postHandle(String skillName, Object input, Object result, SkillContext context) {
            postHandleCalled = true;
            record("post-handle");
        }

        @Override
        public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
            afterCompletionCalled = true;
            record("after-completion");
        }
    }

    static class BlockAllInterceptor implements Interceptor {
        @Override
        public boolean preHandle(String skillName, Object input, SkillContext context) {
            return false;
        }
    }

    static class FailingAfterCompletionInterceptor implements Interceptor {
        @Override
        public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
            throw new RuntimeException("intentional afterCompletion failure");
        }
    }
}
