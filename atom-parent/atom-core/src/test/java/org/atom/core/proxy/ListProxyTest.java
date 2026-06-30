package org.atom.core.proxy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ListProxyTest {

    private List<Object> original;
    private List<Object> proxy;
    private DefaultChangeLog changeLog;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        original = new ArrayList<>();
        changeLog = new DefaultChangeLog();
        proxy = ProxyFactory.wrap(original, changeLog);
    }

    @Test
    void shouldTrackAdd() {
        proxy.add("first");

        assertThat(original).containsExactly("first");
        assertThat(changeLog.getEntries()).hasSize(1);
        assertThat(changeLog.getEntries().get(0).op()).isEqualTo("add");
        assertThat(changeLog.getEntries().get(0).path()).isEqualTo("/-");
    }

    @Test
    void shouldTrackAddAtIndex() {
        proxy.add("a");
        proxy.add("c");
        proxy.add(1, "b");

        assertThat(original).containsExactly("a", "b", "c");
        assertThat(changeLog.getEntries()).hasSize(3);
        assertThat(changeLog.getEntries().get(2).path()).isEqualTo("/1");
    }

    @Test
    void shouldTrackSet() {
        proxy.add("old");
        proxy.set(0, "new");

        assertThat(original).containsExactly("new");
        assertThat(changeLog.getEntries()).hasSize(2);
        assertThat(changeLog.getEntries().get(1).op()).isEqualTo("replace");
        assertThat(changeLog.getEntries().get(1).oldValue()).isEqualTo("old");
    }

    @Test
    void shouldTrackRemoveByIndex() {
        proxy.add("a");
        proxy.add("b");
        proxy.remove(0);

        assertThat(original).containsExactly("b");
        assertThat(changeLog.getEntries()).hasSize(3);
        assertThat(changeLog.getEntries().get(2).op()).isEqualTo("remove");
    }

    @Test
    void shouldTrackClear() {
        proxy.add("a");
        proxy.add("b");
        // changeLog now accumulates entries from both add and clear calls
        proxy.clear();

        assertThat(original).isEmpty();
        assertThat(changeLog.getEntries()).hasSize(4);
    }
}
