package org.atom.api.protocol;

import java.util.stream.Stream;

/**
 * 编排器 SPI 接口，抽象 AI 框架的编排能力（LLM 调用 + tool calling 循环）。
 * <p>
 * Orchestrator SPI interface abstracting the orchestration capability of AI frameworks
 * (LLM invocation + tool calling loop).
 * <p>
 * Atom 只定义此接口，不提供具体实现。每个 AI 框架（Spring AI、LangChain4j 等）
 * 通过实现此接口接入 Atom 的治理层。
 * <p>
 * Atom only defines this interface and does not provide concrete implementations.
 * Each AI framework (Spring AI, LangChain4j, etc.) integrates with Atom's governance layer
 * by implementing this interface.
 * <p>
 * 编排器只负责调用 LLM 和工具循环，不负责：
 * <ul>
 *   <li>记忆读写（由 {@code MemoryProtocol} 管理）</li>
 *   <li>治理逻辑（由 {@code AgentHarness} 管理）</li>
 * </ul>
 * <p>
 * The orchestrator is only responsible for LLM invocation and tool calling loop, NOT:
 * <ul>
 *   <li>Memory read/write (managed by {@code MemoryProtocol})</li>
 *   <li>Governance logic (managed by {@code AgentHarness})</li>
 * </ul>
 */
public interface Orchestrator {

    /**
     * 执行一次编排调用。
     * <p>
     * Executes an orchestration call.
     * <p>
     * 实现者在此方法内执行 AI 框架的编排逻辑（如 Spring AI 的 ChatClient 调用 + tool calling 循环）。
     * 治理逻辑（Pipeline 拦截 + 事务管理）由 {@code AgentHarness} 在调用此方法前后施加。
     * <p>
     * Implementers execute the AI framework's orchestration logic (e.g., Spring AI ChatClient call +
     * tool calling loop) within this method. Governance logic (Pipeline interception + transaction
     * management) is applied by {@code AgentHarness} before and after this method.
     *
     * @param sessionId 会话标识，可用于多会话隔离 / the session identifier, can be used for multi-session isolation
     * @param userInput 用户输入 / the user input
     * @return LLM 的回复文本 / the LLM reply text
     * @throws Exception 执行失败时抛出 / if execution fails
     */
    String orchestrate(String sessionId, String userInput) throws Exception;

    /**
     * 执行一次流式编排调用，返回文本流（逐块输出）。
     * <p>
     * Executes a streaming orchestration call, returning a text stream (chunk by chunk).
     * <p>
     * 默认实现调用 {@link #orchestrate} 后包装成单元素流，子类可重写以支持真正的流式输出。
     * <p>
     * Default implementation delegates to {@link #orchestrate} and wraps as a single-element stream.
     * Subclasses may override for true streaming output.
     *
     * @param sessionId 会话标识 / the session identifier
     * @param userInput 用户输入 / the user input
     * @return LLM 回复文本的块流 / a stream of LLM reply text chunks
     * @throws Exception 执行失败时抛出 / if execution fails
     */
    default Stream<String> orchestrateStream(String sessionId, String userInput) throws Exception {
        return Stream.of(orchestrate(sessionId, userInput));
    }
}
