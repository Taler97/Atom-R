package org.atom.core.proxy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.atom.api.exception.RevertException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DefaultChangeLogEdgeCaseTest {

    private DefaultChangeLog changeLog;

    @BeforeEach
    void setUp() {
        changeLog = new DefaultChangeLog();
    }

    // ========== 嵌套路径 (Nested Paths) ==========

    @Test
    void shouldReverseApplyNestedMapPath() throws RevertException {
        Map<String, Object> nested = new LinkedHashMap<>();
        List<Map<String, Object>> users = new ArrayList<>();
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("name", "Alice");
        users.add(user);
        nested.put("users", users);

        // record a change at path /users/0/name
        changeLog.record("replace", "/users/0/name", "Alice", "Bob");

        // apply the forward change
        ((Map<String, Object>) ((List<?>) nested.get("users")).get(0)).put("name", "Bob");

        // verify pre-condition: state is "Bob"
        assertThat(((Map<String, Object>) ((List<?>) nested.get("users")).get(0)))
                .containsEntry("name", "Bob");

        // reverse apply
        changeLog.reverseApply(nested);

        // verify nested value restored
        assertThat(((Map<String, Object>) ((List<?>) nested.get("users")).get(0)))
                .containsEntry("name", "Alice");
    }

    @Test
    void shouldReverseApplyDeeplyNestedMapPath() throws RevertException {
        Map<String, Object> root = new LinkedHashMap<>();
        Map<String, Object> level1 = new LinkedHashMap<>();
        List<Map<String, Object>> level2 = new ArrayList<>();
        Map<String, Object> level3 = new LinkedHashMap<>();
        level3.put("value", "original");
        level2.add(level3);
        level1.put("items", level2);
        root.put("data", level1);

        changeLog.record("replace", "/data/items/0/value", "original", "modified");

        // forward: apply change
        ((Map<String, Object>) ((List<Map<String, Object>>)
                ((Map<String, Object>) root.get("data")).get("items")).get(0)).put("value", "modified");

        changeLog.reverseApply(root);

        assertThat(((Map<String, Object>) ((List<Map<String, Object>>)
                ((Map<String, Object>) root.get("data")).get("items")).get(0)))
                .containsEntry("value", "original");
    }

    @Test
    void shouldReverseApplyNestedAddAndRemoveOnListInMap() throws RevertException {
        Map<String, Object> container = new LinkedHashMap<>();
        List<String> items = new ArrayList<>(List.of("a", "b"));
        container.put("items", items);

        // record add at /items/-
        changeLog.record("add", "/items/-", null, "c");
        items.add("c");
        assertThat(items).hasSize(3);

        // record remove at /items/1
        changeLog.record("remove", "/items/1", "b", null);
        items.remove(1);
        assertThat(items).containsExactly("a", "c");

        // reverse: first undo remove (add "b" back at index 1), then undo add (remove "c")
        changeLog.reverseApply(container);

        assertThat(items).containsExactly("a", "b");
    }

    // ========== 非法路径 (Invalid Paths) ==========

    @Test
    void shouldThrowOnNullPath() {
        changeLog.record("add", null, null, "value");

        assertThatThrownBy(() -> changeLog.reverseApply(new LinkedHashMap<>()))
                .isInstanceOf(RevertException.class)
                .hasMessageContaining("Invalid JSON Pointer path");
    }

    @Test
    void shouldThrowOnEmptyPath() {
        changeLog.record("add", "", null, "value");

        assertThatThrownBy(() -> changeLog.reverseApply(new LinkedHashMap<>()))
                .isInstanceOf(RevertException.class)
                .hasMessageContaining("Invalid JSON Pointer path");
    }

    @Test
    void shouldThrowOnPathWithoutLeadingSlash() {
        changeLog.record("add", "users/0/name", null, "value");

        assertThatThrownBy(() -> changeLog.reverseApply(new LinkedHashMap<>()))
                .isInstanceOf(RevertException.class)
                .hasMessageContaining("Invalid JSON Pointer path");
    }

    @Test
    void shouldThrowOnPathWithOnlySlash() {
        changeLog.record("add", "/", null, "value");

        assertThatThrownBy(() -> changeLog.reverseApply(new LinkedHashMap<>()))
                .isInstanceOf(RevertException.class)
                .hasMessageContaining("Empty path");
    }

    @Test
    void shouldThrowOnInvalidListIndexInNestedPath() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("list", List.of("a", "b"));

        changeLog.record("replace", "/list/notanumber", "a", "b");

        assertThatThrownBy(() -> changeLog.reverseApply(root))
                .isInstanceOf(RevertException.class)
                .hasMessageContaining("Invalid list index");
    }

    // ========== 空/边界 (Null/Empty Edge Cases) ==========

    @Test
    void shouldBeNoOpOnNullStateObject() throws RevertException {
        changeLog.record("add", "/key", null, "value");

        // should not throw
        changeLog.reverseApply(null);
    }

    @Test
    void shouldBeNoOpOnEmptyEntries() throws RevertException {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("key", "val");

        // ChangeLog has no entries
        changeLog.reverseApply(map);

        assertThat(map).containsEntry("key", "val");
    }

    @Test
    void shouldReverseApplyWithNullOldAndNewValues() throws RevertException {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("key", "value");

        // record replace with null oldValue
        changeLog.record("replace", "/key", null, "newVal");
        map.put("key", "newVal");
        changeLog.reverseApply(map);
        // null oldValue means putting null back
        assertThat(map).containsEntry("key", null);
    }

    // ========== 大规模条目 (Large Entry Count) ==========

    @Test
    void shouldReverseApplyLargeNumberOfEntries() throws RevertException {
        List<Object> list = new ArrayList<>();
        int entryCount = 1000;

        for (int i = 0; i < entryCount; i++) {
            changeLog.record("add", "/-", null, "item-" + i);
            list.add("item-" + i);
        }

        assertThat(list).hasSize(entryCount);
        changeLog.reverseApply(list);
        assertThat(list).isEmpty();
    }

    // ========== 混合类型 (Mixed Types) ==========

    @Test
    void shouldReverseApplyMixedMapAddAndListRemoveInSingleLog() throws RevertException {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("name", "test");
        List<String> tags = new ArrayList<>(List.of("tag1", "tag2", "tag3"));
        state.put("tags", tags);

        // remove tag2 from list
        changeLog.record("remove", "/tags/1", "tag2", null);
        tags.remove(1);

        // add new field to map
        changeLog.record("add", "/newField", null, "newVal");
        state.put("newField", "newVal");

        // replace name
        changeLog.record("replace", "/name", "test", "modified");
        state.put("name", "modified");

        // reverse: should undo in reverse order: name→test, remove newField, add tag2 back at index 1
        changeLog.reverseApply(state);

        assertThat(state)
                .containsEntry("name", "test")
                .doesNotContainKey("newField");
        assertThat((List<String>) state.get("tags")).containsExactly("tag1", "tag2", "tag3");
    }

    // ========== 不变性验证 (Idempotency) ==========

    @Test
    void reverseApplyShouldBeIdempotentWhenAppliedTwice() throws RevertException {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("counter", 1);

        changeLog.record("replace", "/counter", 1, 2);
        map.put("counter", 2);

        // First reverse: restores to 1
        changeLog.reverseApply(map);
        assertThat(map).containsEntry("counter", 1);

        // Second reverse: should try to set counter back to oldValue (1) again
        // The operation "replace" with oldValue=1 sets counter→1, which is already 1
        changeLog.reverseApply(map);
        assertThat(map).containsEntry("counter", 1);
    }
}
