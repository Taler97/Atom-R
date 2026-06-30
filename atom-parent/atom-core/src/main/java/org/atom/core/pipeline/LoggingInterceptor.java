package org.atom.core.pipeline;

import org.atom.api.context.SkillContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 日志记录拦截器，在 Skill 执行前后记录执行时间、输入参数和结果等信息。
 * <p>
 * Logging interceptor that records execution time, input parameters, and results around Skill execution.
 */
public class LoggingInterceptor implements Interceptor {

    private static final Logger log = LoggerFactory.getLogger(LoggingInterceptor.class);

    private static final ThreadLocal<Long> startTimes = new ThreadLocal<>();

    /**
     * 在 Skill 执行前记录开始时间和输入参数。
     * <p>
     * Records the start time and input parameters before Skill execution.
     *
     * @param skillName 要执行的 Skill 名称 / the name of the skill to execute
     * @param input     Skill 的输入参数 / the input to the skill
     * @param context   当前的 Skill 上下文 / the current skill context
     * @return 始终返回 {@code true} / always returns {@code true}
     */
    @Override
    public boolean preHandle(String skillName, Object input, SkillContext context) {
        startTimes.set(System.currentTimeMillis());
        log.info("[{}] execute started, input: {}", skillName, input);
        return true;
    }

    /**
     * 在 Skill 执行成功后记录执行耗时和结果。
     * <p>
     * Records the execution elapsed time and result after successful Skill execution.
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果 / the result of the skill execution
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    @Override
    public void postHandle(String skillName, Object input, Object result, SkillContext context) {
        Long start = startTimes.get();
        long elapsed = (start != null) ? System.currentTimeMillis() - start : 0;
        log.info("[{}] execute completed, elapsed: {}ms, result: {}", skillName, elapsed, result);
    }

    /**
     * 在 Skill 执行完成后（无论成功或失败）记录最终状态，并清理线程局部变量。
     * <p>
     * Records the final status after Skill execution completes (success or failure) and cleans up the thread-local variable.
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果（可能为 {@code null}） / the result of the skill execution (may be {@code null})
     * @param exception 执行过程中抛出的异常（无异常时为 {@code null}） / the exception thrown during execution, or {@code null} if none
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    @Override
    public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
        if (exception != null) {
            Long start = startTimes.get();
            long elapsed = (start != null) ? System.currentTimeMillis() - start : 0;
            log.warn("[{}] execute failed after {}ms: {}", skillName, elapsed, exception.getMessage());
        }
        startTimes.remove();
    }
}
