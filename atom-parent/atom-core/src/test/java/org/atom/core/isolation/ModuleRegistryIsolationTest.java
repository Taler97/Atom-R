package org.atom.core.isolation;

import org.atom.api.annotation.AgentModule;
import org.atom.api.spi.MemoryProvider;
import org.atom.core.registry.ModuleRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ModuleRegistryIsolationTest {

    private ModuleRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new ModuleRegistry();
    }

    @Test
    void shouldRegisterWithClassLoader() {
        registry.register("isolated", new IsolatedMemory(), new IsolatedClassLoader(
                new java.net.URL[]{}, getClass().getClassLoader()));

        ModuleRegistry.ModuleMeta meta = registry.getMeta("isolated");
        assertThat(meta.classLoader()).isNotNull();
        assertThat(meta.name()).isEqualTo("isolated");
    }

    @Test
    void shouldReturnNullClassLoaderWhenNotProvided() {
        registry.register("normal", new IsolatedMemory());

        ModuleRegistry.ModuleMeta meta = registry.getMeta("normal");
        assertThat(meta.classLoader()).isNull();
    }

    @Test
    void shouldGetClassLoaderByName() {
        ClassLoader cl = new IsolatedClassLoader(new java.net.URL[]{}, getClass().getClassLoader());
        registry.register("test-cl", new IsolatedMemory(), cl);

        assertThat(registry.getClassLoader("test-cl")).isSameAs(cl);
        assertThat(registry.getClassLoader("unknown")).isNull();
    }

    @Test
    void shouldDetectIsolatedFlagFromAnnotation() {
        registry.register("annotated-isolated", new IsolatedAnnotatedMemory());

        ModuleRegistry.ModuleMeta meta = registry.getMeta("annotated-isolated");
        assertThat(meta.isolated()).isTrue();
    }

    @Test
    void shouldDetectNonIsolatedFlagFromAnnotation() {
        registry.register("annotated-normal", new NormalAnnotatedMemory());

        ModuleRegistry.ModuleMeta meta = registry.getMeta("annotated-normal");
        assertThat(meta.isolated()).isFalse();
    }

    @AgentModule(name = "isolated-mem", version = "1.0", isolated = true)
    static class IsolatedAnnotatedMemory implements MemoryProvider<String> {
        @Override public String snapshot() { return ""; }
        @Override public void applyChanges(String p) { }
        @Override public void revertChanges(String s) { }
        @Override public String getState() { return ""; }
    }

    @AgentModule(name = "normal-mem", version = "1.0", isolated = false)
    static class NormalAnnotatedMemory implements MemoryProvider<String> {
        @Override public String snapshot() { return ""; }
        @Override public void applyChanges(String p) { }
        @Override public void revertChanges(String s) { }
        @Override public String getState() { return ""; }
    }

    static class IsolatedMemory implements MemoryProvider<String> {
        @Override public String snapshot() { return ""; }
        @Override public void applyChanges(String p) { }
        @Override public void revertChanges(String s) { }
        @Override public String getState() { return ""; }
    }
}