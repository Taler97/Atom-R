package org.atom.core.context;

import java.util.Map;

import org.atom.api.context.SkillContext;
import org.atom.api.spi.MemoryProvider;
import org.atom.api.spi.ToolExecutor;

/**
 * SkillContext 的默认实现，提供内存存储和工具的访问能力。
 * <p>
 * Default implementation of {@code SkillContext}, providing access to memory stores and tools.
 */
public class SkillContextImpl implements SkillContext {

    private final Map<String, MemoryProvider<?>> memories;
    private final Map<String, ToolExecutor> tools;

    /**
     * 使用指定的内存提供者映射和工具执行器映射构造 {@code SkillContextImpl}。
     * <p>
     * Constructs a {@code SkillContextImpl} with the specified memory provider map and tool executor map.
     *
     * @param memories 内存提供者映射，键为名称，值为 {@link MemoryProvider} 实例 / map of memory providers, keyed by name with {@link MemoryProvider} values
     * @param tools    工具执行器映射，键为名称，值为 {@link ToolExecutor} 实例 / map of tool executors, keyed by name with {@link ToolExecutor} values
     */
    public SkillContextImpl(Map<String, MemoryProvider<?>> memories, Map<String, ToolExecutor> tools) {
        this.memories = memories;
        this.tools = tools;
    }

    /**
     * 根据指定的类型和名称获取对应的 {@link MemoryProvider}。
     * <p>
     * Retrieves the {@link MemoryProvider} associated with the specified type and name.
     *
     * @param <T>  内存状态类型 / the type of the memory state
     * @param type 期望的内存状态类型 / the expected class type of the memory state
     * @param name 内存提供者的名称 / the name of the memory provider
     * @return 匹配的 {@link MemoryProvider} 实例 / the matching {@link MemoryProvider} instance
     * @throws IllegalArgumentException 如果找不到指定名称的提供者，或状态类型不匹配 /
     *                                  if no provider is found for the given name, or the state type does not match
     */
    @SuppressWarnings("unchecked")
    @Override
    public <T> MemoryProvider<T> getMemory(Class<T> type, String name) {
        MemoryProvider<?> provider = memories.get(name);
        if (provider == null) {
            throw new IllegalArgumentException("No MemoryProvider found with name: '" + name + "'");
        }
        Object state = provider.getState();
        if (state == null) {
            throw new IllegalArgumentException("MemoryProvider '" + name + "' returned null state");
        }
        if (!type.isAssignableFrom(state.getClass())) {
            throw new IllegalArgumentException("MemoryProvider '" + name + "' state type mismatch: "
                    + "expected " + type.getName()
                    + ", actual " + state.getClass().getName());
        }
        return (MemoryProvider<T>) provider;
    }

    /**
     * 根据名称获取对应的 {@link ToolExecutor}。
     * <p>
     * Retrieves the {@link ToolExecutor} associated with the specified name.
     *
     * @param name 工具执行器的名称 / the name of the tool executor
     * @return 匹配的 {@link ToolExecutor} 实例 / the matching {@link ToolExecutor} instance
     * @throws IllegalArgumentException 如果找不到指定名称的工具执行器 /
     *                                  if no tool executor is found for the given name
     */
    @Override
    public ToolExecutor getTool(String name) {
        ToolExecutor tool = tools.get(name);
        if (tool == null) {
            throw new IllegalArgumentException("No ToolExecutor found with name: '" + name + "'");
        }
        return tool;
    }
}
