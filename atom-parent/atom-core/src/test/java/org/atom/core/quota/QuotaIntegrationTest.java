package org.atom.core.quota;

import java.util.concurrent.atomic.AtomicInteger;

import org.atom.api.exception.QuotaExceededException;
import org.atom.core.pipeline.Pipeline;
import org.atom.core.pipeline.QuotaInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuotaIntegrationTest {

    private Pipeline pipeline;
    private AtomicInteger executionCount;

    @BeforeEach
    void setUp() {
        InMemoryQuotaStore store = new InMemoryQuotaStore(10, 100);
        QuotaInterceptor interceptor = new QuotaInterceptor(store, 1);
        pipeline = new Pipeline();
        pipeline.addInterceptor(interceptor);
        executionCount = new AtomicInteger(0);
    }

    @Test
    void shouldAllowFirst10CallsAndBlock11th() {
        for (int i = 1; i <= 10; i++) {
            boolean allowed = pipeline.preHandle("test-skill", "input-" + i, null);
            assertThat(allowed).as("Call %d should be allowed", i).isTrue();
            simulateSkillExecution();
        }

        assertThatThrownBy(() -> pipeline.preHandle("test-skill", "input-11", null))
                .isInstanceOf(QuotaExceededException.class)
                .hasMessageContaining("test-skill")
                .satisfies(e -> {
                    QuotaExceededException qe = (QuotaExceededException) e;
                    assertThat(qe.getRemaining()).isEqualTo(0);
                    assertThat(qe.getRequired()).isEqualTo(1);
                });

        assertThat(executionCount.get())
                .as("Business logic should only have executed 10 times, not 11")
                .isEqualTo(10);
    }

    @Test
    void shouldBlockImmediatelyWhenQuotaExhaustedAndNoSideEffects() {
        InMemoryQuotaStore tight = new InMemoryQuotaStore(1, 100);
        Pipeline tightPipeline = new Pipeline();
        tightPipeline.addInterceptor(new QuotaInterceptor(tight, 1));

        tightPipeline.preHandle("tight-skill", "first", null);
        simulateSkillExecution();

        assertThatThrownBy(() -> tightPipeline.preHandle("tight-skill", "second", null))
                .isInstanceOf(QuotaExceededException.class);

        assertThat(executionCount.get()).isEqualTo(1);
    }

    @Test
    void shouldAllowDifferentSkillsIndependently() {
        InMemoryQuotaStore multi = new InMemoryQuotaStore(5, 100);
        Pipeline multiPipeline = new Pipeline();
        multiPipeline.addInterceptor(new QuotaInterceptor(multi, 1));

        for (int i = 0; i < 5; i++) {
            assertThat(multiPipeline.preHandle("skill-a", "in", null)).isTrue();
            simulateSkillExecution();
        }
        for (int i = 0; i < 5; i++) {
            assertThat(multiPipeline.preHandle("skill-b", "in", null)).isTrue();
            simulateSkillExecution();
        }

        assertThatThrownBy(() -> multiPipeline.preHandle("skill-a", "in", null))
                .isInstanceOf(QuotaExceededException.class);
        assertThatThrownBy(() -> multiPipeline.preHandle("skill-b", "in", null))
                .isInstanceOf(QuotaExceededException.class);

        assertThat(executionCount.get()).isEqualTo(10);
    }

    private void simulateSkillExecution() {
        executionCount.incrementAndGet();
    }
}