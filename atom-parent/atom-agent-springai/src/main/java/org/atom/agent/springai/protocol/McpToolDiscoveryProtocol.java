package org.atom.agent.springai.protocol;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.atom.api.protocol.ToolDescriptor;
import org.atom.api.protocol.ToolDiscoveryProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * MCP 工具发现协议适配器——将 Spring AI MCP 的 {@link ToolCallback} 适配为 Atom 的 {@link ToolDiscoveryProtocol} SPI。
 * <p>
 * MCP tool discovery protocol adapter — adapts Spring AI MCP's {@link ToolCallback}
 * into Atom's {@link ToolDiscoveryProtocol} SPI.
 */
public class McpToolDiscoveryProtocol implements ToolDiscoveryProtocol {

    private static final Logger log = LoggerFactory.getLogger(McpToolDiscoveryProtocol.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<ToolCallback> toolCallbacks;
    private final Map<String, ToolCallback> toolNameIndex;

    public McpToolDiscoveryProtocol(List<ToolCallback> toolCallbacks) {
        this.toolCallbacks = toolCallbacks != null ? toolCallbacks : List.of();
        this.toolNameIndex = new ConcurrentHashMap<>();
        for (ToolCallback cb : this.toolCallbacks) {
            toolNameIndex.put(cb.getName(), cb);
        }
    }

    @Override
    public List<ToolDescriptor> discoverTools() {
        return toolCallbacks.stream()
                .map(cb -> {
                    String desc = cb.getDescription() != null ? cb.getDescription() : "";
                    return new ToolDescriptor(cb.getName(), desc, Map.of());
                })
                .toList();
    }

    @Override
    public String executeTool(String name, Map<String, Object> arguments) throws Exception {
        ToolCallback callback = toolNameIndex.get(name);
        if (callback == null) {
            throw new IllegalArgumentException("Tool not found: " + name
                    + ". Available tools: " + toolNameIndex.keySet());
        }
        log.debug("Executing tool '{}' via ToolCallback with args: {}", name, arguments);
        String jsonArgs = serializeArguments(arguments);
        Object result = callback.call(jsonArgs);
        return result != null ? result.toString() : "";
    }

    @Override
    public String getName() {
        return "mcp";
    }

    /**
     * 获取原始的 Spring AI ToolCallback 列表，供 SpringAIOrchestrator 使用。
     */
    public List<ToolCallback> getToolCallbacks() {
        return toolCallbacks;
    }

    private String serializeArguments(Map<String, Object> arguments) {
        if (arguments == null || arguments.isEmpty()) {
            return "{}";
        }
        try {
            return MAPPER.writeValueAsString(arguments);
        } catch (Exception e) {
            log.warn("Failed to serialize arguments: {}", e.getMessage());
            return "{}";
        }
    }
}
