# Atom 技术架构文档

## 1. 定位与边界

Atom 是**面向 Java AI Agent 模块的运行时治理容器**。

### 核心定位：治理，而非编排

```
编排层（Spring AI / LangChain4j）  ← LLM 调用、tool calling 循环、记忆管理
    ↓ 通过 Orchestrator SPI 委派执行
治理层（Atom）                      ← 事务、安全、配额、审计、模块隔离、可观测性
    ↓ 施加治理
执行层（ToolCallback / Skill）      ← 实际工具执行、技能执行
```

Atom 不与 AI 框架竞争编排能力，而是在框架执行前后包裹治理逻辑。编排通过 `Orchestrator` SPI 抽象，Atom 只定义接口，具体实现由各 AI 框架的适配层提供。

### 不做的事

- 不封装 LLM API（由 Spring AI / LangChain4j 负责）
- 不编排 ReAct/Chain 循环（由 AI 框架负责）
- 不提供向量搜索
- 不做 Agent 框架

---

## 2. 模块架构

### 2.1 模块依赖关系

```
atom-api (零外部依赖)
    ▲
    │ 依赖
atom-core (治理引擎，零 AI 框架依赖)
    ├── atom-api
    ├── jackson-databind (2.17.2)
    ├── slf4j-api (2.0.16)
    ├── [可选] cglib (3.3.0) — POJO 代理
    └── [test] junit-jupiter / assertj-core
    ▲
    │ 依赖
atom-agent-springai (Spring AI 适配层，所有依赖 optional)
    ├── atom-core
    ├── [可选] spring-ai-openai-spring-boot-starter (1.0.0-M6)
    ├── [可选] spring-ai-mcp-client-spring-boot-starter
    ├── [可选] spring-boot-autoconfigure (3.3.5)
    └── [可选] spring-boot-starter
    ▲
    │ 依赖
atom-langchain4j (LangChain4j 适配层)
    ├── atom-core
    └── langchain4j
    ▲
    │ 依赖
atom-spring-boot-starter (自动装配)
    ├── atom-core
    ├── atom-agent-springai
    ├── [可选] spring-boot-autoconfigure (3.3.5)
    ├── [可选] micrometer-core — 指标采集
    └── [可选] spring-boot-starter-actuator (3.3.5) — 健康检查
```

### 2.2 atom-api — 契约层

零外部依赖，定义所有 SPI 接口和协议契约。

**核心 SPI：**

| 接口 | 职责 |
|------|------|
| `MemoryProvider<T>` | 状态快照与回滚（`snapshot` / `applyChanges` / `revertChanges` / `getState`） |
| `ToolExecutor` | 工具执行入口 |
| `SkillRoutine<I,O>` | 技能执行入口 |
| `QuotaStore` | 配额存储 |
| `GovernanceMetrics` | 治理指标采集（`gauge` / `counter` / `timer`） |

**协议契约：**

| 接口 | 职责 |
|------|------|
| `Orchestrator` | 编排器 — 抽象 AI 框架的 LLM 调用 + tool calling 能力 |
| `ToolDiscoveryProtocol` | 工具发现与执行（框架无关） |
| `MemoryProtocol` | 对话记忆管理 |

### 2.3 atom-core — 治理引擎（零 AI 框架依赖）

所有治理逻辑集中在此，被所有适配层复用。

#### AtomAgent — 统一入口（框架无关）

只依赖 SPI 接口（`Orchestrator`、`MemoryProtocol`）和治理入口（`AgentHarness`），不直接依赖任何 AI 框架类型。

```java
public String chat(String sessionId, String message) {
    memory.add(sessionId, "user", message);          // 写入用户消息
    String reply = harness.execute(sessionId, message,
            () -> orchestrator.orchestrate(sessionId, message));  // 编排器执行
    memory.add(sessionId, "assistant", reply);        // 写入助手回复
    return reply;
}
```

治理由 Harness 施加，编排由 `Orchestrator` SPI 驱动，记忆由 `MemoryProtocol` 管理。

#### AgentHarness — 治理入口

**不是编排器**，而是治理入口。通过 `Orchestration` 函数式接口让外部 AI 框架提供编排逻辑。

```java
public String execute(String sessionId, String userInput, Orchestration orchestration) {
    callsCounter.increment();
    try {
        if (!pipeline.preHandle(...)) return "Request rejected";
        return executeWithTransaction(sessionId, userInput, agentName, orchestration, startTime);
    } catch (Exception e) {
        failuresCounter.increment();
        ...
    } finally {
        pipeline.afterCompletion(...);
        UnitOfWorkManager.clear();
    }
}
```

#### Pipeline — 责任链拦截器

`CopyOnWriteArrayList` 存储，线程安全。

5 个内置拦截器（按顺序）：

| 顺序 | 拦截器 | 职责 |
|------|--------|------|
| 1 | `LoggingInterceptor` | 记录 Skill 名称/入参/耗时/异常 |
| 2 | `QuotaInterceptor` | 调用 `TokenBucket.tryConsume()` 检查配额 |
| 3 | `BehaviorPolicyInterceptor` | 安装 `BehaviorSandbox` 安全沙箱 |
| 4 | `ExceptionConversionInterceptor` | 统一异常转换 |
| 5 | `OpenTelemetryInterceptor` | 创建 OpenTelemetry Span 实现链路追踪 |

#### UnitOfWork — 事务引擎

两阶段回滚的事务管理器，基于 Snapshot + ChangeLog。

状态机（volatile）：

```
IDLE → ACTIVE → COMMITTED → CLOSED
         ↓
    ROLLED_BACK → CLOSED
```

**rollback():**
1. **阶段一**: `changeLog.reverseApply(rawState)` — 增量逆向操作
2. **阶段二**: `provider.revertChanges(snapshot)` — 全量快照覆盖（降级兜底）

#### SlidingWindowMemoryProtocol — 滑动窗口记忆

框架无关的对话记忆实现，按 sessionId 隔离，仅保存最近 N 条消息。

```java
public class SlidingWindowMemoryProtocol implements MemoryProtocol {
    private final int windowSize;
    private final ConcurrentHashMap<String, List<Message>> sessions;
    // ...
}
```

#### 其他组件

- `ProxyFactory` — 无侵入变更追踪（Map/List 用 JDK Proxy，POJO 用 CGLIB）
- `BehaviorSandbox` + `PolicyEnforcer` — 多层安全（System.exit 拦截 + 文件策略）
- `TokenBucket` — CAS 无锁令牌桶限流
- `InMemoryMapMemoryProvider` — 内置状态提供者
- `NoopGovernanceMetrics` — 默认指标采集器（所有方法 no-op）

### 2.4 atom-agent-springai — Spring AI 适配层

薄适配层，所有 Spring AI 依赖设为 `<optional>true</optional>`，不会强制拉入用户项目。

| 类 | 职责 |
|----|------|
| `SpringAIOrchestrator` | 实现 `Orchestrator` SPI，封装 Spring AI ChatClient + tool calling |
| `McpToolDiscoveryProtocol` | `ToolCallback` 适配器，实现 `ToolDiscoveryProtocol` SPI |
| `AtomAgentSpringAutoConfiguration` | Spring Boot 自动装配（ChatClient → SpringAIOrchestrator → AtomAgent） |
| `AtomAgentProperties` | YAML 配置模型（`atom.agent.*`） |

### 2.5 atom-langchain4j — LangChain4j 适配层

| 类 | 职责 |
|----|------|
| `LangChain4jOrchestrator` | 实现 `Orchestrator` SPI，封装 LangChain4j ChatModel + tool calling 循环 |
| `LangChain4jToolDiscoveryProtocol` | `ToolSpecification` 适配器，实现 `ToolDiscoveryProtocol` SPI |

### 2.6 atom-spring-boot-starter — 自动装配 + 可观测性

`AtomAutoConfiguration` 自动注册核心治理 Bean：

| Bean | 条件 | 职责 |
|------|------|------|
| `ModuleRegistry` | 默认 | 模块注册与发现 |
| `DependencyInjector` | 默认 | 基于注解的依赖注入 |
| `Pipeline` | 默认 | 拦截器链编排 |
| `QuotaInterceptor` | `atom.quota.enabled=true` | 配额限流 |
| `BehaviorPolicyInterceptor` | `atom.sandbox.enabled=true` | System.exit 拦截 |
| `OpenTelemetryInterceptor` | `atom.otel.enabled=true` | 链路追踪 |
| `DefaultClassLoaderProvider` | 默认 | 模块类隔离加载 |
| `MicrometerGovernanceMetrics` | Micrometer 在类路径上 | 治理指标采集 |
| `AtomHealthIndicator` | Actuator 在类路径上 | 健康检查 |

---

## 3. 治理执行链路

### 3.1 完整调用链

```
AtomAgent.chat(sessionId, message)
  │
  ├── memory.add(sessionId, "user", message)          ← 记录用户消息
  │
  └── AgentHarness.execute(sessionId, message, () -> orchestrator.orchestrate(...))
        │
        ├── Pipeline.preHandle()                        ← 治理前置
        │     ├── LoggingInterceptor                    ← 记录入参
        │     ├── QuotaInterceptor                      ← 配额检查
        │     ├── BehaviorPolicyInterceptor             ← 沙箱安装
        │     ├── ExceptionConversionInterceptor        ← 异常准备
        │     └── OpenTelemetryInterceptor              ← 创建 OTel Span
        │
        ├── UnitOfWorkManager.begin(memories)           ← 事务开始
        │     ├── provider.snapshot()                   ← 存快照
        │     └── ProxyFactory.wrap(snapshot, cl)       ← 代理替换
        │
        ├── orchestrator.orchestrate(sessionId, input)  ← Orchestrator SPI
        │     └── SpringAIOrchestrator / LangChain4jOrchestrator
        │
        ├── UnitOfWorkManager.commit()                  ← 事务提交
        │     └── changeLog.clear()
        │
        ├── Pipeline.postHandle()                       ← 后置处理
        │
        └── Pipeline.afterCompletion()                  ← 清理（finally）
              └── BehaviorSandbox.close()               ← 卸载沙箱
```

### 3.2 流式调用链

```
AtomAgent.chatStream(sessionId, message, onChunk, onComplete, onError)
  │
  ├── memory.add(sessionId, "user", message)
  │
  └── AgentHarness.executeStream(sessionId, message, streamSupplier, ...)
        ├── Pipeline.preHandle()
        │
        ├── orchestrator.orchestrateStream(sessionId, input)  ← 返回 Stream<String>
        │     └── SpringAIOrchestrator
        │           └── ChatClient.prompt().stream().content()
        │
        ├── stream.forEach(chunk -> onChunk.accept(chunk))    ← 逐块回调
        │
        ├── Pipeline.postHandle()
        └── Pipeline.afterCompletion()
```

### 3.3 失败回滚链路

```
orchestrator.orchestrate() 抛出异常
  │
  ├── UnitOfWorkManager.commit() catch
  │     └── uow.rollback()                              ← 自动补偿
  │           ├── 阶段一: changeLog.reverseApply()       ← 增量逆向
  │           │     └── 失败则降级 ↓
  │           └── 阶段二: provider.revertChanges(snapshot) ← 全量快照
  │
  └── Pipeline.afterCompletion()                        ← 仍然执行
```

---

## 4. 多框架集成模型

### 4.1 集成方式

Atom 通过 `atom-api` 中的框架无关契约实现可插拔集成。

**每个 AI 框架需要实现两个 SPI：**

| 适配职责 | SPI 接口 | 代码量 |
|---------|---------|--------|
| 编排（LLM + tool calling） | `Orchestrator` | ~80 行 |
| 工具发现与执行 | `ToolDiscoveryProtocol` | ~110 行 |

`AtomAgent` 只依赖 SPI 接口，第二个框架接入时零改动。

### 4.2 治理复用

治理逻辑在 `atom-core` 中只写一次，所有适配层复用：

```
atom-core (治理引擎 — 写一次)
  ├── Pipeline + 拦截器          ← 所有适配复用
  ├── UnitOfWork + ProxyFactory  ← 所有适配复用
  ├── SlidingWindowMemoryProtocol ← 所有适配复用
  ├── BehaviorSandbox            ← 所有适配复用
  ├── TokenBucket                ← 所有适配复用
  └── GovernanceMetrics          ← 所有适配复用

atom-agent-springai (Spring AI 适配层 — 薄)
  ├── SpringAIOrchestrator       ← 实现 Orchestrator
  └── McpToolDiscoveryProtocol   ← 实现 ToolDiscoveryProtocol

atom-langchain4j (LangChain4j 适配层 — 薄)
  └── LangChain4jOrchestrator    ← 实现 Orchestrator
```

---

## 5. 并发模型

### 5.1 线程安全策略

| 组件 | 策略 |
|------|------|
| `Pipeline` | `CopyOnWriteArrayList`（读多写少） |
| `UnitOfWork` | `volatile` 状态机 + 单线程绑定 |
| `UnitOfWorkManager` | `ThreadLocal` 绑定当前线程（非 InheritableThreadLocal） |
| `TokenBucket` | `AtomicLong` CAS 自旋 |
| `McpToolDiscoveryProtocol` | `ConcurrentHashMap` 工具名索引 |
| `SlidingWindowMemoryProtocol` | `ConcurrentHashMap` 会话隔离 + `synchronized` 历史列表 |
| `AgentHarness` 活跃事务计数 | `AtomicInteger`（+1/-1 精确配对） |

### 5.2 ThreadLocal 选择

使用普通 `ThreadLocal`（非 `InheritableThreadLocal`）绑定 `UnitOfWork`。

原因：`InheritableThreadLocal` 会让子线程继承父线程的 UoW 引用，可能导致：
- 子线程 `clear()` 关闭父线程 UoW
- 子线程 `rollback()` 回滚父线程事务
- 子线程 `begin()` 因已有 UoW 抛异常

---

## 6. 技术选型与取舍

### 6.1 为什么用 CGLIB 而不是 ByteBuddy

- CGLIB 更成熟，Spring Framework 内部也使用
- `MethodProxy` 比反射快 10-100x
- 缺点：不支持 final 类/方法；Java 17+ 模块系统下需要 `--add-opens`

### 6.2 为什么用 SPI 而非直接依赖 Micrometer

- `atom-core` 保持零框架依赖（设计哲学）
- `GovernanceMetrics` SPI 让非 Spring Boot 用户也能实现自定义指标后端
- 与 `MemoryProvider`、`QuotaStore` 的 SPI 模式一致

### 6.3 为什么将所有 Spring AI 依赖设为 optional

- 用户使用 `atom-core` 或 `atom-langchain4j` 时不会被强制拉入 Spring AI
- `atom-agent-springai` 只编译检查，不传递依赖
- 用户按照自己选的 AI 框架引入对应的非 optional 依赖

---

## 7. 构建

```bash
cd atom-parent

# Atom 使用 JDK 21 编译
set JAVA_HOME=D:\java21

# 安装所有模块
mvn clean install -DskipTests

# 运行治理测试（atom-core: 217+ 测试）
mvn test -pl atom-core

# 运行 Spring AI 适配测试
mvn test -pl atom-agent-springai

# 运行 demo 端到端测试
mvn test -pl demo
```

## 8. 已知限制与后续方向

### 当前限制

| 限制 | 影响 | 优先级 |
|------|------|--------|
| 无性能 benchmark | 引入前无法评估开销 | P3 |
| Spring AI M6 预发布版 | API 可能不稳定 | P2 |
| LangChain4j 适配层未完成端到端测试 | 待完善 | P2 |

### 后续方向

- 补充 LangChain4j 适配层端到端测试
- 添加 JMH 性能基准
- 升级 Spring AI 到 1.0 GA
- 添加管理 API（模块状态/事务状态/配额水位）
- 支持更多 LLM Provider（Claude、Gemini 等）
