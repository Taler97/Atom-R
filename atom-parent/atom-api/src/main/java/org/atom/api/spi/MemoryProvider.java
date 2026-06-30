package org.atom.api.spi;

/**
 * 记忆提供者 SPI 接口，用于对特定类型的状态数据进行快照、应用变更和回滚。
 * <p>
 * Memory provider SPI interface for snapshotting, applying changes, and rolling back state data of a specific type.
 *
 * @param <T> 状态数据类型 / the state data type
 */
public interface MemoryProvider<T> {

    /**
     * 创建当前状态的快照，用于后续的回滚操作。
     * <p>
     * Creates a snapshot of the current state for later rollback.
     *
     * @return 当前状态的快照 / a snapshot of the current state
     * @throws Exception 当快照创建失败时抛出 / if snapshot creation fails
     */
    T snapshot() throws Exception;

    /**
     * 应用 JSON Patch 格式的变更到当前状态。
     * <p>
     * Applies changes in JSON Patch format to the current state.
     *
     * @param jsonPatch JSON Patch 格式的变更字符串 / a JSON Patch formatted change string
     * @throws Exception 当应用变更失败时抛出 / if applying changes fails
     */
    void applyChanges(String jsonPatch) throws Exception;

    /**
     * 将状态恢复到指定的快照版本。
     * <p>
     * Reverts the state to the specified snapshot.
     *
     * @param snapshot 要恢复的目标快照 / the target snapshot to restore
     * @throws Exception 当回滚操作失败时抛出 / if the revert operation fails
     */
    void revertChanges(T snapshot) throws Exception;

    /**
     * 判断当前实现是否支持回滚操作，默认返回 {@code true}。
     * <p>
     * Returns whether the current implementation supports rollback, default is {@code true}.
     *
     * @return 是否支持回滚 / {@code true} if rollback is supported, {@code false} otherwise
     */
    default boolean supportsRollback() {
        return true;
    }

    /**
     * 获取当前状态的只读视图。
     * <p>
     * Returns a read-only view of the current state.
     *
     * @return 当前状态对象 / the current state object
     */
    T getState();
}
