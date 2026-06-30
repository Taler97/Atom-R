package org.atom.agent.springai.protocol;

import java.util.List;
import java.util.stream.Stream;

import org.atom.api.protocol.Orchestrator;
import org.atom.api.protocol.ToolDiscoveryProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallback;

/**
 * Spring AI 编排器实现——将 Spring AI 的 {@link ChatClient} 能力适配为 Atom 的 {@link Orchestrator} SPI。
 * <p>
 * Spring AI orchestrator implementation — adapts Spring AI's {@link ChatClient} capability
 * into Atom's {@link Orchestrator} SPI.
 */
public class SpringAIOrchestrator implements Orchestrator {

    private static final Logger log = LoggerFactory.getLogger(SpringAIOrchestrator.class);

    private final ChatClient chatClient;
    private final ToolDiscoveryProtocol toolDiscovery;

    public SpringAIOrchestrator(ChatClient chatClient, ToolDiscoveryProtocol toolDiscovery) {
        this.chatClient = chatClient;
        this.toolDiscovery = toolDiscovery;
    }

    @Override
    public String orchestrate(String sessionId, String userInput) throws Exception {
        try {
            List<ToolCallback> toolCallbacks = extractToolCallbacks();
            var promptSpec = chatClient.prompt().user(userInput);

            if (toolCallbacks != null && !toolCallbacks.isEmpty()) {
                promptSpec = promptSpec.tools(toolCallbacks.toArray(new ToolCallback[0]));
            }

            String result = promptSpec.call().content();
            return result != null ? result : "";
        } catch (Exception e) {
            log.error("Spring AI orchestration failed: {}", e.getMessage(), e);
            throw e;
        }
    }

    @Override
    public Stream<String> orchestrateStream(String sessionId, String userInput) throws Exception {
        try {
            List<ToolCallback> toolCallbacks = extractToolCallbacks();
            var promptSpec = chatClient.prompt().user(userInput);

            if (toolCallbacks != null && !toolCallbacks.isEmpty()) {
                promptSpec = promptSpec.tools(toolCallbacks.toArray(new ToolCallback[0]));
            }

            return promptSpec.stream().content().toStream();
        } catch (Exception e) {
            log.error("Spring AI streaming orchestration failed: {}", e.getMessage(), e);
            throw e;
        }
    }

    private List<ToolCallback> extractToolCallbacks() {
        if (toolDiscovery instanceof McpToolDiscoveryProtocol mcpAdapter) {
            return mcpAdapter.getToolCallbacks();
        }
        return List.of();
    }
}
