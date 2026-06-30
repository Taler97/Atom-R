package org.atom.langchain4j.protocol;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.atom.api.protocol.Orchestrator;
import org.atom.api.protocol.ToolDiscoveryProtocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;

/**
 * LangChain4j 编排器实现——将 LangChain4j 的 {@link ChatModel} 能力适配为 Atom 的 {@link Orchestrator} SPI。
 * <p>
 * LangChain4j orchestrator implementation — adapts LangChain4j's {@link ChatModel} capability
 * into Atom's {@link Orchestrator} SPI.
 * <p>
 * 与 Spring AI 不同，LangChain4j 的低级 API ({@code ChatModel.chat}) 不会自动执行工具。
 * 本编排器手动实现 tool calling 循环：
 * <ol>
 *   <li>发送用户消息 + 工具规范给 LLM</li>
 *   <li>如果 LLM 返回 tool execution request，执行工具并将结果发回 LLM</li>
 *   <li>重复直到 LLM 返回纯文本回复</li>
 * </ol>
 * <p>
 * Unlike Spring AI, LangChain4j's low-level API ({@code ChatModel.chat}) does not auto-execute tools.
 * This orchestrator manually implements the tool calling loop:
 * <ol>
 *   <li>Send user message + tool specs to LLM</li>
 *   <li>If LLM returns tool execution request, execute tool and send result back to LLM</li>
 *   <li>Repeat until LLM returns a plain text response</li>
 * </ol>
 */
public class LangChain4jOrchestrator implements Orchestrator {

    private static final Logger log = LoggerFactory.getLogger(LangChain4jOrchestrator.class);

    /** 最大工具调用轮数，防止无限循环 */
    private static final int MAX_TOOL_ROUNDS = 20;

    private final ChatModel chatModel;
    private final ToolDiscoveryProtocol toolDiscovery;

    /**
     * 创建 LangChain4jOrchestrator 实例。
     * <p>
     * Creates a LangChain4jOrchestrator instance.
     *
     * @param chatModel     LangChain4j 的 ChatModel / LangChain4j's ChatModel
     * @param toolDiscovery 工具发现协议 / the tool discovery protocol
     */
    public LangChain4jOrchestrator(ChatModel chatModel, ToolDiscoveryProtocol toolDiscovery) {
        this.chatModel = chatModel;
        this.toolDiscovery = toolDiscovery;
    }

    @Override
    public String orchestrate(String sessionId, String userInput) throws Exception {
        List<ToolSpecification> toolSpecs = extractToolSpecifications();
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(UserMessage.from(userInput));

        for (int round = 0; round < MAX_TOOL_ROUNDS; round++) {
            ChatRequest.Builder requestBuilder = ChatRequest.builder()
                    .messages(messages);
            if (!toolSpecs.isEmpty()) {
                requestBuilder.toolSpecifications(toolSpecs);
            }

            ChatResponse response = chatModel.chat(requestBuilder.build());
            AiMessage aiMessage = response.aiMessage();
            messages.add(aiMessage);

            if (!aiMessage.hasToolExecutionRequests()) {
                // LLM 返回纯文本，结束循环
                String text = aiMessage.text();
                return text != null ? text : "";
            }

            // 执行工具调用
            for (ToolExecutionRequest request : aiMessage.toolExecutionRequests()) {
                Map<String, Object> args = LangChain4jToolDiscoveryProtocol.parseArguments(request.arguments());
                String toolResult = executeToolSafe(request.name(), args);
                messages.add(ToolExecutionResultMessage.from(request, toolResult));
            }
        }

        log.warn("Tool calling loop exceeded max rounds ({}) for session {}", MAX_TOOL_ROUNDS, sessionId);
        return "Tool calling loop exceeded maximum rounds.";
    }

    /**
     * 安全执行工具，捕获异常并返回错误信息（而非中断循环）。
     * <p>
     * Safely executes a tool, catching exceptions and returning error messages
     * (instead of interrupting the loop).
     */
    private String executeToolSafe(String name, Map<String, Object> arguments) {
        try {
            String result = toolDiscovery.executeTool(name, arguments);
            return result != null ? result : "";
        } catch (Exception e) {
            log.error("Tool execution failed for '{}': {}", name, e.getMessage(), e);
            return "Tool execution failed: " + e.getMessage();
        }
    }

    /**
     * 从 ToolDiscoveryProtocol 中提取 LangChain4j 的 ToolSpecification 列表。
     * <p>
     * Extracts LangChain4j's ToolSpecification list from the ToolDiscoveryProtocol.
     */
    private List<ToolSpecification> extractToolSpecifications() {
        if (toolDiscovery instanceof LangChain4jToolDiscoveryProtocol lc4jDiscovery) {
            return lc4jDiscovery.getToolSpecifications();
        }
        return List.of();
    }
}
