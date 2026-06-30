package org.atom.core.sandbox;

import java.util.Set;

import org.atom.api.exception.PolicyViolationException;
import org.atom.core.pipeline.BehaviorPolicyInterceptor;
import org.atom.core.pipeline.Pipeline;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SystemExitIntegrationTest {

    private Pipeline pipeline;

    @BeforeEach
    void setUp() {
        BehaviorPolicy policy = new BehaviorPolicy(true, Set.of(), Set.of());
        pipeline = new Pipeline();
        pipeline.addInterceptor(new BehaviorPolicyInterceptor(policy));
    }

    @AfterEach
    void tearDown() {
        pipeline.afterCompletion("cleanup", null, null, null, null);
    }

    @AfterAll
    static void forceRemoveSecurityManager() {
        System.setSecurityManager(null);
    }

    @Test
    void shouldBlockSystemExit() {
        pipeline.preHandle("danger-skill", "input", null);

        assertThatThrownBy(() -> System.exit(1))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("SYSTEM_EXIT")
                .hasMessageContaining("System.exit");

        pipeline.afterCompletion("danger-skill", "input", null, null, null);
    }

    @Test
    void shouldProvideClearViolationReason() {
        pipeline.preHandle("danger-skill", "input", null);

        assertThatThrownBy(() -> System.exit(42))
                .isInstanceOfSatisfying(PolicyViolationException.class, e -> {
                    assertThat(e.getViolationType()).isEqualTo("SYSTEM_EXIT");
                    assertThat(e.getDetail()).contains("42");
                });

        pipeline.afterCompletion("danger-skill", "input", null, null, null);
    }

    @Test
    void jvmSurvivesAfterBlockedExit() {
        pipeline.preHandle("danger-skill", "input", null);

        try {
            System.exit(1);
        } catch (PolicyViolationException e) {
        }

        assertThat(Thread.currentThread().isAlive())
                .as("JVM should still be running after blocked System.exit()")
                .isTrue();

        pipeline.afterCompletion("danger-skill", "input", null, null, null);
    }

    @Test
    void sandboxShouldBlockExitWhenInstalled() {
        pipeline.preHandle("safe-skill", "input", null);

        assertThatThrownBy(() -> System.exit(1))
                .isInstanceOf(PolicyViolationException.class);

        pipeline.afterCompletion("safe-skill", "input", null, null, null);
    }

    @Test
    void shouldSupportMultipleSessions() {
        pipeline.preHandle("first-skill", "input", null);
        pipeline.afterCompletion("first-skill", "input", null, null, null);

        assertThat(pipeline.preHandle("second-skill", "input", null)).isTrue();
        assertThatThrownBy(() -> System.exit(1))
                .isInstanceOf(PolicyViolationException.class);
        pipeline.afterCompletion("second-skill", "input", null, null, null);
    }

    @Test
    void shouldBlockSystemExitFromAnyThread() throws Exception {
        pipeline.preHandle("danger-skill", "input", null);

        // Exit from a thread different from the one that installed the sandbox
        Throwable[] otherThreadError = new Throwable[1];
        Thread otherThread = new Thread(() -> {
            try {
                System.exit(1);
            } catch (PolicyViolationException e) {
                otherThreadError[0] = e;
            }
        });
        otherThread.start();
        otherThread.join(5000);

        assertThat(otherThreadError[0])
                .as("System.exit() from a different thread should also be blocked")
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("SYSTEM_EXIT");

        pipeline.afterCompletion("danger-skill", "input", null, null, null);
    }

    @Test
    void shouldBlockSystemExitFromAllThreadsSimultaneously() throws Exception {
        pipeline.preHandle("danger-skill", "input", null);

        int threadCount = 5;
        Thread[] threads = new Thread[threadCount];
        boolean[] blocked = new boolean[threadCount];

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            threads[i] = new Thread(() -> {
                try {
                    System.exit(1);
                } catch (PolicyViolationException e) {
                    blocked[idx] = true;
                }
            });
            threads[i].start();
        }

        for (Thread t : threads) {
            t.join(5000);
        }

        for (int i = 0; i < threadCount; i++) {
            assertThat(blocked[i])
                    .as("Thread %d should have been blocked from System.exit()", i)
                    .isTrue();
        }

        pipeline.afterCompletion("danger-skill", "input", null, null, null);
    }
}