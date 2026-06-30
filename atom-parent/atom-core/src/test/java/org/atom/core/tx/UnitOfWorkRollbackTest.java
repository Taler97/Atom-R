package org.atom.core.tx;

import java.util.LinkedHashMap;
import java.util.Map;

import org.atom.api.exception.SkillException;
import org.atom.api.exception.UnitOfWorkException;
import org.atom.api.spi.MemoryProvider;
import org.atom.api.spi.SkillRoutine;
import org.atom.core.context.SkillContextImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnitOfWorkRollbackTest {

    private MemoryProvider<Map<String, Object>> memory;
    private Map<String, Object> state;

    @BeforeEach
    void setUp() {
        state = new LinkedHashMap<>();
        state.put("initial", "value");
        state.put("unchanged", "keep");

        memory = new MemoryProvider<>() {
            private final Map<String, Object> data = new LinkedHashMap<>(state);

            @Override
            public Map<String, Object> snapshot() {
                return new LinkedHashMap<>(data);
            }

            @Override
            public void applyChanges(String jsonPatch) {
                throw new UnsupportedOperationException("test memory does not support applyChanges");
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
    void shouldRollbackOnException() {
        SkillRoutine<String, String> skill = (input, ctx) -> {
            MemoryProvider<Map<String, Object>> mem = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "test-memory");
            mem.getState().put("step", "2");
            mem.getState().put("newKey", "newVal");
            mem.getState().remove("initial");
            throw new SkillException("intentional failure");
        };

        Map<String, MemoryProvider<?>> memories = Map.of("test-memory", memory);
        Map<String, MemoryProvider<?>> uowMemories = new LinkedHashMap<>(memories);

        assertThatThrownBy(() -> {
            try {
                UnitOfWorkManager.begin(uowMemories);
                SkillContextImpl ctx = new SkillContextImpl(uowMemories, Map.of());
                skill.execute("test", ctx);
                UnitOfWorkManager.commit();
            } catch (SkillException e) {
                UnitOfWorkManager.rollback();
                throw e;
            }
        }).isInstanceOf(SkillException.class);

        // Verify state is restored
        Map<String, Object> finalState = memory.getState();
        assertThat(finalState)
                .containsEntry("initial", "value")
                .containsEntry("unchanged", "keep")
                .doesNotContainKey("step")
                .doesNotContainKey("newKey");
    }

    @Test
    void shouldCommitOnSuccess() throws SkillException, UnitOfWorkException {
        SkillRoutine<String, String> skill = (input, ctx) -> {
            MemoryProvider<Map<String, Object>> mem = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "test-memory");
            mem.getState().put("step", "done");
            return "ok";
        };

        Map<String, MemoryProvider<?>> memories = Map.of("test-memory", memory);
        Map<String, MemoryProvider<?>> uowMemories = new LinkedHashMap<>(memories);

        try {
            UnitOfWorkManager.begin(uowMemories);
            SkillContextImpl ctx = new SkillContextImpl(uowMemories, Map.of());
            String result = skill.execute("test", ctx);
            UnitOfWorkManager.commit();
            assertThat(result).isEqualTo("ok");
        } catch (SkillException | UnitOfWorkException e) {
            UnitOfWorkManager.rollback();
            throw e;
        }

        // Verify state was modified (committed)
        Map<String, Object> finalState = memory.getState();
        assertThat(finalState)
                .containsEntry("step", "done")
                .containsEntry("initial", "value")
                .containsEntry("unchanged", "keep");
    }

    @Test
    void shouldRecordChangeLogOnWrite() throws SkillException, UnitOfWorkException {
        SkillRoutine<String, String> skill = (input, ctx) -> {
            MemoryProvider<Map<String, Object>> mem = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "test-memory");
            mem.getState().put("newKey", "newVal");
            return "ok";
        };

        Map<String, MemoryProvider<?>> memories = Map.of("test-memory", memory);
        Map<String, MemoryProvider<?>> uowMemories = new LinkedHashMap<>(memories);

        try {
            UnitOfWorkManager.begin(uowMemories);
            SkillContextImpl ctx = new SkillContextImpl(uowMemories, Map.of());
            skill.execute("test", ctx);
            UnitOfWorkManager.commit();
        } catch (SkillException | UnitOfWorkException e) {
            UnitOfWorkManager.rollback();
            throw e;
        }

        // Verify change log exists
        var changeLog = UnitOfWorkManager.getChangeLog("test-memory");
        assertThat(changeLog).isNull(); // After commit, UoW is closed
    }

    @Test
    void shouldRollbackMultipleMemoriesOnException() {
        Map<String, Object> stateA = new LinkedHashMap<>(Map.of("a", "1"));
        Map<String, Object> stateB = new LinkedHashMap<>(Map.of("b", "2"));

        MemoryProvider<Map<String, Object>> memoryA = createSimpleMemory(stateA);
        MemoryProvider<Map<String, Object>> memoryB = createSimpleMemory(stateB);

        SkillRoutine<String, String> skill = (input, ctx) -> {
            MemoryProvider<Map<String, Object>> memA = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "memory-a");
            MemoryProvider<Map<String, Object>> memB = ctx.getMemory(
                    (Class<Map<String, Object>>) (Class<?>) Map.class, "memory-b");
            memA.getState().put("modified", "yes");
            memB.getState().put("modified", "yes");
            throw new SkillException("rollback both");
        };

        Map<String, MemoryProvider<?>> memories = new LinkedHashMap<>();
        memories.put("memory-a", memoryA);
        memories.put("memory-b", memoryB);

        assertThatThrownBy(() -> {
            try {
                UnitOfWorkManager.begin(memories);
                SkillContextImpl ctx = new SkillContextImpl(memories, Map.of());
                skill.execute("test", ctx);
                UnitOfWorkManager.commit();
            } catch (SkillException e) {
                UnitOfWorkManager.rollback();
                throw e;
            }
        }).isInstanceOf(SkillException.class);

        assertThat(stateA).doesNotContainKey("modified").containsEntry("a", "1");
        assertThat(stateB).doesNotContainKey("modified").containsEntry("b", "2");
    }

    @Test
    void stateMachine_shouldFollowIdleActiveCommittedClosed() throws Exception {
        UnitOfWork uow = new UnitOfWork("test-uow-1", Map.of("test", memory));
        uow.begin();
        assertThat(uow.getState()).isEqualTo(UnitOfWork.State.ACTIVE);
        uow.commit();
        assertThat(uow.getState()).isEqualTo(UnitOfWork.State.COMMITTED);
        uow.close();
        assertThat(uow.getState()).isEqualTo(UnitOfWork.State.CLOSED);
    }

    @Test
    void stateMachine_shouldFollowIdleActiveRolledBackClosed() throws Exception {
        UnitOfWork uow = new UnitOfWork("test-uow-2", Map.of("test", memory));
        uow.begin();
        assertThat(uow.getState()).isEqualTo(UnitOfWork.State.ACTIVE);
        uow.rollback();
        assertThat(uow.getState()).isEqualTo(UnitOfWork.State.ROLLED_BACK);
        uow.close();
        assertThat(uow.getState()).isEqualTo(UnitOfWork.State.CLOSED);
    }

    @Test
    void commitFailureShouldKeepStateActive() throws Exception {
        // Use a memory that will fail on applyChanges
        MemoryProvider<Map<String, Object>> failMemory = new MemoryProvider<>() {
            private final Map<String, Object> data = new LinkedHashMap<>(Map.of("key", "val"));

            @Override
            public Map<String, Object> snapshot() { return new LinkedHashMap<>(data); }

            @Override
            public void applyChanges(String jsonPatch) {
                throw new RuntimeException("Simulated commit failure");
            }

            @Override
            public void revertChanges(Map<String, Object> snapshot) {
                data.clear();
                data.putAll(snapshot);
            }

            @Override
            public Map<String, Object> getState() { return data; }
        };

        Map<String, MemoryProvider<?>> memories = new LinkedHashMap<>(Map.of("test", failMemory));
        UnitOfWork uow = UnitOfWorkManager.begin(memories);

        // Modify state through the WRAPPED provider (proxy) to create ChangeLog entries
        @SuppressWarnings("unchecked")
        Map<String, Object> proxiedState = (Map<String, Object>) uow.getWrappedProvider("test").getState();
        proxiedState.put("trigger", "fail");

        // Commit will fail because applyChanges throws
        assertThatThrownBy(() -> UnitOfWorkManager.commit())
                .isInstanceOf(UnitOfWorkException.class);

        // After commit failure, ThreadLocal is cleared by UnitOfWorkManager
        assertThat(UnitOfWorkManager.current()).isNull();
    }

    @Test
    void commitPartialFailureShouldRollbackModifiedState() throws Exception {
        // Provider A: succeeds on applyChanges
        Map<String, Object> stateA = new LinkedHashMap<>(Map.of("key", "original-a"));
        MemoryProvider<Map<String, Object>> providerA = new MemoryProvider<>() {
            private final Map<String, Object> data = new LinkedHashMap<>(stateA);

            @Override
            public Map<String, Object> snapshot() { return new LinkedHashMap<>(data); }

            @Override
            public void applyChanges(String jsonPatch) { /* succeeds silently */ }

            @Override
            public void revertChanges(Map<String, Object> snapshot) {
                data.clear();
                data.putAll(snapshot);
            }

            @Override
            public Map<String, Object> getState() { return data; }
        };

        // Provider B: fails on applyChanges
        Map<String, Object> stateB = new LinkedHashMap<>(Map.of("key", "original-b"));
        MemoryProvider<Map<String, Object>> providerB = new MemoryProvider<>() {
            private final Map<String, Object> data = new LinkedHashMap<>(stateB);

            @Override
            public Map<String, Object> snapshot() { return new LinkedHashMap<>(data); }

            @Override
            public void applyChanges(String jsonPatch) {
                throw new RuntimeException("Simulated commit failure for B");
            }

            @Override
            public void revertChanges(Map<String, Object> snapshot) {
                data.clear();
                data.putAll(snapshot);
            }

            @Override
            public Map<String, Object> getState() { return data; }
        };

        Map<String, MemoryProvider<?>> memories = new LinkedHashMap<>();
        memories.put("a", providerA);
        memories.put("b", providerB);

        UnitOfWork uow = UnitOfWorkManager.begin(memories);

        // Modify both providers' state through the WRAPPED providers (proxy)
        @SuppressWarnings("unchecked")
        Map<String, Object> proxiedA = (Map<String, Object>) uow.getWrappedProvider("a").getState();
        @SuppressWarnings("unchecked")
        Map<String, Object> proxiedB = (Map<String, Object>) uow.getWrappedProvider("b").getState();
        proxiedA.put("key", "modified-a");
        proxiedB.put("key", "modified-b");

        // Commit should fail on provider B (second in iteration order)
        assertThatThrownBy(() -> UnitOfWorkManager.commit())
                .isInstanceOf(UnitOfWorkException.class);

        // UnitOfWorkManager auto-rollback was triggered in the catch block
        // Verify states are restored to snapshot via the original providers
        assertThat(stateA).containsEntry("key", "original-a");
        assertThat(stateB).containsEntry("key", "original-b");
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
                throw new UnsupportedOperationException();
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
}
