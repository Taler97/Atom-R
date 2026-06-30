package org.atom.core.di;

import java.util.Map;

import org.atom.api.annotation.AgentModule;
import org.atom.api.annotation.Inject;
import org.atom.api.annotation.Named;
import org.atom.api.annotation.Scope;
import org.atom.api.exception.CircularDependencyException;
import org.atom.api.spi.MemoryProvider;
import org.atom.api.spi.SkillRoutine;
import org.atom.core.context.SkillContextImpl;
import org.atom.core.registry.ModuleRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DependencyInjectorTest {

    private ModuleRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new ModuleRegistry();
    }

    // ——— basic injection ———

    @Test
    void shouldInjectNamedField() {
        registry.register("my-memory", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        InjectTarget target = new InjectTarget();
        injector.inject(target);

        assertThat(target.memory).isNotNull();
        assertThat(target.memory.getState()).isEqualTo("ok");
    }

    @Test
    void shouldInjectSameInstanceInSameSession() {
        registry.register("my-memory", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);
        DefaultScopeManager.beginSession();

        MultiInjectTarget target1 = new MultiInjectTarget();
        injector.inject(target1);

        assertThat(target1.memory1).isSameAs(target1.memory2);

        DefaultScopeManager.endSession();
    }

    @Test
    void shouldInjectDifferentInstanceInDifferentSessions() {
        registry.register("my-memory", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        DefaultScopeManager.beginSession();
        MultiInjectTarget target1 = new MultiInjectTarget();
        injector.inject(target1);
        DefaultScopeManager.endSession();

        DefaultScopeManager.beginSession();
        MultiInjectTarget target2 = new MultiInjectTarget();
        injector.inject(target2);
        DefaultScopeManager.endSession();

        assertThat(target1.memory1).isNotSameAs(target2.memory1);
    }

    @Test
    void shouldThrowCircularDependencyOnCycle() {
        registry.register("module-a", new CycleA());
        registry.register("module-b", new CycleB());

        assertThatThrownBy(() -> new DependencyInjector(registry))
                .isInstanceOf(CircularDependencyException.class)
                .hasMessageContaining("Circular dependency");
    }

    @Test
    void shouldIntegrateWithSkillExecution() throws Exception {
        registry.register("my-memory", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        DefaultScopeManager.beginSession();

        InjectSkill skill = new InjectSkill();
        injector.inject(skill);

        SkillContextImpl ctx = new SkillContextImpl(
                Map.of("my-memory", skill.memory), Map.of());
        String result = skill.execute("test", ctx);

        assertThat(result).isEqualTo("ok");
        assertThat(skill.memory.getState()).isEqualTo("ok");

        DefaultScopeManager.endSession();
    }

    @Test
    void shouldInjectUsingFieldTypeNameWhenNoNameSpecified() {
        registry.register("memoryprovider", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        TypeNameInjectTarget target = new TypeNameInjectTarget();
        injector.inject(target);

        assertThat(target.memory).isNotNull();
    }

    // ——— removeModule ———

    @Test
    void shouldCleanRegistryOnRemoveModule() {
        registry.register("my-memory", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        injector.removeModule("my-memory");

        assertThat(registry.contains("my-memory")).isFalse();
    }

    @Test
    void shouldThrowWhenInjectingAfterRemoveModule() {
        registry.register("my-memory", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        injector.removeModule("my-memory");

        InjectTarget target = new InjectTarget();
        assertThatThrownBy(() -> injector.inject(target))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No module found");
    }

    @Test
    void shouldNotThrowWhenRemovingNonExistentModule() {
        registry.register("my-memory", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        injector.removeModule("non-existent-module");
        // Must not throw — root cause: ModuleRegistry.unregister() is idempotent for unknown names
    }

    @Test
    void shouldRecreateSingletonAfterRemoveModule() {
        registry.register("singleton-memory", new SingletonMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        // First injection creates and caches singleton
        SingletonTarget target1 = new SingletonTarget();
        injector.inject(target1);
        MemoryProvider<?> first = target1.memory;

        // Remove module — should clean singleton cache
        injector.removeModule("singleton-memory");

        // Re-register module with same name (simulating hot-deploy)
        registry.register("singleton-memory", new SingletonMemory());

        // Second injection must create a new singleton (old one was evicted)
        SingletonTarget target2 = new SingletonTarget();
        injector.inject(target2);
        MemoryProvider<?> second = target2.memory;

        assertThat(first).isNotSameAs(second);
    }

    @Test
    void shouldRecreateSessionInstanceAfterRemoveModule() {
        registry.register("my-memory", new DummyMemory());
        DependencyInjector injector = new DependencyInjector(registry);

        // First injection in session
        DefaultScopeManager.beginSession();
        InjectTarget target1 = new InjectTarget();
        injector.inject(target1);
        MemoryProvider<?> first = target1.memory;
        DefaultScopeManager.endSession();

        // Remove module — clears session cache + registry
        injector.removeModule("my-memory");

        // Re-register
        registry.register("my-memory", new DummyMemory());

        // New session — should create new instance
        DefaultScopeManager.beginSession();
        InjectTarget target2 = new InjectTarget();
        injector.inject(target2);
        MemoryProvider<?> second = target2.memory;
        DefaultScopeManager.endSession();

        // Different session instances (old was cleared, new is created)
        assertThat(first).isNotSameAs(second);
    }

    // ——— test fixtures ———

    @Scope("singleton")
    @AgentModule(name = "singleton-memory")
    static class SingletonMemory implements MemoryProvider<String> {
        @Override
        public String snapshot() { return ""; }
        @Override
        public void applyChanges(String jsonPatch) { }
        @Override
        public void revertChanges(String snapshot) { }
        @Override
        public String getState() { return ""; }
    }

    @AgentModule(name = "dummy-memory")
    static class DummyMemory implements MemoryProvider<String> {
        @Override
        public String snapshot() { return ""; }
        @Override
        public void applyChanges(String jsonPatch) { }
        @Override
        public void revertChanges(String snapshot) { }
        @Override
        public String getState() { return "ok"; }
    }

    static class InjectTarget {
        @Inject @Named("my-memory") MemoryProvider<?> memory;
    }

    static class MultiInjectTarget {
        @Inject @Named("my-memory") MemoryProvider<?> memory1;
        @Inject @Named("my-memory") MemoryProvider<?> memory2;
    }

    static class TypeNameInjectTarget {
        @Inject MemoryProvider<?> memory;
    }

    @AgentModule(name = "module-a")
    static class CycleA implements SkillRoutine<String, String> {
        @Inject @Named("module-b") CycleB cycleB;
        public String execute(String input, org.atom.api.context.SkillContext ctx) { return ""; }
    }

    @AgentModule(name = "module-b")
    static class CycleB implements SkillRoutine<String, String> {
        @Inject @Named("module-a") CycleA cycleA;
        public String execute(String input, org.atom.api.context.SkillContext ctx) { return ""; }
    }

    @AgentModule(name = "inject-skill")
    static class InjectSkill implements SkillRoutine<String, String> {
        @Inject @Named("my-memory") MemoryProvider<?> memory;
        public String execute(String input, org.atom.api.context.SkillContext ctx) {
            return "ok";
        }
    }

    static class SingletonTarget {
        @Inject @Named("singleton-memory") MemoryProvider<?> memory;
    }
}
