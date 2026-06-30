package org.atom.api.protocol;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;

/**
 * 工具描述，用于向 LLM 描述可用的工具及其参数。
 * <p>
 * Tool descriptor used to describe available tools and their parameters to the LLM.
 */
public final class ToolDescriptor {

    private final String name;
    private final String description;
    private final Map<String, Object> inputSchema;

    public ToolDescriptor(String name, String description, Map<String, Object> inputSchema) {
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.description = Objects.requireNonNull(description, "description must not be null");
        this.inputSchema = inputSchema != null
                ? Collections.unmodifiableMap(inputSchema)
                : Collections.emptyMap();
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public Map<String, Object> getInputSchema() {
        return inputSchema;
    }
}
