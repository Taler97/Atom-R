package org.atom.core.proxy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProxyFactoryEdgeCaseTest {

    private final DefaultChangeLog changeLog = new DefaultChangeLog();

    @Test
    void wrapNullShouldReturnNull() {
        Object result = ProxyFactory.wrap(null, changeLog);
        assertThat(result).isNull();
    }

    @Test
    void wrapMapShouldProxify() {
        Map<String, Object> original = new LinkedHashMap<>();
        original.put("key", "value");

        Map<String, Object> proxy = ProxyFactory.wrap(original, changeLog);
        assertThat(proxy).isNotNull();
        assertThat(proxy).isInstanceOf(Map.class);

        proxy.put("newKey", "newVal");
        assertThat(original).containsEntry("newKey", "newVal");
    }

    @Test
    void wrapListShouldProxify() {
        List<Object> original = new ArrayList<>();
        original.add("a");

        List<Object> proxy = ProxyFactory.wrap(original, changeLog);
        assertThat(proxy).isNotNull();
        assertThat(proxy).isInstanceOf(List.class);

        proxy.add("b");
        assertThat(original).containsExactly("a", "b");
    }

    @Test
    void wrapPojoShouldSucceedWhenCglibAvailableOrThrowWhenNot() {
        // If CGLIB is available, proxy creation should succeed for a typical POJO.
        // If CGLIB is not available, it should throw IllegalStateException.
        SimplePojo pojo = new SimplePojo();
        if (!ProxyFactory.isCglibAvailable()) {
            assertThatThrownBy(() -> ProxyFactory.wrap(pojo, changeLog))
                    .isInstanceOf(IllegalStateException.class);
        } else {
            SimplePojo proxy = ProxyFactory.wrap(pojo, changeLog);
            assertThat(proxy).isNotNull();
            assertThat(proxy).isNotSameAs(pojo);
        }
    }

    @Test
    void wrapPojoShouldRecordChangesWhenCglibAvailable() {
        if (!ProxyFactory.isCglibAvailable()) {
            return;
        }

        SimplePojo original = new SimplePojo();
        original.setName("before");
        DefaultChangeLog cl = new DefaultChangeLog();

        SimplePojo proxy = ProxyFactory.wrap(original, cl);
        proxy.setName("after");

        assertThat(original.getName()).isEqualTo("after");
        assertThat(cl.getEntries()).hasSize(1);
        assertThat(cl.getEntries().get(0).op()).isEqualTo("replace");
        assertThat(cl.getEntries().get(0).path()).isEqualTo("/name");
        assertThat(cl.getEntries().get(0).oldValue()).isEqualTo("before");
        assertThat(cl.getEntries().get(0).newValue()).isEqualTo("after");
    }

    @Test
    void wrapMapProxyShouldInterceptPutAllAndClear() {
        Map<String, Object> original = new LinkedHashMap<>();
        original.put("a", 1);

        DefaultChangeLog cl = new DefaultChangeLog();
        Map<String, Object> proxy = ProxyFactory.wrap(original, cl);

        Map<String, Object> additions = new LinkedHashMap<>();
        additions.put("b", 2);
        additions.put("c", 3);
        proxy.putAll(additions);

        assertThat(original).containsEntry("b", 2);
        assertThat(cl.getEntries()).hasSize(2);

        proxy.clear();
        assertThat(original).isEmpty();
        assertThat(cl.getEntries().size()).isGreaterThanOrEqualTo(2);
    }
}
