package org.atom.core.sandbox;

import org.atom.api.exception.PolicyViolationException;

/**
 * 策略执行器 — 在应用层检查文件操作是否符合策略配置。
 * <p>
 * Policy enforcer that checks file operations against the configured policy at the application layer.
 *
 * <p>该工具类不依赖 {@code SecurityManager}，可在应用代码（如 {@code ToolExecutor} 实现）中
 * 主动调用来控制文件访问。这是替代 {@code SecurityManager.checkRead()/checkWrite()/checkDelete()}
 * 的轻量化方案。</p>
 */
public final class PolicyEnforcer {

    private PolicyEnforcer() {
    }

    /**
     * 检查指定路径的文件操作是否符合策略。
     * <p>
     * Checks whether the file operation on the given path is allowed by the policy.
     *
     * <p>策略判定逻辑：<br>
     * 1. 黑名单优先 — 路径命中 {@link BehaviorPolicy#getDeniedFilePaths()} 则拒绝<br>
     * 2. 白名单模式 — 如果白名单非空，路径必须属于白名单才允许<br>
     * 3. 白名单为空 — 除黑名单外的所有路径均允许</p>
     *
     * @param filePath  文件路径 / the file path
     * @param operation 操作描述（如 "read"/"write"/"delete"） / the operation description
     * @param policy    行为策略 / the behavior policy
     * @throws PolicyViolationException 如果操作被策略拒绝 / if the operation is denied by the policy
     */
    public static void checkFileAccess(String filePath, String operation, BehaviorPolicy policy)
            throws PolicyViolationException {
        if (filePath == null) {
            return;
        }

        String normalized = filePath.replace('\\', '/');

        // 黑名单优先匹配
        for (String denied : policy.getDeniedFilePaths()) {
            String normalizedDenied = denied.replace('\\', '/');
            if (normalized.startsWith(normalizedDenied)) {
                throw new PolicyViolationException("FILE_" + operation.toUpperCase(),
                        "File " + operation + " denied: " + filePath);
            }
        }

        // 白名单模式（非空时执行白名单检查）
        if (!policy.getAllowedFilePaths().isEmpty()) {
            boolean allowed = false;
            for (String allowedPath : policy.getAllowedFilePaths()) {
                String normalizedAllowed = allowedPath.replace('\\', '/');
                if (normalized.startsWith(normalizedAllowed)) {
                    allowed = true;
                    break;
                }
            }
            if (!allowed) {
                throw new PolicyViolationException("FILE_" + operation.toUpperCase(),
                        "File " + operation + " not allowed: " + filePath);
            }
        }
    }
}
