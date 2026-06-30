package org.atom.api.spi;

import org.atom.api.context.SkillContext;
import org.atom.api.exception.SkillException;

/**
 * 技能例程 SPI 接口，定义技能的执行入口点。
 * <p>
 * Skill routine SPI interface, defining the execution entry point for a skill.
 *
 * @param <I> 输入类型 / the input type
 * @param <O> 输出类型 / the output type
 */
public interface SkillRoutine<I, O> {

    /**
     * 使用给定的输入和上下文执行技能逻辑。
     * <p>
     * Executes the skill logic with the given input and context.
     *
     * @param input   技能输入 / the skill input
     * @param context 技能上下文，提供对记忆、工具等资源的访问 /
     *                the skill context, providing access to memory, tools, and other resources
     * @return 技能执行输出 / the skill execution output
     * @throws SkillException 当技能执行失败时抛出 / if the skill execution fails
     */
    O execute(I input, SkillContext context) throws SkillException;
}
