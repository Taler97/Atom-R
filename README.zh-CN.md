# Atom

**面向 Java AI Agent 模块的轻量级治理容器。**

Atom 专注于**运行时治理**——事务性状态管理、安全沙箱、配额限流和模块隔离——而非 LLM 编排。编排委托给 Spring AI / LangChain4j 等 AI 框架，Atom 在其执行前后包裹治理逻辑。

[English](README.md) | [架构文档](ARCHITECTURE_IMPLEMENTATION.md)

---

## 解决什么问题

| 问题 | Atom 的解法 |
|------|------------|
| Agent 状态变更后异常难以恢复 | `UnitOfWork` — 两阶段回滚引擎（ChangeLog 逆向 → 快照兜底） |
| 技能执行缺乏日志、配额、安全等横切能力 | `Pipeline` — 责任链拦截器机制 |
| 状态修改需要被追踪和持久化 | `ProxyFactory` — 自动代理 Map/List/POJO，无侵入变更记录 |
| 需要限制 Agent 的危险行为（如 `System.exit()`） | `BehaviorSandbox` + `PolicyEnforcer` — 多层安全 |
| 需要控制 Agent 调用频率和资源消耗 | `TokenBucket` — CAS 无锁令牌桶限流 |
| 治理状态运行时不可观测 | `GovernanceMetrics` SPI + Micrometer + Actuator 健康检查 |

## 不做什么

- **不是** LLM SDK — 不封装 OpenAI/Claude API
- **不是** 工作流引擎 — 不编排 DAG 或 Chain
- **不是** 向量数据库 — 不提供语义搜索
- **不是** Agent 框架 — 编排委托给 Spring AI / LangChain4j

## 架构

```
┌─────────────────────────────────────────────────────────────┐
│                   用户应用 (Spring Boot)                       │
├─────────────────────────────────────────────────────────────┤
│                  Spring AI / LangChain4j（编排层）              │
│              LLM 调用 → tool calling → 记忆管理                │
│                         ↓ 通过 SPI 委派                        │
├─────────────────────────────────────────────────────────────┤
│     atom-agent-springai（Spring AI 适配层，依赖全部 optional） │
│   SpringAIOrchestrator    ← 实现 Orchestrator SPI             │
│   McpToolDiscoveryProtocol ← ToolCallback 适配器               │
│   AtomAgentSpringAutoConfiguration ← Spring Boot 自动装配      │
├─────────────────────────────────────────────────────────────┤
│     atom-langchain4j（LangChain4j 适配层）                    │
│   LangChain4jOrchestrator ← 实现 Orchestrator SPI             │
├─────────────────────────────────────────────────────────────┤
│     atom-core（治理引擎，零 AI 框架依赖）                       │
│   AgentHarness / AtomAgent / Pipeline / UnitOfWork            │
│   BehaviorSandbox / TokenBucket / GovernanceMetrics (SPI)     │
│   SlidingWindowMemoryProtocol / InMemoryMapMemoryProvider     │
├─────────────────────────────────────────────────────────────┤
│     atom-spring-boot-starter（自动装配 + 可观测性）             │
│   MicrometerGovernanceMetrics + AtomHealthIndicator           │
├─────────────────────────────────────────────────────────────┤
│     atom-api（契约层，零外部依赖）                             │
│   SPI: Orchestrator / ToolDiscoveryProtocol / MemoryProtocol  │
│        MemoryProvider / GovernanceMetrics                     │
└─────────────────────────────────────────────────────────────┘
```

### 模块结构

```
atom-parent (v0.1.0-SNAPSHOT, JDK 21+)
├── atom-api                   ← 契约层（零外部依赖）
│   ├── protocol               Orchestrator, ToolDiscoveryProtocol, MemoryProtocol, ...
│   ├── spi                    MemoryProvider, GovernanceMetrics, SkillRoutine, ...
│   ├── annotation             @AgentModule, @Inject, @Named, @Scope
│   └── exception              8 种异常类型
│
├── atom-core                  ← 核心治理引擎（零 AI 框架依赖）
│   ├── agent                  AtomAgent（框架无关 Agent 入口）
│   ├── harness                AgentHarness（治理入口 + 指标埋点）
│   ├── pipeline               Pipeline + 5 个内置拦截器
│   ├── tx                     UnitOfWork + UnitOfWorkManager
│   ├── proxy                  ProxyFactory + 变更追踪
│   ├── sandbox                BehaviorSandbox + PolicyEnforcer
│   ├── quota                  TokenBucket + InMemoryQuotaStore
│   ├── isolation              IsolatedClassLoader
│   ├── memory                 SlidingWindowMemoryProtocol, InMemoryMapMemoryProvider
│   └── metrics                NoopGovernanceMetrics
│
├── atom-agent-springai        ← Spring AI 适配层（依赖全部 optional）
│   ├── protocol               SpringAIOrchestrator, McpToolDiscoveryProtocol
│   ├── boot                   AtomAgentSpringAutoConfiguration
│   └── config                 AtomAgentProperties
│
├── atom-langchain4j           ← LangChain4j 适配层
│   └── LangChain4jOrchestrator
│
└── atom-spring-boot-starter   ← Spring Boot 自动装配
    ├── autoconfigure          AtomAutoConfiguration（9 个 Bean：ModuleRegistry、DI、Pipeline、拦截器、指标、健康检查）
    ├── metrics                MicrometerGovernanceMetrics
    └── health                 AtomHealthIndicator
```

### 设计原则

1. **治理而非编排** — Atom 在 AI 框架执行前后包裹治理，不与框架的编排循环竞争
2. **契约优先，SPI 驱动** — 实现标准接口即可被容器管理，无需继承框架基类
3. **可插拔 AI 框架** — Orchestrator SPI 使 AtomAgent 框架无关；每个框架只需薄适配层
4. **两阶段事务回滚** — 先增量逆向操作（高效），失败后降级全量快照覆盖（兜底）
5. **可观测治理** — GovernanceMetrics SPI 暴露事务/配额/调用指标

---

## 五分钟搭建 Demo

### 环境要求

- JDK 21+
- Maven 3.9+
- 一个 DeepSeek / OpenAI API Key（使用 Spring AI 或 LangChain4j 时需要）

---

### 👉 路径 A：使用 Spring AI（完整 demo）

全程 SS 流式输出 + 治理 + 前端聊天界面。

**1. 新建项目**

创建空 Maven 项目，`pom.xml` 写入：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0
         http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.3.5</version>
        <relativePath/>
    </parent>

    <groupId>org.atom</groupId>
    <artifactId>atom-demo</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <name>Atom Demo</name>

    <properties>
        <java.version>21</java.version>
        <spring-ai.version>1.0.0-M6</spring-ai.version>
        <atom.version>0.1.0-SNAPSHOT</atom.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.ai</groupId>
                <artifactId>spring-ai-bom</artifactId>
                <version>${spring-ai.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <!-- Atom 治理 + Spring AI 适配 -->
        <dependency>
            <groupId>org.atom</groupId>
            <artifactId>atom-spring-boot-starter</artifactId>
            <version>${atom.version}</version>
        </dependency>
        <!-- Spring AI (LLM 调用器) -->
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-openai-spring-boot-starter</artifactId>
        </dependency>
        <!-- cglib（atom-core 事务代理需要） -->
        <dependency>
            <groupId>cglib</groupId>
            <artifactId>cglib</artifactId>
            <version>3.3.0</version>
        </dependency>
    </dependencies>

    <repositories>
        <repository>
            <id>spring-milestones</id>
            <url>https://repo.spring.io/milestone</url>
        </repository>
    </repositories>
</project>
```

**2. 配置 application.yaml**

```yaml
spring:
  ai:
    openai:
      api-key: ${DEEPSEEK_API_KEY}
      base-url: https://api.deepseek.com
      chat:
        options:
          model: deepseek-chat

atom:
  agent:
    enabled: true
    memory:
      window-size: 10
    tx:
      enabled: true
    pipeline:
      logging: true
```

**3. 写启动类 + 控制器**

```java
// AtomDemoApplication.java
@SpringBootApplication
public class AtomDemoApplication {
    public static void main(String[] args) {
        SpringApplication.run(AtomDemoApplication.class, args);
    }
}

// ChatController.java
@RestController
public class ChatController {

    private final AtomAgent agent;

    public ChatController(AtomAgent agent) {
        this.agent = agent;
    }

    @PostMapping("/chat")
    public String chat(@RequestBody String message) {
        return agent.chat(message);
    }

    // 流式 SSE 端点
    @GetMapping(path = "/chat/stream", produces = "text/event-stream")
    public SseEmitter chatStream(@RequestParam("q") String query,
                                  @RequestParam(value = "session", defaultValue = "default") String session) {
        SseEmitter emitter = new SseEmitter(300_000L);
        Executors.newCachedThreadPool().execute(() -> {
            agent.chatStream(session, query,
                chunk -> { try { emitter.send(SseEmitter.event().name("chunk").data(chunk)); } catch (Exception e) {} },
                () -> { try { emitter.send(SseEmitter.event().name("done").data("[DONE]")); emitter.complete(); } catch (Exception e) {} },
                error -> { try { emitter.completeWithError(error); } catch (Exception e) {} }
            );
        });
        return emitter;
    }
}
```

**4. 启动**

```bash
set DEEPSEEK_API_KEY=sk-your-key-here
mvn spring-boot:run
```

打开 `http://localhost:8080` 即可对话，治理流水线实时可见。

---

### 👉 路径 B：使用 LangChain4j

推理和治理仍然完整，只换编排器实现。

```xml
<dependencies>
    <!-- Atom 核心治理 -->
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-spring-boot-starter</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>
    <!-- LangChain4j 适配 -->
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-langchain4j</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>
</dependencies>
```

```java
// 构建 LangChain4j 编排器
ChatLanguageModel model = OpenAiChatModel.builder()
        .apiKey(System.getenv("DEEPSEEK_API_KEY"))
        .baseUrl("https://api.deepseek.com")
        .modelName("deepseek-chat")
        .build();

LangChain4jOrchestrator orchestrator = new LangChain4jOrchestrator(model);

// 治理记忆：滑动窗口
SlidingWindowMemoryProtocol memory = new SlidingWindowMemoryProtocol(10);

// 治理引擎：Pipeline + 事务
AgentHarness harness = new AgentHarness(memory, pipeline, null, List.of(stateMemory));

// 统一入口
AtomAgent agent = new AtomAgent(orchestrator, harness, memory);
String reply = agent.chat("北京的天气怎么样？");
```

`atom-langchain4j` 模块只需实现 ~80 行的 Orchestrator SPI，治理逻辑完全复用 `atom-core`。

---

### 👉 路径 C：只用 Atom 核心（无 AI 框架）

不依赖任何 AI 框架，仅使用 Atom 的治理能力（Pipeline、事务、配额、沙箱）。

```xml
<dependencies>
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-core</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>
</dependencies>
```

```java
// 纯治理链路，无 AI 编排
SlidingWindowMemoryProtocol memory = new SlidingWindowMemoryProtocol(10);
Pipeline pipeline = new Pipeline();
pipeline.addInterceptor(new LoggingInterceptor());

// 状态记忆提供者
InMemoryMapMemoryProvider stateMemory = new InMemoryMapMemoryProvider("my-state");

AgentHarness harness = new AgentHarness(memory, pipeline, null, List.of(stateMemory));

// 自定义编排逻辑（无 LLM）
Orchestrator echoOrchestrator = (sessionId, input) -> "Echo: " + input;

AtomAgent agent = new AtomAgent(echoOrchestrator, harness, memory);
String reply = agent.chat("Hello Atom"); // "Echo: Hello Atom"
```

治理链路完整：`preHandle → unitOfWork.begin → echo → unitOfWork.commit → postHandle`

---

## 治理如何工作

```
AtomAgent.chat(userInput)
  └── AgentHarness.execute(sessionId, userInput, orchestration)
        ├── Pipeline.preHandle()          ← 配额 / 沙箱 / 日志
        ├── UnitOfWork.begin()            ← 事务开始（快照 + 代理）
        │
        ├── orchestrator.orchestrate()    ← Orchestrator SPI（框架无关）
        │     └── SpringAIOrchestrator    ← 或 LangChain4jOrchestrator
        │
        ├── UnitOfWork.commit()           ← 事务提交
        ├── Pipeline.postHandle()         ← 后置处理
        └── Pipeline.afterCompletion()    ← 清理（总是执行）
```

失败时 `UnitOfWork.rollback()` 自动触发：
1. **阶段一**：`ChangeLog.reverseApply()` — 增量逆向操作（高效）
2. **阶段二**：`snapshot → revertChanges()` — 全量快照覆盖（兜底）

## 可选依赖

| 能力 | 依赖 | 是否必需 |
|------|------|---------|
| POJO 代理追踪 | cglib:3.3.0 | 仅 POJO 状态追踪需要；Map/List 无需 |
| Spring Boot 集成 | spring-boot-autoconfigure:3.3.5 | 使用 atom-spring-boot-starter 时必需 |
| Spring AI 集成 | spring-ai-bom:1.0.0-M6 | 仅 atom-agent-springai 需要 |
| LangChain4j 集成 | langchain4j | 仅 atom-langchain4j 需要 |
| MCP 工具发现 | spring-ai-mcp-client-spring-boot-starter | 可选，MCP 工具需要 |
| 指标采集 | micrometer-core | 可选，搭配 Actuator |
| 健康检查 | spring-boot-starter-actuator | 可选，/health 集成 |

## 构建

```bash
cd atom-parent
# 设置 JDK 21（Atom 使用 JDK 21 编译）
set JAVA_HOME=D:\java21

# 安装所有模块
mvn clean install -DskipTests

# 运行治理测试
mvn test -pl atom-core

# 运行 demo 测试
mvn test -pl demo
```

## 许可证

MIT
