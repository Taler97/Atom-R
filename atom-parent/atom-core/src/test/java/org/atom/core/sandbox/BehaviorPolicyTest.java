package org.atom.core.sandbox;

import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BehaviorPolicyTest {

    @Test
    void shouldDefaultToEmptySets() {
        BehaviorPolicy policy = new BehaviorPolicy(false, null, null);

        assertThat(policy.isBlockSystemExit()).isFalse();
        assertThat(policy.getAllowedFilePaths()).isEmpty();
        assertThat(policy.getDeniedFilePaths()).isEmpty();
    }

    @Test
    void shouldStoreConfiguration() {
        BehaviorPolicy policy = new BehaviorPolicy(true,
                Set.of("/tmp/allowed"),
                Set.of("/etc/secrets"));

        assertThat(policy.isBlockSystemExit()).isTrue();
        assertThat(policy.getAllowedFilePaths()).containsExactly("/tmp/allowed");
        assertThat(policy.getDeniedFilePaths()).containsExactly("/etc/secrets");
    }

    @Test
    void shouldReturnImmutableSets() {
        BehaviorPolicy policy = new BehaviorPolicy(false, Set.of("/tmp"), Set.of("/etc"));

        assertThatThrownBy(() -> policy.getAllowedFilePaths().add("/new"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> policy.getDeniedFilePaths().add("/new"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}