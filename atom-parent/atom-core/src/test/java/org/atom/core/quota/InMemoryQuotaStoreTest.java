package org.atom.core.quota;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryQuotaStoreTest {

    private InMemoryQuotaStore store;

    @BeforeEach
    void setUp() {
        store = new InMemoryQuotaStore(50, 10);
    }

    @Test
    void shouldConsumeTokens() {
        assertThat(store.tryConsume("skill-a", 10)).isTrue();
        assertThat(store.getRemaining("skill-a")).isEqualTo(40);
    }

    @Test
    void shouldRejectWhenQuotaExhausted() {
        store.configureBucket("skill-b", 3, 10);

        assertThat(store.tryConsume("skill-b", 3)).isTrue();
        assertThat(store.tryConsume("skill-b", 1)).isFalse();
        assertThat(store.getRemaining("skill-b")).isEqualTo(0);
    }

    @Test
    void shouldResetQuota() {
        store.configureBucket("skill-c", 5, 10);
        store.tryConsume("skill-c", 5);
        assertThat(store.getRemaining("skill-c")).isEqualTo(0);

        store.reset("skill-c");
        assertThat(store.getRemaining("skill-c")).isEqualTo(50);
    }

    @Test
    void shouldUseDefaultBucketForUnknownKeys() {
        assertThat(store.getRemaining("unknown")).isEqualTo(50);
    }

    @Test
    void shouldSupportMultipleSkillsIndependently() {
        store.configureBucket("skill-x", 10, 100);
        store.configureBucket("skill-y", 20, 100);

        store.tryConsume("skill-x", 10);
        store.tryConsume("skill-y", 5);

        assertThat(store.getRemaining("skill-x")).isEqualTo(0);
        assertThat(store.getRemaining("skill-y")).isEqualTo(15);
    }
}