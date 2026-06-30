package org.atom.core.quota;

import java.util.concurrent.ConcurrentHashMap;

import org.atom.api.spi.QuotaStore;

/**
 * 基于内存的配额存储实现，使用令牌桶算法进行限流。
 * <p>
 * In-memory quota store implementation using the token bucket algorithm for rate limiting.
 */
public class InMemoryQuotaStore implements QuotaStore {

    private final ConcurrentHashMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final long defaultMaxTokens;
    private final long defaultRefillRate;

    /**
     * 创建一个默认配置的内存配额存储，最大令牌数为 100，填充速率为 10/秒。
     * <p>
     * Creates a default in-memory quota store with max tokens of 100 and refill rate of 10 per second.
     */
    public InMemoryQuotaStore() {
        this(100, 10);
    }

    /**
     * 创建一个具有指定默认参数的内存配额存储。
     * <p>
     * Creates an in-memory quota store with the specified default parameters.
     *
     * @param defaultMaxTokens  每个桶的默认最大令牌数
     *                          the default maximum number of tokens per bucket
     * @param defaultRefillRate 每个桶的默认令牌填充速率（令牌/秒）
     *                          the default token refill rate per bucket (tokens/second)
     */
    public InMemoryQuotaStore(long defaultMaxTokens, long defaultRefillRate) {
        this.defaultMaxTokens = defaultMaxTokens;
        this.defaultRefillRate = defaultRefillRate;
    }

    /**
     * 尝试从指定键的令牌桶中消耗指定数量的令牌。
     * <p>
     * Attempts to consume the specified number of tokens from the token bucket for the given key.
     *
     * @param key    令牌桶的唯一标识键
     *               the unique key identifying the token bucket
     * @param tokens 要消耗的令牌数量
     *               the number of tokens to consume
     * @return 如果成功消耗令牌则返回 {@code true}，否则返回 {@code false}
     *         {@code true} if tokens were successfully consumed, {@code false} otherwise
     */
    @Override
    public boolean tryConsume(String key, long tokens) {
        return getOrCreateBucket(key).tryConsume(tokens);
    }

    /**
     * 获取指定键的令牌桶中当前可用的令牌数量。
     * <p>
     * Returns the current number of available tokens in the token bucket for the given key.
     *
     * @param key 令牌桶的唯一标识键
     *            the unique key identifying the token bucket
     * @return 当前可用的令牌数量
     *         the current number of available tokens
     */
    @Override
    public long getRemaining(String key) {
        return getOrCreateBucket(key).getAvailableTokens();
    }

    /**
     * 重置指定键的令牌桶，移除该桶的所有状态。
     * <p>
     * Resets the token bucket for the given key, removing all state of the bucket.
     *
     * @param key 要重置的令牌桶的唯一标识键
     *            the unique key of the token bucket to reset
     */
    @Override
    public void reset(String key) {
        buckets.remove(key);
    }

    /**
     * 为指定键配置令牌桶的自定义参数。
     * <p>
     * Configures custom token bucket parameters for the specified key.
     *
     * @param key        令牌桶的唯一标识键
     *                   the unique key identifying the token bucket
     * @param maxTokens  桶的最大令牌容量
     *                   the maximum token capacity of the bucket
     * @param refillRate 令牌的填充速率（令牌/秒）
     *                   the token refill rate (tokens/second)
     */
    public void configureBucket(String key, long maxTokens, long refillRate) {
        buckets.put(key, new TokenBucket(maxTokens, refillRate));
    }

    private TokenBucket getOrCreateBucket(String key) {
        return buckets.computeIfAbsent(key, k -> new TokenBucket(defaultMaxTokens, defaultRefillRate));
    }
}