package org.atom.core.sandbox;

import java.util.Collections;
import java.util.Set;

/**
 * 行为策略配置，定义沙箱中允许和禁止的文件路径以及是否阻止系统退出。
 * <p>
 * Behavior policy configuration defining allowed and denied file paths in the sandbox and whether to block system exit.
 */
public class BehaviorPolicy {

    private final boolean blockSystemExit;
    private final Set<String> allowedFilePaths;
    private final Set<String> deniedFilePaths;

    /**
     * 创建一个新的行为策略实例。
     * <p>
     * Creates a new behavior policy instance.
     *
     * @param blockSystemExit 是否阻止 {@code System.exit()} 调用
     *                        whether to block {@code System.exit()} calls
     * @param allowedFilePaths 允许访问的文件路径集合，可为 {@code null}
     *                         the set of allowed file paths, may be {@code null}
     * @param deniedFilePaths  禁止访问的文件路径集合，可为 {@code null}
     *                         the set of denied file paths, may be {@code null}
     */
    public BehaviorPolicy(boolean blockSystemExit,
                          Set<String> allowedFilePaths,
                          Set<String> deniedFilePaths) {
        this.blockSystemExit = blockSystemExit;
        this.allowedFilePaths = allowedFilePaths != null
                ? Set.copyOf(allowedFilePaths) : Collections.emptySet();
        this.deniedFilePaths = deniedFilePaths != null
                ? Set.copyOf(deniedFilePaths) : Collections.emptySet();
    }

    /**
     * 检查是否阻止 {@code System.exit()} 调用。
     * <p>
     * Checks whether {@code System.exit()} calls are blocked.
     *
     * @return 如果阻止系统退出则返回 {@code true}
     *         {@code true} if system exit is blocked
     */
    public boolean isBlockSystemExit() {
        return blockSystemExit;
    }

    /**
     * 获取允许访问的文件路径集合。
     * <p>
     * Returns the set of allowed file paths.
     *
     * @return 允许的文件路径集合（不可变）
     *         an immutable set of allowed file paths
     */
    public Set<String> getAllowedFilePaths() {
        return allowedFilePaths;
    }

    /**
     * 获取禁止访问的文件路径集合。
     * <p>
     * Returns the set of denied file paths.
     *
     * @return 禁止的文件路径集合（不可变）
     *         an immutable set of denied file paths
     */
    public Set<String> getDeniedFilePaths() {
        return deniedFilePaths;
    }
}