package org.atom.core.proxy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.atom.api.exception.RevertException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DefaultChangeLogTest {

    private DefaultChangeLog changeLog;

    @BeforeEach
    void setUp() {
        changeLog = new DefaultChangeLog();
    }

    @Test
    void shouldReverseApplyOnMap() throws RevertException {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("key", "val");

        changeLog.record("remove", "/key", "val", null);
        map.remove("key");

        changeLog.reverseApply(map);

        assertThat(map).containsEntry("key", "val");
    }

    @Test
    void shouldReverseApplyMultipleOperationsOnMap() throws RevertException {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("stay", "unchanged");

        changeLog.record("add", "/new", null, "added");
        map.put("new", "added");

        changeLog.record("replace", "/stay", "unchanged", "modified");
        map.put("stay", "modified");

        changeLog.reverseApply(map);

        assertThat(map)
                .doesNotContainKey("new")
                .containsEntry("stay", "unchanged");
    }

    @Test
    void shouldReverseApplyOnList() throws RevertException {
        List<Object> list = new ArrayList<>(List.of("a", "b", "c"));

        changeLog.record("remove", "/1", "b", null);
        list.remove(1);

        changeLog.reverseApply(list);

        assertThat(list).containsExactly("a", "b", "c");
    }

    @Test
    void shouldReverseApplyNestedOperationsOnList() throws RevertException {
        List<Object> list = new ArrayList<>();

        changeLog.record("add", "/-", null, "first");
        list.add("first");

        changeLog.record("add", "/-", null, "second");
        list.add("second");

        changeLog.reverseApply(list);

        assertThat(list).isEmpty();
    }

    @Test
    void shouldReverseApplyOnPojo() throws RevertException {
        if (!ProxyFactory.isCglibAvailable()) {
            return;
        }
        SimplePojo pojo = new SimplePojo();
        pojo.setName("oldName");

        changeLog.record("replace", "/name", "oldName", "newName");
        pojo.setName("newName");

        changeLog.reverseApply(pojo);

        assertThat(pojo.getName()).isEqualTo("oldName");
    }

    @Test
    void shouldProduceValidJsonPatchString() {
        changeLog.record("add", "/key", null, "value");
        changeLog.record("replace", "/num", 1, 2);

        String patch = changeLog.toJsonPatchString();

        assertThat(patch).isEqualTo("[{\"op\":\"add\",\"path\":\"/key\",\"value\":\"value\"},"
                + "{\"op\":\"replace\",\"path\":\"/num\",\"value\":2}]");
    }
}
