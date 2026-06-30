package org.atom.core.sandbox;

import java.io.File;
import java.util.Set;

import org.atom.api.exception.PolicyViolationException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BehaviorSandboxTest {

    @AfterAll
    static void forceRemoveSecurityManager() {
        System.setSecurityManager(null);
    }

    @Test
    void shouldInstallSandbox() {
        BehaviorPolicy policy = new BehaviorPolicy(true, Set.of(), Set.of());
        BehaviorSandbox sandbox = new BehaviorSandbox(policy);
        sandbox.install();

        assertThat(sandbox.isInstalled()).isTrue();

        sandbox.close();
    }

    @Test
    void shouldUninstallSandboxOnClose() {
        BehaviorPolicy policy = new BehaviorPolicy(true, Set.of(), Set.of());
        BehaviorSandbox sandbox = new BehaviorSandbox(policy);
        sandbox.install();
        sandbox.close();

        assertThat(sandbox.isInstalled()).isFalse();
    }

    @Test
    void shouldBlockSystemExitWhenInstalled() {
        BehaviorPolicy policy = new BehaviorPolicy(true, Set.of(), Set.of());
        BehaviorSandbox sandbox = new BehaviorSandbox(policy);
        sandbox.install();

        assertThatThrownBy(() -> System.exit(1))
                .isInstanceOf(PolicyViolationException.class)
                .hasMessageContaining("SYSTEM_EXIT");

        sandbox.close();
    }

    @Test
    void closeShouldBeSafeWithoutInstall() {
        BehaviorPolicy policy = new BehaviorPolicy(true, Set.of(), Set.of());
        BehaviorSandbox sandbox = new BehaviorSandbox(policy);
        sandbox.close();
        assertThat(sandbox.isInstalled()).isFalse();
    }

    @Test
    void closeShouldBeIdempotent() {
        BehaviorPolicy policy = new BehaviorPolicy(true, Set.of(), Set.of());
        BehaviorSandbox sandbox = new BehaviorSandbox(policy);
        sandbox.install();
        sandbox.close();
        sandbox.close();
        assertThat(sandbox.isInstalled()).isFalse();
    }

    @Test
    void shouldInstallAfterClose() {
        BehaviorPolicy policy = new BehaviorPolicy(true, Set.of(), Set.of());
        BehaviorSandbox sandbox = new BehaviorSandbox(policy);

        sandbox.install();
        sandbox.close();
        sandbox.install();

        assertThat(sandbox.isInstalled()).isTrue();
        sandbox.close();
    }
}