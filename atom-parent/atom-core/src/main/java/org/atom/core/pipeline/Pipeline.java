package org.atom.core.pipeline;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.atom.api.context.SkillContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 管道，按顺序管理多个 {@link Interceptor} 的执行，支持前置处理、后置处理和完成回调。
 * <p>
 * Pipeline that manages the execution of multiple {@link Interceptor}s in order, supporting
 * pre-processing, post-processing, and completion callbacks.
 */
public class Pipeline {

    private static final Logger log = LoggerFactory.getLogger(Pipeline.class);

    private final List<Interceptor> interceptors = new CopyOnWriteArrayList<>();

    /**
     * 在管道末尾添加一个拦截器。
     * <p>
     * Adds an interceptor to the end of the pipeline.
     *
     * @param interceptor 要添加的拦截器实例 / the interceptor instance to add
     * @return 当前 {@link Pipeline} 实例，支持链式调用 / the current {@link Pipeline} instance for chaining
     */
    public Pipeline addInterceptor(Interceptor interceptor) {
        interceptors.add(interceptor);
        return this;
    }

    /**
     * 在管道的指定索引位置插入一个拦截器。
     * <p>
     * Inserts an interceptor at the specified index in the pipeline.
     *
     * @param index       插入位置的索引 / the index at which to insert
     * @param interceptor 要插入的拦截器实例 / the interceptor instance to insert
     * @return 当前 {@link Pipeline} 实例，支持链式调用 / the current {@link Pipeline} instance for chaining
     */
    public Pipeline addInterceptor(int index, Interceptor interceptor) {
        interceptors.add(index, interceptor);
        return this;
    }

    /**
     * 按顺序执行所有拦截器的前置处理，任一拦截器返回 {@code false} 则中断。
     * <p>
     * Executes all interceptors' pre-processing in order; returns early with {@code false} if any interceptor rejects.
     *
     * @param skillName 要执行的 Skill 名称 / the name of the skill to execute
     * @param input     Skill 的输入参数 / the input to the skill
     * @param context   当前的 Skill 上下文 / the current skill context
     * @return 如果所有拦截器都允许继续执行则返回 {@code true}，否则返回 {@code false} /
     *         {@code true} if all interceptors allow execution to proceed, {@code false} otherwise
     */
    public boolean preHandle(String skillName, Object input, SkillContext context) {
        for (int i = 0; i < interceptors.size(); i++) {
            if (!interceptors.get(i).preHandle(skillName, input, context)) {
                log.warn("Pipeline preHandle interrupted by interceptor [{}] at index {}", 
                        interceptors.get(i).getClass().getSimpleName(), i);
                return false;
            }
        }
        return true;
    }

    /**
     * 按逆序执行所有拦截器的后置处理（从最后一个拦截器到第一个）。
     * <p>
     * Executes all interceptors' post-processing in reverse order (from last to first).
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果 / the result of the skill execution
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    public void postHandle(String skillName, Object input, Object result, SkillContext context) {
        for (int i = interceptors.size() - 1; i >= 0; i--) {
            try {
                interceptors.get(i).postHandle(skillName, input, result, context);
            } catch (Exception e) {
                log.error("Interceptor [{}] postHandle failed: {}", 
                        interceptors.get(i).getClass().getSimpleName(), e.getMessage(), e);
            }
        }
    }

    /**
     * 按逆序执行所有拦截器的完成回调（从最后一个拦截器到第一个），用于资源清理。
     * <p>
     * Executes all interceptors' completion callbacks in reverse order (from last to first) for resource cleanup.
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果（可能为 {@code null}） / the result of the skill execution (may be {@code null})
     * @param exception 执行过程中抛出的异常（无异常时为 {@code null}） / the exception thrown during execution, or {@code null} if none
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
        for (int i = interceptors.size() - 1; i >= 0; i--) {
            try {
                interceptors.get(i).afterCompletion(skillName, input, result, exception, context);
            } catch (Exception e) {
                log.error("Interceptor [{}] afterCompletion failed: {}", 
                        interceptors.get(i).getClass().getSimpleName(), e.getMessage(), e);
            }
        }
    }
}
