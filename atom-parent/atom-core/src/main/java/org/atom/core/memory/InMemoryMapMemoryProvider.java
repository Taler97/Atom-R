package org.atom.core.memory;

import java.util.LinkedHashMap;
import java.util.Map;

import org.atom.api.spi.MemoryProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 基于 {@link LinkedHashMap} 的内存 {@link MemoryProvider} 实现。
 * <p>
 * In-memory {@link MemoryProvider} implementation backed by a {@link LinkedHashMap}.
 * <p>
 * 提供开箱即用的状态快照与事务回滚支持：
 * <ul>
 *   <li>{@link #snapshot()} 返回当前状态的浅拷贝</li>
 *   <li>{@link #applyChanges(String)} 解析 JSON Patch 并应用到内部状态</li>
 *   <li>{@link #revertChanges(Map)} 用快照覆盖当前状态</li>
 * </ul>
 *
 * <h3>已知限制</h3>
 * <p>
 * {@link #applyChanges(String)} 目前仅处理单层路径（如 {@code "/key"}），
 * 不支持嵌套路径（如 {@code "/users/0/name"}}）。
 * 值类型支持 String、Number、Boolean 等基本类型；
 * 复杂类型（嵌套 Map/List）受限于 ChangeLog 序列化能力，可能无法正确还原。
 * </p>
 *
 * @see org.atom.api.spi.MemoryProvider
 * @see org.atom.core.tx.UnitOfWork
 */
public class InMemoryMapMemoryProvider implements MemoryProvider<Map<String, Object>> {

    private static final Logger log = LoggerFactory.getLogger(InMemoryMapMemoryProvider.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String name;
    private final Map<String, Object> state;

    /**
     * 创建一个默认名称为 "default" 的内存状态提供者。
     * <p>
     * Creates an in-memory state provider with the default name "default".
     */
    public InMemoryMapMemoryProvider() {
        this("default");
    }

    /**
     * 创建一个指定名称的内存状态提供者。
     * <p>
     * Creates an in-memory state provider with the specified name.
     *
     * @param name 提供者名称，用于在事务中标识 / the provider name for identification in transactions
     */
    public InMemoryMapMemoryProvider(String name) {
        this.name = name;
        this.state = new LinkedHashMap<>();
    }

    /**
     * 创建当前状态的浅拷贝快照。
     * <p>
     * Creates a shallow-copy snapshot of the current state.
     *
     * @return 当前状态的 LinkedHashMap 副本 / a LinkedHashMap copy of the current state
     */
    @Override
    public Map<String, Object> snapshot() throws Exception {
        return new LinkedHashMap<>(state);
    }

    /**
     * 应用 JSON Patch 格式的变更到当前状态。
     * <p>
     * Applies JSON Patch format changes to the current state.
     * <p>
     * 支持的操作：{@code add}、{@code replace}、{@code remove}。
     * 路径格式为 JSON Pointer（如 {@code "/key"}），当前仅支持单层路径。
     *
     * @param jsonPatch JSON Patch 格式的变更字符串 / a JSON Patch formatted change string
     * @throws Exception 如果 JSON Patch 解析或应用失败 / if JSON Patch parsing or application fails
     */
    @Override
    public void applyChanges(String jsonPatch) throws Exception {
        if (jsonPatch == null || jsonPatch.isBlank()) {
            return;
        }

        JsonNode patchArray = MAPPER.readTree(jsonPatch);
        if (!patchArray.isArray()) {
            throw new IllegalArgumentException("JSON Patch must be an array: " + jsonPatch);
        }

        for (JsonNode entry : patchArray) {
            String op = entry.get("op").asText();
            String path = entry.get("path").asText();
            JsonNode valueNode = entry.has("value") ? entry.get("value") : null;

            // 提取 key：路径格式为 "/key"，取首层
            String key = path.startsWith("/") ? path.substring(1) : path;

            switch (op) {
                case "add", "replace" -> {
                    Object value = valueNode != null ? MAPPER.treeToValue(valueNode, Object.class) : null;
                    state.put(key, value);
                    log.debug("Applied {} on '{}': {}", op, key, value);
                }
                case "remove" -> {
                    state.remove(key);
                    log.debug("Applied remove on '{}'", key);
                }
                default -> log.warn("Unknown JSON Patch operation: {}", op);
            }
        }
    }

    /**
     * 将状态恢复到指定的快照版本。
     * <p>
     * Reverts the state to the specified snapshot.
     *
     * @param snapshot 要恢复的目标快照 / the target snapshot to restore
     */
    @Override
    public void revertChanges(Map<String, Object> snapshot) throws Exception {
        state.clear();
        state.putAll(snapshot);
        log.debug("State reverted from snapshot ({} entries)", snapshot.size());
    }

    @Override
    public boolean supportsRollback() {
        return true;
    }

    /**
     * 获取当前内部状态的直接引用。
     * <p>
     * Returns a direct reference to the current internal state.
     * <p>
     * 返回的 Map 是可变的，便于在事务上下文中被 {@link org.atom.core.proxy.ProxyFactory} 代理。
     * 在事务外直接修改此 Map 不会被事务引擎追踪。
     *
     * @return 当前状态 Map / the current state map
     */
    @Override
    public Map<String, Object> getState() {
        return state;
    }

    /**
     * 返回提供者名称。
     * <p>
     * Returns the provider name.
     *
     * @return 提供者名称 / the provider name
     */
    public String getName() {
        return name;
    }
}
