package org.atom.core.di;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.atom.api.annotation.Inject;
import org.atom.api.annotation.Named;
import org.atom.api.exception.CircularDependencyException;
import org.atom.core.registry.ModuleRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 依赖注入器，支持基于注解的字段注入，集成作用域管理和循环依赖检测。
 * <p>
 * Dependency injector supporting annotation-based field injection with scope management and circular dependency detection.
 *
 * <p>支持模块动态移除（{@link #removeModule(String)}），
 * 会同时清理 scope cache（singleton + session）中的缓存实例和注册中心中的元数据，
 * 为模块热部署提供完整的引用链断裂支持。</p>
 */
public class DependencyInjector {

    private static final Logger log = LoggerFactory.getLogger(DependencyInjector.class);

    private final ModuleRegistry registry;
    private final DefaultScopeManager scopeManager;
    private final CircularDependencyDetector detector;

    // 追踪模块名 → scope cache key 的映射，用于模块卸载时清理缓存
    private final Map<String, Set<String>> moduleScopeKeys = new ConcurrentHashMap<>();

    /**
     * 使用给定的模块注册表构造 {@code DependencyInjector}，并自动构建依赖图与检测循环依赖。
     * <p>
     * Constructs a {@code DependencyInjector} with the given module registry, automatically building
     * the dependency graph and detecting circular dependencies.
     *
     * @param registry 模块注册表，用于查找和管理模块元数据 / the module registry for looking up and managing module metadata
     */
    public DependencyInjector(ModuleRegistry registry) {
        this.registry = registry;
        this.scopeManager = new DefaultScopeManager();
        this.detector = new CircularDependencyDetector();

        buildDependencyGraph();
        detectCycles();
    }

    /**
     * 获取当前注入器使用的作用域管理器。
     * <p>
     * Returns the scope manager used by this injector.
     *
     * @return {@link DefaultScopeManager} 实例 / the {@link DefaultScopeManager} instance
     */
    public DefaultScopeManager getScopeManager() {
        return scopeManager;
    }

    /**
     * 移除指定模块，清理其在 scope cache（singleton + session）中的所有条目，并卸载注册信息。
     * <p>
     * Removes the specified module, clearing all its entries from the scope cache (singleton + session) and unregistering it.
     *
     * @param moduleName 模块名称 / the module name
     */
    public void removeModule(String moduleName) {
        // 清理该模块在 scope cache 中的所有条目
        Set<String> cacheKeys = moduleScopeKeys.remove(moduleName);
        if (cacheKeys != null) {
            for (String cacheKey : cacheKeys) {
                scopeManager.removeSingleton(cacheKey);
                DefaultScopeManager.removeSessionEntry(cacheKey);
            }
        }

        // 清除当前线程的所有会话实例，切断 ThreadLocal 引用链
        DefaultScopeManager.clearAllSessionEntries();

        // 从注册中心卸载（关闭 ClassLoader，释放 JAR 文件句柄）
        registry.unregister(moduleName);

        log.info("Removed module '{}' and cleaned up scope caches", moduleName);
    }

    /**
     * 对目标对象执行依赖注入，扫描所有带有 {@link Inject} 注解的字段并解析其依赖。
     * <p>
     * Performs dependency injection on the target object, scanning all fields annotated with {@link Inject}
     * and resolving their dependencies.
     *
     * @param target 要执行注入的目标对象 / the target object to perform injection on
     * @throws IllegalArgumentException 如果找不到匹配的模块 / if no matching module is found for any field
     */
    public void inject(Object target) {
        Class<?> type = target.getClass();
        List<InjectableField> fields = findInjectableFields(type);

        for (InjectableField field : fields) {
            if (isAlreadyInjected(field, target)) {
                continue;
            }
            Object dependency = resolveDependency(field);
            setField(field, target, dependency);
        }
    }

    private List<InjectableField> findInjectableFields(Class<?> type) {
        List<InjectableField> fields = new ArrayList<>();
        for (Field field : type.getDeclaredFields()) {
            if (hasInjectAnnotation(field)) {
                String name = resolveName(field);
                fields.add(new InjectableField(field, name));
            }
        }
        return fields;
    }

    private boolean hasInjectAnnotation(Field field) {
        if (field.isAnnotationPresent(Inject.class)) {
            return true;
        }
        if (hasAnnotation(field, "jakarta.inject.Inject")) {
            return true;
        }
        if (hasAnnotation(field, "javax.inject.Inject")) {
            return true;
        }
        return hasAnnotation(field, "org.springframework.beans.factory.annotation.Autowired");
    }

    @SuppressWarnings("unchecked")
    private boolean hasAnnotation(Field field, String annotationClassName) {
        try {
            Class<? extends Annotation> annotationClass =
                    (Class<? extends Annotation>) Class.forName(annotationClassName);
            return field.isAnnotationPresent(annotationClass);
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private String resolveName(Field field) {
        Named named = field.getAnnotation(Named.class);
        if (named != null) {
            return named.value();
        }

        String jakartaName = resolveCompatibleNamed(field, "jakarta.inject.Named");
        if (jakartaName != null) return jakartaName;

        String javaxName = resolveCompatibleNamed(field, "javax.inject.Named");
        if (javaxName != null) return javaxName;

        String qualifier = resolveSpringQualifier(field);
        if (qualifier != null) return qualifier;

        return field.getType().getSimpleName().toLowerCase();
    }

    @SuppressWarnings("unchecked")
    private String resolveCompatibleNamed(Field field, String namedClassName) {
        try {
            Class<? extends Annotation> namedClass =
                    (Class<? extends Annotation>) Class.forName(namedClassName);
            Annotation annotation = field.getAnnotation(namedClass);
            if (annotation != null) {
                return (String) annotation.getClass().getMethod("value").invoke(annotation);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private String resolveSpringQualifier(Field field) {
        for (Annotation ann : field.getAnnotations()) {
            String annName = ann.annotationType().getName();
            if (annName.equals("org.springframework.beans.factory.annotation.Qualifier")) {
                try {
                    return (String) ann.getClass().getMethod("value").invoke(ann);
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private boolean isAlreadyInjected(InjectableField field, Object target) {
        try {
            field.field().setAccessible(true);
            return field.field().get(target) != null;
        } catch (Exception e) {
            return false;
        }
    }

    private Object resolveDependency(InjectableField field) {
        String name = field.name();
        Class<?> fieldType = field.field().getType();

        ModuleRegistry.ModuleMeta meta = findBestMatch(fieldType, name);
        if (meta == null) {
            throw new IllegalArgumentException("No module found for field " + field.field().getName()
                    + " of type " + fieldType.getName() + ", name: " + name);
        }

        String scope = DefaultScopeManager.resolveScope(meta.type());
        String cacheKey = name + "@" + fieldType.getName();

        // 记录缓存 key，用于模块卸载时清理 scope cache
        moduleScopeKeys.computeIfAbsent(name, k -> ConcurrentHashMap.newKeySet()).add(cacheKey);

        if ("singleton".equals(scope)) {
            return scopeManager.getOrCreateSingleton(cacheKey, () ->
                    registry.resolve(fieldType, name));
        }

        return scopeManager.getOrCreateSession(cacheKey, () ->
                createInstance(meta.type(), meta.name()));
    }

    private ModuleRegistry.ModuleMeta findBestMatch(Class<?> fieldType, String name) {
        if (registry.contains(name)) {
            ModuleRegistry.ModuleMeta meta = registry.getMeta(name);
            if (meta != null && fieldType.isAssignableFrom(meta.type())) {
                return meta;
            }
        }
        for (ModuleRegistry.ModuleMeta meta : registry.listModules()) {
            if (fieldType.isAssignableFrom(meta.type())) {
                return meta;
            }
        }
        return null;
    }

    private Object createInstance(Class<?> type, String moduleName) {
        try {
            return type.getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            log.warn("Cannot create new instance of {} for session scope, falling back to registry: {}",
                    type.getName(), e.getMessage());
            return registry.resolve(type, moduleName);
        }
    }

    private void setField(InjectableField field, Object target, Object value) {
        try {
            field.field().setAccessible(true);
            field.field().set(target, value);
            log.debug("Injected {} into {}.{}",
                    value.getClass().getSimpleName(),
                    target.getClass().getSimpleName(),
                    field.field().getName());
        } catch (IllegalAccessException e) {
            throw new RuntimeException("Failed to inject field " + field.field().getName(), e);
        }
    }

    private void buildDependencyGraph() {
        for (ModuleRegistry.ModuleMeta meta : registry.listModules()) {
            String moduleName = meta.name();
            Class<?> type = meta.type();
            for (InjectableField field : findInjectableFields(type)) {
                String depName = field.name();
                try {
                    Class<?> depType = field.field().getType();
                    List<String> matchingNames = registry.findNamesByType(depType);
                    if (!matchingNames.isEmpty()) {
                        detector.addDependency(moduleName, matchingNames.get(0));
                    } else {
                        detector.addDependency(moduleName, depName);
                    }
                } catch (Exception e) {
                    detector.addDependency(moduleName, depName);
                }
            }
        }
    }

    private void detectCycles() {
        try {
            detector.validate();
        } catch (CircularDependencyException e) {
            log.error("Circular dependency detected: {}", e.getMessage());
            throw e;
        }
    }

    private record InjectableField(Field field, String name) {
    }
}
