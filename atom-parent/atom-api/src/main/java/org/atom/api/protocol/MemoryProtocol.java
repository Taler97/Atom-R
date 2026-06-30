package org.atom.api.protocol;

import java.util.List;

/**
 * 记忆协议接口，抽象对话历史的存储和检索。
 * <p>
 * Memory protocol interface abstracting the storage and retrieval of conversation history.
 * <p>
 * 滑动窗口、Redis、数据库等不同的记忆后端通过实现此接口接入 Harness。
 * <p>
 * Different memory backends (sliding window, Redis, database, etc.) integrate with
 * the Harness by implementing this interface.
 */
public interface MemoryProtocol {

    /**
     * 添加一条消息到指定会话的历史中。
     * <p>
     * Adds a message to the history of the specified session.
     *
     * @param sessionId 会话标识 / the session identifier
     * @param role      消息角色（"user" / "assistant" / "system" / "tool"）
     * @param content   消息内容 / the message content
     */
    void add(String sessionId, String role, String content);

    /**
     * 获取指定会话的消息历史。
     * <p>
     * Gets the message history for the specified session.
     *
     * @param sessionId 会话标识 / the session identifier
     * @return 消息列表 / list of messages
     */
    List<Message> getHistory(String sessionId);

    /**
     * 清空指定会话的历史。
     * <p>
     * Clears the history for the specified session.
     *
     * @param sessionId 会话标识 / the session identifier
     */
    void clear(String sessionId);

    /**
     * 获取此记忆协议实现的名称。
     * <p>
     * Gets the name of this memory protocol implementation.
     *
     * @return 实现名称 / the implementation name
     */
    String getName();
}
