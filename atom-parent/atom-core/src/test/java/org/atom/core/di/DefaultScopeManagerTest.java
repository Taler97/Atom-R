package org.atom.core.di;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultScopeManagerTest {

    @Test
    void shouldCreateSingletonOnce() {
        DefaultScopeManager manager = new DefaultScopeManager();
        Object instance1 = manager.getOrCreateSingleton("test", Object::new);
        Object instance2 = manager.getOrCreateSingleton("test", Object::new);

        assertThat(instance1).isSameAs(instance2);
    }

    @Test
    void shouldCreateSessionInstanceOnce() {
        DefaultScopeManager.beginSession();

        Object instance1 = new DefaultScopeManager().getOrCreateSession("test", Object::new);
        Object instance2 = new DefaultScopeManager().getOrCreateSession("test", Object::new);

        assertThat(instance1).isSameAs(instance2);

        DefaultScopeManager.endSession();
    }

    @Test
    void sessionShouldBeIsolatedBetweenThreads() throws Exception {
        DefaultScopeManager.beginSession();
        DefaultScopeManager manager1 = new DefaultScopeManager();
        Object session1 = manager1.getOrCreateSession("key", () -> "session1-value");

        Thread otherThread = new Thread(() -> {
            DefaultScopeManager.beginSession();
            DefaultScopeManager manager2 = new DefaultScopeManager();
            Object session2 = manager2.getOrCreateSession("key", () -> "session2-value");
            assertThat(session2).isEqualTo("session2-value");
            DefaultScopeManager.endSession();
        });
        otherThread.start();
        otherThread.join();

        Object session1Again = manager1.getOrCreateSession("key", () -> "should-not-change");
        assertThat(session1Again).isEqualTo("session1-value");

        DefaultScopeManager.endSession();
    }

    @Test
    void shouldResolveDefaultScopeAsSession() {
        assertThat(DefaultScopeManager.resolveScope(Object.class)).isEqualTo("session");
    }
}
