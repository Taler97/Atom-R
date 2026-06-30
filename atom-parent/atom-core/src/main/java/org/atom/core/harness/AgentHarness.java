package org.atom.core.harness;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.atom.api.context.SkillContext;
import org.atom.api.protocol.MemoryProtocol;
import org.atom.api.spi.GovernanceMetrics;
import org.atom.api.spi.MemoryProvider;
import org.atom.core.metrics.NoopGovernanceMetrics;
import org.atom.core.pipeline.Pipeline;
import org.atom.core.tx.UnitOfWorkManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Agent Harness —— 治理入口，为外部 AI 框架（Spring AI、LangChain4j 等）提供统一的治理拦截层。
 * <p>
 * Agent Harness — the governance entry point, providing a unified governance interception layer
 * for external AI frameworks (Spring AI, LangChain4j, etc.).
 * <p>
 * Harness 不负责 Agent 编排（ReAct 循环、tool calling 等），编排由外部 AI 框架驱动。
 * Harness 只在 Agent 执行前后施加治理：Pipeline 拦截（配额/沙箱/日志）+ UnitOfWork 事务管理。
 * <p>
 * The Harness does not handle agent orchestration (ReAct loop, tool calling, etc.);
 * orchestration is driven by external AI frameworks.
 * The Harness only applies governance before and after agent execution:
 * Pipeline interception (quota/sandbox/logging) + UnitOfWork transaction management.
 * <p>
 * <h3>治理指标</h3>
 * Harness 通过 {@link GovernanceMetrics} SPI 采集以下指标：
 * <ul>
 *   <li>{@code atom.agent.calls} (Counter) — Agent 调用总次数</li>
 *   <li>{@code atom.agent.failures} (Counter) — Agent 调用失败次数</li>
 *   <li>{@code atom.tx.active} (Gauge) — 活跃事务数（当前正在执行的事务）</li>
 *   <li>{@code atom.tx.committed} (Counter) — 累计提交事务数</li>
 *   <li>{@code atom.tx.rolled_back} (Counter) — 累计回滚事务数</li>
 *   <li>{@code atom.tx.duration} (Timer) — 事务执行耗时（纳秒）</li>
 * </ul>
 * <p>
 * <h3>使用方式</h3>
 * <pre>{@code
 * // 外部框架在调用 LLM 前，通过 Harness 开启治理上下文
 * harness.execute(sessionId, userInput, () -> {
 *     // 这里执行 AI 框架的编排逻辑（如 Spring AI ChatClient.call()）
 *     return chatClient.prompt().user(userInput).call().content();
 * });
 * }</pre>
 */
public class AgentHarness {

    private static final Logger log = LoggerFactory.getLogger(AgentHarness.class);

    /**
     * 以流式方式在治理上下文中执行一次 Agent 调用。
     * <p>
     * Executes a streaming agent invocation within the governance context.
     * <p>
     * 流程：Pipeline 前置检查 → 流式消费（逐块回调）→ Pipeline 后置处理 → afterCompletion
     * <p>
     * Flow: Pipeline preHandle → streaming consumption (chunk by chunk) → Pipeline postHandle → afterCompletion
     * <p>
     * 注意：此方法不开启事务，因为流式消费可能跨越多个线程。如需事务保护，应在调用前处理。
     * <p>
     * Note: This method does NOT begin a transaction, as streaming consumption may span multiple threads.
     * For transactional protection, handle it before calling this method.
     *
     * @param sessionId     会话标识 / the session identifier
     * @param userInput     用户输入 / the user input
     * @param streamSupplier 流式编排逻辑提供者 / the streaming orchestration logic supplier
     * @param onChunk       每块文本的回调 / callback for each text chunk
     * @param onComplete    流完成回调 / callback when stream completes
     * @param onError       异常回调 / callback on error
     */
    public void executeStream(String sessionId, String userInput,
                               Supplier<Stream<String>> streamSupplier,
                               Consumer<String> onChunk,
                               Runnable onComplete,
                               Consumer<Throwable> onError) {
        String agentName = "agent";
        callsCounter.increment();

        try {
            if (!pipeline.preHandle(agentName, userInput, skillContext)) {
                onError.accept(new RuntimeException("Request rejected by pipeline policy."));
                return;
            }

            Stream<String> stream = streamSupplier.get();

            try (stream) {
                stream.forEach(chunk -> {
                    if (chunk != null) {
                        onChunk.accept(chunk);
                    }
                });
            }

            // 流消费完毕（成功）
            pipeline.postHandle(agentName, userInput, null, skillContext);
            onComplete.run();

        } catch (Exception e) {
            failuresCounter.increment();
            log.error("Streaming agent execution failed: {}", e.getMessage(), e);
            pipeline.postHandle(agentName, userInput, null, skillContext);
            onError.accept(e);
        } finally {
            try {
                pipeline.afterCompletion(agentName, userInput, null, null, skillContext);
            } finally {
                UnitOfWorkManager.clear();
            }
        }
    }

    /** 活跃事务计数器，在 Harness 层统计（而非 UnitOfWorkManager 层），避免 ThreadLocal 继承导致的计数污染 */
    private static final AtomicInteger activeTransactions = new AtomicInteger(0);

    private final MemoryProtocol memory;
    private final Pipeline pipeline;
    private final SkillContext skillContext;
    private final List<MemoryProvider<?>> memoryProviders;
    private final GovernanceMetrics metrics;

    /** 指标句柄，在构造时注册一次，避免每次调用重复注册 */
    private final GovernanceMetrics.Counter callsCounter;
    private final GovernanceMetrics.Counter failuresCounter;
    private final GovernanceMetrics.Counter committedCounter;
    private final GovernanceMetrics.Counter rolledBackCounter;
    private final GovernanceMetrics.Timer txDurationTimer;

    /**
     * 创建 AgentHarness 实例，使用默认的 NoopGovernanceMetrics（不采集指标）。
     * <p>
     * Creates an AgentHarness instance with default NoopGovernanceMetrics (no metrics collection).
     *
     * @param memory          对话记忆协议 / the conversation memory protocol
     * @param pipeline        治理拦截器管线 / the governance interceptor pipeline
     * @param skillContext    技能上下文 / the skill context
     * @param memoryProviders 事务性状态提供者列表，用于 UnitOfWork 事务管理 /
     *                        the transactional state provider list for UnitOfWork management
     */
    public AgentHarness(MemoryProtocol memory,
                        Pipeline pipeline,
                        SkillContext skillContext,
                        List<MemoryProvider<?>> memoryProviders) {
        this(memory, pipeline, skillContext, memoryProviders, NoopGovernanceMetrics.instance());
    }

    /**
     * 创建 AgentHarness 实例，指定治理指标采集器。
     * <p>
     * Creates an AgentHarness instance with the specified governance metrics collector.
     *
     * @param memory          对话记忆协议 / the conversation memory protocol
     * @param pipeline        治理拦截器管线 / the governance interceptor pipeline
     * @param skillContext    技能上下文 / the skill context
     * @param memoryProviders 事务性状态提供者列表，用于 UnitOfWork 事务管理 /
     *                        the transactional state provider list for UnitOfWork management
     * @param metrics         治理指标采集器 / the governance metrics collector
     */
    public AgentHarness(MemoryProtocol memory,
                        Pipeline pipeline,
                        SkillContext skillContext,
                        List<MemoryProvider<?>> memoryProviders,
                        GovernanceMetrics metrics) {
        this.memory = memory;
        this.pipeline = pipeline;
        this.skillContext = skillContext;
        this.memoryProviders = memoryProviders != null ? memoryProviders : List.of();
        this.metrics = metrics != null ? metrics : NoopGovernanceMetrics.instance();

        // 注册指标（仅在构造时注册一次）
        this.metrics.gauge("atom.tx.active", activeTransactions::doubleValue);
        this.callsCounter = this.metrics.counter("atom.agent.calls");
        this.failuresCounter = this.metrics.counter("atom.agent.failures");
        this.committedCounter = this.metrics.counter("atom.tx.committed");
        this.rolledBackCounter = this.metrics.counter("atom.tx.rolled_back");
        this.txDurationTimer = this.metrics.timer("atom.tx.duration");
    }

    public Pipeline getPipeline() {
        return pipeline;
    }

    public MemoryProtocol getMemory() {
        return memory;
    }

    /**
     * 获取当前活跃事务数。
     * <p>
     * Returns the current number of active transactions.
     *
     * @return 活跃事务数 / the active transaction count
     */
    public int getActiveTransactionCount() {
        return activeTransactions.get();
    }

    /**
     * 在治理上下文中执行一次 Agent 调用。
     * <p>
     * Executes an agent invocation within the governance context.
     * <p>
     * 流程：Pipeline 前置检查 → （可选）事务开始 → 执行编排逻辑 → 事务提交 → Pipeline 后置处理
     * <p>
     * Flow: Pipeline preHandle → (optional) UnitOfWork begin → orchestration → commit → Pipeline postHandle
     *
     * @param sessionId     会话标识 / the session identifier
     * @param userInput     用户输入 / the user input
     * @param orchestration 编排逻辑（由外部 AI 框架提供）/ the orchestration logic (provided by external AI framework)
     * @return Agent 回复 / the agent reply
     */
    public String execute(String sessionId, String userInput, Orchestration orchestration) {
        String agentName = "agent";
        callsCounter.increment();
        long startTime = System.nanoTime();

        try {
            if (!pipeline.preHandle(agentName, userInput, skillContext)) {
                return "Request rejected by pipeline policy.";
            }

            return executeWithTransaction(sessionId, userInput, agentName, orchestration, startTime);

        } catch (Exception e) {
            failuresCounter.increment();
            log.error("Agent execution failed: {}", e.getMessage(), e);
            return "Agent execution failed: " + e.getMessage();
        } finally {
            try {
                pipeline.afterCompletion(agentName, userInput, null, null, skillContext);
            } finally {
                // 兜底清理：确保任何情况下 ThreadLocal 都被清除，防止线程池复用泄漏
                // Failsafe cleanup: ensure ThreadLocal is always cleared to prevent thread-pool reuse leakage
                UnitOfWorkManager.clear();
            }
        }
    }

    private String executeWithTransaction(String sessionId, String userInput,
                                          String agentName, Orchestration orchestration,
                                          long startTime) throws Exception {
        Map<String, MemoryProvider<?>> memories = buildMemories();
        if (memories.isEmpty()) {
            String result = orchestration.execute();
            pipeline.postHandle(agentName, userInput, result, skillContext);
            txDurationTimer.record(System.nanoTime() - startTime);
            return result;
        }

        // 活跃事务计数 +1（在 Harness 层统计，+1/-1 在同一个 try-finally 中精确配对）
        activeTransactions.incrementAndGet();
        try {
            UnitOfWorkManager.begin(memories);
            try {
                String result = orchestration.execute();
                UnitOfWorkManager.commit();
                committedCounter.increment();
                pipeline.postHandle(agentName, userInput, result, skillContext);
                txDurationTimer.record(System.nanoTime() - startTime);
                return result;
            } catch (Exception e) {
                log.warn("Transaction rolled back due to: {}", e.getMessage());
                UnitOfWorkManager.rollback();
                rolledBackCounter.increment();
                txDurationTimer.record(System.nanoTime() - startTime);
                throw e;
            } finally {
                // 兜底清理：确保 Error 级别异常也能清理 ThreadLocal
                // Failsafe cleanup: ensure ThreadLocal is cleared even on Error-level exceptions
                UnitOfWorkManager.clear();
            }
        } finally {
            // 活跃事务计数 -1（与 +1 精确配对，即使在 Error 级别异常下也会执行）
            activeTransactions.decrementAndGet();
        }
    }

    /**
     * 构建参与事务的 MemoryProvider 映射。
     * <p>
     * Builds the MemoryProvider map participating in transactions.
     *
     * @return MemoryProvider 映射，无提供者时返回空 Map / the provider map, empty if no providers
     */
    private Map<String, MemoryProvider<?>> buildMemories() {
        if (memoryProviders.isEmpty()) {
            return Map.of();
        }
        Map<String, MemoryProvider<?>> map = new LinkedHashMap<>();
        for (int i = 0; i < memoryProviders.size(); i++) {
            map.put("memory-" + i, memoryProviders.get(i));
        }
        return map;
    }

    /**
     * 编排逻辑接口，由外部 AI 框架实现。
     * <p>
     * Orchestration logic interface, implemented by external AI frameworks.
     * <p>
     * 实现者在此接口内执行 AI 框架的编排逻辑（如 Spring AI 的 ChatClient 调用）。
     * Harness 会在执行前后施加治理（Pipeline + UnitOfWork）。
     * <p>
     * Implementers execute the AI framework's orchestration logic (e.g., Spring AI ChatClient call)
     * within this interface. The Harness applies governance (Pipeline + UnitOfWork) before and after.
     */
    @FunctionalInterface
    public interface Orchestration {
        /**
         * 执行编排逻辑。
         * <p>
         * Executes the orchestration logic.
         *
         * @return Agent 的回复文本 / the agent reply text
         * @throws Exception 执行失败时抛出 / if execution fails
         */
        String execute() throws Exception;
    }
}
