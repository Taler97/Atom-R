package org.atom.demo;

import java.util.List;
import java.util.Map;

import org.atom.api.protocol.Message;
import org.atom.api.protocol.Orchestrator;
import org.atom.api.protocol.ToolDescriptor;
import org.atom.api.protocol.ToolDiscoveryProtocol;
import org.atom.api.spi.MemoryProvider;
import org.atom.core.agent.AtomAgent;
import org.atom.core.harness.AgentHarness;
import org.atom.core.memory.InMemoryMapMemoryProvider;
import org.atom.core.memory.SlidingWindowMemoryProtocol;
import org.atom.core.pipeline.Pipeline;
import org.atom.demo.interceptor.AuditInterceptor;
import org.atom.demo.tool.WeatherService;
import org.atom.core.tx.UnitOfWorkManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Atom 治理验证测试——验证工具调用是否经过治理链路。
 * <p>
 * 核心验证点：
 * 1. 治理事件桩：preHandle → 工具执行 → postHandle → afterCompletion
 * 2. 事务管理：成功提交，失败自动回滚
 * 3. 会话隔离：不同 sessionId 的记忆互不干扰
 * 4. 完整端到端链路：治理 → 编排 → 工具 → 记忆
 * <p>
 * 不需要 LLM API Key，编排器内部直接模拟工具调用。
 */
class AtomGovernanceTest {

    private AuditInterceptor audit;
    private Pipeline pipeline;
    private InMemoryMapMemoryProvider stateMemory;
    private SlidingWindowMemoryProtocol sessionMemory;
    private AgentHarness harness;
    private WeatherService weatherService;
    private ToolDiscoveryProtocol toolDiscovery;

    @BeforeEach
    void setUp() {
        // 治理层
        audit = new AuditInterceptor();
        pipeline = new Pipeline();
        pipeline.addInterceptor(audit);

        // 状态记忆（事务保护）
        stateMemory = new InMemoryMapMemoryProvider("demo-state");

        // 会话记忆（滑动窗口，sessionId 隔离）
        sessionMemory = new SlidingWindowMemoryProtocol(10);

        // 工具发现协议
        weatherService = new WeatherService();
        toolDiscovery = new ToolDiscoveryProtocol() {
            @Override
            public List<ToolDescriptor> discoverTools() {
                return List.of(new ToolDescriptor("getWeather", "Get weather for a city", Map.of()));
            }

            @Override
            public String executeTool(String name, Map<String, Object> args) {
                String city = args != null ? String.valueOf(args.get("city")) : "Unknown";
                return weatherService.getWeather(city);
            }

            @Override
            public String getName() {
                return "demo-tools";
            }
        };

        harness = new AgentHarness(sessionMemory, pipeline, null,
                List.of(stateMemory));
    }

    @AfterEach
    void tearDown() {
        UnitOfWorkManager.clear();
    }

    // ============================================================
    // 测试 1：治理链路验证——preHandle → 工具 → postHandle → afterCompletion
    // ============================================================

    @Test
    void governanceChain_executesInOrder() {
        String result = harness.execute("s1", "Beijing weather", () -> {
            return "Weather: " + toolDiscovery.executeTool("getWeather", Map.of("city", "Beijing"));
        });

        // 工具结果正确
        assertThat(result).isEqualTo("Weather: Beijing: 25°C, Sunny");

        // 三个治理事件按顺序执行
        assertThat(audit.getEvents())
                .as("Governance: preHandle → postHandle → afterCompletion")
                .hasSize(3);
        assertThat(audit.getEvents().get(0)).contains("[PRE_HANDLE]");
        assertThat(audit.getEvents().get(1)).contains("[POST_HANDLE]");
        assertThat(audit.getEvents().get(2)).contains("[AFTER_COMPLETION]");
    }

    // ============================================================
    // 测试 2：事务提交——状态变更持久化
    // ============================================================

    @Test
    void transaction_commitsStateChanges() {
        harness.execute("s2", "update", () -> {
            stateMemory.getState().put("counter", 42);
            return "ok";
        });

        assertThat(stateMemory.getState())
                .containsEntry("counter", 42);
    }

    // ============================================================
    // 测试 3：事务回滚——状态变更自动回滚
    // ============================================================

    @Test
    void transaction_rollsBackOnFailure() {
        stateMemory.getState().put("initial", "value");

        harness.execute("s3", "crash", () -> {
            stateMemory.getState().put("dirty", "should_not_exist");
            throw new RuntimeException("simulated crash");
        });

        assertThat(stateMemory.getState())
                .as("Dirty writes should roll back on failure")
                .containsEntry("initial", "value")
                .doesNotContainKey("dirty");
    }

    // ============================================================
    // 测试 4：会话隔离——不同 sessionId 记忆互不干扰
    // ============================================================

    @Test
    void sessionMemory_isIsolatedBySessionId() {
        // 构建完整 AtomAgent
        Orchestrator echoOrchestrator = (sid, input) -> "Echo: " + input;
        AtomAgent agent = new AtomAgent(echoOrchestrator, harness, sessionMemory);

        agent.chat("session-A", "Hello A");
        agent.chat("session-B", "Hello B");
        agent.chat("session-A", "How are you?");

        assertThat(sessionMemory.getHistory("session-A"))
                .as("Session A should have 4 messages")
                .hasSize(4);
        assertThat(sessionMemory.getHistory("session-B"))
                .as("Session B should have 2 messages")
                .hasSize(2);
        assertThat(sessionMemory.getHistory("session-A").get(0).getContent())
                .isEqualTo("Hello A");
        assertThat(sessionMemory.getHistory("session-B").get(0).getContent())
                .isEqualTo("Hello B");
    }

    // ============================================================
    // 测试 5：完整端到端链路——治理 + 编排 + 工具 + 记忆
    // ============================================================

    @Test
    void fullGovernanceChain_endToEnd() {
        audit.clear();

        // 编排器内部调用工具
        Orchestrator weatherOrchestrator = (sid, input) -> {
            String result = toolDiscovery.executeTool("getWeather", Map.of("city", "Shanghai"));
            return "Weather result: " + result;
        };

        AtomAgent agent = new AtomAgent(weatherOrchestrator, harness, sessionMemory);
        String reply = agent.chat("e2e", "上海的天气？");

        // 治理链路完整
        assertThat(audit.getEvents()).hasSize(3);
        assertThat(audit.getEvents().get(0)).contains("[PRE_HANDLE]");

        // 工具结果正确
        assertThat(reply).contains("Shanghai: 28°C, Cloudy");

        // 会话记忆正常
        List<Message> history = sessionMemory.getHistory("e2e");
        assertThat(history).hasSize(2);
        assertThat(history.get(0).getContent()).isEqualTo("上海的天气？");
        assertThat(history.get(1).getContent()).contains("Weather result:");

        // 活跃事务归零
        assertThat(harness.getActiveTransactionCount()).isZero();
    }

    // ============================================================
    // 测试 6：配置驱动的 Pipeline 自动装配
    // ============================================================

    @Test
    void pipeline_acceptsCustomInterceptor() {
        Pipeline customPipeline = new Pipeline();
        AuditInterceptor customAudit = new AuditInterceptor();
        customPipeline.addInterceptor(customAudit);

        AgentHarness customHarness = new AgentHarness(sessionMemory, customPipeline, null,
                List.of(stateMemory));

        customHarness.execute("sc", "test", () -> "ok");

        assertThat(customAudit.getEvents()).hasSize(3);
    }
}
