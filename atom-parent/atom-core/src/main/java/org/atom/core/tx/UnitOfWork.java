package org.atom.core.tx;

import java.util.LinkedHashMap;
import java.util.Map;

import org.atom.api.exception.RevertException;
import org.atom.api.exception.UnitOfWorkException;
import org.atom.api.log.ChangeLog;
import org.atom.api.spi.MemoryProvider;
import org.atom.core.proxy.DefaultChangeLog;
import org.atom.core.proxy.ProxyFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 工作单元，提供事务性语义来管理对多个 {@code MemoryProvider} 状态的更改。
 * <p>
 * Unit of work that provides transactional semantics for managing changes across multiple {@code MemoryProvider} states.
 */
public class UnitOfWork implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(UnitOfWork.class);

    private final String id;
    private final Map<String, MemoryProvider<Object>> wrappedProviders;
    private final Map<String, Object> snapshots;
    private final Map<String, ChangeLog> changeLogs;

    private volatile State state = State.IDLE;

    /**
     * 工作单元的生命周期状态。
     * <p>
     * Lifecycle states of a unit of work.
     */
    public enum State {
        /** 初始状态，尚未开始 */
        IDLE,
        /** 已激活，正在进行中 */
        ACTIVE,
        /** 已提交 */
        COMMITTED,
        /** 已回滚 */
        ROLLED_BACK,
        /** 已关闭 */
        CLOSED
    }

    @SuppressWarnings("unchecked")
    UnitOfWork(String id, Map<String, MemoryProvider<?>> providers) {
        this.id = id;
        this.wrappedProviders = new LinkedHashMap<>();
        this.snapshots = new LinkedHashMap<>();
        this.changeLogs = new LinkedHashMap<>();

        for (Map.Entry<String, MemoryProvider<?>> entry : providers.entrySet()) {
            String name = entry.getKey();
            MemoryProvider<Object> provider = (MemoryProvider<Object>) entry.getValue();
            this.wrappedProviders.put(name, provider);
        }
    }

    /**
     * 开始工作单元，为每个提供者创建快照并设置代理状态。
     * <p>
     * Begins the unit of work, creating snapshots and setting up proxied states for each provider.
     *
     * @throws UnitOfWorkException 如果启动过程中发生错误
     *                             thrown if an error occurs during start up
     * @throws IllegalStateException 如果工作单元已经启动
     *                               thrown if the unit of work has already started
     */
    public void begin() throws UnitOfWorkException {
        if (state != State.IDLE) {
            throw new IllegalStateException("UnitOfWork already started, current state: " + state);
        }
        state = State.ACTIVE;

        for (Map.Entry<String, MemoryProvider<Object>> entry : wrappedProviders.entrySet()) {
            String name = entry.getKey();
            MemoryProvider<Object> provider = entry.getValue();
            try {
                Object snapshot = provider.snapshot();
                snapshots.put(name, snapshot);

                DefaultChangeLog changeLog = new DefaultChangeLog();
                Object proxiedState = ProxyFactory.wrap(snapshot, changeLog);

                changeLogs.put(name, changeLog);
                wrappedProviders.put(name, createWrappedProvider(provider, proxiedState));

                log.debug("UnitOfWork [{}] began for memory '{}', state type: {}",
                        id, name, snapshot != null ? snapshot.getClass().getSimpleName() : "null");
            } catch (Exception e) {
                state = State.IDLE;
                throw new UnitOfWorkException("Failed to begin UnitOfWork, error on memory '" + name + "'", e);
            }
        }
    }

    /**
     * 提交工作单元，将所有变更日志持久化到各个提供者。
     * <p>
     * Commits the unit of work, persisting all change logs to the respective providers.
     *
     * @throws UnitOfWorkException 如果提交过程中发生错误
     *                             thrown if an error occurs during commit
     * @throws IllegalStateException 如果工作单元未处于 {@code ACTIVE} 状态
     *                               thrown if the unit of work is not in {@code ACTIVE} state
     */
    public void commit() throws UnitOfWorkException {
        if (state != State.ACTIVE) {
            throw new IllegalStateException("Cannot commit UnitOfWork, current state: " + state);
        }

        for (Map.Entry<String, MemoryProvider<Object>> entry : wrappedProviders.entrySet()) {
            String name = entry.getKey();
            ChangeLog changeLog = changeLogs.get(name);
            if (changeLog == null || changeLog.getEntries().isEmpty()) {
                continue;
            }
            try {
                String jsonPatch = changeLog.toJsonPatchString();
                entry.getValue().applyChanges(jsonPatch);
                log.debug("UnitOfWork [{}] committed memory '{}': {}",
                        id, name, jsonPatch);
            } catch (Exception e) {
                state = State.ACTIVE;
                throw new UnitOfWorkException("Commit failed for memory '" + name + "'", e);
            }
        }

        state = State.COMMITTED;
    }

    /**
     * 回滚工作单元，尝试通过逆向应用变更日志或快照恢复状态。
     * <p>
     * Rolls back the unit of work, attempting to restore state via reverse-applying change logs or using snapshots.
     */
    public void rollback() {
        if (state == State.IDLE || state == State.CLOSED) {
            return;
        }
        if (state == State.COMMITTED) {
            log.warn("UnitOfWork [{}] already committed, cannot rollback", id);
            return;
        }

        for (Map.Entry<String, MemoryProvider<Object>> entry : wrappedProviders.entrySet()) {
            String name = entry.getKey();
            ChangeLog changeLog = changeLogs.get(name);

            if (changeLog != null && !changeLog.getEntries().isEmpty()) {
                Object rawState = entry.getValue().getState();
                try {
                    changeLog.reverseApply(rawState);
                    log.debug("UnitOfWork [{}] rollback via ChangeLog reverse-apply for memory '{}'", id, name);
                    continue;
                } catch (RevertException e) {
                    log.warn("ChangeLog reverse-apply failed for memory '{}', falling back to snapshot: {}",
                            name, e.getMessage());
                }
            }

            Object snapshot = snapshots.get(name);
            if (snapshot != null) {
                try {
                    entry.getValue().revertChanges(snapshot);
                    log.debug("UnitOfWork [{}] rollback via snapshot for memory '{}'", id, name);
                } catch (Exception e) {
                    log.error("Snapshot-based rollback also failed for memory '{}': {}", name, e.getMessage(), e);
                }
            }
        }

        state = State.ROLLED_BACK;
    }

    /**
     * 关闭工作单元，清理所有快照和变更日志资源。
     * <p>
     * Closes the unit of work, clearing all snapshots and change log resources.
     */
    @Override
    public void close() {
        state = State.CLOSED;
        snapshots.clear();
        changeLogs.clear();
        log.debug("UnitOfWork [{}] closed", id);
    }

    /**
     * 获取指定内存提供者的变更日志。
     * <p>
     * Returns the change log for the specified memory provider.
     *
     * @param memoryName 内存提供者的名称
     *                   the name of the memory provider
     * @return 变更日志实例，如果未找到则返回 {@code null}
     *         the change log instance, or {@code null} if not found
     */
    public ChangeLog getChangeLog(String memoryName) {
        return changeLogs.get(memoryName);
    }

    /**
     * 获取工作单元的当前状态。
     * <p>
     * Returns the current state of the unit of work.
     *
     * @return 当前状态枚举值
     *         the current state enum value
     */
    public State getState() {
        return state;
    }

    /**
     * 获取工作单元的唯一标识符。
     * <p>
     * Returns the unique identifier of the unit of work.
     *
     * @return 工作单元的 ID
     *         the ID of the unit of work
     */
    public String getId() {
        return id;
    }

    @SuppressWarnings("unchecked")
    <T> MemoryProvider<T> getWrappedProvider(String name) {
        return (MemoryProvider<T>) wrappedProviders.get(name);
    }

    @SuppressWarnings("unchecked")
    private MemoryProvider<Object> createWrappedProvider(MemoryProvider<Object> original, Object proxiedState) {
        return new MemoryProvider<Object>() {
            @Override
            public Object snapshot() throws Exception {
                return original.snapshot();
            }

            @Override
            public void applyChanges(String jsonPatch) throws Exception {
                original.applyChanges(jsonPatch);
            }

            @Override
            public void revertChanges(Object snapshot) throws Exception {
                original.revertChanges(snapshot);
            }

            @Override
            public boolean supportsRollback() {
                return original.supportsRollback();
            }

            @Override
            public Object getState() {
                return proxiedState;
            }
        };
    }
}
