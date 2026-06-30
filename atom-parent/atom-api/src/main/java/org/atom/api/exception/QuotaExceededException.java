package org.atom.api.exception;

/**
 * 当技能配额超出限制时抛出的异常。
 * <p>
 * Exception thrown when a skill's quota is exceeded.
 */
public class QuotaExceededException extends RuntimeException {

    private final String skillName;
    private final long remaining;
    private final long required;

    /**
     * 使用技能名称、剩余配额和所需配额构造异常。
     * <p>
     * Constructs an exception with the skill name, remaining quota, and required quota.
     *
     * @param skillName 技能名称 / the skill name
     * @param remaining 当前剩余配额 / the current remaining quota
     * @param required  本次操作所需的配额 / the quota required for this operation
     */
    public QuotaExceededException(String skillName, long remaining, long required) {
        super("Quota exceeded for skill '" + skillName + "': "
                + "remaining=" + remaining + ", required=" + required);
        this.skillName = skillName;
        this.remaining = remaining;
        this.required = required;
    }

    /**
     * 获取超出配额的技能名称。
     * <p>
     * Returns the name of the skill that exceeded its quota.
     *
     * @return 技能名称 / the skill name
     */
    public String getSkillName() {
        return skillName;
    }

    /**
     * 获取当前的剩余配额数。
     * <p>
     * Returns the current remaining quota.
     *
     * @return 剩余配额 / the remaining quota
     */
    public long getRemaining() {
        return remaining;
    }

    /**
     * 获取本次操作所需的最小配额数。
     * <p>
     * Returns the minimum quota required for this operation.
     *
     * @return 所需配额 / the required quota
     */
    public long getRequired() {
        return required;
    }
}