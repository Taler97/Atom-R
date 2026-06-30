package org.atom.api.spi;

/**
 * 配额存储 SPI 接口，用于管理资源的消耗和剩余额度检查。
 * <p>
 * Quota store SPI interface for managing resource consumption and remaining quota checks.
 */
public interface QuotaStore {

    /**
     * 尝试消耗指定键的配额令牌，如果配额不足则返回 {@code false}。
     * <p>
     * Attempts to consume quota tokens for the given key; returns {@code false} if insufficient quota.
     *
     * @param key    配额键 / the quota key
     * @param tokens 需要消耗的令牌数 / the number of tokens to consume
     * @return 如果消耗成功返回 {@code true}，否则返回 {@code false} /
     *         {@code true} if consumption succeeded, {@code false} otherwise
     */
    boolean tryConsume(String key, long tokens);

    /**
     * 获取指定键的剩余配额令牌数。
     * <p>
     * Returns the remaining quota tokens for the given key.
     *
     * @param key 配额键 / the quota key
     * @return 剩余配额令牌数 / the remaining quota tokens
     */
    long getRemaining(String key);

    /**
     * 重置指定键的配额，清除所有消耗记录，默认不执行任何操作。
     * <p>
     * Resets the quota for the given key, clearing all consumption records; default does nothing.
     *
     * @param key 配额键 / the quota key
     */
    default void reset(String key) {
    }
}