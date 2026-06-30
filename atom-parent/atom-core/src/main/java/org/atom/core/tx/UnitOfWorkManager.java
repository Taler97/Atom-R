package org.atom.core.tx;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.atom.api.exception.UnitOfWorkException;
import org.atom.api.log.ChangeLog;
import org.atom.api.spi.MemoryProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 工作单元管理器，使用 {@code ThreadLocal} 管理当前线程的工作单元生命周期。
 * <p>
 * 使用普通 {@code ThreadLocal}（非 {@code InheritableThreadLocal}）以确保事务上下文不会泄漏到子线程，
 * 避免子线程误操作（close/rollback/clear）父线程的工作单元。
 * <p>
 * Unit of work manager that manages the lifecycle of the current thread's unit of work using {@code ThreadLocal}.
 * <p>
 * Uses plain {@code ThreadLocal} (not {@code InheritableThreadLocal}) to ensure transaction context
 * does not leak to child threads, preventing accidental close/rollback/clear of the parent thread's
 * unit of work by child threads.
 */
public class UnitOfWorkManager {

    private static final Logger log = LoggerFactory.getLogger(UnitOfWorkManager.class);

    private static final ThreadLocal<UnitOfWork> currentUoW = new ThreadLocal<>();
    private static final AtomicLong idCounter = new AtomicLong(0);

    private UnitOfWorkManager() {
    }

    /**
     * 开始一个新的工作单元，并将其绑定到当前线程。
     * <p>
     * Begins a new unit of work and binds it to the current thread.
     *
     * @param memories 要参与工作单元的内存提供者映射
     *                 the map of memory providers to participate in the unit of work
     * @return 已开始的工作单元实例
     *         the started unit of work instance
     * @throws UnitOfWorkException 如果启动过程中发生错误
     *                             thrown if an error occurs during start up
     * @throws IllegalStateException 如果当前线程已有一个活跃的工作单元
     *                               thrown if there is already an active unit of work for this thread
     */
    public static UnitOfWork begin(Map<String, MemoryProvider<?>> memories) throws UnitOfWorkException {
        if (currentUoW.get() != null) {
            throw new IllegalStateException("A UnitOfWork is already active for this thread");
        }

        String id = "uow-" + idCounter.incrementAndGet() + "-" + System.nanoTime();
        UnitOfWork uow = new UnitOfWork(id, memories);
        uow.begin();
        currentUoW.set(uow);
        return uow;
    }

    /**
     * 提交当前线程的工作单元，并在完成后自动关闭。
     * <p>
     * 如果提交过程中部分 {@code MemoryProvider} 持久化失败（抛出 {@link UnitOfWorkException}），
     * 会自动尝试回滚所有已变更的 provider（补偿事务），确保状态一致性。
     * <p>
     * Commits the current thread's unit of work and automatically closes it after completion.
     * If the commit fails (a {@link UnitOfWorkException} is thrown during persistence),
     * an automatic compensatory rollback is attempted to restore state consistency.
     *
     * @throws UnitOfWorkException 如果提交过程中发生错误，提交失败后会自动尝试回滚
     *                             thrown if an error occurs during commit; automatic rollback is attempted on failure
     * @throws IllegalStateException 如果没有活跃的工作单元
     *                               thrown if there is no active unit of work
     */
    public static void commit() throws UnitOfWorkException {
        UnitOfWork uow = currentUoW.get();
        if (uow == null) {
            throw new IllegalStateException("No active UnitOfWork to commit");
        }
        try {
            uow.commit();
        } catch (UnitOfWorkException e) {
            // 补偿事务：提交失败 → 自动尝试回滚所有已变更的 provider
            try {
                uow.rollback();
            } catch (Exception re) {
                log.error("Rollback after commit failure also failed for UoW [{}]", uow.getId(), re);
            }
            throw e;
        } finally {
            uow.close();
            currentUoW.remove();
        }
    }

    /**
     * 回滚当前线程的工作单元，并在完成后自动关闭。
     * <p>
     * Rolls back the current thread's unit of work and automatically closes it after completion.
     */
    public static void rollback() {
        UnitOfWork uow = currentUoW.get();
        if (uow == null) {
            return;
        }
        try {
            uow.rollback();
        } finally {
            uow.close();
            currentUoW.remove();
        }
    }

    /**
     * 获取当前线程绑定的工作单元。
     * <p>
     * Returns the unit of work bound to the current thread.
     *
     * @return 当前线程的工作单元，如果没有则返回 {@code null}
     *         the current thread's unit of work, or {@code null} if none
     */
    public static UnitOfWork current() {
        return currentUoW.get();
    }

    /**
     * 获取当前线程工作单元中指定内存提供者的变更日志。
     * <p>
     * Returns the change log for the specified memory provider in the current thread's unit of work.
     *
     * @param memoryName 内存提供者的名称
     *                   the name of the memory provider
     * @return 变更日志实例，如果无活跃工作单元则返回 {@code null}
     *         the change log instance, or {@code null} if no active unit of work
     */
    public static ChangeLog getChangeLog(String memoryName) {
        UnitOfWork uow = currentUoW.get();
        if (uow == null) {
            return null;
        }
        return uow.getChangeLog(memoryName);
    }

    /**
     * 清除当前线程的工作单元绑定并关闭工作单元。
     * <p>
     * Clears the current thread's unit of work binding and closes the unit of work.
     */
    public static void clear() {
        UnitOfWork uow = currentUoW.get();
        if (uow != null) {
            uow.close();
        }
        currentUoW.remove();
    }
}
