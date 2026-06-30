package org.atom.langchain4j.protocol;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.atom.api.protocol.ToolDescriptor;
import org.atom.api.protocol.ToolDiscoveryProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;

/**
 * LangChain4j 工具发现协议适配器——将 LangChain4j 的 {@link ToolSpecification} + {@link ToolExecutor}
 * 适配为 Atom 的 {@link ToolDiscoveryProtocol} SPI。
 * <p>
 * LangChain4j tool discovery protocol adapter — adapts LangChain4j's {@link ToolSpecification}
 * + {@link ToolExecutor} into Atom's {@link ToolDiscoveryProtocol} SPI.
 */
public class LangChain4jToolDiscoveryProtocol implements ToolDiscoveryProtocol {

    private static final Logger log = LoggerFactory.getLogger(LangChain4jToolDiscoveryProtocol.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Map<ToolSpecification, ToolExecutor> tools;
    private final Map<String, ToolSpecification> nameIndex;

    /**
     * 创建 LangChain4jToolDiscoveryProtocol 实例。
     * <p>
     * Creates a LangChain4jToolDiscoveryProtocol instance.
     *
     * @param tools LangChain4j 的 (ToolSpecification, ToolExecutor) 对映射 /
     *              LangChain4j's (ToolSpecification, ToolExecutor) pair map
     */
    public LangChain4jToolDiscoveryProtocol(Map<ToolSpecification, ToolExecutor> tools) {
        this.tools = tools != null ? new LinkedHashMap<>(tools) : new LinkedHashMap<>();
        this.nameIndex = new LinkedHashMap<>();
        for (ToolSpecification spec : this.tools.keySet()) {
            nameIndex.put(spec.name(), spec);
        }
    }

    @Override
    public List<ToolDescriptor> discoverTools() {
        List<ToolDescriptor> descriptors = new ArrayList<>();
        for (ToolSpecification spec : tools.keySet()) {
            Map<String, Object> inputSchema = new LinkedHashMap<>();
            inputSchema.put("description", spec.description() != null ? spec.description() : "");
            if (spec.parameters() != null) {
                inputSchema.put("parameters", spec.parameters().toString());
            }
            descriptors.add(new ToolDescriptor(spec.name(), spec.description(), inputSchema));
        }
        return descriptors;
    }

    @Override
    public String executeTool(String name, Map<String, Object> arguments) throws Exception {
        ToolSpecification spec = nameIndex.get(name);
        if (spec == null) {
            throw new IllegalArgumentException("Tool not found: " + name
                    + ". Available tools: " + nameIndex.keySet());
        }
        ToolExecutor executor = tools.get(spec);
        if (executor == null) {
            throw new IllegalStateException("No executor for tool: " + name);
        }

        log.debug("Executing tool '{}' with args: {}", name, arguments);
        String jsonArgs = serializeArguments(arguments);
        ToolExecutionRequest request = ToolExecutionRequest.builder()
                .name(name)
                .arguments(jsonArgs)
                .build();
        String result = executor.execute(request, null);
        log.debug("Tool '{}' returned: {}", name, result);
        return result != null ? result : "";
    }

    @Override
    public String getName() {
        return "langchain4j";
    }

    /**
     * 获取原始的 ToolSpecification 列表，供 {@link LangChain4jOrchestrator} 使用。
     * <p>
     * Returns the raw ToolSpecification list for use by {@link LangChain4jOrchestrator}.
     *
     * @return ToolSpecification 列表 / the ToolSpecification list
     */
    public List<ToolSpecification> getToolSpecifications() {
        return new ArrayList<>(tools.keySet());
    }

    private String serializeArguments(Map<String, Object> arguments) {
        try {
            return MAPPER.writeValueAsString(arguments);
        } catch (Exception e) {
            log.warn("Failed to serialize arguments to JSON, using empty JSON: {}", e.getMessage());
            return "{}";
        }
    }

    /**
     * 将 JSON 字符串反序列化为参数 Map（供 Orchestrator 使用）。
     * <p>
     * Deserializes a JSON string to an arguments Map (for Orchestrator use).
     */
    static Map<String, Object> parseArguments(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            log.warn("Failed to parse arguments JSON '{}', using empty map: {}", json, e.getMessage());
            return Map.of();
        }
    }
}
