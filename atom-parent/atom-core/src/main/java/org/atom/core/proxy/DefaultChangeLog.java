package org.atom.core.proxy;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.atom.api.exception.RevertException;
import org.atom.api.log.ChangeLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 默认的变更日志实现，以 JSON Patch 格式记录对状态对象的修改操作。
 * <p>
 * Default implementation of {@code ChangeLog} that records modifications to state objects in JSON Patch format.
 */
public class DefaultChangeLog implements ChangeLog {

    private static final Logger log = LoggerFactory.getLogger(DefaultChangeLog.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<JsonPatchEntry> entries = new ArrayList<>();

    /**
     * 记录一条变更操作到变更日志中。
     * <p>
     * Records a change operation to the change log.
     *
     * @param op       操作类型，如 {@code "add"}、{@code "remove"}、{@code "replace"}
     *                 operation type, e.g. {@code "add"}, {@code "remove"}, {@code "replace"}
     * @param path     变更路径，格式为 JSON Pointer（如 {@code "/fieldName"}）
     *                 change path in JSON Pointer format (e.g. {@code "/fieldName"})
     * @param oldValue 修改前的旧值，可为 {@code null}
     *                 the old value before modification, may be {@code null}
     * @param newValue 修改后的新值，可为 {@code null}
     *                 the new value after modification, may be {@code null}
     */
    @Override
    public void record(String op, String path, Object oldValue, Object newValue) {
        entries.add(new JsonPatchEntry(op, path, oldValue, newValue));
    }

    /**
     * 获取当前变更日志中所有记录的变更条目。
     * <p>
     * Returns all recorded change entries in the change log.
     *
     * @return 变更条目列表，按记录顺序排列
     *         list of change entries in recording order
     */
    @Override
    public List<JsonPatchEntry> getEntries() {
        return List.copyOf(entries);
    }

    /**
     * 将当前变更日志序列化为 JSON Patch 格式的字符串。
     * <p>
     * Serializes the current change log to a JSON Patch formatted string.
     *
     * @return JSON Patch 字符串，格式如 {@code [{"op":"add","path":"/field","value":"val"}]}
     *         JSON Patch string, e.g. {@code [{"op":"add","path":"/field","value":"val"}]}
     */
    @Override
    public String toJsonPatchString() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            JsonPatchEntry entry = entries.get(i);
            sb.append("{\"op\":\"")
              .append(escapeJson(entry.op()))
              .append("\",\"path\":\"")
              .append(escapeJson(entry.path()))
              .append("\",\"value\":")
              .append(toJsonValue(entry.newValue()))
              .append("}");
        }
        sb.append("]");
        return sb.toString();
    }

    /**
     * 逆向应用变更日志中的所有操作，将状态对象恢复到修改前的状态。
     * <p>
     * Reversely applies all operations in the change log to restore the state object to its previous state.
     *
     * @param stateObject 目标状态对象，支持 {@code Map}、{@code List} 或 POJO 类型
     *                    the target state object, supports {@code Map}, {@code List}, or POJO types
     * @throws RevertException 当逆向应用操作失败时抛出
     *                         thrown when reverse applying an operation fails
     */
    @Override
    public void reverseApply(Object stateObject) throws RevertException {
        if (stateObject == null) {
            return;
        }
        for (int i = entries.size() - 1; i >= 0; i--) {
            JsonPatchEntry entry = entries.get(i);
            applyReverseSingle(entry, stateObject);
        }
    }

    /**
     * Walk from the root object down to the parent of the target leaf.
     * <p>segments are 1-indexed ({@code [0]} is the empty string before the first {@code "/"}).
     * Traverses {@code segments[from]} to {@code segments[to-1]}, returns the parent object.</p>
     */
    @SuppressWarnings("unchecked")
    private Object walkToParent(Object root, String[] segments, int from, int to) throws RevertException {
        Object current = root;
        for (int i = from; i < to; i++) {
            String seg = segments[i];
            if (current instanceof Map) {
                current = ((Map<String, Object>) current).get(seg);
            } else if (current instanceof List) {
                try {
                    int idx = Integer.parseInt(seg);
                    current = ((List<Object>) current).get(idx);
                } catch (NumberFormatException e) {
                    throw new RevertException("Invalid list index in path segment: " + seg, e);
                }
            } else {
                current = readFieldValue(current, seg);
            }
            if (current == null) {
                log.warn("Null encountered while traversing path at segment '{}'; continuing with null", seg);
            }
        }
        return current;
    }

    private Object readFieldValue(Object obj, String fieldName) throws RevertException {
        String getterName = "get" + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
        try {
            for (Method method : obj.getClass().getMethods()) {
                if (method.getName().equals(getterName) && method.getParameterCount() == 0) {
                    return method.invoke(obj);
                }
            }
            throw new RevertException("No getter found for field: " + fieldName + " on " + obj.getClass());
        } catch (RevertException e) {
            throw e;
        } catch (Exception e) {
            throw new RevertException("Failed to read field '" + fieldName + "' on " + obj.getClass(), e);
        }
    }

    private void applyReverseSingle(JsonPatchEntry entry, Object state) throws RevertException {
        String path = entry.path();
        if (path == null || !path.startsWith("/")) {
            throw new RevertException("Invalid JSON Pointer path: " + path);
        }

        String[] segments = path.split("/");
        if (segments.length <= 1) {
            throw new RevertException("Empty path in JSON Pointer");
        }

        String leafKey = segments[segments.length - 1];
        Object target;

        if (segments.length == 2) {
            target = state;
        } else {
            target = walkToParent(state, segments, 1, segments.length - 1);
        }

        applyOnTarget(target, leafKey, entry);
    }

    @SuppressWarnings("unchecked")
    private void applyOnTarget(Object target, String key, JsonPatchEntry entry) throws RevertException {
        if (target instanceof Map) {
            applyOnMap((Map<String, Object>) target, key, entry);
        } else if (target instanceof List) {
            applyOnList((List<Object>) target, key, entry);
        } else {
            applyReverseOnPojo(target, key, entry);
        }
    }

    private void applyOnMap(Map<String, Object> map, String key, JsonPatchEntry entry) {
        switch (entry.op()) {
            case "add" -> map.remove(key);
            case "remove" -> map.put(key, entry.oldValue());
            case "replace" -> map.put(key, entry.oldValue());
            default -> log.warn("Unknown patch operation: {}", entry.op());
        }
    }

    private void applyOnList(List<Object> list, String strIndex, JsonPatchEntry entry) throws RevertException {
        int index;
        try {
            index = Integer.parseInt(strIndex);
        } catch (NumberFormatException e) {
            if ("-".equals(strIndex)) {
                index = list.size() - 1;
            } else {
                throw new RevertException("Invalid list index: " + strIndex, e);
            }
        }
        switch (entry.op()) {
            case "add" -> {
                int removeIdx = index >= list.size() ? list.size() - 1 : index;
                list.remove(removeIdx);
            }
            case "remove" -> list.add(Math.min(index, list.size()), entry.oldValue());
            case "replace" -> list.set(index, entry.oldValue());
            default -> log.warn("Unknown patch operation: {}", entry.op());
        }
    }

    private void applyReverseOnPojo(Object state, String fieldName, JsonPatchEntry entry) throws RevertException {
        String setterName = "set" + Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
        try {
            for (Method method : state.getClass().getMethods()) {
                if (method.getName().equals(setterName) && method.getParameterCount() == 1) {
                    method.invoke(state, entry.oldValue());
                    return;
                }
            }
            throw new RevertException("No setter found for field: " + fieldName);
        } catch (RevertException e) {
            throw e;
        } catch (Exception e) {
            throw new RevertException("Failed to reverse apply POJO field: " + fieldName, e);
        }
    }

    private String escapeJson(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private String toJsonValue(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String || value instanceof Character) {
            return "\"" + escapeJson(value.toString()) + "\"";
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        // 嵌套 Map/List 等复杂类型用 Jackson 序列化，避免 toString() 产生无效 JSON
        // Use Jackson for complex types (nested Map/List) to produce valid JSON
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            log.warn("Failed to serialize value of type {} to JSON, falling back to string: {}",
                    value.getClass().getName(), e.getMessage());
            return "\"" + escapeJson(value.toString()) + "\"";
        }
    }
}
