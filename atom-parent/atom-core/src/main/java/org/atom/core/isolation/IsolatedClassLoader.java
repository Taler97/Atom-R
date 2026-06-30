package org.atom.core.isolation;

import java.io.Closeable;
import java.net.URL;
import java.net.URLClassLoader;

/**
 * 隔离的类加载器，优先从子类路径加载类，仅将核心框架类委托给父加载器。
 * <p>
 * Isolated class loader that prioritizes loading classes from child classpaths and only delegates core framework classes to the parent.
 *
 * <p>实现了 {@link Closeable} 接口（继承自 {@code URLClassLoader}），
 * 允许在模块卸载时显式释放 JAR 文件句柄。
 * 通过 {@code static} 块调用 {@link ClassLoader#registerAsParallelCapable()}，
 * 确保多线程并发加载同一类时不会死锁。</p>
 */
public class IsolatedClassLoader extends URLClassLoader implements Closeable {

    static {
        ClassLoader.registerAsParallelCapable();
    }

    private static final String[] PARENT_FIRST_PREFIXES = {
            "java.", "javax.", "jakarta.", "org.slf4j.",
            "org.atom.api.", "org.atom.core."
    };

    /**
     * 创建一个新的隔离类加载器。
     * <p>
     * Creates a new isolated class loader.
     *
     * @param urls   该类加载器从中加载类和资源的 URL
     *               the URLs from which this class loader loads classes and resources
     * @param parent 用于委托的父类加载器
     *               the parent class loader for delegation
     */
    public IsolatedClassLoader(URL[] urls, ClassLoader parent) {
        super(urls, parent);
    }

    /**
     * 加载指定名称的类，对核心框架前缀使用父优先策略，对其他类使用子优先（隔离）策略。
     * <p>
     * Loads the class with the specified name, using parent-first strategy for core framework prefixes and child-first (isolated) strategy for other classes.
     *
     * @param name 类的完全限定名
     *             the fully qualified name of the class
     * @return 加载的 {@code Class} 对象
     *         the loaded {@code Class} object
     * @throws ClassNotFoundException 如果无法找到该类
     *                                if the class cannot be found
     */
    @Override
    public Class<?> loadClass(String name) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
                return loaded;
            }

            if (isParentFirst(name)) {
                try {
                    Class<?> parentClass = getParent().loadClass(name);
                    if (parentClass != null) {
                        return parentClass;
                    }
                } catch (ClassNotFoundException e) {
                }
                return findClass(name);
            }

            try {
                return findClass(name);
            } catch (ClassNotFoundException e) {
                return getParent().loadClass(name);
            }
        }
    }

    private static boolean isParentFirst(String name) {
        for (String prefix : PARENT_FIRST_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}