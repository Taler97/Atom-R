package org.atom.api.log;

import java.util.List;

import org.atom.api.exception.RevertException;

/**
 * 变更日志接口，用于记录和回放对象状态的 JSON Patch 操作。
 * <p>
 * Change log interface for recording and replaying JSON Patch operations on object state.
 */
public interface ChangeLog {

    /**
     * 记录一条变更操作。
     * <p>
     * Records a single change operation.
     *
     * @param op       操作类型（如 {@code "add"}、{@code "remove"}、{@code "replace"}）/
     *                 the operation type (e.g. {@code "add"}, {@code "remove"}, {@code "replace"})
     * @param path     JSON 路径 / the JSON path
     * @param oldValue 变更前的旧值 / the old value before the change
     * @param newValue 变更后的新值 / the new value after the change
     */
    void record(String op, String path, Object oldValue, Object newValue);

    /**
     * 获取所有已记录的变更条目。
     * <p>
     * Returns all recorded change entries.
     *
     * @return 变更条目列表 / a list of {@code JsonPatchEntry} records
     */
    List<JsonPatchEntry> getEntries();

    /**
     * 将当前所有变更序列化为 JSON Patch 字符串。
     * <p>
     * Serializes all current changes into a JSON Patch string.
     *
     * @return JSON Patch 格式的字符串 / a JSON Patch formatted string
     */
    String toJsonPatchString();

    /**
     * 反向应用所有变更，将状态对象恢复到变更前的状态。
     * <p>
     * Reversely applies all changes to restore the state object to its previous state.
     *
     * @param stateObject 要恢复的状态对象 / the state object to revert
     * @throws RevertException 当反向应用失败时抛出 / if the reverse application fails
     */
    void reverseApply(Object stateObject) throws RevertException;

    /**
     * JSON Patch 条目记录，包含操作类型、路径、旧值和新值。
     * <p>
     * A record representing a JSON Patch entry with operation type, path, old value, and new value.
     *
     * @param op       操作类型 / the operation type
     * @param path     JSON 路径 / the JSON path
     * @param oldValue 旧值 / the old value
     * @param newValue 新值 / the new value
     */
    record JsonPatchEntry(String op, String path, Object oldValue, Object newValue) {
    }
}
