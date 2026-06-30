package org.atom.core.pipeline;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.atom.api.context.SkillContext;
import org.atom.api.exception.QuotaExceededException;
import org.atom.api.spi.QuotaStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 配额拦截器，在 Skill 执行前检查并消耗配额，防止超出配额限制。
 * <p>
 * Quota interceptor that checks and consumes quota before Skill execution to prevent exceeding quota limits.
 */
public class QuotaInterceptor implements Interceptor {

    private static final Logger log = LoggerFactory.getLogger(QuotaInterceptor.class);

    private final QuotaStore store;
    private final long defaultCost;
    private final ConcurrentHashMap<String, Long> skillCosts;

    /**
     * 使用默认消耗值（1）构造 {@code QuotaInterceptor}。
     * <p>
     * Constructs a {@code QuotaInterceptor} with the default cost value of 1.
     *
     * @param store 配额存储，用于配额的查询和消耗 / the quota store for quota queries and consumption
     */
    public QuotaInterceptor(QuotaStore store) {
        this(store, 1);
    }

    /**
     * 使用指定的配额存储和默认消耗值构造 {@code QuotaInterceptor}。
     * <p>
     * Constructs a {@code QuotaInterceptor} with the specified quota store and default cost.
     *
     * @param store       配额存储，用于配额的查询和消耗 / the quota store for quota queries and consumption
     * @param defaultCost 每次执行的默认配额消耗值 / the default quota cost per execution
     */
    public QuotaInterceptor(QuotaStore store, long defaultCost) {
        this.store = store;
        this.defaultCost = defaultCost;
        this.skillCosts = new ConcurrentHashMap<>();
    }

    /**
     * 为指定的 Skill 配置独立的配额消耗值，覆盖默认值。
     * <p>
     * Configures a custom quota cost for the specified skill, overriding the default cost.
     *
     * @param skillName Skill 名称 / the name of the skill
     * @param cost      该 Skill 的配额消耗值 / the quota cost for this skill
     * @return 当前 {@link QuotaInterceptor} 实例，支持链式调用 / the current {@link QuotaInterceptor} instance for chaining
     */
    public QuotaInterceptor configureSkillCost(String skillName, long cost) {
        skillCosts.put(skillName, cost);
        return this;
    }

    /**
     * 在 Skill 执行前检查并消耗配额，如果配额不足则抛出 {@link QuotaExceededException}。
     * <p>
     * Checks and consumes quota before Skill execution, throwing a {@link QuotaExceededException} if quota is insufficient.
     *
     * @param skillName 要执行的 Skill 名称 / the name of the skill to execute
     * @param input     Skill 的输入参数 / the input to the skill
     * @param context   当前的 Skill 上下文 / the current skill context
     * @return 始终返回 {@code true} / always returns {@code true}
     * @throws QuotaExceededException 如果配额不足 / if the quota is insufficient
     */
    @Override
    public boolean preHandle(String skillName, Object input, SkillContext context) {
        long cost = skillCosts.getOrDefault(skillName, defaultCost);
        if (!store.tryConsume(skillName, cost)) {
            long remaining = store.getRemaining(skillName);
            log.warn("[{}] Quota exceeded: remaining={}, required={}", skillName, remaining, cost);
            throw new QuotaExceededException(skillName, remaining, cost);
        }
        return true;
    }
}