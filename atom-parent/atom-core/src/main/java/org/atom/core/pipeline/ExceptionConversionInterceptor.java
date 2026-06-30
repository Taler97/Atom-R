package org.atom.core.pipeline;

import org.atom.api.context.SkillContext;
import org.atom.api.exception.SkillException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 异常转换拦截器，在 Skill 执行完成后将非 {@link SkillException} 的异常记录为警告日志。
 * <p>
 * Exception conversion interceptor that logs non-{@link SkillException} exceptions as warnings
 * after Skill execution completes.
 */
public class ExceptionConversionInterceptor implements Interceptor {

    private static final Logger log = LoggerFactory.getLogger(ExceptionConversionInterceptor.class);

    /**
     * 在 Skill 执行完成后检查异常类型，如果异常不是 {@link SkillException} 或其包装类型，则记录转换警告。
     * <p>
     * Checks the exception type after Skill execution completes, logging a conversion warning if the
     * exception is not a {@link SkillException} or a wrapped instance of it.
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果（可能为 {@code null}） / the result of the skill execution (may be {@code null})
     * @param exception 执行过程中抛出的异常（无异常时为 {@code null}） / the exception thrown during execution, or {@code null} if none
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    @Override
    public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
        if (exception == null) {
            return;
        }

        if (exception instanceof SkillException) {
            return;
        }

        if (exception instanceof RuntimeException) {
            Throwable cause = exception.getCause();
            if (cause instanceof SkillException) {
                return;
            }
        }

        log.warn("[{}] Converting exception type: {} -> SkillException", 
                skillName, exception.getClass().getSimpleName());
    }
}
