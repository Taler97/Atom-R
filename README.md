# Atom

**A lightweight governance container for Java AI Agent modules.**

Atom focuses on **runtime governance** — transactional state management, security sandboxing, quota enforcement, and module isolation — not on LLM orchestration. Orchestration is delegated to AI frameworks like Spring AI / LangChain4j, while Atom wraps governance around their execution.

[中文文档](README.zh-CN.md) | [Architecture](ARCHITECTURE_IMPLEMENTATION.md)

---

## What It Does

| Problem | Atom's Solution |
|---------|----------------|
| Agent state hard to recover on failure | `UnitOfWork` — two-phase rollback (ChangeLog reverse → snapshot fallback) |
| No cross-cutting concerns (logging, quota, security) | `Pipeline` — responsibility-chain interceptor mechanism |
| State mutations need tracking | `ProxyFactory` — auto-proxies Map/List/POJO, non-invasive change recording |
| Dangerous agent behavior (e.g. `System.exit()`) | `BehaviorSandbox` + `PolicyEnforcer` |
| Agent call frequency control | `TokenBucket` — CAS lock-free rate limiting |
| No runtime observability | `GovernanceMetrics` SPI + Micrometer + Actuator health |

## What It Does NOT Do

- **Not** an LLM SDK — no OpenAI/Claude API wrappers
- **Not** a workflow engine — no DAG or Chain orchestration
- **Not** a vector database — no semantic search
- **Not** an Agent framework — orchestration delegated to Spring AI / LangChain4j

## Architecture

### Modules

```
atom-parent (v0.1.0-SNAPSHOT, JDK 21+)
├── atom-api                   ← Contract layer (zero external dependencies)
│   ├── protocol               Orchestrator, ToolDiscoveryProtocol, MemoryProtocol, ...
│   ├── spi                    MemoryProvider, GovernanceMetrics, SkillRoutine, ...
│   └── exception              8 exception types
│
├── atom-core                  ← Core governance engine (zero AI framework deps)
│   ├── agent                  AtomAgent (framework-agnostic agent entry)
│   ├── harness                AgentHarness (governance entry + metrics)
│   ├── pipeline               Pipeline + 5 built-in interceptors
│   ├── tx                     UnitOfWork + UnitOfWorkManager
│   ├── proxy                  ProxyFactory + change tracking
│   ├── sandbox                BehaviorSandbox + PolicyEnforcer
│   ├── quota                  TokenBucket + InMemoryQuotaStore
│   ├── isolation              IsolatedClassLoader
│   ├── memory                 SlidingWindowMemoryProtocol, InMemoryMapMemoryProvider
│   └── metrics                NoopGovernanceMetrics
│
├── atom-agent-springai        ← Spring AI adapter layer (all deps optional)
│   ├── protocol               SpringAIOrchestrator, McpToolDiscoveryProtocol
│   ├── boot                   AtomAgentSpringAutoConfiguration
│   └── config                 AtomAgentProperties
│
├── atom-langchain4j           ← LangChain4j adapter layer
│   └── LangChain4jOrchestrator
│
└── atom-spring-boot-starter   ← Spring Boot auto-configuration
    ├── autoconfigure          AtomAutoConfiguration (9 beans: ModuleRegistry, DI, Pipeline, interceptors, metrics, health)
    ├── metrics                MicrometerGovernanceMetrics
    └── health                 AtomHealthIndicator
```

### Design Principles

1. **Governance, not orchestration** — Atom wraps governance around AI framework execution
2. **Contract-first, SPI-driven** — Implement standard interfaces, no base class
3. **Pluggable AI framework** — Orchestrator SPI makes AtomAgent framework-agnostic
4. **Two-phase transactional rollback** — Incremental reverse first, snapshot fallback second
5. **Observable governance** — GovernanceMetrics SPI + Micrometer + Actuator

---

## Five-Minute Demo Setup

### Prerequisites

- JDK 21+
- Maven 3.9+
- A DeepSeek / OpenAI API Key (for Spring AI or LangChain4j paths)

---

### 👉 Path A: Using Spring AI (Full Demo)

SSE streaming + governance + chat UI.

**1. Create project**

`pom.xml`:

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
        <!-- Atom governance + Spring AI adapter -->
        <dependency>
            <groupId>org.atom</groupId>
            <artifactId>atom-spring-boot-starter</artifactId>
            <version>${atom.version}</version>
        </dependency>
        <!-- Spring AI (LLM invoker) -->
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-openai-spring-boot-starter</artifactId>
        </dependency>
        <!-- cglib (required by atom-core transaction proxy) -->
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

**2. application.yaml**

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

**3. Application + Controller**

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

    // SSE streaming endpoint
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

**4. Run**

```bash
set JAVA_HOME=D:\java21
set DEEPSEEK_API_KEY=sk-your-key-here
mvn spring-boot:run
```

Open `http://localhost:8080` — the governance pipeline bar is visible in real-time.

---

### 👉 Path B: Using LangChain4j

Same governance, different orchestrator.

```xml
<dependencies>
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-spring-boot-starter</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-langchain4j</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>
</dependencies>
```

```java
ChatLanguageModel model = OpenAiChatModel.builder()
        .apiKey(System.getenv("DEEPSEEK_API_KEY"))
        .baseUrl("https://api.deepseek.com")
        .modelName("deepseek-chat")
        .build();

LangChain4jOrchestrator orchestrator = new LangChain4jOrchestrator(model);

// Governance
SlidingWindowMemoryProtocol memory = new SlidingWindowMemoryProtocol(10);
AgentHarness harness = new AgentHarness(memory, pipeline, null, List.of(stateMemory));

AtomAgent agent = new AtomAgent(orchestrator, harness, memory);
String reply = agent.chat("What's the weather in Beijing?");
```

The `atom-langchain4j` module is just ~80 lines of Orchestrator SPI. All governance logic is reused from `atom-core`.

---

### 👉 Path C: Atom Core Only (No AI Framework)

Governance only — Pipeline, transactions, sandbox, without any LLM dependency.

```xml
<dependencies>
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-core</artifactId>
        <version>0.1.0-SNAPSHOT</version>
    </dependency>
    <dependency>
        <groupId>cglib</groupId>
        <artifactId>cglib</artifactId>
        <version>3.3.0</version>
    </dependency>
</dependencies>
```

```java
// Pure governance chain, no AI orchestration
SlidingWindowMemoryProtocol memory = new SlidingWindowMemoryProtocol(10);
Pipeline pipeline = new Pipeline();
pipeline.addInterceptor(new LoggingInterceptor());

InMemoryMapMemoryProvider stateMemory = new InMemoryMapMemoryProvider("my-state");
AgentHarness harness = new AgentHarness(memory, pipeline, null, List.of(stateMemory));

// Custom orchestration (no LLM)
Orchestrator echoOrchestrator = (sessionId, input) -> "Echo: " + input;

AtomAgent agent = new AtomAgent(echoOrchestrator, harness, memory);
String reply = agent.chat("Hello Atom"); // "Echo: Hello Atom"
```

Full governance chain: `preHandle → unitOfWork.begin → echo → unitOfWork.commit → postHandle`

---

## How Governance Works

```
AtomAgent.chat(userInput)
  └── AgentHarness.execute(sessionId, userInput, orchestration)
        ├── Pipeline.preHandle()          ← quota / sandbox / logging
        ├── UnitOfWork.begin()            ← transaction start (snapshot + proxy)
        │
        ├── orchestrator.orchestrate()    ← Orchestrator SPI (framework-agnostic)
        │     └── SpringAIOrchestrator    ← or LangChain4jOrchestrator
        │
        ├── UnitOfWork.commit()           ← transaction commit
        ├── Pipeline.postHandle()         ← post-processing
        └── Pipeline.afterCompletion()    ← cleanup (always)
```

On failure, `UnitOfWork.rollback()` triggers automatically:
1. **Phase 1**: `ChangeLog.reverseApply()` — incremental reverse (efficient)
2. **Phase 2**: `snapshot → revertChanges()` — full snapshot overwrite (fallback)

## Optional Dependencies

| Capability | Dependency | Required? |
|------------|-----------|-----------|
| POJO proxy tracking | cglib:3.3.0 | Only for POJO state; Map/List don't need it |
| Spring Boot integration | spring-boot-autoconfigure:3.3.5 | Required when using atom-spring-boot-starter |
| Spring AI integration | spring-ai-bom:1.0.0-M6 | Only atom-agent-springai needs it |
| LangChain4j integration | langchain4j | Only atom-langchain4j needs it |
| MCP tool discovery | spring-ai-mcp-client-spring-boot-starter | Optional, for MCP tools |
| Metrics collection | micrometer-core | Optional, with Actuator |
| Health checks | spring-boot-starter-actuator | Optional, for /health endpoint |

## Build

```bash
cd atom-parent
set JAVA_HOME=D:\java21
mvn clean install -DskipTests
mvn test -pl atom-core   # run governance tests
mvn test -pl demo         # run demo tests
```

## License

MIT
