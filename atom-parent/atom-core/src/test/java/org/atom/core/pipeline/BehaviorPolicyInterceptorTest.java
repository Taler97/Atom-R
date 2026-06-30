package org.atom.core.pipeline;

import java.util.Set;

import org.atom.api.exception.PolicyViolationException;
import org.atom.core.sandbox.BehaviorPolicy;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BehaviorPolicyInterceptorTest {

    private BehaviorPolicyInterceptor interceptor;

    @BeforeEach
    void setUp() {
        BehaviorPolicy policy = new BehaviorPolicy(true, Set.of(), Set.of());
        interceptor = new BehaviorPolicyInterceptor(policy);
    }

    @AfterAll
    static void forceRemoveSecurityManager() {
        System.setSecurityManager(null);
    }

    @Test
    void shouldNotBlockNormalExecution() {
        boolean result = interceptor.preHandle("test", "input", null);
        assertThat(result).isTrue();
    }

    @Test
    void sandboxShouldBlockSystemExitWhenInstalled() {
        interceptor.preHandle("test", "input", null);

        assertThatThrownBy(() -> System.exit(1))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("SYSTEM_EXIT");

        interceptor.afterCompletion("test", "input", null, null, null);
    }

    @Test
    void sandboxShouldNotThrowOnNormalLifecycle() {
        interceptor.preHandle("test", "input", null);
        interceptor.afterCompletion("test", "input", "result", null, null);
    }

    @Test
    void sandboxShouldNotThrowOnMultipleSessions() {
        interceptor.preHandle("s1", "in1", null);
        interceptor.afterCompletion("s1", "in1", "r1", null, null);

        interceptor.preHandle("s2", "in2", null);
        interceptor.afterCompletion("s2", "in2", "r2", null, null);
    }

    @Test
    void sandboxShouldNotThrowOnExceptionPath() {
        interceptor.preHandle("test", "input", null);
        interceptor.afterCompletion("test", "input", null, new RuntimeException("fail"), null);
    }

    @Test
    void securityManagerShouldBeInstalledAfterPreHandle() {
        System.setSecurityManager(null);
        interceptor.preHandle("test", "input", null);

        assertThat(System.getSecurityManager())
                .as("SecurityManager should be installed after preHandle")
                .isNotNull();

        interceptor.afterCompletion("test", "input", null, null, null);
    }

    @Test
    void securityManagerShouldBeUninstalledAfterCompletion() {
        interceptor.preHandle("test", "input", null);
        interceptor.afterCompletion("test", "input", null, null, null);

        assertThat(System.getSecurityManager())
                .as("SecurityManager should be null after afterCompletion")
                .isNull();
    }
}