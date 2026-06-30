package org.atom.core.memory;

import org.atom.api.protocol.Message;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SlidingWindowMemoryProtocol 单元测试，验证会话隔离与滑动窗口驱逐。
 */
class SlidingWindowMemoryProtocolTest {

    @Test
    void addMessage_increasesHistoryCount() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        protocol.add("s1", "user", "hello");
        assertThat(protocol.getHistory("s1")).hasSize(1);
    }

    @Test
    void addMessage_containsRoleAndContent() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        protocol.add("s1", "user", "hello");
        Message msg = protocol.getHistory("s1").get(0);
        assertThat(msg.getRole()).isEqualTo("user");
        assertThat(msg.getContent()).isEqualTo("hello");
    }

    @Test
    void sessionIsolation_doesNotShareMessages() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        protocol.add("s1", "user", "hello");
        protocol.add("s2", "user", "world");
        assertThat(protocol.getHistory("s1")).hasSize(1);
        assertThat(protocol.getHistory("s2")).hasSize(1);
    }

    @Test
    void slidingWindow_evictsOldMessages() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(3);
        protocol.add("s1", "user", "msg1");
        protocol.add("s1", "assistant", "msg2");
        protocol.add("s1", "user", "msg3");
        protocol.add("s1", "user", "msg4");
        List<Message> history = protocol.getHistory("s1");
        assertThat(history).hasSize(3);
        assertThat(history.get(0).getContent()).isEqualTo("msg2");
        assertThat(history.get(2).getContent()).isEqualTo("msg4");
    }

    @Test
    void getHistory_returnsDefensiveCopy() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        protocol.add("s1", "user", "hello");
        List<Message> copy = protocol.getHistory("s1");
        copy.clear();
        assertThat(protocol.getHistory("s1")).hasSize(1);
    }

    @Test
    void getHistory_unknownSession_returnsEmptyList() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        assertThat(protocol.getHistory("unknown")).isEmpty();
    }

    @Test
    void clear_removesSessionHistory() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        protocol.add("s1", "user", "hello");
        protocol.clear("s1");
        assertThat(protocol.getHistory("s1")).isEmpty();
    }

    @Test
    void consecutiveAdds_maintainOrderAcrossMultipleSessions() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        protocol.add("a", "user", "a1");
        protocol.add("b", "user", "b1");
        protocol.add("a", "user", "a2");
        List<Message> histA = protocol.getHistory("a");
        assertThat(histA).hasSize(2);
        assertThat(histA.get(0).getContent()).isEqualTo("a1");
        assertThat(histA.get(1).getContent()).isEqualTo("a2");
    }

    @Test
    void windowSizeZero_disablesMemory() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(0);
        protocol.add("s1", "user", "msg1");
        protocol.add("s1", "user", "msg2");
        assertThat(protocol.getHistory("s1")).isEmpty();
    }

    @Test
    void concurrentAdd_sameSession_doesNotCorrupt() throws InterruptedException {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(1000);
        int threadCount = 10;
        Thread[] threads = new Thread[threadCount];
        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            threads[i] = new Thread(() -> protocol.add("s1", "user", "msg" + idx));
        }
        for (Thread t : threads) t.start();
        for (Thread t : threads) t.join();
        assertThat(protocol.getHistory("s1")).hasSize(10);
    }

    @Test
    void getName_returnsSlidingWindow() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        assertThat(protocol.getName()).isEqualTo("sliding-window");
    }

    @Test
    void getWindowSize_returnsConstructorArg() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(5);
        assertThat(protocol.getWindowSize()).isEqualTo(5);
    }

    @Test
    void constructor_negativeWindowSize_throwsException() {
        assertThatThrownBy(() -> new SlidingWindowMemoryProtocol(-1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("windowSize must be non-negative");
    }

    @Test
    void clear_unknownSession_doesNothing() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(10);
        protocol.clear("unknown");
    }

    @Test
    void multipleSessions_eachMaintainsOwnSlidingWindow() {
        SlidingWindowMemoryProtocol protocol = new SlidingWindowMemoryProtocol(2);
        protocol.add("a", "user", "a1");
        protocol.add("b", "user", "b1");
        protocol.add("b", "user", "b2");
        protocol.add("b", "user", "b3");
        assertThat(protocol.getHistory("a")).hasSize(1);
        assertThat(protocol.getHistory("b")).hasSize(2);
    }
}
