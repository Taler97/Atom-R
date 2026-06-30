package org.atom.core.proxy;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MapProxyTest {

    private Map<String, Object> original;
    private Map<String, Object> proxy;
    private DefaultChangeLog changeLog;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        original = new LinkedHashMap<>();
        changeLog = new DefaultChangeLog();
        proxy = ProxyFactory.wrap(original, changeLog);
    }

    @Test
    void shouldTrackPutNewKey() {
        proxy.put("name", "atom");

        assertThat(original).containsEntry("name", "atom");
        assertThat(changeLog.getEntries()).hasSize(1);
        assertThat(changeLog.getEntries().get(0).op()).isEqualTo("add");
        assertThat(changeLog.getEntries().get(0).path()).isEqualTo("/name");
    }

    @Test
    void shouldTrackReplaceExistingKey() {
        original.put("key", "old");
        proxy.put("key", "new");

        assertThat(original).containsEntry("key", "new");
        assertThat(changeLog.getEntries()).hasSize(1);
        assertThat(changeLog.getEntries().get(0).op()).isEqualTo("replace");
        assertThat(changeLog.getEntries().get(0).oldValue()).isEqualTo("old");
        assertThat(changeLog.getEntries().get(0).newValue()).isEqualTo("new");
    }

    @Test
    void shouldTrackRemove() {
        original.put("key", "val");
        proxy.remove("key");

        assertThat(original).doesNotContainKey("key");
        assertThat(changeLog.getEntries()).hasSize(1);
        assertThat(changeLog.getEntries().get(0).op()).isEqualTo("remove");
    }

    @Test
    void shouldTrackClear() {
        original.put("a", "1");
        original.put("b", "2");
        proxy.clear();

        assertThat(original).isEmpty();
        assertThat(changeLog.getEntries()).hasSize(2);
        assertThat(changeLog.getEntries().get(0).op()).isEqualTo("remove");
        assertThat(changeLog.getEntries().get(1).op()).isEqualTo("remove");
    }

    @Test
    void shouldTrackPutAll() {
        original.put("existing", "old");
        Map<String, Object> newEntries = new LinkedHashMap<>();
        newEntries.put("existing", "new");
        newEntries.put("fresh", "value");
        proxy.putAll(newEntries);

        assertThat(original)
                .containsEntry("existing", "new")
                .containsEntry("fresh", "value");
        assertThat(changeLog.getEntries()).hasSize(2);
        assertThat(changeLog.getEntries().get(0).op()).isEqualTo("replace");
        assertThat(changeLog.getEntries().get(1).op()).isEqualTo("add");
    }

    @Test
    void changeLogShouldContainCorrectJsonPatchString() {
        proxy.put("name", "atom");
        String jsonPatch = changeLog.toJsonPatchString();

        assertThat(jsonPatch).contains("\"op\":\"add\"");
        assertThat(jsonPatch).contains("\"path\":\"/name\"");
        assertThat(jsonPatch).contains("\"value\":\"atom\"");
    }
}
