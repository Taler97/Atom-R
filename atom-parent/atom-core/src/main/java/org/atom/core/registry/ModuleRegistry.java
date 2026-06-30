package org.atom.core.registry;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.atom.api.annotation.AgentModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 模块注册中心，用于注册、查找和解析 {@code @AgentModule} 注解的模块实例。
 * <p>
 * Module registry for registering, looking up, and resolving {@code @AgentModule}-annotated module instances.
 *
 * <p>支持模块注销（{@link #unregister(String)}），会双向清理名称索引和类型索引，
 * 并在模块关联了 {@link Closeable} 类加载器时自动释放资源。
 * 这为模块热部署场景提供了 Metaspace 泄漏防御能力。</p>
 */
public class ModuleRegistry {

    private static final Logger log = LoggerFactory.getLogger(ModuleRegistry.class);

    private final Map<String, ModuleMeta> modulesByName = new ConcurrentHashMap<>();
    private final Map<Class<?>, List<String>> modulesByType = new ConcurrentHashMap<>();

    /**
     * 注册一个模块实例，使用默认的类加载器。
     * <p>
     * Registers a module instance with a default class loader.
     *
     * @param name     模块名称
     *                 the module name
     * @param instance 模块实例
     *                 the module instance
     */
    public void register(String name, Object instance) {
        register(name, instance, null);
    }

    /**
     * 注册一个模块实例及其关联的类加载器。
     * <p>
     * Registers a module instance with its associated class loader.
     *
     * @param name        模块名称
     *                    the module name
     * @param instance    模块实例
     *                    the module instance
     * @param classLoader 模块的类加载器，可为 {@code null}
     *                    the module's class loader, may be {@code null}
     */
    public void register(String name, Object instance, ClassLoader classLoader) {
        Class<?> type = instance.getClass();
        AgentModule annotation = type.getAnnotation(AgentModule.class);
        String version = (annotation != null) ? annotation.version() : "1.0";
        boolean isolated = (annotation != null) && annotation.isolated();

        ModuleMeta meta = new ModuleMeta(name, version, type, isolated, instance, classLoader);
        modulesByName.put(name, meta);
        modulesByType.computeIfAbsent(type, k -> Collections.synchronizedList(new ArrayList<>())).add(name);
    }

    /**
     * 注销指定名称的模块，清理二级索引并关闭类加载器。
     * <p>
     * Unregisters the module with the specified name, cleans up the secondary index, and closes the class loader.
     *
     * @param name 模块名称 / the module name
     */
    public void unregister(String name) {
        ModuleMeta meta = modulesByName.remove(name);
        if (meta == null) {
            return;
        }

        // 清理 modulesByType 二级索引 —— 移除 Class<?> key 对 ClassLoader 的引用
        modulesByType.computeIfPresent(meta.type(), (k, v) -> {
            v.remove(name);
            return v.isEmpty() ? null : v;
        });

        // 关闭 ClassLoader —— 释放 JAR 文件句柄 + native 资源
        if (meta.classLoader() instanceof Closeable closeable) {
            try {
                closeable.close();
            } catch (Exception e) {
                log.warn("Failed to close ClassLoader for module '{}'", name, e);
            }
        }

        log.info("Unregistered module '{}' (version: {}, type: {})",
                name, meta.version(), meta.type().getName());
    }

    /**
     * 按类型和名称解析已注册的模块实例。
     * <p>
     * Resolves a registered module instance by type and name.
     *
     * @param <T>  模块的类型
     *             the type of the module
     * @param type 期望的模块类型
     *             the expected module type
     * @param name 模块名称
     *             the module name
     * @return 解析后的模块实例
     *         the resolved module instance
     * @throws IllegalArgumentException 如果未找到模块或类型不匹配
     *                                  thrown if the module is not found or the type does not match
     */
    @SuppressWarnings("unchecked")
    public <T> T resolve(Class<T> type, String name) {
        ModuleMeta meta = modulesByName.get(name);
        if (meta == null) {
            throw new IllegalArgumentException("No module registered with name: " + name);
        }
        if (!type.isAssignableFrom(meta.instance().getClass())) {
            throw new IllegalArgumentException("Module '" + name + "' is not of type " + type.getName()
                    + ", actual: " + meta.instance().getClass().getName());
        }
        return (T) meta.instance();
    }

    /**
     * 获取指定名称模块的元数据。
     * <p>
     * Returns the metadata of the module with the specified name.
     *
     * @param name 模块名称
     *             the module name
     * @return 模块元数据，如果未找到则返回 {@code null}
     *         the module metadata, or {@code null} if not found
     */
    public ModuleMeta getMeta(String name) {
        return modulesByName.get(name);
    }

    /**
     * 列出所有已注册的模块元数据。
     * <p>
     * Lists all registered module metadata.
     *
     * @return 所有模块元数据的不可变列表
     *         an immutable list of all module metadata
     */
    public List<ModuleMeta> listModules() {
        return List.copyOf(modulesByName.values());
    }

    /**
     * 按类型查找所有匹配的模块名称。
     * <p>
     * Finds all matching module names by type.
     *
     * @param type 要查找的模块类型
     *             the module type to search for
     * @return 匹配的模块名称列表（不可变）
     *         an immutable list of matching module names
     */
    public List<String> findNamesByType(Class<?> type) {
        List<String> names = modulesByType.get(type);
        if (names == null) {
            return List.of();
        }
        return List.copyOf(names);
    }

    /**
     * 检查指定名称的模块是否已注册。
     * <p>
     * Checks whether a module with the specified name is registered.
     *
     * @param name 模块名称
     *             the module name
     * @return 如果已注册则返回 {@code true}，否则返回 {@code false}
     *         {@code true} if registered, {@code false} otherwise
     */
    public boolean contains(String name) {
        return modulesByName.containsKey(name);
    }

    /**
     * 获取指定名称模块的类加载器。
     * <p>
     * Returns the class loader of the module with the specified name.
     *
     * @param name 模块名称
     *             the module name
     * @return 模块的类加载器，如果未找到则返回 {@code null}
     *         the module's class loader, or {@code null} if not found
     */
    public ClassLoader getClassLoader(String name) {
        ModuleMeta meta = modulesByName.get(name);
        return meta != null ? meta.classLoader() : null;
    }

    /**
     * 模块元数据记录，包含模块的名称、版本、类型、隔离标志、实例和类加载器信息。
     * <p>
     * Module metadata record containing the module's name, version, type, isolation flag, instance, and class loader information.
     */
    public record ModuleMeta(String name, String version, Class<?> type, boolean isolated, Object instance, ClassLoader classLoader) {
    }
}
