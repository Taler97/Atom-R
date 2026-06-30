package org.atom.core.registry;

import java.util.List;

import org.atom.api.annotation.AgentModule;
import org.atom.api.spi.MemoryProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModuleRegistryTest {

    private ModuleRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new ModuleRegistry();
    }

    // ——— registration ———

    @Test
    void shouldRegisterAndResolveModule() {
        registry.register("dummy-1", new DummyMemory());

        assertThat(registry.contains("dummy-1")).isTrue();
        MemoryProvider<?> resolved = registry.resolve(MemoryProvider.class, "dummy-1");
        assertThat(resolved).isInstanceOf(DummyMemory.class);
    }

    @Test
    void shouldThrowWhenResolvingUnknownName() {
        assertThatThrownBy(() -> registry.resolve(MemoryProvider.class, "unknown"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No module registered");
    }

    @Test
    void shouldThrowWhenTypeMismatch() {
        registry.register("mem", new DummyMemory());

        assertThatThrownBy(() -> registry.resolve(String.class, "mem"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not of type");
    }

    @Test
    void shouldListModules() {
        registry.register("mem-1", new DummyMemory());
        registry.register("mem-2", new DummyMemory());

        List<ModuleRegistry.ModuleMeta> modules = registry.listModules();
        assertThat(modules).hasSize(2);
    }

    @Test
    void shouldFindModulesByType() {
        registry.register("mem", new DummyMemory());

        List<String> names = registry.findNamesByType(DummyMemory.class);
        assertThat(names).containsExactly("mem");
    }

    @Test
    void shouldExtractAgentModuleMetadata() {
        registry.register("annotated", new AnnotatedMemory());

        ModuleRegistry.ModuleMeta meta = registry.getMeta("annotated");
        assertThat(meta).isNotNull();
        assertThat(meta.name()).isEqualTo("annotated");
        assertThat(meta.version()).isEqualTo("2.0");
        assertThat(meta.isolated()).isTrue();
    }

    // ——— unregister ———

    @Test
    void shouldRemoveNameIndexOnUnregister() {
        registry.register("mem", new DummyMemory());

        registry.unregister("mem");

        assertThat(registry.contains("mem")).isFalse();
    }

    @Test
    void shouldThrowWhenResolvingAfterUnregister() {
        registry.register("mem", new DummyMemory());
        registry.unregister("mem");

        assertThatThrownBy(() -> registry.resolve(MemoryProvider.class, "mem"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No module registered");
    }

    @Test
    void shouldCleanTypeIndexOnUnregister() {
        registry.register("mem", new DummyMemory());

        registry.unregister("mem");

        assertThat(registry.findNamesByType(DummyMemory.class)).isEmpty();
    }

    @Test
    void shouldKeepOtherTypeEntriesOnPartialUnregister() {
        registry.register("a", new DummyMemory());
        registry.register("b", new DummyMemory());

        registry.unregister("a");

        // Remaining name "b" should still appear in the type index
        List<String> remaining = registry.findNamesByType(DummyMemory.class);
        assertThat(remaining).containsExactly("b");
    }

    @Test
    void shouldUnregisterNonExistentModuleSilently() {
        // Must not throw any exception
        registry.unregister("nonexistent");
    }

    @Test
    void shouldAllowReRegistrationAfterUnregister() {
        registry.register("mem", new DummyMemory());
        registry.unregister("mem");

        registry.register("mem", new DummyMemory());

        assertThat(registry.contains("mem")).isTrue();
        assertThat(registry.findNamesByType(DummyMemory.class)).hasSize(1);
    }

    // ——— test fixtures ———

    @AgentModule(name = "annotated-memory", version = "2.0", isolated = true)
    static class AnnotatedMemory implements MemoryProvider<String> {
        @Override
        public String snapshot() { return ""; }
        @Override
        public void applyChanges(String jsonPatch) { }
        @Override
        public void revertChanges(String snapshot) { }
        @Override
        public String getState() { return ""; }
    }

    static class DummyMemory implements MemoryProvider<String> {
        @Override
        public String snapshot() { return ""; }
        @Override
        public void applyChanges(String jsonPatch) { }
        @Override
        public void revertChanges(String snapshot) { }
        @Override
        public String getState() { return ""; }
    }
}
