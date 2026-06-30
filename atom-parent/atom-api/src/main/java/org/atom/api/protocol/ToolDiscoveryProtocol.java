package org.atom.api.protocol;

import java.util.List;
import java.util.Map;

/**
 * 工具发现协议接口，抽象工具的发现和执行能力。
 * <p>
 * Tool discovery protocol interface abstracting the discovery and execution of tools.
 * <p>
 * MCP、本地 {@code @Tool} 注解、外部服务等通过实现此接口统一暴露给 Harness。
 * <p>
 * MCP, local {@code @Tool} annotations, external services, etc. are uniformly exposed
 * to the Harness by implementing this interface.
 */
public interface ToolDiscoveryProtocol {

    /**
     * 发现所有可用的工具。
     * <p>
     * Discovers all available tools.
     *
     * @return 工具描述列表 / list of tool descriptors
     */
    List<ToolDescriptor> discoverTools();

    /**
     * 执行指定工具。
     * <p>
     * Executes the specified tool.
     *
     * @param name      工具名称 / the tool name
     * @param arguments 工具参数 / the tool arguments
     * @return 执行结果文本 / the execution result as text
     * @throws Exception 工具执行失败时抛出 / if the tool execution fails
     */
    String executeTool(String name, Map<String, Object> arguments) throws Exception;

    /**
     * 获取此协议实现的名称（如 "mcp"、"local"）。
     * <p>
     * Gets the name of this protocol implementation.
     *
     * @return 协议实现名称 / the implementation name
     */
    String getName();
}
