package org.atom.core.proxy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PojoProxyTest {

    private SimplePojo original;
    private SimplePojo proxy;
    private DefaultChangeLog changeLog;

    @BeforeEach
    void setUp() {
        original = new SimplePojo();
        original.setName("original");
        original.setAge(25);
        original.setActive(true);
        changeLog = new DefaultChangeLog();

        if (!ProxyFactory.isCglibAvailable()) {
            proxy = original;
            return;
        }
        proxy = ProxyFactory.wrap(original, changeLog);
    }

    @Test
    void shouldTrackSetterWhenCglibAvailable() {
        if (!ProxyFactory.isCglibAvailable()) {
            return;
        }
        proxy.setName("modified");
        proxy.setAge(30);
        proxy.setActive(false);

        assertThat(original.getName()).isEqualTo("modified");
        assertThat(original.getAge()).isEqualTo(30);
        assertThat(original.isActive()).isFalse();

        assertThat(changeLog.getEntries()).hasSize(3);
        assertThat(changeLog.getEntries().get(0).op()).isEqualTo("replace");
        assertThat(changeLog.getEntries().get(0).path()).isEqualTo("/name");
        assertThat(changeLog.getEntries().get(0).oldValue()).isEqualTo("original");
    }

    @Test
    void shouldCaptureOldValueBeforeSetter() {
        if (!ProxyFactory.isCglibAvailable()) {
            return;
        }
        proxy.setName("v2");
        proxy.setName("v3");

        assertThat(changeLog.getEntries()).hasSize(2);
        assertThat(changeLog.getEntries().get(0).oldValue()).isEqualTo("original");
        assertThat(changeLog.getEntries().get(1).oldValue()).isEqualTo("v2");
    }
}
