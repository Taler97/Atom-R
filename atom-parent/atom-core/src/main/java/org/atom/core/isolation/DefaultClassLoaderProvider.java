package org.atom.core.isolation;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 默认的类加载器提供者实现，将类路径 URL 转换为 {@code IsolatedClassLoader}。
 * <p>
 * Default class loader provider implementation that converts classpath URLs into {@code IsolatedClassLoader}.
 */
public class DefaultClassLoaderProvider implements ClassLoaderProvider {

    private static final Logger log = LoggerFactory.getLogger(DefaultClassLoaderProvider.class);

    /**
     * 为指定模块创建并返回一个隔离的类加载器，支持 URL 和本地文件路径两种格式。
     * <p>
     * Creates and returns an isolated class loader for the specified module, supporting both URL and local file path formats.
     *
     * @param moduleName    模块名称，用于日志记录
     *                      the module name, used for logging
     * @param classpathUrls 类路径 URL 数组，可为 {@code null} 或空
     *                      the classpath URL array, may be {@code null} or empty
     * @return 隔离的类加载器，如果输入无效则返回 {@code null}
     *         an isolated class loader, or {@code null} if input is invalid
     */
    @Override
    public ClassLoader getClassLoader(String moduleName, String[] classpathUrls) {
        if (classpathUrls == null || classpathUrls.length == 0) {
            return null;
        }

        URL[] urls = new URL[classpathUrls.length];
        for (int i = 0; i < classpathUrls.length; i++) {
            try {
                String path = classpathUrls[i];
                if (path.contains("://")) {
                    urls[i] = new URL(path);
                } else {
                    urls[i] = new File(path).toURI().toURL();
                }
            } catch (MalformedURLException e) {
                log.warn("Invalid classpath URL for module '{}': {}", moduleName, classpathUrls[i]);
                return null;
            }
        }

        IsolatedClassLoader cl = new IsolatedClassLoader(urls,
                Thread.currentThread().getContextClassLoader());
        log.info("Created IsolatedClassLoader for module '{}' with {} URLs", moduleName, urls.length);
        return cl;
    }
}