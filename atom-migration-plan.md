# Atom 核心精简 & 模块化重构 —— 代码级迁移计划

> **目标**：atom-core 零第三方依赖，所有第三方能力通过 SPI + 独立适配器模块接入

---

## 整体结构变化

```
当前（6 个模块）                       目标（10 个模块）
─────────────────                      ─────────────────
atom-api                               atom-api (零依赖 SPI)
atom-core (依赖 jackson/slf4j/cglib)   atom-core (零第三方依赖)
atom-agent-springai                     atom-di (从 core 拆分)
atom-langchain4j                        atom-json-jackson (新增)
atom-spring-boot-starter                atom-proxy-cglib (新增)
demo                                    atom-sandbox-docker (新增)
                                       atom-agent-springai
                                       atom-langchain4j
                                       atom-spring-boot-starter
                                       demo
```

---

## 迁移步骤

按**依赖顺序**排列（上层必须等下层就绪）：

```
Phase 1  ├── JsonCodec SPI → atom-api，适配器 → atom-json-jackson
Phase 2  ├── PojoProxy SPI → atom-api，适配器 → atom-proxy-cglib
Phase 3  ├── DI 全家桶 → 移出到 atom-di
Phase 4  ├── ModuleRegistry 精简
Phase 5  ├── NoopGovernanceMetrics → atom-api
Phase 6  ├── atom-core pom.xml 清理
Phase 7  └── adapters / starter / demo 适配
```

---

## Phase 1 — JsonCodec SPI 提取（约 1 小时）

### 1.1 在 `atom-api` 新增接口

**文件**：`atom-api/src/main/java/org/atom/api/spi/JsonCodec.java`

```java
package org.atom.api.spi;

/**
 * JSON 编解码 SPI。由具体实现提供 Jackson/Gson/JSON-B 等序列化能力。
 * atom-core 仅依赖此接口，不依赖任何 JSON 库。
 */
public interface JsonCodec {

    /**
     * 将对象编码为 JSON 字符串。
     */
    String toJson(Object value);

    /**
     * 将 JSON 字符串解码为指定类型。
     */
    <T> T fromJson(String json, Class<T> type);

    /**
     * 将 JSON 字符串解码为泛型类型（如 {@code List<String>}）。
     */
    <T> T fromJson(String json, TypeRef<T> typeRef);

    /**
     * 泛型类型引用，供具体实现解析泛型信息。
     */
    abstract class TypeRef<T> {
        protected TypeRef() {}
    }

    /**
     * 获取当前生效的 JsonCodec 实例。
     * 优先从 ServiceLoader 加载，无实现时抛出 IllegalStateException。
     */
    static JsonCodec instance() {
        return Holder.INSTANCE;
    }
}

// Holder 类在同一文件末尾：
// class Holder {
//     static final JsonCodec INSTANCE = load();
//     private static JsonCodec load() {
//         for (JsonCodec c : ServiceLoader.load(JsonCodec.class)) {
//             return c;
//         }
//         throw new IllegalStateException("No JsonCodec implementation found. "
//             + "Add atom-json-jackson (or another adapter) to classpath.");
//     }
// }
```

### 1.2 新建 `atom-json-jackson` 适配器模块

**pom.xml 要点**：

```xml
<artifactId>atom-json-jackson</artifactId>
<dependencies>
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-api</artifactId>
    </dependency>
    <dependency>
        <groupId>com.fasterxml.jackson.core</groupId>
        <artifactId>jackson-databind</artifactId>  <!-- 仅此模块依赖 Jackson -->
    </dependency>
</dependencies>
```

**核心实现**：`src/main/java/org/atom/json/jackson/JacksonCodec.java`

```java
package org.atom.json.jackson;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import org.atom.api.spi.JsonCodec;

public class JacksonCodec implements JsonCodec {

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String toJson(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (Exception e) { throw new RuntimeException("JSON serialize failed", e); }
    }

    @Override
    public <T> T fromJson(String json, Class<T> type) {
        try { return mapper.readValue(json, type); }
        catch (Exception e) { throw new RuntimeException("JSON deserialize failed", e); }
    }

    @Override
    public <T> T fromJson(String json, TypeRef<T> typeRef) {
        try { return mapper.readValue(json, new TypeReference<T>() {}); }
        catch (Exception e) { throw new RuntimeException("JSON deserialize failed", e); }
    }
}
```

**注册文件**：`src/main/resources/META-INF/services/org.atom.api.spi.JsonCodec`

```
org.atom.json.jackson.JacksonCodec
```

### 1.3 修改 `atom-core` 中两处 Jackson 调用

**File 1**：`DefaultChangeLog.java`

```diff
- import com.fasterxml.jackson.databind.ObjectMapper;
- private static final ObjectMapper MAPPER = new ObjectMapper();
+ import org.atom.api.spi.JsonCodec;
+ private static JsonCodec jsonCodec; // 构造时传入

- MAPPER.writeValueAsString(...)  →  jsonCodec.toJson(...)
- MAPPER.readValue(...)           →  jsonCodec.fromJson(...)
```

`DefaultChangeLog` 的构造方法改为：

```java
public DefaultChangeLog(JsonCodec jsonCodec) {
    this.jsonCodec = jsonCodec;
}
```

需要一个无参便利构造（通过 ServiceLoader 获取）：

```java
public DefaultChangeLog() {
    this(JsonCodec.instance());
}
```

**File 2**：`InMemoryMapMemoryProvider.java`

```diff
- import com.fasterxml.jackson.core.type.TypeReference;
+ import org.atom.api.spi.JsonCodec;

// 存储时改为 jsonCodec.toJson() / fromJson()
```

同样增加接受 `JsonCodec` 的构造 + 无参（ServiceLoader）构造。

---

## Phase 2 — PojoProxy SPI 提取（约 1 小时）

### 2.1 在 `atom-api` 新增 SPI 接口

**文件**：`atom-api/src/main/java/org/atom/api/spi/PojoProxyProvider.java`

```java
package org.atom.api.spi;

import org.atom.api.log.ChangeLog;

/**
 * POJO 代理提供者 SPI。核心的 ProxyFactory 仅支持 Map/List（JDK Proxy），
 * POJO 代理需要 CGLIB 或其他字节码增强库，由此 SPI 提供。
 */
public interface PojoProxyProvider {

    /**
     * 为 POJO 对象创建带变更追踪的代理。
     *
     * @param <T>        POJO 类型
     * @param target     原始 POJO 实例
     * @param changeLog  变更日志
     * @return 代理对象
     */
    <T> T createProxy(T target, ChangeLog changeLog);

    /**
     * 通过 ServiceLoader 发现可用的 POJO 代理提供者。
     */
    static PojoProxyProvider instance() {
        for (PojoProxyProvider p : ServiceLoader.load(PojoProxyProvider.class)) {
            return p;
        }
        return null; // 无提供者时返回 null，核心优雅降级
    }
}
```

### 2.2 新建 `atom-proxy-cglib` 适配器模块

**pom.xml 要点**：

```xml
<artifactId>atom-proxy-cglib</artifactId>
<dependencies>
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-api</artifactId>
    </dependency>
    <dependency>
        <groupId>cglib</groupId>
        <artifactId>cglib</artifactId>  <!-- 3.3.0 -->
    </dependency>
</dependencies>
```

**实现**：`CglibPojoProxyProvider.java`

```java
package org.atom.proxy.cglib;

import net.sf.cglib.proxy.Enhancer;
import net.sf.cglib.proxy.MethodInterceptor;
import org.atom.api.log.ChangeLog;
import org.atom.api.spi.PojoProxyProvider;

public class CglibPojoProxyProvider implements PojoProxyProvider {

    @Override
    @SuppressWarnings("unchecked")
    public <T> T createProxy(T target, ChangeLog changeLog) {
        Enhancer enhancer = new Enhancer();
        enhancer.setSuperclass(target.getClass());
        enhancer.setInterfaces(target.getClass().getInterfaces());
        enhancer.setCallback((MethodInterceptor) (obj, method, args, proxy) -> {
            if (method.getName().startsWith("set") && args.length == 1) {
                String field = Character.toLowerCase(method.getName().charAt(3))
                        + method.getName().substring(4);
                changeLog.recordChange(field, args[0]);
            }
            return proxy.invoke(target, args);
        });
        return (T) enhancer.create();
    }
}
```

**ServiceLoader 注册**：`META-INF/services/org.atom.api.spi.PojoProxyProvider`

```
org.atom.proxy.cglib.CglibPojoProxyProvider
```

### 2.3 修改 `ProxyFactory`

```diff
public static <T> T wrap(T stateObject, ChangeLog changeLog) {
    // Map → JDK Proxy  (不变)
    // List → JDK Proxy  (不变)
    // POJO → 不再直接使用 CGLIB
+   PojoProxyProvider provider = PojoProxyProvider.instance();
+   if (provider != null) {
+       return provider.createProxy(stateObject, changeLog);
+   }
+   throw new IllegalStateException(
+       "No PojoProxyProvider found. Add atom-proxy-cglib (or another adapter) to classpath.");
}
```

---

## Phase 3 — DI 全家桶提取到 `atom-di`（约 1.5 小时）

### 3.1 新建 `atom-di` 模块

**模块结构**：

```
atom-di/
├── pom.xml
└── src/main/java/org/atom/di/
    ├── DependencyInjector.java    ← 从 core 移入
    ├── DefaultScopeManager.java   ← 从 core 移入
    └── CircularDependencyDetector.java  ← 从 core 移入
```

**pom.xml**：

```xml
<artifactId>atom-di</artifactId>
<dependencies>
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-api</artifactId>
    </dependency>
    <dependency>
        <groupId>org.slf4j</groupId>
        <artifactId>slf4j-api</artifactId>
        <optional>true</optional>  <!-- 可选，无日志时静默 -->
    </dependency>
</dependencies>
```

注意：`DependencyInjector` 引用了 `ModuleRegistry`（在 atom-core），所以 `atom-di` 有两种依赖策略：

- **Option A**：`atom-di` 依赖 `atom-core`（当前最简，DI 是 core 的扩展）
- **Option B**：把 `ModuleRegistry` 的精简接口也抽到 `atom-api`，`atom-di` 只依赖 `atom-api`

**推荐 Option A**：`ModuleRegistry` 的 `register/unregister/listModules/contains` 本身是核心能力，不应该上提到 `atom-api`。`atom-di` 依赖 `atom-core` 是合理依赖方向（core → di 是单向的）。

### 3.2 core 中移除 DI 相关文件

删除以下 3 个文件：

```
atom-core/src/main/java/org/atom/core/di/DependencyInjector.java
atom-core/src/main/java/org/atom/core/di/DefaultScopeManager.java
atom-core/src/main/java/org/atom/core/di/CircularDependencyDetector.java
```

---

## Phase 4 — ModuleRegistry 精简（约 0.5 小时）

### 4.1 删除只被 DI 使用的方法

```diff
public class ModuleRegistry {

    // ✅ 保留
    public void register(Class<?> type, String name) { ... }
    public void unregister(String moduleName) { ... }
    public boolean contains(String name) { ... }
    public List<ModuleMeta> listModules() { ... }
    public ModuleMeta getMeta(String name) { ... }

    // ❌ 删除 — 只被 DependencyInjector 使用
-   public Object resolve(Class<?> type, String name) { ... }
-   public List<String> findNamesByType(Class<?> type) { ... }
}
```

精简后 `ModuleRegistry` 约减少 40 行代码。

---

## Phase 5 — NoopGovernanceMetrics 迁移（约 15 分钟）

### 5.1 从 `atom-core` 移入 `atom-api`

```java
// 文件：org.atom.api.spi.NoopGovernanceMetrics
// 路径：atom-api/src/main/java/org/atom/api/spi/
// 原路径：atom-core/src/main/java/org/atom/core/metrics/

package org.atom.api.spi;

// 内容保持不变，import 改为 org.atom.api.spi
```

### 5.2 修改 `AgentHarness` 的 import

```diff
- import org.atom.core.metrics.NoopGovernanceMetrics;
+ import org.atom.api.spi.NoopGovernanceMetrics;
```

---

## Phase 6 — atom-core pom.xml 清理

### 最终依赖

```xml
<dependencies>
    <!-- 自有 SPI -->
    <dependency>
        <groupId>org.atom</groupId>
        <artifactId>atom-api</artifactId>
    </dependency>

    <!-- JSON SPI — 运行时通过 ServiceLoader 加载 -->
    <!-- 无编译时依赖 -->

    <!-- 日志门面 — 保留 -->
    <dependency>
        <groupId>org.slf4j</groupId>
        <artifactId>slf4j-api</artifactId>
    </dependency>

    <!-- POJO 代理 SPI — 运行时通过 ServiceLoader 加载 -->
    <!-- 无编译时依赖 -->

    <!-- OpenTelemetry — 保持 optional -->
    <dependency>
        <groupId>io.opentelemetry</groupId>
        <artifactId>opentelemetry-api</artifactId>
        <optional>true</optional>
    </dependency>

    <!-- Test -->
    <dependency>
        <groupId>org.junit.jupiter</groupId>
        <artifactId>junit-jupiter</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.assertj</groupId>
        <artifactId>assertj-core</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>
```

**移除的依赖**：
- `jackson-databind`（移入 `atom-json-jackson`）
- `cglib`（移入 `atom-proxy-cglib`）
- `opentelemetry-sdk`（测试 scope，但已是 optional，保留）
- `opentelemetry-sdk-testing`（测试 scope，保留）

---

## Phase 7 — 适配上层模块（约 1 小时）

### 7.1 `atom-spring-boot-starter`

- `AtomAutoConfiguration` 中原本注入 `DependencyInjector` 的逻辑 → 条件化检查 `atom-di` 是否在类路径上

```java
@Bean
@ConditionalOnClass(name = "org.atom.di.DependencyInjector")
public DependencyInjector dependencyInjector(ModuleRegistry registry) {
    return new DependencyInjector(registry);
}
```

- 新增 `JacksonCodec` bean 注入：

```java
@Bean
@ConditionalOnMissingBean(JsonCodec.class)
public JsonCodec jsonCodec() {
    return new JacksonCodec();
}
```

### 7.2 `atom-agent-springai`

- 不再直接依赖 `atom-core` 中的 DI，改为直接构造函数注入（Spring 管理 bean 创建）

### 7.3 Root pom.xml

新增模块声明：

```xml
<modules>
    <module>atom-api</module>
    <module>atom-core</module>
    <module>atom-di</module>                          <!-- 新增 -->
    <module>atom-json-jackson</module>                 <!-- 新增 -->
    <module>atom-proxy-cglib</module>                  <!-- 新增 -->
    <module>atom-sandbox-docker</module>               <!-- 新增 -->
    <module>atom-agent-springai</module>
    <module>atom-langchain4j</module>
    <module>atom-spring-boot-starter</module>
    <module>demo</module>
</modules>
```

同时，`atom-spring-boot-starter` 的依赖改为：

```xml
<dependencies>
    <dependency><groupId>org.atom</groupId><artifactId>atom-core</artifactId></dependency>
    <dependency><groupId>org.atom</groupId><artifactId>atom-di</artifactId></dependency>          <!-- 新增 -->
    <dependency><groupId>org.atom</groupId><artifactId>atom-json-jackson</artifactId></dependency>   <!-- 新增 -->
    <dependency><groupId>org.atom</groupId><artifactId>atom-proxy-cglib</artifactId></dependency>    <!-- 新增 -->
    <dependency><groupId>org.atom</groupId><artifactId>atom-agent-springai</artifactId></dependency>
</dependencies>
```

---

## 各场景的依赖组合

```
轻量嵌入式（手动构造）
├── atom-api
├── atom-core
├── atom-json-jackson    (JSON 序列化必需)
└── slf4j + 日志实现

Spring Boot 生产
├── atom-spring-boot-starter
│   ├── atom-core
│   ├── atom-di              (嵌入式 DI 降级)
│   ├── atom-json-jackson
│   ├── atom-proxy-cglib
│   ├── atom-agent-springai
│   └── spring-boot-starter

裸 Java Agent（无 Spring）
├── atom-api
├── atom-core
├── atom-di                 (需要 DI 时引入)
├── atom-json-jackson
├── atom-proxy-cglib
└── slf4j + 日志实现

高安全场景（加 Docker 沙箱）
└── 在上述任一组合基础上加入：
    └── atom-sandbox-docker   (Docker Java SDK 依赖)
```

---

## 迁移顺序 & 对冲策略

```
Step 1: Phase 1 (JsonCodec SPI)     → 先做，不破坏任何东西
Step 2: Phase 2 (PojoProxy SPI)     → ServiceLoader 发现模式，向后兼容
Step 3: Phase 5 (NoopGovernanceMetrics)  → 纯文件移动，零风险
Step 4: Phase 4 (ModuleRegistry)    → 删方法前确认无外部调用
Step 5: Phase 3 (DI 移出)           → 需要上层先移除对 DI 的编译依赖
Step 6: Phase 6 (pom.xml 清理)      → 最后做
Step 7: Phase 7 (适配上层)          → 所有底层就绪后一次性修改
```

前 3 步可以**安全并行**（不破坏现有测试），每完成一步都可以执行 `mvn test` 验证。

---

## 关键风险点

| 风险 | 缓解措施 |
|---|---|
| `DefaultChangeLog` 和 `InMemoryMapMemoryProvider` 有**默认无参构造**的测试依赖 | 保留无参构造（通过 `JsonCodec.instance()` 加载），不影响现有测试 |
| `ProxyFactory` 移除 CGLIB 后 POJO 代理会抛异常 | 已有 `IllegalStateException` 异常处理逻辑，异常消息改为提示引入 `atom-proxy-cglib` |
| `ModuleRegistry.resolve()` 被 `DependencyInjector` 核心以外的代码调用 | 先 grep 确认无损后删除 |
| `atom-di` 依赖 `atom-core` 形成环 | 方向是 `atom-core → atom-di`（core 不依赖 di），无循环 |
| 测试失败 | Jackson / CGLIB 测试需要显式添加 test scope 的 `atom-json-jackson` / `atom-proxy-cglib` 依赖 |
