package org.atom.core.agent;

import java.util.function.Consumer;
import java.util.stream.Stream;

import org.atom.api.protocol.MemoryProtocol;
import org.atom.api.protocol.Orchestrator;
import org.atom.core.harness.AgentHarness;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Atom Agent 统一入口——组合编排能力（{@link Orchestrator}）与治理能力（{@link AgentHarness}）。
 * <p>
 * Atom Agent unified entry — combines orchestration ({@link Orchestrator}) with governance ({@link AgentHarness}).
 * <p>
 * 调用链路：用户调用 {@code chat()} → 写入用户消息到记忆 → Harness 施加治理（Pipeline + 事务）
 * → 编排器执行 LLM + tool calling 循环 → 写入助手回复到记忆 → Harness 提交事务并后置处理。
 * <p>
 * Call chain: user calls {@code chat()} → write user message to memory → Harness applies governance
 * (Pipeline + transaction) → orchestrator executes LLM + tool calling loop → write assistant reply to memory
 * → Harness commits transaction and post-handles.
 * <p>
 * AtomAgent 只依赖 SPI 接口（{@link Orchestrator}、{@link MemoryProtocol}）和治理入口（{@link AgentHarness}），
 * 不直接依赖任何 AI 框架的具体类型。
 * <p>
 * AtomAgent only depends on SPI interfaces ({@link Orchestrator}, {@link MemoryProtocol}) and the
 * governance entry point ({@link AgentHarness}), without directly depending on any AI framework's concrete types.
 */
public class AtomAgent {

    private static final Logger log = LoggerFactory.getLogger(AtomAgent.class);

    private final Orchestrator orchestrator;
    private final AgentHarness harness;
    private final MemoryProtocol memory;

    /**
     * 创建 AtomAgent 实例。
     * <p>
     * Creates an AtomAgent instance.
     *
     * @param orchestrator 编排器（由外部 AI 框架提供）/ the orchestrator (provided by external AI framework)
     * @param harness      治理入口 / the governance entry point
     * @param memory       对话记忆协议 / the conversation memory protocol
     */
    public AtomAgent(Orchestrator orchestrator, AgentHarness harness, MemoryProtocol memory) {
        this.orchestrator = orchestrator;
        this.harness = harness;
        this.memory = memory;
    }

    /**
     * 发送一条消息给 Agent（使用默认会话 "default"）。
     * <p>
     * Sends a message to the agent (using the default session "default").
     *
     * @param message 用户消息 / the user message
     * @return Agent 回复 / the agent reply
     */
    public String chat(String message) {
        return chat("default", message);
    }

    /**
     * 发送一条消息给指定的会话，在治理上下文中执行。
     * <p>
     * Sends a message to the specified session, executing within the governance context.
     *
     * @param sessionId 会话标识 / the session identifier
     * @param message   用户消息 / the user message
     * @return Agent 回复 / the agent reply
     */
    public String chat(String sessionId, String message) {
        memory.add(sessionId, "user", message);
        String reply = harness.execute(sessionId, message,
                () -> orchestrator.orchestrate(sessionId, message));
        memory.add(sessionId, "assistant", reply);
        return reply;
    }

    /**
     * 以流式方式发送一条消息，返回文本块流（逐块输出）。
     * <p>
     * Sends a message to the default session in streaming mode (chunk by chunk).
     *
     * @param message   用户消息 / the user message
     * @param onChunk   每块文本的回调 / callback for each text chunk
     * @param onComplete 流完成回调 / callback when stream completes
     * @param onError   异常回调 / callback on error
     */
    public void chatStream(String message,
                           Consumer<String> onChunk,
                           Runnable onComplete,
                           Consumer<Throwable> onError) {
        chatStream("default", message, onChunk, onComplete, onError);
    }

    /**
     * 以流式方式发送一条消息到指定会话，在治理上下文中执行。
     * <p>
     * Sends a message to the specified session in streaming mode, executing within the governance context.
     * <p>
     * 流程：写入用户消息 → Harness 流式治理 → 编排器逐块输出 → 收集完整回复写入记忆
     *
     * @param sessionId  会话标识 / the session identifier
     * @param message    用户消息 / the user message
     * @param onChunk    每块文本的回调 / callback for each text chunk
     * @param onComplete 流完成回调 / callback when stream completes
     * @param onError    异常回调 / callback on error
     */
    public void chatStream(String sessionId, String message,
                           Consumer<String> onChunk,
                           Runnable onComplete,
                           Consumer<Throwable> onError) {
        memory.add(sessionId, "user", message);
        StringBuilder fullReply = new StringBuilder();

        harness.executeStream(sessionId, message,
                () -> {
                    try {
                        return orchestrator.orchestrateStream(sessionId, message);
                    } catch (Exception e) {
                        throw new RuntimeException("Stream orchestration failed", e);
                    }
                },
                chunk -> {
                    fullReply.append(chunk);
                    onChunk.accept(chunk);
                },
                () -> {
                    String reply = fullReply.toString();
                    if (!reply.isEmpty()) {
                        memory.add(sessionId, "assistant", reply);
                    }
                    onComplete.run();
                },
                error -> {
                    String partial = fullReply.toString();
                    if (!partial.isEmpty()) {
                        memory.add(sessionId, "assistant", partial + " [interrupted]");
                    }
                    onError.accept(error);
                }
        );
    }

    public Orchestrator getOrchestrator() {
        return orchestrator;
    }

    public AgentHarness getHarness() {
        return harness;
    }

    public MemoryProtocol getMemory() {
        return memory;
    }
}
