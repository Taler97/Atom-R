package org.atom.api.spi;

import java.util.Map;

import org.atom.api.exception.ToolException;

/**
 * 工具执行器 SPI 接口，用于执行外部工具调用并返回结果。
 * <p>
 * Tool executor SPI interface for executing external tool invocations and returning results.
 */
public interface ToolExecutor {

    /**
     * 使用给定的输入参数执行工具调用。
     * <p>
     * Executes a tool invocation with the given input parameters.
     *
     * @param input 输入参数字典，键为参数名，值为参数值 /
     *              a map of input parameters, keyed by parameter name
     * @return 工具执行结果 / the execution result
     * @throws ToolException 当工具执行失败时抛出 / if the tool execution fails
     */
    Object execute(Map<String, Object> input) throws ToolException;
}
