package org.atom.core.quota;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenBucketTest {

    @Test
    void shouldAllowConsumingWithinLimit() {
        TokenBucket bucket = new TokenBucket(10, 5);

        assertThat(bucket.tryConsume(3)).isTrue();
        assertThat(bucket.getAvailableTokens()).isEqualTo(7);
    }

    @Test
    void shouldRejectWhenExhausted() {
        TokenBucket bucket = new TokenBucket(5, 10);

        assertThat(bucket.tryConsume(5)).isTrue();
        assertThat(bucket.tryConsume(1)).isFalse();
        assertThat(bucket.getAvailableTokens()).isEqualTo(0);
    }

    @Test
    void shouldRejectWhenConsumingMoreThanAvailable() {
        TokenBucket bucket = new TokenBucket(3, 5);

        assertThat(bucket.tryConsume(5)).isFalse();
        assertThat(bucket.getAvailableTokens()).isEqualTo(3);
    }

    @Test
    void shouldAccumulateFractionalTokensAcrossMultipleRefills() throws Exception {
        TokenBucket bucket = new TokenBucket(10, 100);
        bucket.tryConsume(10);
        assertThat(bucket.getAvailableTokens()).isEqualTo(0);

        Thread.sleep(15);
        long first = bucket.getAvailableTokens();

        Thread.sleep(15);
        long second = bucket.getAvailableTokens();

        assertThat(first + second)
                .as("Two 15ms sleeps at 100 tokens/sec should accumulate to at least 1 token")
                .isGreaterThanOrEqualTo(1);
    }

    @Test
    void shouldNotExceedMaxTokens() throws InterruptedException {
        TokenBucket bucket = new TokenBucket(5, 100);

        Thread.sleep(100);
        assertThat(bucket.getAvailableTokens()).isEqualTo(5);
    }

    @Test
    void shouldHandleConcurrentConsumption() throws InterruptedException {
        TokenBucket bucket = new TokenBucket(100, 50);

        Thread t1 = new Thread(() -> { for (int i = 0; i < 30; i++) bucket.tryConsume(1); });
        Thread t2 = new Thread(() -> { for (int i = 0; i < 30; i++) bucket.tryConsume(1); });

        t1.start();
        t2.start();
        t1.join();
        t2.join();

        assertThat(bucket.getAvailableTokens()).isBetween(0L, 100L);
    }

    @Test
    void shouldRejectZeroOrNegativeMaxTokens() {
        assertThatThrownBy(() -> new TokenBucket(0, 5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TokenBucket(-1, 5))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectZeroOrNegativeRefillRate() {
        assertThatThrownBy(() -> new TokenBucket(10, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldAllowZeroCostConsumption() {
        TokenBucket bucket = new TokenBucket(10, 5);
        assertThat(bucket.tryConsume(0)).isTrue();
        assertThat(bucket.getAvailableTokens()).isEqualTo(10);
    }
}