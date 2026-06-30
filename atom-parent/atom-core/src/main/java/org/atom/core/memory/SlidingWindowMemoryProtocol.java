package org.atom.core.memory;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import org.atom.api.protocol.MemoryProtocol;
import org.atom.api.protocol.Message;

/**
 * 滑动窗口记忆协议实现，按 sessionId 隔离，仅保存最近 N 条消息。
 * <p>
 * Sliding window memory protocol implementation, isolated by sessionId, keeping only the last N messages.
 */
public class SlidingWindowMemoryProtocol implements MemoryProtocol {

    private final int windowSize;
    private final ConcurrentHashMap<String, List<Message>> sessions;

    public SlidingWindowMemoryProtocol(int windowSize) {
        if (windowSize < 0) {
            throw new IllegalArgumentException("windowSize must be non-negative, got: " + windowSize);
        }
        this.windowSize = windowSize;
        this.sessions = new ConcurrentHashMap<>();
    }

    @Override
    public void add(String sessionId, String role, String content) {
        List<Message> history = sessions.computeIfAbsent(sessionId, k -> new LinkedList<>());
        synchronized (history) {
            history.add(new Message(role, content));
            while (history.size() > windowSize) {
                history.remove(0);
            }
        }
    }

    @Override
    public List<Message> getHistory(String sessionId) {
        List<Message> history = sessions.get(sessionId);
        if (history == null) {
            return List.of();
        }
        synchronized (history) {
            return new ArrayList<>(history);
        }
    }

    @Override
    public void clear(String sessionId) {
        sessions.remove(sessionId);
    }

    @Override
    public String getName() {
        return "sliding-window";
    }

    public int getWindowSize() {
        return windowSize;
    }
}
