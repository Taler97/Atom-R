package org.atom.api.exception;

import java.util.List;

/**
 * 当检测到循环依赖时抛出的异常。
 * <p>
 * Exception thrown when a circular dependency is detected.
 */
public class CircularDependencyException extends RuntimeException {

    private final List<String> dependencyPath;

    /**
     * 使用循环依赖路径构造异常。
     * <p>
     * Constructs an exception with the circular dependency path.
     *
     * @param dependencyPath 依赖路径列表（从起点到环的路径）/
     *                       the dependency path list (path from start to the cycle)
     */
    public CircularDependencyException(List<String> dependencyPath) {
        super("Circular dependency detected: " + String.join(" → ", dependencyPath));
        this.dependencyPath = List.copyOf(dependencyPath);
    }

    /**
     * 获取循环依赖的路径信息。
     * <p>
     * Returns the circular dependency path.
     *
     * @return 不可变的依赖路径列表 / an immutable list of the dependency path
     */
    public List<String> getDependencyPath() {
        return dependencyPath;
    }
}
