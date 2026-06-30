package org.atom.api.context;

import org.atom.api.spi.MemoryProvider;
import org.atom.api.spi.ToolExecutor;

/**
 * 技能上下文接口，提供对记忆（Memory）和工具（Tool）的访问能力。
 * <p>
 * Skill context interface, providing access to memory and tool capabilities.
 */
public interface SkillContext {

    /**
     * 获取指定类型和名称的记忆提供者实例。
     * <p>
     * Retrieves the memory provider for the given type and name.
     *
     * @param <T>  数据类型 / the data type
     * @param type 数据类型的 {@link Class} 对象 / the {@code Class} of the data type
     * @param name 记忆名称 / the memory name
     * @return 记忆提供者实例 / the {@code MemoryProvider} instance
     */
    <T> MemoryProvider<T> getMemory(Class<T> type, String name);

    /**
     * 获取指定名称的工具执行器。
     * <p>
     * Retrieves the tool executor for the given name.
     *
     * @param name 工具名称 / the tool name
     * @return 工具执行器实例 / the {@code ToolExecutor} instance
     */
    ToolExecutor getTool(String name);
}
