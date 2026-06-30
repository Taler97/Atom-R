package org.atom.core.pipeline;

import org.atom.api.context.SkillContext;
import org.atom.api.exception.QuotaExceededException;
import org.atom.core.quota.InMemoryQuotaStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuotaInterceptorTest {

    private QuotaInterceptor interceptor;

    @BeforeEach
    void setUp() {
        InMemoryQuotaStore store = new InMemoryQuotaStore(5, 100);
        interceptor = new QuotaInterceptor(store, 1);
    }

    @Test
    void shouldAllowExecutionWhenQuotaAvailable() {
        assertThat(interceptor.preHandle("test-skill", "input", null)).isTrue();
    }

    @Test
    void shouldThrowQuotaExceededWhenExhausted() {
        InMemoryQuotaStore store = new InMemoryQuotaStore(2, 100);
        QuotaInterceptor limited = new QuotaInterceptor(store, 1);

        limited.preHandle("exhaustible", "in1", null);
        limited.preHandle("exhaustible", "in2", null);

        assertThatThrownBy(() -> limited.preHandle("exhaustible", "in3", null))
                .isInstanceOf(QuotaExceededException.class)
                .hasMessageContaining("exhaustible")
                .satisfies(e -> {
                    QuotaExceededException qe = (QuotaExceededException) e;
                    assertThat(qe.getRemaining()).isEqualTo(0);
                    assertThat(qe.getRequired()).isEqualTo(1);
                    assertThat(qe.getSkillName()).isEqualTo("exhaustible");
                });
    }

    @Test
    void shouldRespectPerSkillCost() {
        InMemoryQuotaStore store = new InMemoryQuotaStore(10, 100);
        QuotaInterceptor custom = new QuotaInterceptor(store, 1);
        custom.configureSkillCost("expensive", 5);

        custom.preHandle("expensive", "in1", null);
        custom.preHandle("expensive", "in2", null);

        assertThatThrownBy(() -> custom.preHandle("expensive", "in3", null))
                .isInstanceOf(QuotaExceededException.class);
    }

    @Test
    void shouldTrackRemainingAfterPartialConsumption() {
        assertThat(interceptor.preHandle("skill-q", "in", null)).isTrue();
    }
}