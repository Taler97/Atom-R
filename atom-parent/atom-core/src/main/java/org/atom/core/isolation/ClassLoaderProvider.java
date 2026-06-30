package org.atom.core.isolation;

/**
 * 类加载器提供者接口，用于为模块创建隔离的类加载器。
 * <p>
 * Interface for class loader providers, used to create isolated class loaders for modules.
 */
public interface ClassLoaderProvider {

    /**
     * 为指定模块创建并返回一个隔离的类加载器。
     * <p>
     * Creates and returns an isolated class loader for the specified module.
     *
     * @param moduleName    模块名称
     *                      the module name
     * @param classpathUrls 类路径 URL 数组，可为 {@code null} 或空
     *                      the classpath URL array, may be {@code null} or empty
     * @return 隔离的类加载器，如果创建失败则返回 {@code null}
     *         an isolated class loader, or {@code null} if creation fails
     */
    ClassLoader getClassLoader(String moduleName, String[] classpathUrls);
}