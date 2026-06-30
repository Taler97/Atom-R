package org.atom.core.pipeline;

import org.atom.api.context.SkillContext;

/**
 * 拦截器接口，定义在执行 Skill 前后及完成后的拦截点，采用模板方法模式。
 * <p>
 * Interceptor interface defining interception points before, after, and on completion of Skill execution,
 * following the template method pattern.
 */
public interface Interceptor {

    /**
     * 在 Skill 执行之前调用。返回 {@code false} 将中断后续拦截器和 Skill 的执行。
     * <p>
     * Called before Skill execution. Returning {@code false} will interrupt subsequent interceptors and the Skill execution.
     *
     * @param skillName 要执行的 Skill 名称 / the name of the skill to execute
     * @param input     Skill 的输入参数 / the input to the skill
     * @param context   当前的 Skill 上下文 / the current skill context
     * @return 如果允许继续执行则返回 {@code true}，否则返回 {@code false} / {@code true} if execution should proceed, {@code false} otherwise
     */
    default boolean preHandle(String skillName, Object input, SkillContext context) {
        return true;
    }

    /**
     * 在 Skill 执行成功完成后调用（在 {@link #afterCompletion} 之前）。
     * <p>
     * Called after successful Skill execution (before {@link #afterCompletion}).
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果 / the result of the skill execution
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    default void postHandle(String skillName, Object input, Object result, SkillContext context) {
    }

    /**
     * 在 Skill 执行完成后（无论成功或失败）调用，用于资源清理。
     * <p>
     * Called after Skill execution completes (success or failure) for resource cleanup.
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果（可能为 {@code null}） / the result of the skill execution (may be {@code null})
     * @param exception 执行过程中抛出的异常（无异常时为 {@code null}） / the exception thrown during execution, or {@code null} if none
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    default void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
    }
}
