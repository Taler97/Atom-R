package org.atom.core.quota;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 令牌桶限流算法实现，支持高并发下的令牌消耗和自动填充。
 * <p>
 * Token bucket rate limiting algorithm implementation, supporting concurrent token consumption and automatic refill.
 */
public class TokenBucket {

    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private final long maxTokens;
    private final long refillRate;
    private final AtomicLong currentTokens;
    private final AtomicLong accruedNanos;
    private volatile long lastRefillNanos;

    /**
     * 创建一个新的令牌桶实例。
     * <p>
     * Creates a new token bucket instance.
     *
     * @param maxTokens  桶的最大令牌容量
     *                   the maximum token capacity of the bucket
     * @param refillRate 令牌的填充速率（令牌/秒）
     *                   the token refill rate (tokens/second)
     * @throws IllegalArgumentException 如果 {@code maxTokens} 或 {@code refillRate} 小于等于 0
     *                                  if {@code maxTokens} or {@code refillRate} is less than or equal to 0
     */
    public TokenBucket(long maxTokens, long refillRate) {
        if (maxTokens <= 0 || refillRate <= 0) {
            throw new IllegalArgumentException("maxTokens and refillRate must be positive");
        }
        this.maxTokens = maxTokens;
        this.refillRate = refillRate;
        this.currentTokens = new AtomicLong(maxTokens);
        this.accruedNanos = new AtomicLong(0);
        this.lastRefillNanos = System.nanoTime();
    }

    /**
     * 尝试从令牌桶中消耗指定数量的令牌。
     * <p>
     * Attempts to consume the specified number of tokens from the bucket.
     *
     * @param tokens 要消耗的令牌数量
     *               the number of tokens to consume
     * @return 如果成功消耗令牌则返回 {@code true}，否则返回 {@code false}
     *         {@code true} if tokens were successfully consumed, {@code false} otherwise
     */
    public boolean tryConsume(long tokens) {
        if (tokens <= 0) {
            return true;
        }
        refill();
        while (true) {
            long current = currentTokens.get();
            if (current < tokens) {
                return false;
            }
            if (currentTokens.compareAndSet(current, current - tokens)) {
                return true;
            }
        }
    }

    /**
     * 获取当前可用的令牌数量（包含自动填充计算）。
     * <p>
     * Returns the current number of available tokens (including automatic refill calculation).
     *
     * @return 当前可用的令牌数量
     *         the current number of available tokens
     */
    public long getAvailableTokens() {
        refill();
        return currentTokens.get();
    }

    private void refill() {
        long now = System.nanoTime();
        long elapsed = now - lastRefillNanos;
        if (elapsed <= 0) {
            return;
        }
        lastRefillNanos = now;

        long total = accruedNanos.addAndGet(elapsed);
        long tokensToAdd = (total * refillRate) / NANOS_PER_SECOND;
        if (tokensToAdd > 0) {
            long consumedNanos = (tokensToAdd * NANOS_PER_SECOND) / refillRate;
            accruedNanos.addAndGet(-consumedNanos);
            currentTokens.updateAndGet(cur -> Math.min(maxTokens, cur + tokensToAdd));
        }
    }

    /**
     * 获取令牌桶的最大令牌容量。
     * <p>
     * Returns the maximum token capacity of the bucket.
     *
     * @return 最大令牌容量
     *         the maximum token capacity
     */
    public long getMaxTokens() {
        return maxTokens;
    }

    /**
     * 获取令牌桶的令牌填充速率（令牌/秒）。
     * <p>
     * Returns the token refill rate of the bucket (tokens/second).
     *
     * @return 令牌填充速率
     *         the token refill rate
     */
    public long getRefillRate() {
        return refillRate;
    }
}