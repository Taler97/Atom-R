package org.atom.core.pipeline;

import org.atom.api.context.SkillContext;
import org.atom.core.sandbox.BehaviorPolicy;
import org.atom.core.sandbox.BehaviorSandbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 行为策略拦截器，在 Skill 执行前后安装和卸载行为沙箱以控制代码行为。
 * <p>
 * Behavior policy interceptor that installs and uninstalls a behavior sandbox before and after Skill execution
 * to control code behavior.
 */
public class BehaviorPolicyInterceptor implements Interceptor {

    private static final Logger log = LoggerFactory.getLogger(BehaviorPolicyInterceptor.class);

    private final BehaviorPolicy policy;
    private final ThreadLocal<BehaviorSandbox> sandboxHolder = new ThreadLocal<>();

    /**
     * 使用指定的行为策略构造 {@code BehaviorPolicyInterceptor}。
     * <p>
     * Constructs a {@code BehaviorPolicyInterceptor} with the specified behavior policy.
     *
     * @param policy 行为策略，用于约束 Skill 执行期间的代码行为 / the behavior policy to constrain code behavior during Skill execution
     */
    public BehaviorPolicyInterceptor(BehaviorPolicy policy) {
        this.policy = policy;
    }

    /**
     * 在 Skill 执行前安装行为沙箱以应用行为策略。
     * <p>
     * Installs the behavior sandbox to apply the behavior policy before Skill execution.
     *
     * @param skillName 要执行的 Skill 名称 / the name of the skill to execute
     * @param input     Skill 的输入参数 / the input to the skill
     * @param context   当前的 Skill 上下文 / the current skill context
     * @return 始终返回 {@code true} / always returns {@code true}
     */
    @Override
    public boolean preHandle(String skillName, Object input, SkillContext context) {
        BehaviorSandbox sandbox = new BehaviorSandbox(policy);
        sandbox.install();
        if (sandbox.isInstalled()) {
            sandboxHolder.set(sandbox);
        }
        return true;
    }

    /**
     * 在 Skill 执行完成后卸载行为沙箱，清理资源。
     * <p>
     * Uninstalls the behavior sandbox after Skill execution completes, cleaning up resources.
     *
     * @param skillName 已执行的 Skill 名称 / the name of the skill that was executed
     * @param input     Skill 的原始输入参数 / the original input to the skill
     * @param result    Skill 的执行结果（可能为 {@code null}） / the result of the skill execution (may be {@code null})
     * @param exception 执行过程中抛出的异常（无异常时为 {@code null}） / the exception thrown during execution, or {@code null} if none
     * @param context   当前的 Skill 上下文 / the current skill context
     */
    @Override
    public void afterCompletion(String skillName, Object input, Object result, Throwable exception, SkillContext context) {
        BehaviorSandbox sandbox = sandboxHolder.get();
        if (sandbox != null) {
            sandbox.close();
            sandboxHolder.remove();
        }
    }
}