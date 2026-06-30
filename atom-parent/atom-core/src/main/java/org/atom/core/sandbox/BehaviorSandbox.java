package org.atom.core.sandbox;

import java.security.Permission;

import org.atom.api.exception.PolicyViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 行为沙箱，通过安装精简的 {@code SecurityManager} 仅拦截 {@code System.exit()}。
 * <p>
 * Behavior sandbox that installs a minimal {@code SecurityManager} to intercept only {@code System.exit()}.
 * File path policies are handled separately by {@link PolicyEnforcer} at the application layer.
 *
 * <p><strong>为什么保留 SecurityManager？</strong><br>
 * 在纯 Java 应用层（不引入 native 代码）中，拦截 {@code System.exit()} 的唯一手段就是
 * {@code SecurityManager#checkExit(int)}。虽然 {@code SecurityManager} 从 Java 17 开始被标记为
 * 废弃，但在 Java 21 中仍然可用（需 {@code -Djava.security.manager=allow} 参数）。本实现将
 * SecurityManager 的使用范围限制到最小——只覆盖 {@code checkExit()} 方法，且不做线程级过滤，
 * 确保拦截对所有线程一致生效。
 */
public class BehaviorSandbox implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BehaviorSandbox.class);

    private final BehaviorPolicy policy;
    private SecurityManager originalManager;
    private boolean installed;

    /**
     * 创建一个新的行为沙箱实例。
     * <p>
     * Creates a new behavior sandbox instance.
     *
     * @param policy 沙箱将实施的行为策略 / the behavior policy to be enforced by the sandbox
     */
    public BehaviorSandbox(BehaviorPolicy policy) {
        this.policy = policy;
    }

    /**
     * 安装沙箱，将 {@link ExitOnlySecurityManager} 设置为系统安全管理器。
     * <p>
     * Installs the sandbox, setting the {@link ExitOnlySecurityManager} as the system security manager.
     */
    public void install() {
        originalManager = System.getSecurityManager();
        try {
            System.setSecurityManager(new ExitOnlySecurityManager(policy));
            installed = true;
            log.debug("BehaviorSandbox installed");
        } catch (UnsupportedOperationException e) {
            log.warn("SecurityManager not supported in this JVM, sandbox disabled: {}", e.getMessage());
            installed = false;
        } catch (SecurityException e) {
            log.warn("Cannot install SecurityManager: {}", e.getMessage());
            installed = false;
        }
    }

    /**
     * 卸载沙箱，恢复原来的 {@code SecurityManager}。
     * <p>
     * Uninstalls the sandbox, restoring the original {@code SecurityManager}.
     */
    @Override
    public void close() {
        if (installed) {
            try {
                System.setSecurityManager(originalManager);
                log.debug("BehaviorSandbox uninstalled");
            } catch (Exception e) {
                log.warn("Failed to uninstall BehaviorSandbox: {}", e.getMessage());
            }
            installed = false;
        }
    }
    /**
     * 检查沙箱当前是否已安装并处于活动状态。
     * <p>
     * Checks whether the sandbox is currently installed and active.
     *
     * @return 如果沙箱已安装则返回 {@code true} / {@code true} if the sandbox is installed
     */
    public boolean isInstalled() {
        return installed;
    }

    /**
     * 最精简的 SecurityManager，仅覆盖 {@link #checkExit(int)} 以拦截 {@code System.exit()}。
     * <p>
     * Minimal SecurityManager that only overrides {@link #checkExit(int)} to intercept {@code System.exit()}.
     * All other {@code checkXxx} methods are no-ops, delegating to no permission control at the JVM level.
     * File path policies are enforced by {@link PolicyEnforcer} at the application layer.
     */
    private static class ExitOnlySecurityManager extends SecurityManager {

        private final BehaviorPolicy policy;

        ExitOnlySecurityManager(BehaviorPolicy policy) {
            this.policy = policy;
        }

        @Override
        public void checkExit(int status) {
            if (policy.isBlockSystemExit()) {
                throw new PolicyViolationException("SYSTEM_EXIT",
                        "System.exit(" + status + ") is blocked by behavior policy");
            }
        }

        // ---- 以下所有 checkXxx 全部放行 ----
        @Override public void checkPermission(Permission perm) {}
        @Override public void checkPermission(Permission perm, Object context) {}
        @Override public void checkRead(String file) {}
        @Override public void checkRead(String file, Object context) {}
        @Override public void checkWrite(String file) {}
        @Override public void checkDelete(String file) {}
        @Override public void checkConnect(String host, int port) {}
        @Override public void checkConnect(String host, int port, Object context) {}
        @Override public void checkListen(int port) {}
        @Override public void checkAccept(String host, int port) {}
        @Override public void checkMulticast(java.net.InetAddress maddr) {}
        @Override public void checkPackageAccess(String pkg) {}
        @Override public void checkPackageDefinition(String pkg) {}
        @Override public void checkPropertyAccess(String key) {}
    }
}
